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
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 挂帧的入口校验（D46）。
 *
 * 这里只守一件事：**帧号必须先被翻译成属于这一卷的 `frameId`**。
 * 界面点的是"第 12 格"，数据库要的是主键；翻译错一个号，照片就会被挂到另一帧上，
 * 而详情页显示帧号、取曝光参数用 `frameId`，两边会各说各话——这种错比对不上还难查。
 *
 * 判空、事务、主版本标记都不在这里（那是 `FrameAttachIntegrityTest` 的范围）。
 */
class AttachPhotoToFrameUseCaseTest {

    private fun useCase(
        frames: Map<Long, List<Int>> = mapOf(7L to (1..36).toList()),
        photos: FakePhotoRepository = FakePhotoRepository(),
    ): Triple<AttachPhotoToFrameUseCase, FakePhotoRepository, FakeFilmRollRepository> {
        val rolls = FakeFilmRollRepository(frames)
        return Triple(AttachPhotoToFrameUseCase(photos = photos, rolls = rolls), photos, rolls)
    }

    @Test
    fun `帧号翻译成 frameId 后交给仓储`() = runBlocking {
        val (attach, photos, _) = useCase()

        val result = attach(photoId = 1, rollId = 7, frameNo = 12)

        assertEquals(FrameAttachResult.Attached(12), result)
        assertEquals(1L, photos.attachedPhotoId)
        assertEquals(7L, photos.attachedRollId)
        // 帧号 12 在假仓储里对应 frameId = 1000 + 12，用来证明传下去的不是帧号本身
        assertEquals(1012L, photos.attachedFrameId)
        assertEquals(12, photos.attachedFrameNo)
    }

    @Test
    fun `这一卷没有该帧号时拒绝且不写库`() = runBlocking {
        // 一卷只有 24 张，用户界面却给了第 30 帧：只可能是界面与库不同步
        val (attach, photos, _) = useCase(frames = mapOf(7L to (1..24).toList()))

        val result = attach(photoId = 1, rollId = 7, frameNo = 30)

        assertEquals(FrameAttachResult.FrameMissing, result)
        assertNull(photos.attachedPhotoId)
    }

    @Test
    fun `卷号对不上时也拒绝`() = runBlocking {
        val (attach, photos, _) = useCase()

        val result = attach(photoId = 1, rollId = 999, frameNo = 12)

        assertEquals(FrameAttachResult.FrameMissing, result)
        assertNull(photos.attachedPhotoId)
    }

    @Test
    fun `仓储的失败结果原样上抛`() = runBlocking {
        val photos = FakePhotoRepository(attachResult = FrameAttachResult.PhotoMissing)
        val (attach, _, _) = useCase(photos = photos)

        assertEquals(FrameAttachResult.PhotoMissing, attach(photoId = 1, rollId = 7, frameNo = 12))
    }

    private class FakePhotoRepository(
        private val attachResult: FrameAttachResult? = null,
    ) : PhotoRepository {

        var attachedPhotoId: Long? = null
        var attachedRollId: Long? = null
        var attachedFrameId: Long? = null
        var attachedFrameNo: Int? = null

        override fun observeCards(limit: Int): Flow<List<PhotoCard>> = flowOf(emptyList())

        // 搜索（D49）：这两个测试只关心写路径，搜索给空流即可（不参与断言）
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
        ): FrameAttachResult {
            attachedPhotoId = photoId
            attachedRollId = rollId
            attachedFrameId = frameId
            attachedFrameNo = frameNo
            return attachResult ?: FrameAttachResult.Attached(frameNo)
        }

        override suspend fun attachBatchToFrames(
            rollId: Long,
            slots: List<FrameSlot>,
            photoIds: List<Long>,
        ): BatchAttachResult = throw UnsupportedOperationException("本用例不涉及批量挂帧")
    }

    /**
     * @param frames 卷 id → 该卷的帧号列表。`frameId` 故意取 `1000 + 帧号`，
     *   与帧号不等，这样"传下去的是 frameId 还是帧号"一眼可辨。
     */
    private class FakeFilmRollRepository(
        private val frames: Map<Long, List<Int>>,
    ) : FilmRollRepository {

        override fun observeShotRollCount(): Flow<Int> = flowOf(0)

        override fun observeRolls(): Flow<List<FilmRollSummary>> = flowOf(emptyList())

        override fun observeStockOptions(): Flow<List<FilmStockOption>> = flowOf(emptyList())

        override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> = flowOf(null)

        override fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>> = flowOf(emptyList())

        override suspend fun createRoll(creation: RollCreation): RollPersistResult =
            RollPersistResult.Created(rollId = 0, frameCount = 0, reusedStock = false)

        override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption? =
            if (frames[rollId]?.contains(frameNo) == true) {
                FrameOption(frameId = 1000L + frameNo, frameNo = frameNo, occupied = false)
            } else {
                null
            }

        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> =
            throw UnsupportedOperationException("本用例不涉及批量归卷")

        /** 状态流转（D47）不在这几个用例的范围内；被调到就说明测试假设变了。 */
        override suspend fun advanceStatus(rollId: Long, date: Long?): RollAdvanceResult =
            throw UnsupportedOperationException("本用例不涉及状态流转")
    }
}
