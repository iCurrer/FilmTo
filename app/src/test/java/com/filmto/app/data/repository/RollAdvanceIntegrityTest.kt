package com.filmto.app.data.repository

import com.filmto.app.core.time.CalendarDate
import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.local.dao.FilmRollDao
import com.filmto.app.data.local.dao.FilmStockDao
import com.filmto.app.data.local.dao.FrameRecordDao
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.entity.FrameRecordEntity
import com.filmto.app.data.local.model.FilmRollDetailRow
import com.filmto.app.data.local.model.FilmRollRow
import com.filmto.app.data.local.model.FrameCellRow
import com.filmto.app.data.local.model.FrameChoiceRow
import com.filmto.app.domain.model.RollAdvanceRejection
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.model.RollStatus
import java.io.File
import java.time.ZoneId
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
 * 状态流转的数据完整性（D47）。
 *
 * ## 这组用例守的是什么
 *
 * 状态机是单向的，一次写错**没有回头路**：把「已拍完」误推成「已归档」，
 * 中间那次送洗就永远不存在了，而日期列上看起来完全合法。
 * 所以断言的重点不是返回值，而是**副作用**——被拒绝时实体必须一个字都没变。
 *
 * 三件事只有在这里才测得到（纯函数 `planRollAdvance` 覆盖不到）：
 *
 * 1. **读与写在同一个事务里**：状态是从库里读的，不是界面传来的快照；
 * 2. **UPDATE 的悲观/乐观条件**：`WHERE status = :from` 不命中时得到
 *    [RollAdvanceResult.StatusChanged]，而不是又往前推一格；
 * 3. **`COALESCE` 语义**：流转只补日期、不覆盖已有日期
 *    （补录卷的 `developedAt` 不能被取回日改掉）。
 *
 * ## 它做不到什么
 *
 * 不验证 Room 的真实 SQL 文本——假 DAO 只是照着 `updateStatus` 的语义实现；
 * 也不验证真实并发（用"写之前别人先改"模拟窗口，而不是跑两个协程去抢）。
 */
class RollAdvanceIntegrityTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val now = 1_767_000_000_000L

    private val zone: ZoneId = ZoneId.systemDefault()

    /** 仓库内部用系统时钟算「今天零点」，所以这里必须用真实今天，不能写死。 */
    private val today: Long = CalendarDate.todayStart(zone, System.currentTimeMillis())
    private val yesterday: Long = today - DAY_MILLIS
    private val tomorrow: Long = today + DAY_MILLIS
    private val lastMonth: Long = today - 30 * DAY_MILLIS

    private fun roll(
        id: Long = ROLL_ID,
        status: RollStatus,
        loadedAt: Long? = lastMonth,
        sentAt: Long? = null,
        developedAt: Long? = null,
    ) = FilmRollEntity(
        id = id,
        filmStockId = 1L,
        cameraId = null,
        loadedAt = loadedAt,
        status = status,
        nominalFrames = 36,
        labName = null,
        sentAt = sentAt,
        developedAt = developedAt,
        returnedAt = null,
        completedAt = null,
        note = null,
        createdAt = now,
        updatedAt = now,
    )

    private fun repository(
        dao: FakeRollDao,
        transactions: FakeTransactions = FakeTransactions(),
    ): OfflineFilmRollRepository = OfflineFilmRollRepository(
        transactions = transactions,
        filmRollDao = dao,
        filmStockDao = StubStockDao(),
        frameRecordDao = StubFrameDao(),
        inventoryDao = FakeInventoryDao(),
        mediaRoot = File(folder.root, "media"),
    )

    // ---- 成功路径 ----

    @Test
    fun `送洗把状态与送洗日期一起写进去`() = runBlocking {
        val dao = FakeRollDao(roll(status = RollStatus.SHOT))
        val result = repository(dao).advanceStatus(ROLL_ID, today)

        assertEquals(RollAdvanceResult.Advanced(RollStatus.SHOT, RollStatus.DEVELOPING), result)
        val saved = dao.current()!!
        assertEquals(RollStatus.DEVELOPING, saved.status)
        assertEquals(today, saved.sentAt)
        // 送洗不该碰这三个：它们属于"取回"那一步
        assertNull(saved.developedAt)
        assertNull(saved.returnedAt)
        assertNull(saved.completedAt)
    }

    @Test
    fun `取回把三个日期一起补上`() = runBlocking {
        // 送洗日在一个月前，取回日是今天：正常的一卷
        val dao = FakeRollDao(roll(status = RollStatus.DEVELOPING, sentAt = lastMonth))
        val result = repository(dao).advanceStatus(ROLL_ID, today)

        assertEquals(
            RollAdvanceResult.Advanced(RollStatus.DEVELOPING, RollStatus.RETURNED),
            result,
        )
        val saved = dao.current()!!
        assertEquals(RollStatus.RETURNED, saved.status)
        assertEquals(today, saved.returnedAt)
        assertEquals(today, saved.completedAt)
        assertEquals(today, saved.developedAt)
        // 送洗日必须原样保留：它是这卷唯一能证明"什么时候交出去的"的记录
        assertEquals(lastMonth, saved.sentAt)
    }

    @Test
    fun `取回不覆盖已有的冲洗日期`() = runBlocking {
        // 建卷时补录过「冲洗日期」（D42），那一卷的 developedAt 早就有值。
        // 取回那一步算出来的也是"今天"，但库里已有值时必须保留原值（COALESCE 语义）
        val dao = FakeRollDao(
            roll(status = RollStatus.DEVELOPING, sentAt = lastMonth, developedAt = lastMonth),
        )
        repository(dao).advanceStatus(ROLL_ID, today)

        assertEquals(lastMonth, dao.current()!!.developedAt)
        assertEquals(today, dao.current()!!.returnedAt)
    }

    // ---- 拒绝路径：一个字都不许写 ----

    @Test
    fun `已拍完没有日期时什么都不写`() = runBlocking {
        val dao = FakeRollDao(roll(status = RollStatus.SHOT))
        val result = repository(dao).advanceStatus(ROLL_ID, null)

        assertEquals(
            RollAdvanceResult.Rejected(RollAdvanceRejection.DATE_REQUIRED),
            result,
        )
        assertEquals(0, dao.updates)
        assertEquals(RollStatus.SHOT, dao.current()!!.status)
        assertNull(dao.current()!!.sentAt)
    }

    @Test
    fun `未来日期不写`() = runBlocking {
        val dao = FakeRollDao(roll(status = RollStatus.SHOT))
        val result = repository(dao).advanceStatus(ROLL_ID, tomorrow)

        assertEquals(
            RollAdvanceResult.Rejected(RollAdvanceRejection.DATE_IN_FUTURE),
            result,
        )
        assertEquals(0, dao.updates)
        assertEquals(RollStatus.SHOT, dao.current()!!.status)
    }

    @Test
    fun `已归档的卷不再推进`() = runBlocking {
        val dao = FakeRollDao(roll(status = RollStatus.RETURNED))
        val result = repository(dao).advanceStatus(ROLL_ID, today)

        assertEquals(
            RollAdvanceResult.Rejected(RollAdvanceRejection.ALREADY_RETURNED),
            result,
        )
        assertEquals(0, dao.updates)
        assertEquals(RollStatus.RETURNED, dao.current()!!.status)
    }

    @Test
    fun `卷不存在时返回 RollMissing`() = runBlocking {
        val dao = FakeRollDao(null)
        assertEquals(RollAdvanceResult.RollMissing, repository(dao).advanceStatus(ROLL_ID, today))
        assertEquals(0, dao.updates)
    }

    // ---- 竞态 ----

    @Test
    fun `状态被抢先改过时不写并返回 StatusChanged`() = runBlocking {
        // 模拟"另一个入口在读到 SHOT 之后、写入之前把它推到了 DEVELOPING"：
        // 少了 WHERE status = :from，这次请求会把卷从 DEVELOPING 再推一格到
        // RETURNED，而用户点的是「送洗」
        val dao = FakeRollDao(roll(status = RollStatus.SHOT))
        dao.statusBeforeUpdate = RollStatus.DEVELOPING

        val result = repository(dao).advanceStatus(ROLL_ID, today)

        assertEquals(RollAdvanceResult.StatusChanged, result)
        assertEquals(0, dao.updates)
        // 卷停在别人写的那一态，没有被本次请求再次推进
        assertEquals(RollStatus.DEVELOPING, dao.current()!!.status)
        assertNull(dao.current()!!.returnedAt)
    }

    @Test
    fun `流转在事务内执行`() = runBlocking {
        val transactions = FakeTransactions()
        val dao = FakeRollDao(roll(status = RollStatus.NOT_STARTED))
        repository(dao, transactions).advanceStatus(ROLL_ID, null)

        // 读行与写入必须被同一个事务包住，否则乐观锁只能拦住"已写"，拦不住"读到旧值"
        assertEquals(1, transactions.entered)
    }

    // ---- 异常 ----

    @Test
    fun `写库抛异常时返回 Failed 而不是崩掉`() = runBlocking {
        val dao = FakeRollDao(roll(status = RollStatus.SHOT)).apply { failOnUpdate = true }
        assertEquals(RollAdvanceResult.Failed, repository(dao).advanceStatus(ROLL_ID, today))
        assertEquals(RollStatus.SHOT, dao.current()!!.status)
    }

    @Test
    fun `不需要日期的一步传了日期也不用`() = runBlocking {
        val dao = FakeRollDao(roll(status = RollStatus.NOT_STARTED))
        val result = repository(dao).advanceStatus(ROLL_ID, today)

        assertEquals(
            RollAdvanceResult.Advanced(RollStatus.NOT_STARTED, RollStatus.SHOOTING),
            result,
        )
        // 开始拍摄没有对应的日期列：装卷日期保持原值，不能被"今天"改掉
        assertEquals(lastMonth, dao.current()!!.loadedAt)
        assertEquals(RollStatus.SHOOTING, dao.current()!!.status)
    }

    /**
     * 内存版的 `FilmRollDao`，只实现流转用到的两条，其余一律抛异常。
     *
     * `updateStatus` 必须照着真实 SQL 的语义实现，否则测试就是在自证：
     * - `WHERE id = :id AND status = :from` → 条件不命中返回 0；
     * - `SET sentAt = COALESCE(:sentAt, sentAt)` → 传 null 保留原值。
     */
    private class FakeRollDao(initial: FilmRollEntity?) : FilmRollDao {

        private var roll: FilmRollEntity? = initial

        /** 成功的 UPDATE 次数。拒绝路径必须为 0。 */
        var updates = 0

        /** 写之前把状态改掉，模拟另一个入口抢先。 */
        var statusBeforeUpdate: RollStatus? = null
        var failOnUpdate = false

        fun current(): FilmRollEntity? = roll

        override suspend fun findById(id: Long): FilmRollEntity? = roll?.takeIf { it.id == id }

        override suspend fun updateStatus(
            id: Long,
            from: String,
            to: String,
            sentAt: Long?,
            developedAt: Long?,
            returnedAt: Long?,
            completedAt: Long?,
            now: Long,
        ): Int {
            if (failOnUpdate) throw IllegalStateException("磁盘满了")
            statusBeforeUpdate?.let { status ->
                roll = roll?.copy(status = status)
                statusBeforeUpdate = null
            }

            val current = roll ?: return 0
            // 乐观锁：条件不命中就等于 SQL 影响 0 行
            if (current.id != id || current.status.name != from) return 0

            roll = current.copy(
                status = RollStatus.valueOf(to),
                sentAt = sentAt ?: current.sentAt,
                developedAt = developedAt ?: current.developedAt,
                returnedAt = returnedAt ?: current.returnedAt,
                completedAt = completedAt ?: current.completedAt,
                updatedAt = now,
            )
            updates++
            return 1
        }

        override suspend fun insert(roll: FilmRollEntity): Long = unsupported()

        override fun observeShotRollCount(): Flow<Int> = unsupported()

        override suspend fun count(): Int = unsupported()

        override fun observeSummaries(): Flow<List<FilmRollRow>> = unsupported()

        override fun observeDetail(id: Long): Flow<FilmRollDetailRow?> = unsupported()
    }

    private class FakeTransactions : TransactionRunner {
        var entered = 0

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            entered++
            return block()
        }
    }

    /** 流转不碰型号与帧；任何调用都说明链路漏了。 */
    private class StubStockDao : FilmStockDao {
        override suspend fun insert(stock: FilmStockEntity): Long = unsupported()

        override fun observeAll(): Flow<List<FilmStockEntity>> = unsupported()

        override suspend fun findById(id: Long): FilmStockEntity? = unsupported()

        override suspend fun findByBrandAndModel(brand: String, model: String): FilmStockEntity? =
            unsupported()

        override suspend fun fillPresentation(id: Long, coverKey: String?, filmType: String, now: Long) =
            unsupported()
    }

    private class StubFrameDao : FrameRecordDao {
        override suspend fun insertAll(frames: List<FrameRecordEntity>) = unsupported()

        override fun observeByRoll(rollId: Long): Flow<List<FrameRecordEntity>> =
            flowOf(emptyList())

        override fun observeChoices(rollId: Long): Flow<List<FrameChoiceRow>> = flowOf(emptyList())

        override suspend fun findByRollAndFrame(rollId: Long, frameNo: Int): FrameRecordEntity? =
            unsupported()

        override suspend fun countByRoll(rollId: Long): Int = unsupported()

        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> = unsupported()

        override fun observeCells(rollId: Long): Flow<List<FrameCellRow>> = flowOf(emptyList())
    }

    private companion object {
        const val ROLL_ID = 7L
        const val DAY_MILLIS = 86_400_000L

        fun unsupported(): Nothing =
            throw UnsupportedOperationException("状态流转测试不涉及该依赖")
    }
}
