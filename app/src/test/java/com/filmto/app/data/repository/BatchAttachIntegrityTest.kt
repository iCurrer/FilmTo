package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoChoiceRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.local.model.PhotoSearchRow
import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FrameSlot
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
 * 批量挂帧的数据完整性（D56）。
 *
 * ## 守的不变量
 *
 * 1. **整批一个事务**：逐张开事务会在中途失败时留下半截网格，
 *    用户分不清哪几张是刚才挂的、哪几张本来就有；
 * 2. **冲突即整批回退**：任何一个目标帧被占，什么字都不写；
 * 3. **照片被删不回退**：那一帧还空着，跳过它、其余照挂，差额报出来。
 *
 * 单张挂帧的同类规则见 `FrameAttachIntegrityTest`；落点规划见 `FrameAssignmentTest`。
 */
class BatchAttachIntegrityTest {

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
        title = "标题",
        note = null,
        filmRollId = rollId,
        frameId = frameId,
        frameNo = frameNo,
        isPrimaryForFrame = primary,
        createdAt = now,
        updatedAt = now,
    )

    private fun repository(
        records: FakeBatchRecordDao,
        transactions: FakeTransactions = FakeTransactions(),
    ): OfflinePhotoRepository {
        // 判空必须发生在事务里：把深度探针接到假 DAO 上，断言才有依据
        records.bind { transactions.depth }
        return OfflinePhotoRepository(
            transactions = transactions,
            photoRecordDao = records,
            photoAssetDao = FakeAssetDao(),
            albumDao = FakeAlbumDao(transactions),
            stager = StubStager(),
            mediaRoot = folder.newFolder(),
        )
    }

    private fun slot(frameNo: Int) = FrameSlot(frameId = 1000L + frameNo, frameNo = frameNo)

    @Test
    fun `整批挂上且每张都成为主版本`() = runBlocking {
        val records = FakeBatchRecordDao(listOf(record(1), record(2), record(3)))
        val repository = repository(records)

        val result = repository.attachBatchToFrames(
            rollId = 7,
            slots = listOf(slot(1), slot(2), slot(3)),
            photoIds = listOf(1L, 2L, 3L),
        )

        assertEquals(
            BatchAttachResult.Attached(assigned = 3, requested = 3, firstFrameNo = 1, lastFrameNo = 3),
            result,
        )
        for (id in 1L..3L) {
            val saved = records.rows.getValue(id)
            assertEquals(7L, saved.filmRollId)
            assertTrue(saved.isPrimaryForFrame)
            assertEquals(1000L + id, saved.frameId)
            assertEquals(id.toInt(), saved.frameNo)
        }
    }

    @Test
    fun `任何一格被占就整批一个字都不写`() = runBlocking {
        // 第 2 帧已被照片 99 占了：照片 1、2、3 一张都不能动
        val records = FakeBatchRecordDao(
            listOf(
                record(99, frameId = 1002L, rollId = 7, frameNo = 2),
                record(1),
                record(2),
                record(3),
            ),
        )
        val repository = repository(records)

        val result = repository.attachBatchToFrames(
            rollId = 7,
            slots = listOf(slot(1), slot(2), slot(3)),
            photoIds = listOf(1L, 2L, 3L),
        )

        assertEquals(BatchAttachResult.FrameOccupied(2), result)
        assertNull("照片 1 不能被挂上", records.rows.getValue(1).frameId)
        assertNull("照片 3 不能被挂上", records.rows.getValue(3).frameId)
        // 原来那一张仍占着第 2 帧，没被顶掉
        assertEquals(1002L, records.rows.getValue(99).frameId)
    }

    @Test
    fun `判空与写入在同一个事务里`() = runBlocking {
        val records = FakeBatchRecordDao(listOf(record(1), record(2)))
        val transactions = FakeTransactions()
        val repository = repository(records, transactions)

        repository.attachBatchToFrames(
            rollId = 7,
            slots = listOf(slot(1), slot(2)),
            photoIds = listOf(1L, 2L),
        )

        // 整批一个事务：entered 只加一次。变成 2 就说明有人把批量拆成了逐张事务，
        // 中途失败会留下半截网格。
        assertEquals(1, transactions.entered)
        // 两次判空都发生在事务里
        assertTrue(records.countCallsInsideTransaction.all { it })
    }

    @Test
    fun `有照片已被删除时其余照常挂且差额报出`() = runBlocking {
        // 照片 2 在选中之后被删了：跳过它，1 和 3 照挂
        val records = FakeBatchRecordDao(listOf(record(1), record(3)))
        val repository = repository(records)

        val result = repository.attachBatchToFrames(
            rollId = 7,
            slots = listOf(slot(1), slot(2), slot(3)),
            photoIds = listOf(1L, 2L, 3L),
        )

        assertEquals(
            BatchAttachResult.Attached(assigned = 2, requested = 3, firstFrameNo = 1, lastFrameNo = 3),
            result,
        )
        assertEquals(1001L, records.rows.getValue(1).frameId)
        // 照片 3 不顶到第 2 帧去，落到自己的第 3 帧——第 2 帧保持空着
        assertEquals(1003L, records.rows.getValue(3).frameId)
    }

    @Test
    fun `照片多于空位时只挂得下的`() = runBlocking {
        val records = FakeBatchRecordDao(listOf(record(1), record(2), record(3)))
        val repository = repository(records)

        val result = repository.attachBatchToFrames(
            rollId = 7,
            slots = listOf(slot(5), slot(6)),
            photoIds = listOf(1L, 2L, 3L),
        )

        assertEquals(
            BatchAttachResult.Attached(assigned = 2, requested = 3, firstFrameNo = 5, lastFrameNo = 6),
            result,
        )
        assertEquals(1005L, records.rows.getValue(1).frameId)
        assertEquals(1006L, records.rows.getValue(2).frameId)
        assertNull("第三张装不下，保持未归帧", records.rows.getValue(3).frameId)
    }

    @Test
    fun `全部照片都动不了时返回 PhotoMissing`() = runBlocking {
        // 三张照片都已经归帧：`AND frameId IS NULL` 让 UPDATE 一行都碰不到
        val records = FakeBatchRecordDao(
            listOf(
                record(1, frameId = 2001L, rollId = 8, frameNo = 1),
                record(2, frameId = 2002L, rollId = 8, frameNo = 2),
            ),
        )
        val repository = repository(records)

        val result = repository.attachBatchToFrames(
            rollId = 7,
            slots = listOf(slot(1), slot(2)),
            photoIds = listOf(1L, 2L),
        )

        assertEquals(BatchAttachResult.PhotoMissing, result)
        // 已归帧的行不被改到新卷上
        assertEquals(8L, records.rows.getValue(1).filmRollId)
    }

    @Test
    fun `空位表是空的返回 NoEmptyFrames`() = runBlocking {
        val repository = repository(FakeBatchRecordDao(listOf(record(1))))

        val result = repository.attachBatchToFrames(
            rollId = 7,
            slots = emptyList(),
            photoIds = listOf(1L),
        )

        assertEquals(BatchAttachResult.NoEmptyFrames, result)
    }

    @Test
    fun `DAO 抛异常时返回 Failed 而不是把异常抛给界面`() = runBlocking {
        val records = FakeBatchRecordDao(listOf(record(1), record(2)), failOnAttach = true)
        val repository = repository(records)

        val result = repository.attachBatchToFrames(
            rollId = 7,
            slots = listOf(slot(1)),
            photoIds = listOf(1L),
        )

        assertEquals(BatchAttachResult.Failed, result)
    }

    /**
     * 记录「判空发生在不在事务里」，用来守住「整批一个事务」。
     *
     * `attachToFrameByNo` 与 SQL 同语义：只动 `frameId IS NULL` 的行，
     * 已归帧的返回 0，让差额统计准。
     */
    private class FakeBatchRecordDao(
        initial: List<PhotoRecordEntity>,
        private val failOnAttach: Boolean = false,
    ) : PhotoRecordDao {

        val rows: MutableMap<Long, PhotoRecordEntity> = initial.associateBy { it.id }.toMutableMap()
        val countCallsInsideTransaction = mutableListOf<Boolean>()
        private var depthProbe: () -> Int = { 0 }

        /** 由 `repository()` 接上 FakeTransactions 的深度探针。 */
        fun bind(probe: () -> Int) {
            depthProbe = probe
        }

        override suspend fun countByFrame(frameId: Long): Int {
            countCallsInsideTransaction += depthProbe() > 0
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

        override suspend fun insert(record: PhotoRecordEntity): Long = photoTestUnsupported("insert")
        override suspend fun findById(id: Long): PhotoRecordEntity? = rows[id]
        override suspend fun deleteById(id: Long) = photoTestUnsupported("deleteById")
        override suspend fun findEarliestSecondary(frameId: Long): PhotoRecordEntity? = photoTestUnsupported("findEarliestSecondary")
        override suspend fun markPrimary(id: Long, updatedAt: Long) = photoTestUnsupported("markPrimary")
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

        override fun observeVisibleCount(): Flow<Int> = flowOf(0)
        override fun observeCards(limit: Int): Flow<List<PhotoCardRow>> = flowOf(emptyList())
        override fun searchCards(longestTerm: String, limit: Int): Flow<List<PhotoSearchRow>> = flowOf(emptyList())
        override fun observeDetail(photoId: Long): Flow<PhotoDetailRow?> = flowOf(null)
        override fun observeUnassigned(): Flow<List<PhotoChoiceRow>> = flowOf(emptyList())
    }
}
