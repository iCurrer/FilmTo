package com.filmto.app.data.repository

import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.local.dao.FilmRollDao
import com.filmto.app.data.local.dao.FilmStockDao
import com.filmto.app.data.local.dao.FrameRecordDao
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.entity.FrameRecordEntity
import com.filmto.app.data.local.entity.InventoryBatchEntity
import com.filmto.app.data.local.model.FilmRollDetailRow
import com.filmto.app.data.local.model.FilmRollRow
import com.filmto.app.data.local.model.FrameCellRow
import com.filmto.app.data.local.model.FrameChoiceRow
import com.filmto.app.domain.model.FilmCover
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.model.StockChangeReason
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 建卷链路的数据完整性（D40/D42 补测，2026-12-05）。
 *
 * ## 为什么建卷值得单独测
 *
 * 建卷要在一个事务里连做四件事：查或建型号 → （复用型号时）补展示属性 → 建卷 → 批量插帧。
 * 这四步之间有真实的一致性要求，而它们**只有靠事务保证**：
 *
 * 1. **型号与卷要么都成、要么都不成**。留下一个没有任何卷引用的型号，会让型号选择器
 *    里多出一条"幽灵型号"——用户从没建过这样的卷，却能在列表里选到它。
 * 2. **卷与帧同进同退**。留下"有卷无帧"，这一卷在详情页就是一整片空格，
 *    而且因为 `(filmRollId, frameNo)` 有唯一约束，补救只能逐帧判断。
 * 3. **同品牌型号但 ISO/画幅不同必须拒绝，而不是改型号行**。改型号行会连带
 *    把所有引用该型号的旧卷一起改掉——用户看到的是一卷旧照片的感光度被悄悄换了。
 * 4. **复用型号时只补空属性**，不能覆盖用户已经填过的封面与类型。
 *
 * ## 它做不到什么
 *
 * 假事务**没有回滚能力**（见 `PhotoDeletionIntegrityTest.kt` 的说明），
 * 所以这里只能断言"所有写都发生在事务块内"，不能断言"中途失败后库里真的干净"。
 * 真实回滚要 `androidTest/` + 真机。这条限制登记在 `DECISIONS` D50。
 */
class RollCreateIntegrityTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var stocks: FakeStockDao
    private lateinit var rolls: FakeRollDaoForCreate
    private lateinit var frames: FakeFrameDao
    private lateinit var inventory: FakeInventoryDao
    private lateinit var transactions: FakeTransactions

    private val now = 1_767_000_000_000L

    private fun repository(): OfflineFilmRollRepository {
        stocks = FakeStockDao()
        rolls = FakeRollDaoForCreate()
        frames = FakeFrameDao()
        inventory = FakeInventoryDao()
        transactions = FakeTransactions()
        // 四个假 DAO 都要能回答"我这次写入发生在事务里吗"，所以共享同一个深度探针
        val probe = { transactions.depth }
        stocks.depthProbe = probe
        rolls.depthProbe = probe
        frames.depthProbe = probe
        inventory.depthProbe = probe
        return OfflineFilmRollRepository(
            transactions = transactions,
            filmRollDao = rolls,
            filmStockDao = stocks,
            frameRecordDao = frames,
            inventoryDao = inventory,
            mediaRoot = File(folder.root, "media"),
        )
    }

    private fun creation(
        brand: String = "Kodak",
        model: String = "Gold 200",
        iso: Int = 200,
        format: String = "135",
        frames: Int = 36,
        developedAt: Long? = null,
        initialStatus: RollStatus = RollStatus.NOT_STARTED,
    ) = RollCreation(
        brand = brand,
        model = model,
        iso = iso,
        format = format,
        nominalFrames = frames,
        loadedAt = null,
        note = null,
        filmType = FilmType.COLOR_NEGATIVE,
        cover = FilmCover.GOLD_200,
        cameraId = null,
        developedAt = developedAt,
        initialStatus = initialStatus,
        returnedAt = developedAt,
        completedAt = developedAt,
    )

    // ---- 成功路径 ----

    @Test
    fun `新建型号时按张数一次生成全部帧`() = runBlocking {
        val repository = repository()

        val result = repository.createRoll(creation(frames = 36))

        assertTrue("应是 Created，实际：$result", result is RollPersistResult.Created)
        result as RollPersistResult.Created
        assertEquals(36, result.frameCount)
        assertEquals("新建型号不该算复用", false, result.reusedStock)
        assertEquals("帧必须一次生成，不能等挂照片时才按需建", 36, frames.inserted.size)
        assertEquals("帧号必须从 1 连续到 36", (1..36).toList(), frames.inserted.map { it.frameNo })
        assertEquals("所有帧必须挂在同一个卷上", 1, frames.inserted.map { it.filmRollId }.distinct().size)
    }

    @Test
    fun `帧数与标称张数一致而不是固定 36`() = runBlocking {
        // 120 卷常见 12 张、XPan 可能只拍 24 张。写死 36 会让短卷凭空多出空格
        val repository = repository()

        repository.createRoll(creation(frames = 12))

        assertEquals(12, frames.inserted.size)
        assertEquals((1..12).toList(), frames.inserted.map { it.frameNo })
    }

    @Test
    fun `填了冲洗日期时光落成已取回并补齐两个日期`() = runBlocking {
        // D42：这是"补录一卷已经洗好的旧卷"，不是状态跳级
        val repository = repository()

        repository.createRoll(
            creation(developedAt = now, initialStatus = RollStatus.RETURNED),
        )

        val saved = rolls.inserted.single()
        assertEquals(RollStatus.RETURNED, saved.status)
        assertEquals(now, saved.developedAt)
        assertEquals(now, saved.returnedAt)
        assertEquals("RETURNED 的前置条件要求这一列非空", now, saved.completedAt)
        assertNull("建卷不该编造送洗日期", saved.sentAt)
    }

    @Test
    fun `没填冲洗日期时状态是未开始且三个日期都为空`() = runBlocking {
        val repository = repository()

        repository.createRoll(creation())

        val saved = rolls.inserted.single()
        assertEquals(RollStatus.NOT_STARTED, saved.status)
        assertNull(saved.developedAt)
        assertNull(saved.returnedAt)
        assertNull(saved.completedAt)
    }

    @Test
    fun `型号属性全部取自建卷请求而不是另填`() = runBlocking {
        val repository = repository()

        repository.createRoll(creation(brand = "Ilford", model = "HP5 Plus", iso = 400, format = "135"))

        val stock = stocks.inserted.single()
        assertEquals("Ilford", stock.brand)
        assertEquals("HP5 Plus", stock.model)
        assertEquals(400, stock.iso)
        assertEquals("135", stock.format)
        assertEquals(FilmType.COLOR_NEGATIVE, stock.filmType)
        assertEquals(FilmCover.GOLD_200.name, stock.coverKey)
    }

    // ---- 复用型号 ----

    @Test
    fun `同品牌型号同规格时复用型号而不新建`() = runBlocking {
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 200, format = "135",
            filmType = FilmType.COLOR_NEGATIVE, nominalFrames = 36, coverKey = "GOLD_200",
            createdAt = now, updatedAt = now))

        val result = repository.createRoll(creation())

        assertEquals("复用型号不该再插一行", 0, stocks.inserted.size)
        assertEquals("卷必须指向既有型号", 5L, rolls.inserted.single().filmStockId)
        // ReusedStock 是展示用的标记：界面据此说"已加入既有型号"，而不是"新建了型号"
        assertEquals(true, (result as RollPersistResult.Created).reusedStock)
    }

    @Test
    fun `复用型号时补上缺失的封面与类型`() = runBlocking {
        // 用户建卷前可能手打过同一型号，那时既没封面也不知道彩色/黑白。
        // 复用那一刻是唯一能补的机会——之后这行再也不会被写
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 200, format = "135",
            filmType = FilmType.UNKNOWN, nominalFrames = 36, coverKey = null,
            createdAt = now, updatedAt = now))

        repository.createRoll(creation())

        val filled = stocks.fillCalls.single()
        assertEquals(5L, filled.id)
        assertEquals(FilmCover.GOLD_200.name, filled.coverKey)
        assertEquals(FilmType.COLOR_NEGATIVE.name, filled.filmType)
    }

    @Test
    fun `复用型号时属性齐全就不写型号行`() = runBlocking {
        // 属性都有值时补属性是空操作。仍然去写一次会让"型号最后更新时间"无意义地跳动
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 200, format = "135",
            filmType = FilmType.COLOR_NEGATIVE, nominalFrames = 36, coverKey = "GOLD_200",
            createdAt = now, updatedAt = now))

        repository.createRoll(creation())

        assertTrue("属性齐全时不该再动型号行", stocks.fillCalls.isEmpty())
    }

    // ---- 拒绝路径：一个字都不许写 ----

    @Test
    fun `同型号但 ISO 不同时拒绝且不写任何行`() = runBlocking {
        // 静默改型号行会连带改掉所有引用它的旧卷——用户会发现一卷旧照片的感光度变了
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 400, format = "135",
            filmType = FilmType.COLOR_NEGATIVE, nominalFrames = 36, coverKey = "GOLD_200",
            createdAt = now, updatedAt = now))

        val result = repository.createRoll(creation(iso = 200))

        assertEquals(RollPersistResult.StockConflict(existingIso = 400, existingFormat = "135"), result)
        assertEquals("冲突时不该新建型号", 0, stocks.inserted.size)
        assertEquals("冲突时不该建卷", 0, rolls.inserted.size)
        assertEquals("冲突时不该插帧", 0, frames.inserted.size)
        assertTrue(stocks.fillCalls.isEmpty())
    }

    @Test
    fun `同型号但画幅不同时同样拒绝`() = runBlocking {
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 200, format = "120",
            filmType = FilmType.COLOR_NEGATIVE, nominalFrames = 36, coverKey = "GOLD_200",
            createdAt = now, updatedAt = now))

        val result = repository.createRoll(creation(format = "135"))

        assertTrue("画幅不同也是冲突，实际：$result", result is RollPersistResult.StockConflict)
        assertEquals(0, rolls.inserted.size)
    }

    // ---- 库存联动（D55） ----

    @Test
    fun `有库存时建卷自动扣一并写回指该卷的消耗流水`() = runBlocking {
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 200, format = "135",
            filmType = FilmType.COLOR_NEGATIVE, nominalFrames = 36, coverKey = "GOLD_200",
            createdAt = now, updatedAt = now))
        inventory.seed(InventoryBatchEntity(id = 9L, filmStockId = 5L, quantity = 2,
            createdAt = now, updatedAt = now))

        val result = repository.createRoll(creation())

        assertTrue(result is RollPersistResult.Created)
        assertEquals(1, inventory.batches.getValue(9L).quantity)
        val movement = inventory.movements.single()
        assertEquals(-1, movement.changeQty)
        assertEquals(StockChangeReason.CONSUME, movement.reason)
        assertEquals("流水必须回指刚创建的卷", 1L, movement.linkedRollId)
        assertTrue("扣减与流水必须和建卷同事务", inventory.writesInsideTransaction.all { it })
    }

    @Test
    fun `没有库存记录时仍允许补录且不写消耗流水`() = runBlocking {
        val repository = repository()

        val result = repository.createRoll(creation())

        assertTrue(result is RollPersistResult.Created)
        assertTrue(inventory.batches.isEmpty())
        assertTrue(inventory.movements.isEmpty())
    }

    @Test
    fun `库存为零时允许补录但不会扣成负数或写假流水`() = runBlocking {
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 200, format = "135",
            filmType = FilmType.COLOR_NEGATIVE, nominalFrames = 36, coverKey = "GOLD_200",
            createdAt = now, updatedAt = now))
        inventory.seed(InventoryBatchEntity(id = 9L, filmStockId = 5L, quantity = 0,
            createdAt = now, updatedAt = now))

        val result = repository.createRoll(creation())

        assertTrue(result is RollPersistResult.Created)
        assertEquals(0, inventory.batches.getValue(9L).quantity)
        assertTrue(inventory.movements.isEmpty())
    }

    // ---- 事务边界 ----

    @Test
    fun `四步写全部发生在同一个事务里`() = runBlocking {
        // 分开写就会出现"有卷无帧"或"幽灵型号"，而唯一约束让补救只能逐帧判断
        val repository = repository()

        repository.createRoll(creation(frames = 4))

        assertEquals("建卷必须开事务", 1, transactions.entered)
        assertTrue("型号写入必须在事务内", stocks.insertedInsideTransaction.all { it })
        assertTrue("卷写入必须在事务内", rolls.insertedInsideTransaction.all { it })
        assertTrue("帧写入必须在事务内", frames.insertedInsideTransaction.all { it })
    }

    @Test
    fun `型号冲突时也走同一个事务`() = runBlocking {
        // 冲突判断发生在事务内、读的也是事务内的行。放在事务外判断就会与真正的写入
        // 之间存在窗口：另一个入口在这期间插了同名型号，这次的 INSERT 会撞唯一约束
        val repository = repository()
        stocks.seed(FilmStockEntity(id = 5L, brand = "Kodak", model = "Gold 200", iso = 400, format = "135",
            filmType = FilmType.COLOR_NEGATIVE, nominalFrames = 36, coverKey = "GOLD_200",
            createdAt = now, updatedAt = now))

        repository.createRoll(creation(iso = 200))

        assertEquals(1, transactions.entered)
        assertTrue("冲突判断必须在事务内读到那一行", stocks.findInsideTransaction.all { it })
    }
}

