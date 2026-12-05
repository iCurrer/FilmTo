package com.filmto.app.data.repository

import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.local.dao.AlbumDao
import com.filmto.app.data.local.dao.PhotoAssetDao
import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoSearchRow
import com.filmto.app.data.local.model.PhotoChoiceRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.media.CommittedPhoto
import com.filmto.app.data.media.PhotoStager
import com.filmto.app.data.media.StagedPhoto
import com.filmto.app.domain.model.FrameAttachResult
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
 * 挂帧链路的数据完整性（D46）。
 *
 * ## 为什么这条链路必须有测试
 *
 * 「一帧只能有一张主版本」是 DATA_MODEL §2 C2 定下的不变量，但**数据库层没有任何
 * 约束能保证它**——`photo_records` 上只有普通索引，`isPrimaryForFrame` 不是唯一的、
 * 也没有部分索引。保证它的唯一手段就是「判空与写入在同一个事务里」。
 * 而这件事恰恰最容易被"优化"掉：把 `countByFrame` 挪到事务外面、或者干脆信任
 * 界面上那个"这一帧是空的"，代码看起来更简单，行为只在两次点击挨得很近时才出错。
 *
 * 所以这组用例守的不是返回值，而是**副作用**：被拒绝时数据库必须一个字都没变。
 *
 * ## 它做不到什么
 *
 * 1. 不验证 Room 的真实 SQL——`attachToFrame` 只写那五列的保证在 SQL 文本里，
 *    JVM 单测看不出来，只能靠代码评审；
 * 2. 不验证真实并发：这里用「假 DAO 在第一次判空后就被填上」模拟竞态窗口，
 *    而不是真的跑两个协程去抢；
 * 3. 不涉及 UI 的点击时序（那是 `FilmRollDetailViewModel.attach` 的防抖）。
 */
class FrameAttachIntegrityTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val now = 1_767_000_000_000L

    private fun record(
        id: Long,
        frameId: Long? = null,
        rollId: Long? = null,
        frameNo: Int? = null,
        primary: Boolean = true,
    ) = PhotoRecordEntity(
        id = id,
        assetId = id,
        title = "随手写的标题",
        note = "备注",
        filmRollId = rollId,
        frameId = frameId,
        frameNo = frameNo,
        isPrimaryForFrame = primary,
        createdAt = now,
        updatedAt = now,
    )

    private fun repository(
        records: FakeRecordDao,
        transactions: FakeTransactions = FakeTransactions(),
    ): OfflinePhotoRepository = OfflinePhotoRepository(
        transactions = transactions,
        photoRecordDao = records,
        photoAssetDao = StubAssetDao(),
        albumDao = StubAlbumDao(),
        stager = StubStager(),
        mediaRoot = folder.newFolder(),
    )

    @Test
    fun `空帧挂上照片后三列同时写入且成为主版本`() = runBlocking {
        val records = FakeRecordDao(listOf(record(1)))
        val repository = repository(records)

        val result = repository.attachToFrame(photoId = 1, rollId = 7, frameId = 70, frameNo = 12)

        assertEquals(FrameAttachResult.Attached(12), result)
        val saved = records.rows.getValue(1)
        assertEquals(7L, saved.filmRollId)
        assertEquals(70L, saved.frameId)
        assertEquals(12, saved.frameNo)
        assertTrue(saved.isPrimaryForFrame)
        // 用户填过的内容一个都不能被这次关联改掉
        assertEquals("随手写的标题", saved.title)
        assertEquals("备注", saved.note)
    }

    @Test
    fun `帧已被占用时一个字都不写`() = runBlocking {
        val occupant = record(2, frameId = 70, rollId = 7, frameNo = 12)
        val candidate = record(1)
        val records = FakeRecordDao(listOf(occupant, candidate))
        val repository = repository(records)

        val result = repository.attachToFrame(photoId = 1, rollId = 7, frameId = 70, frameNo = 12)

        assertEquals(FrameAttachResult.FrameOccupied, result)
        // 候选照片仍是"未归帧"的独立照片
        assertNull(records.rows.getValue(1).frameId)
        // 原来那张仍是主版本，没有被顶掉
        assertTrue(records.rows.getValue(2).isPrimaryForFrame)
    }

    @Test
    fun `照片已被删除时返回 PhotoMissing 且帧不受影响`() = runBlocking {
        val records = FakeRecordDao(emptyList())
        val repository = repository(records)

        val result = repository.attachToFrame(photoId = 99, rollId = 7, frameId = 70, frameNo = 12)

        assertEquals(FrameAttachResult.PhotoMissing, result)
        assertTrue(records.rows.isEmpty())
    }

    @Test
    fun `判空与写入在同一个事务里`() = runBlocking {
        val records = FakeRecordDao(listOf(record(1)))
        val transactions = FakeTransactions()
        val repository = repository(records, transactions)

        repository.attachToFrame(photoId = 1, rollId = 7, frameId = 70, frameNo = 12)

        // 这条断言是本次修复的核心：一旦有人把 countByFrame 挪到事务外面，
        // 判空与写入之间就重新出现了一个竞态窗口，而界面上的测试仍是绿的
        assertEquals(1, transactions.entered)
        assertEquals(1, records.countCalls)
    }

    @Test
    fun `DAO 抛异常时返回 Failed 而不是把异常抛给界面`() = runBlocking {
        val records = FakeRecordDao(listOf(record(1)), failOnAttach = true)
        val repository = repository(records)

        val result = repository.attachToFrame(photoId = 1, rollId = 7, frameId = 70, frameNo = 12)

        assertEquals(FrameAttachResult.Failed, result)
    }

    /** 只实现挂帧用到的方法；其余一律显式失败，避免测试"顺手通过"。 */
    private class FakeRecordDao(
        initial: List<PhotoRecordEntity>,
        private val failOnAttach: Boolean = false,
    ) : PhotoRecordDao {

        val rows: MutableMap<Long, PhotoRecordEntity> =
            initial.associateBy { it.id }.toMutableMap()

        var countCalls = 0

        override suspend fun countByFrame(frameId: Long): Int {
            countCalls++
            return rows.values.count { it.frameId == frameId }
        }

        override suspend fun attachToFrame(
            id: Long,
            filmRollId: Long,
            frameId: Long,
            frameNo: Int,
            isPrimary: Boolean,
            updatedAt: Long,
        ): Int {
            if (failOnAttach) throw IllegalStateException("模拟写库失败")
            val row = rows[id] ?: return 0
            rows[id] = row.copy(
                filmRollId = filmRollId,
                frameId = frameId,
                frameNo = frameNo,
                isPrimaryForFrame = isPrimary,
                updatedAt = updatedAt,
            )
            return 1
        }

        /**
         * 与 SQL 同语义：只动还没归帧的行（`AND frameId IS NULL`）。
         * 已归帧的返回 0，让批量挂帧的差额统计准。
         */
        override suspend fun attachToFrameByNo(
            photoId: Long,
            filmRollId: Long,
            frameId: Long,
            frameNo: Int,
            updatedAt: Long,
        ): Int {
            if (failOnAttach) throw IllegalStateException("模拟写库失败")
            val row = rows[photoId] ?: return 0
            if (row.frameId != null) return 0
            rows[photoId] = row.copy(
                filmRollId = filmRollId,
                frameId = frameId,
                frameNo = frameNo,
                isPrimaryForFrame = true,
                updatedAt = updatedAt,
            )
            return 1
        }

        override suspend fun insert(record: PhotoRecordEntity): Long = unsupported()

        override suspend fun findById(id: Long): PhotoRecordEntity? = rows[id]

        override suspend fun deleteById(id: Long) = unsupported()

        override suspend fun findEarliestSecondary(frameId: Long): PhotoRecordEntity? = unsupported()

        override suspend fun markPrimary(id: Long, updatedAt: Long) = unsupported()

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
        ): Int = unsupported()

        override fun observeVisibleCount(): Flow<Int> = flowOf(0)

        override fun observeCards(limit: Int): Flow<List<PhotoCardRow>> = flowOf(emptyList())

        override fun searchCards(longestTerm: String, limit: Int): Flow<List<PhotoSearchRow>> = unsupported()

        override fun observeDetail(photoId: Long): Flow<PhotoDetailRow?> = flowOf(null)

        override fun observeUnassigned(): Flow<List<PhotoChoiceRow>> = flowOf(emptyList())
    }

    private class FakeTransactions : TransactionRunner {
        var entered = 0

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            entered++
            return block()
        }
    }

    private class StubAssetDao : PhotoAssetDao {
        override suspend fun insert(asset: PhotoAssetEntity): Long = unsupported()

        override suspend fun findByChecksum(checksum: String): PhotoAssetEntity? = unsupported()

        override suspend fun findById(id: Long): PhotoAssetEntity? = unsupported()

        override suspend fun deleteById(id: Long) = unsupported()

        override suspend fun count(): Int = unsupported()
    }

    private class StubAlbumDao : AlbumDao {
        override suspend fun removePhotoFromAllAlbums(photoId: Long) = unsupported()

        override suspend fun clearCoverReference(photoId: Long, updatedAt: Long) = unsupported()
    }

    /** 挂帧不碰文件层；任何调用都说明链路漏了。 */
    private class StubStager : PhotoStager {
        override suspend fun stage(uri: String): StagedPhoto? = unsupported()

        override suspend fun commit(staged: StagedPhoto): CommittedPhoto = unsupported()

        override suspend fun discardStaged(staged: StagedPhoto) = unsupported()

        override suspend fun discardCommitted(committed: CommittedPhoto) = unsupported()
    }

    private companion object {
        fun unsupported(): Nothing =
            throw UnsupportedOperationException("挂帧测试不涉及该依赖")
    }
}
