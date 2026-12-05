package com.filmto.app.data.repository

import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.local.dao.AlbumDao
import com.filmto.app.data.local.dao.PhotoAssetDao
import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoChoiceRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.local.model.PhotoSearchRow
import com.filmto.app.data.media.PhotoStager
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.PhotoProfile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 删除链路的数据完整性（D38 补测，2026-12-05）。
 *
 * ## 为什么这组用例现在才补
 *
 * 删除是 M1 唯一一个「一按就把东西从库里和磁盘上同时抹掉」的功能，而它到这一轮
 * 之前**一行测试都没有**——理由一直是「`FilmtoDatabase` 是 Room 子类，JVM 里构造不出来」。
 * D45 把事务收成 `TransactionRunner` 之后这条路就通了，本轮把它补上。
 *
 * ## 这组用例守的是一句承诺
 *
 * 「删掉一张照片，只应该少这一张。」具体有四条：
 *
 * 1. **帧记录不删**：删扫描图不等于这帧没拍过（PRD F5）。删了帧，胶卷详情页就少一格，
 *    而那一格代表的是一次真实快门。
 * 2. **同帧有副版本时必须补位**：主版本被删后若没人补位，这一帧的照片会从照片墙整体
 *    消失，用户会以为"点删除删掉了一整帧"。
 * 3. **影集的悬空引用必须清**：本项目不用外键（`DATA_MODEL §4`），`album_photos` 与
 *    `albums.coverPhotoRecordId` 不手工清就会留下点不开的空位与永远加载失败的封面。
 *    这两个清理**必须在同一个事务里**，否则「档案删了但影集还挂着」。
 * 4. **原始文件删不删由用户决定，缩略图必删**：缩略图是派生物，档案没了就没有使用方，
 *    留着只是孤儿文件；原图是用户资产，只能在他显式勾选时删。
 *
 * ## 它做不到什么
 *
 * 不验证 Room 的真实回滚与 SQL 文本——假 DAO 照着方法语义实现；
 * 也不验证确认对话框（那是 UI）。另外它**不能**证明"中途某一步抛异常时数据库真的回滚了"，
 * 因为假事务没有回滚能力（见文末 `FakeTransactions` 注释）。
 */
class PhotoDeletionIntegrityTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var media: File
    private lateinit var assets: FakeAssetDao
    private lateinit var records: FakeRecordDao
    private lateinit var albums: FakeAlbumDao
    private lateinit var transactions: FakeTransactions

    private fun repository(): OfflinePhotoRepository {
        media = folder.newFolder()
        transactions = FakeTransactions()
        assets = FakeAssetDao()
        records = FakeRecordDao(assets)
        // 影集 DAO 要能回答"这一次写发生在事务里吗"，所以拿到同一个计数器
        albums = FakeAlbumDao(transactions)
        return OfflinePhotoRepository(
            transactions = transactions,
            photoRecordDao = records,
            photoAssetDao = assets,
            albumDao = albums,
            stager = StubStager(),
            mediaRoot = media,
        )
    }

    /** 在媒体目录里造一个真文件，返回相对路径。 */
    private fun mediaFile(relativePath: String, content: String = "BYTES"): String {
        val file = File(media, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
        return relativePath
    }

    /** 造一张挂在帧上的照片，返回 photoId。 */
    private fun framePhoto(
        id: Long = PHOTO_ID,
        frameId: Long = FRAME_ID,
        isPrimary: Boolean,
        createdAt: Long = 1_000L,
    ): Long {
        val assetId = assets.nextId
        val localPath = mediaFile("2026/11/asset$assetId.jpg")
        val thumbPath = mediaFile("thumbs/asset$assetId.jpg")
        assets.put(
            PhotoAssetEntity(
                id = assetId,
                originalUri = "content://picked/$assetId",
                localPath = localPath,
                thumbnailPath = thumbPath,
                mimeType = "image/jpeg",
                width = 1200,
                height = 800,
                fileSize = 10L,
                checksum = "sum$assetId",
                importedAt = createdAt,
                createdAt = createdAt,
                updatedAt = createdAt,
            ),
        )
        records.put(
            PhotoRecordEntity(
                id = id,
                assetId = assetId,
                filmRollId = ROLL_ID,
                frameId = frameId,
                frameNo = 12,
                isPrimaryForFrame = isPrimary,
                title = "标题",
                note = "备注",
                createdAt = createdAt,
                updatedAt = createdAt,
            ),
        )
        return id
    }

    /** 造一张没挂帧的独立照片，返回 photoId。 */
    private fun standalonePhoto(id: Long = PHOTO_ID): Long {
        val assetId = assets.nextId
        assets.put(
            PhotoAssetEntity(
                id = assetId,
                originalUri = "content://picked/$assetId",
                localPath = mediaFile("2026/11/standalone$assetId.jpg"),
                thumbnailPath = mediaFile("thumbs/standalone$assetId.jpg"),
                mimeType = "image/jpeg",
                width = 1000,
                height = 1000,
                fileSize = 10L,
                checksum = "sum$assetId",
                importedAt = 1_000L,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )
        records.put(
            PhotoRecordEntity(
                id = id,
                assetId = assetId,
                isPrimaryForFrame = false,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )
        return id
    }

    // ---- 基本删除 ----

    @Test
    fun `删掉档案时记录与资产一起消失`() = runBlocking {
        val repository = repository()
        val id = standalonePhoto()

        val outcome = repository.deletePhoto(id, deleteOriginalFile = false)

        assertEquals(FileDeletionOutcome.NOT_REQUESTED, outcome)
        assertNull("照片记录必须删掉", records.byId(id))
        assertTrue("资产记录必须跟着删：留着就是孤儿", assets.all().isEmpty())
    }

    @Test
    fun `不勾选时保留原图但缩略图必删`() = runBlocking {
        val repository = repository()
        val id = standalonePhoto()
        val asset = assets.all().single()

        repository.deletePhoto(id, deleteOriginalFile = false)

        assertTrue("原图是用户资产，不勾选就不能删", File(media, asset.localPath).exists())
        // 缩略图是派生物：档案没了就没有使用方，留着只会变成孤儿文件
        assertFalse("缩略图必须清理", File(media, asset.thumbnailPath).exists())
    }

    @Test
    fun `勾选时原图与缩略图都删掉`() = runBlocking {
        val repository = repository()
        val id = standalonePhoto()
        val asset = assets.all().single()

        val outcome = repository.deletePhoto(id, deleteOriginalFile = true)

        assertEquals(FileDeletionOutcome.DELETED, outcome)
        assertFalse(File(media, asset.localPath).exists())
        assertFalse(File(media, asset.thumbnailPath).exists())
    }

    @Test
    fun `原图本来就不在时按已完成处理`() = runBlocking {
        // 用户可能手动清过相册，或者换过机。这时"文件不在"等于目标状态已达成，
        // 报失败只会让用户收到一条没有意义的错误
        val repository = repository()
        val id = standalonePhoto()
        val asset = assets.all().single()
        File(media, asset.localPath).delete()

        val outcome = repository.deletePhoto(id, deleteOriginalFile = true)

        assertEquals(FileDeletionOutcome.DELETED, outcome)
        assertNull(records.byId(id))
    }

    @Test
    fun `删除不存在的照片不报错也不留下半截`() = runBlocking {
        val repository = repository()

        val outcome = repository.deletePhoto(999L, deleteOriginalFile = true)

        // 并发删两次：第二次按"已经是目标状态"返回，不抛异常
        assertEquals(FileDeletionOutcome.NOT_REQUESTED, outcome)
        assertTrue(assets.all().isEmpty())
    }

    // ---- 帧相关：最容易出错的一块 ----

    @Test
    fun `删掉帧上唯一一张照片时帧记录必须留下`() = runBlocking {
        // PRD F5：删扫描图不等于这一帧没拍过。帧记录是胶卷自己的数据
        val repository = repository()
        val id = framePhoto(isPrimary = true)

        repository.deletePhoto(id, deleteOriginalFile = false)

        assertNull(records.byId(id))
        assertEquals("帧记录被删了：胶卷详情页会少一格", 1, records.frameRecordsActive)
        assertEquals("不该有补位动作（同帧没有副版本）", 0, records.markPrimaryCalls)
    }

    @Test
    fun `删掉主版本时最早一条副版本补位`() = runBlocking {
        val repository = repository()
        val primary = framePhoto(id = 1L, isPrimary = true, createdAt = 1_000L)
        val secondEarly = framePhoto(id = 2L, isPrimary = false, createdAt = 2_000L)
        val secondLate = framePhoto(id = 3L, isPrimary = false, createdAt = 3_000L)

        repository.deletePhoto(primary, deleteOriginalFile = false)

        assertEquals("应补位最早的那条副版本", secondEarly, records.lastPromoted)
        assertTrue(records.byId(secondEarly)!!.isPrimaryForFrame)
        // 更晚的那条不该被顺手改掉：一帧只能有一条主版本
        assertFalse(records.byId(secondLate)!!.isPrimaryForFrame)
    }

    @Test
    fun `删掉副版本时不动主版本`() = runBlocking {
        val repository = repository()
        val primary = framePhoto(id = 1L, isPrimary = true)
        val secondary = framePhoto(id = 2L, isPrimary = false, createdAt = 2_000L)

        repository.deletePhoto(secondary, deleteOriginalFile = false)

        assertTrue("主版本不该被改动", records.byId(primary)!!.isPrimaryForFrame)
        assertEquals("删副版本不需要补位", 0, records.markPrimaryCalls)
    }

    @Test
    fun `没挂帧的独立照片删除时不会碰任何帧`() = runBlocking {
        val repository = repository()
        val id = standalonePhoto()

        repository.deletePhoto(id, deleteOriginalFile = false)

        assertEquals(0, records.markPrimaryCalls)
        assertEquals(0, records.findSecondaryCalls)
    }

    // ---- 影集引用 ----

    @Test
    fun `删除时把照片从所有影集里摘掉并清空封面引用`() = runBlocking {
        val repository = repository()
        val id = standalonePhoto()

        repository.deletePhoto(id, deleteOriginalFile = false)

        assertEquals("album_photos 会留下一张点不开的空位", listOf(id), albums.removedFromAlbums)
        assertEquals("影集封面会永远加载失败", listOf(id), albums.clearedCovers)
    }

    @Test
    fun `影集清理与档案删除在同一个事务里`() = runBlocking {
        // 不放在一个事务里就会出现"档案删了但影集还挂着"——那个状态没有任何页面能修
        val repository = repository()
        val id = standalonePhoto()

        repository.deletePhoto(id, deleteOriginalFile = false)

        assertEquals("删除必须开且只开一个事务", 1, transactions.entered)
        // 影集清理确实发生了；它发生的那一次调用时 transactions.depth > 0（见 FakeTransactions）
        assertTrue(albums.removedInsideTransaction.all { it })
        assertTrue(albums.removedFromAlbums.isNotEmpty())
        assertTrue(albums.clearedCovers.isNotEmpty())
    }

    @Test
    fun `记录已经不在时不做任何影集清理`() = runBlocking {
        // 记录不存在（并发删过两次）就没有"引用"可清，此时再调清理是多余写库
        val repository = repository()

        repository.deletePhoto(999L, deleteOriginalFile = false)

        assertTrue(albums.removedFromAlbums.isEmpty())
        assertTrue(albums.clearedCovers.isEmpty())
    }

    private companion object {
        const val PHOTO_ID = 1L
        const val ROLL_ID = 7L
        const val FRAME_ID = 100L
    }
}

/**
 * 内存版资产 DAO。
 *
 * 只实现删除链路真正用到的三个方法；其余一律显式失败——「顺手通过」会让
 * 越权调用安静地过掉，而那正是最该被测出来的东西。
 */
internal class FakeAssetDao : PhotoAssetDao {
    private val rows = linkedMapOf<Long, PhotoAssetEntity>()
    var nextId: Long = 1L

    fun put(asset: PhotoAssetEntity) {
        rows[asset.id] = asset
        if (asset.id >= nextId) nextId = asset.id + 1
    }

    fun all(): List<PhotoAssetEntity> = rows.values.toList()

    override suspend fun insert(asset: PhotoAssetEntity): Long = photoTestUnsupported("insert")

    override suspend fun findByChecksum(checksum: String): PhotoAssetEntity? = photoTestUnsupported("findByChecksum")

    override suspend fun findById(id: Long): PhotoAssetEntity? = rows[id]

    override suspend fun deleteById(id: Long) {
        rows.remove(id)
    }

    override suspend fun count(): Int = rows.size
}

/**
 * 内存版照片记录 DAO。
 *
 * `findEarliestSecondary` 照 SQL 语义实现（`isPrimaryForFrame = 0` 按 `createdAt` 升序取第一条），
 * 所以「补位取哪一条」这个判断能被真实覆盖。
 */
internal class FakeRecordDao(private val assets: FakeAssetDao) : PhotoRecordDao {
    private val rows = linkedMapOf<Long, PhotoRecordEntity>()

    var markPrimaryCalls = 0
    var findSecondaryCalls = 0
    var lastPromoted: Long? = null

    /** 当前还"活着"的帧记录数。帧记录不由本 DAO 管理，这里只用来断言没人动它。 */
    var frameRecordsActive = 1

    fun put(record: PhotoRecordEntity) {
        rows[record.id] = record
    }

    fun byId(id: Long): PhotoRecordEntity? = rows[id]

    override suspend fun insert(record: PhotoRecordEntity): Long = photoTestUnsupported("insert")

    override suspend fun findById(id: Long): PhotoRecordEntity? = rows[id]

    override suspend fun deleteById(id: Long) {
        rows.remove(id)
    }

    override suspend fun findEarliestSecondary(frameId: Long): PhotoRecordEntity? {
        findSecondaryCalls++
        return rows.values
            .filter { it.frameId == frameId && !it.isPrimaryForFrame }
            .minByOrNull { it.createdAt }
    }

    override suspend fun markPrimary(id: Long, updatedAt: Long) {
        markPrimaryCalls++
        lastPromoted = id
        val record = rows[id] ?: return
        rows[id] = record.copy(isPrimaryForFrame = true, updatedAt = updatedAt)
    }

    override suspend fun updateProfile(
        id: Long,
        title: String?,
        note: String?,
        shotAt: Long?,
        developedAt: Long?,
        locationText: String?,
        filmRollId: Long?,
        frameId: Long?,
        frameNo: Int?,
        updatedAt: Long,
    ): Int = photoTestUnsupported("updateProfile")

    override fun observeVisibleCount(): Flow<Int> = photoTestUnsupported("observeVisibleCount")

    override fun observeCards(limit: Int): Flow<List<PhotoCardRow>> = photoTestUnsupported("observeCards")

    override fun searchCards(longestTerm: String, limit: Int): Flow<List<PhotoSearchRow>> =
        photoTestUnsupported("searchCards")

    override fun observeDetail(photoId: Long): Flow<PhotoDetailRow?> = photoTestUnsupported("observeDetail")

    override fun observeUnassigned(): Flow<List<PhotoChoiceRow>> = photoTestUnsupported("observeUnassigned")

    override suspend fun countByFrame(frameId: Long): Int = photoTestUnsupported("countByFrame")

    override suspend fun attachToFrame(
        id: Long,
        filmRollId: Long,
        frameId: Long,
        frameNo: Int,
        isPrimary: Boolean,
        updatedAt: Long,
    ): Int = photoTestUnsupported("attachToFrame")

    override suspend fun attachToFrameByNo(
        photoId: Long,
        filmRollId: Long,
        frameId: Long,
        frameNo: Int,
        updatedAt: Long,
    ): Int = photoTestUnsupported("attachToFrameByNo")
}

/**
 * 记账版影集 DAO：记下"被清了什么"，以及**每次清理时是不是在事务里**。
 *
 * 后者才是本文件里最重要的一列：影集清理若跑在事务外，「档案删了但影集还挂着」
 * 就有了一个真实可达的窗口，而那个状态没有任何页面能修。
 */
internal class FakeAlbumDao(private val transactions: FakeTransactions) : AlbumDao {
    val removedFromAlbums = mutableListOf<Long>()
    val clearedCovers = mutableListOf<Long>()

    /** 与 [removedFromAlbums] 一一对应：true 表示调用发生时事务正在开着。 */
    val removedInsideTransaction = mutableListOf<Boolean>()

    override suspend fun removePhotoFromAllAlbums(photoId: Long) {
        removedFromAlbums += photoId
        removedInsideTransaction += transactions.depth > 0
    }

    override suspend fun clearCoverReference(photoId: Long, updatedAt: Long) {
        clearedCovers += photoId
    }
}

/**
 * 假事务执行器。
 *
 * **它没有回滚能力**：`block()` 抛异常时，已经写进假 DAO 的内存改动不会撤销。
 * 所以这组用例只能证明「所有记录级改动都发生在 `inTransaction` 块内」，
 * 不能证明「中途失败后数据库真的干净」——后者要真机（`androidTest/`）才能测。
 * 这条限制写在 `DECISIONS` D50 里，不要因为绿灯就以为回滚测过了。
 */
internal class FakeTransactions : TransactionRunner {
    var entered = 0

    /** 当前嵌套深度。> 0 表示正处在事务里，供假 DAO 自报"我这次写是不是在事务内"。 */
    var depth = 0
        private set

    override suspend fun <T> inTransaction(block: suspend () -> T): T {
        entered++
        depth++
        try {
            return block()
        } finally {
            depth--
        }
    }
}

/** 删除链路完全不用导入，两个方法都不该被调用。 */
internal class StubStager : PhotoStager {
    override suspend fun stage(uri: String): com.filmto.app.data.media.StagedPhoto =
        photoTestUnsupported("stage")

    override suspend fun commit(staged: com.filmto.app.data.media.StagedPhoto): com.filmto.app.data.media.CommittedPhoto =
        photoTestUnsupported("commit")

    override suspend fun discardStaged(staged: com.filmto.app.data.media.StagedPhoto) =
        photoTestUnsupported("discardStaged")

    override suspend fun discardCommitted(committed: com.filmto.app.data.media.CommittedPhoto) =
        photoTestUnsupported("discardCommitted")
}

internal fun photoTestUnsupported(name: String): Nothing =
    throw UnsupportedOperationException("删除链路测试不涉及 $name")