/** 内存版型号 DAO：记下每次写"发生在事务里吗"。 */
internal class FakeStockDao : FilmStockDao {
    private val rows = linkedMapOf<Long, FilmStockEntity>()
    private var nextId = 100L

    val inserted = mutableListOf<FilmStockEntity>()
    val insertedInsideTransaction = mutableListOf<Boolean>()
    val fillCalls = mutableListOf<FillCall>()
    val findInsideTransaction = mutableListOf<Boolean>()

    /** 由仓库测试在构造前注入：用于回答"这次调用发生在事务里吗"。 */
    var depthProbe: () -> Int = { 0 }

    data class FillCall(val id: Long, val coverKey: String?, val filmType: String)

    fun seed(stock: FilmStockEntity) {
        rows[stock.id] = stock
    }

    override suspend fun insert(stock: FilmStockEntity): Long {
        val id = if (stock.id > 0) stock.id else nextId++
        rows[id] = stock.copy(id = id)
        inserted += stock
        insertedInsideTransaction += depthProbe() > 0
        return id
    }

    override fun observeAll(): Flow<List<FilmStockEntity>> = flowOf(rows.values.toList())

    override suspend fun findById(id: Long): FilmStockEntity? = rows[id]

    override suspend fun findByBrandAndModel(brand: String, model: String): FilmStockEntity? {
        findInsideTransaction += depthProbe() > 0
        return rows.values.firstOrNull { it.brand == brand && it.model == model }
    }

