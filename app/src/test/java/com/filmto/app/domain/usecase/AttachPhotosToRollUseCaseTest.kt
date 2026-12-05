package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.FrameSlot
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 批量归卷的编排（D56）。
 *
 * 这里守的是**顺序契约**：照片列表的第 i 张必须落到升序空位的第 i 格。
 * 落点规则本身在 `FrameAssignmentTest`（纯函数）；仓储的事务语义在
 * `BatchAttachIntegrityTest`。这一层只负责把两边接对。
 */
class AttachPhotosToRollUseCaseTest {

    private fun useCase(
        emptyFrameNos: List<Int>,
        framesInRoll: List<Int> = emptyFrameNos,
        photos: FakePhotoRepository = FakePhotoRepository(),
    ): Triple<AttachPhotosToRollUseCase, FakePhotoRepository, FakeFilmRollRepository> {
        val rolls = FakeFilmRollRepository(emptyFrameNos = emptyFrameNos, framesInRoll = framesInRoll)
        return Triple(AttachPhotosToRollUseCase(photos = photos, rolls = rolls), photos, rolls)
    }

    @Test
    fun `按顺序把照片映射到空位并交给仓储`() = runBlocking {
        val (attach, photos, _) = useCase(emptyFrameNos = listOf(1, 2, 3, 4, 5, 6))

        val result = attach(photoIds = listOf(101L, 102L, 103L), rollId = 7)

        assertEquals(
            BatchAttachResult.Attached(assigned = 3, requested = 3, firstFrameNo = 1, lastFrameNo = 3),
            result,
        )
        // 第 i 张 → 第 i 个空位：照片 102 落在第 2 帧，frameId 是 1000+帧号
        assertEquals(listOf(101L, 102L, 103L), photos.batchPhotoIds)
        assertEquals(listOf(1001L to 1, 1002L to 2, 1003L to 3), photos.batchSlots.map { it.frameId to it.frameNo })
        assertEquals(7L, photos.batchRollId)
    }

    @Test
    fun `中间断档时空位跨过去继续对齐`() = runBlocking {
        // 第 5 帧已被手动挂过：空位 1-4、6-...，照片 6 张应落到 1-4、6、7
        val (attach, photos, _) = useCase(emptyFrameNos = listOf(1, 2, 3, 4, 6, 7, 8))

        val result = attach(photoIds = (101L..106L).toList(), rollId = 7)

        assertEquals(
            BatchAttachResult.Attached(assigned = 6, requested = 6, firstFrameNo = 1, lastFrameNo = 7),
            result,
        )
        assertEquals(listOf(1, 2, 3, 4, 6, 7), photos.batchSlots.map { it.frameNo })
    }

    @Test
    fun `装不下的部分不挂且差额体现在结果里`() = runBlocking {
        val (attach, photos, _) = useCase(emptyFrameNos = listOf(11, 12))

        val result = attach(photoIds = (101L..105L).toList(), rollId = 7)

        assertEquals(
            BatchAttachResult.Attached(assigned = 2, requested = 5, firstFrameNo = 11, lastFrameNo = 12),
            result,
        )
        // 照片全部下传，由仓储按空位数截断——requested 才算得出「5 张里只挂进 2 张」
        assertEquals((101L..105L).toList(), photos.batchPhotoIds)
        assertEquals(listOf(11, 12), photos.batchSlots.map { it.frameNo })
    }

    @Test
    fun `一格空位都没有时什么都不写`() = runBlocking {
        val (attach, photos, _) = useCase(emptyFrameNos = emptyList())

        val result = attach(photoIds = listOf(101L), rollId = 7)

        assertEquals(BatchAttachResult.NoEmptyFrames, result)
        assertNull(photos.batchPhotoIds)
    }

    @Test
    fun `空列表直接返回不碰仓储`() = runBlocking {
        val (attach, photos, _) = useCase(emptyFrameNos = listOf(1, 2, 3))

        val result = attach(photoIds = emptyList(), rollId = 7)

        assertEquals(BatchAttachResult.NothingToAttach, result)
        assertNull(photos.batchPhotoIds)
    }