    override suspend fun fillPresentation(id: Long, coverKey: String?, filmType: String, now: Long) {
        fillCalls += FillCall(id, coverKey, filmType)
        rows[id] = rows[id]?.copy(
            coverKey = coverKey,
            filmType = FilmType.valueOf(filmType),
        ) ?: return
    }
}

/** 内存版胶卷 DAO：只实现建卷用到的 `insert`；读路径交给别的测试。 */
internal class FakeRollDaoForCreate : FilmRollDao {
    val inserted = mutableListOf<FilmRollEntity>()
    val insertedInsideTransaction = mutableListOf<Boolean>()
    private var nextId = 1L

    var depthProbe: () -> Int = { 0 }

    override suspend fun insert(roll: FilmRollEntity): Long {
        val id = nextId++
        inserted += roll
        insertedInsideTransaction += depthProbe() > 0
        return id
    }

    override fun observeShotRollCount(): Flow<Int> = flowOf(0)

    override suspend fun count(): Int = inserted.size

    override fun observeSummaries(): Flow<List<FilmRollRow>> = flowOf(emptyList())

    override suspend fun findById(id: Long): FilmRollEntity? = photoTestUnsupported("findById")

    override suspend fun updateStatus(
        id: Long,
        from: String,
        to: String,
        sentAt: Long?,
        developedAt: Long?,
        returnedAt: Long?,
        completedAt: Long?,
        now: Long,
    ): Int = photoTestUnsupported("updateStatus")

    override fun observeDetail(id: Long): Flow<FilmRollDetailRow?> = flowOf(null)
}

/** 内存版帧 DAO：记录批量插入的每一行，以及"是不是在事务里"。 */
internal class FakeFrameDao : FrameRecordDao {
    val inserted = mutableListOf<FrameRecordEntity>()
    val insertedInsideTransaction = mutableListOf<Boolean>()

    var depthProbe: () -> Int = { 0 }

    override suspend fun insertAll(frames: List<FrameRecordEntity>) {
        inserted += frames
        insertedInsideTransaction += frames.isNotEmpty() && depthProbe() > 0
    }

    override fun observeByRoll(rollId: Long): Flow<List<FrameRecordEntity>> = flowOf(emptyList())

    override fun observeChoices(rollId: Long): Flow<List<FrameChoiceRow>> = flowOf(emptyList())

    override suspend fun findByRollAndFrame(rollId: Long, frameNo: Int): FrameRecordEntity? =
        photoTestUnsupported("findByRollAndFrame")

    override suspend fun countByRoll(rollId: Long): Int = inserted.count { it.filmRollId == rollId }

    override suspend fun findEmptyFrameNos(rollId: Long): List<Int> =
        photoTestUnsupported("findEmptyFrameNos")

    override fun observeCells(rollId: Long): Flow<List<FrameCellRow>> = flowOf(emptyList())
}