    @Test
    fun `帧号翻译失败按没有空位处理`() = runBlocking {
        // 空位查出 1、2，但 findFrame 找不到第 2 帧：说明这一帧在规划之后被删了。
        // 不能只挂第 1 帧了事——用户以为整批都归好了。
        val (attach, photos, rolls) = useCase(
            emptyFrameNos = listOf(1, 2),
            framesInRoll = listOf(1), // 第 2 帧不属于这一卷
        )

        val result = attach(photoIds = listOf(101L, 102L), rollId = 7)

        assertEquals(BatchAttachResult.NoEmptyFrames, result)
        assertNull(photos.batchPhotoIds)
        assertTrue(rolls.findFrameCalls >= 2) // 至少翻到失败那一帧才停
    }

    @Test
    fun `仓储的结果原样上抛`() = runBlocking {
        val photos = FakePhotoRepository(batchResult = BatchAttachResult.FrameOccupied(3))
        val (attach, _, _) = useCase(emptyFrameNos = listOf(1, 2, 3), photos = photos)

        assertEquals(
            BatchAttachResult.FrameOccupied(3),
            attach(photoIds = listOf(101L), rollId = 7),
        )
    }

    private class FakePhotoRepository(
        private val batchResult: BatchAttachResult? = null,
    ) : PhotoRepository {

        var batchRollId: Long? = null
        var batchSlots: List<FrameSlot> = emptyList()
        var batchPhotoIds: List<Long>? = null

        override fun observeCards(limit: Int): Flow<List<PhotoCard>> = flowOf(emptyList())

        override fun search(query: String): Flow<List<PhotoSearchHit>> = flowOf(emptyList())

        override fun observeVisibleCount(): Flow<Int> = flowOf(0)

        override fun observeDetail(photoId: Long): Flow<PhotoDetail?> = flowOf(null)

        override fun observeUnassignedPhotos(): Flow<List<PhotoChoice>> = flowOf(emptyList())

        override suspend fun importPhotos(uris: List<String>): ImportResult =
            ImportResult(importedCount = 0, duplicateCount = 0, failedCount = 0)

        override suspend fun deletePhoto(
            photoId: Long,
            deleteOriginalFile: Boolean,
        ): FileDeletionOutcome = FileDeletionOutcome.NOT_REQUESTED

        override suspend fun updateProfile(photoId: Long, profile: PhotoProfile): Boolean = false

        override suspend fun attachToFrame(
            photoId: Long,
            rollId: Long,
            frameId: Long,
            frameNo: Int,
        ): FrameAttachResult = throw UnsupportedOperationException("本用例不涉及单张挂帧")

        override suspend fun attachBatchToFrames(
            rollId: Long,
            slots: List<FrameSlot>,
            photoIds: List<Long>,
        ): BatchAttachResult {
            batchRollId = rollId
            batchSlots = slots
            batchPhotoIds = photoIds
            return batchResult ?: BatchAttachResult.Attached(
                assigned = minOf(slots.size, photoIds.size),
                requested = photoIds.size,
                firstFrameNo = slots.first().frameNo,
                lastFrameNo = slots[minOf(slots.size, photoIds.size) - 1].frameNo,
            )
        }
    }

    private class FakeFilmRollRepository(
        private val emptyFrameNos: List<Int>,
        private val framesInRoll: List<Int>,
    ) : FilmRollRepository {

        var findFrameCalls = 0

        override fun observeShotRollCount(): Flow<Int> = flowOf(0)

        override fun observeRolls(): Flow<List<FilmRollSummary>> = flowOf(emptyList())

        override fun observeStockOptions(): Flow<List<FilmStockOption>> = flowOf(emptyList())

        override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> = flowOf(null)

        override fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>> = flowOf(emptyList())

        override suspend fun createRoll(creation: RollCreation): RollPersistResult =
            RollPersistResult.Created(rollId = 0, frameCount = 0, reusedStock = false)

        override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption? {
            findFrameCalls++
            return if (framesInRoll.contains(frameNo)) {
                FrameOption(frameId = 1000L + frameNo, frameNo = frameNo, occupied = false)
            } else {
                null
            }
        }

        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> = emptyFrameNos

        override suspend fun advanceStatus(rollId: Long, date: Long?): RollAdvanceResult =
            throw UnsupportedOperationException("本用例不涉及状态流转")
    }
}
