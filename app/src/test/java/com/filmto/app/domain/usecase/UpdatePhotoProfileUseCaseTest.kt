package com.filmto.app.domain.usecase

import com.filmto.app.core.time.CalendarDate
import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.FrameSlot
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.PhotoProfileDraft
import com.filmto.app.domain.model.PhotoProfileError
import com.filmto.app.domain.model.PhotoProfileLimits
import com.filmto.app.domain.model.PhotoProfileUpdateResult
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 档案保存的校验与归一化（D39）。
 *
 * 这里只测**规则**，不测采购路径——`UpdatePhotoProfileUseCase` 的全部价值就是
 * 「什么该拦、什么该改写成 null」，这些都能用假仓库纯逻辑验证。
 *
 * 时间被固定：`zone` 与 `now` 都是构造参数，测试里注入东八区 + 固定时刻，
 * 否则在跨时区的 CI 上「今天」这条会随机失败。
 */
class UpdatePhotoProfileUseCaseTest {

    private val shanghai = ZoneId.of("Asia/Shanghai")

    /** 固定"现在"为东八区 2025-05-20 12:00。 */
    private val nowMillis = LocalDate.of(2025, 5, 20)
        .atTime(12, 0)
        .atZone(shanghai)
        .toInstant()
        .toEpochMilli()

    private fun localDate(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(shanghai).toInstant().toEpochMilli()

    /**
     * @param frames 卷 id → 该卷的帧号列表。默认给 1 号卷 1..36 帧，
     *   让"帧号在该卷里"这条走通；不想给帧时传空 map。
     */
    private fun useCase(
        repo: FakePhotoRepository = FakePhotoRepository(),
        frames: Map<Long, List<Int>> = mapOf(1L to (1..36).toList()),
    ): Pair<UpdatePhotoProfileUseCase, FakePhotoRepository> {
        val usecase = UpdatePhotoProfileUseCase(
            photos = repo,
            rolls = FakeFilmRollRepository(frames),
            zone = shanghai,
            now = { nowMillis },
        )
        return usecase to repo
    }

    @Test
    fun `空串与纯空格都归一成 null`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(
                title = "",
                note = "   ",
                locationText = "\n\t ",
            ),
        )

        assertEquals(PhotoProfileUpdateResult.Saved, result)
        val saved = repo.lastProfile
        assertNull("空串应变成 null，否则详情页会画一行看不见的空文本", saved?.title)
        assertNull(saved?.note)
        assertNull(saved?.locationText)
    }

    @Test
    fun `有内容时 trim 掉首尾空白`() = runBlocking {
        val (usecase, repo) = useCase()

        usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(title = "  外滩日落 ", note = "\n Kodak 400 \n"),
        )

        assertEquals("外滩日落", repo.lastProfile?.title)
        assertEquals("Kodak 400", repo.lastProfile?.note)
    }

    @Test
    fun `标题超长被拦下且不写库`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(title = "字".repeat(PhotoProfileLimits.MAX_TITLE_LENGTH + 1)),
        )

        assertEquals(PhotoProfileUpdateResult.Invalid(PhotoProfileError.TITLE_TOO_LONG), result)
        assertEquals("校验失败不应触达仓库", 0, repo.updateCalls)
    }

    @Test
    fun `刚好等于上限可以保存`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(title = "字".repeat(PhotoProfileLimits.MAX_TITLE_LENGTH)),
        )

        assertEquals(PhotoProfileUpdateResult.Saved, result)
    }

    @Test
    fun `备注超长被拦下`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(note = "字".repeat(PhotoProfileLimits.MAX_NOTE_LENGTH + 1)),
        )

        assertEquals(PhotoProfileUpdateResult.Invalid(PhotoProfileError.NOTE_TOO_LONG), result)
    }

    @Test
    fun `拍摄日期在未来被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(shotAt = localDate(2025, 5, 21)),
        )

        assertEquals(PhotoProfileUpdateResult.Invalid(PhotoProfileError.SHOT_AT_IN_FUTURE), result)
        assertEquals(0, repo.updateCalls)
    }

    @Test
    fun `拍摄日期就是今天可以保存`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(shotAt = localDate(2025, 5, 20)),
        )

        assertEquals("上界必须是当天零点而不是此刻，否则今天拍照会被拦", PhotoProfileUpdateResult.Saved, result)
    }

    @Test
    fun `冲洗日期早于拍摄日期被拦下`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(
                shotAt = localDate(2025, 5, 20),
                developedAt = localDate(2025, 5, 19),
            ),
        )

        assertEquals(PhotoProfileUpdateResult.Invalid(PhotoProfileError.DEVELOPED_BEFORE_SHOT), result)
    }

    @Test
    fun `同一天拍摄与冲洗合法`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(
                shotAt = localDate(2025, 5, 20),
                developedAt = localDate(2025, 5, 20),
            ),
        )

        assertEquals("当天快洗是真实存在的场景", PhotoProfileUpdateResult.Saved, result)
    }

    @Test
    fun `只填冲洗日期不填拍摄日期不拦`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(developedAt = localDate(2025, 5, 19)),
        )

        assertEquals(
            "用户可能只记得冲洗日；凭这点拦下来等于逼他编一个拍摄日期",
            PhotoProfileUpdateResult.Saved,
            result,
        )
    }

    @Test
    fun `记录不存在时返回 NotFound`() = runBlocking {
        val repo = FakePhotoRepository(recordExists = false)
        val (usecase, _) = useCase(repo)

        val result = usecase(photoId = 999L, draft = PhotoProfileDraft(title = "x"))

        assertEquals(PhotoProfileUpdateResult.NotFound, result)
    }

    @Test
    fun `保存的日期原样透传不二次换算`() = runBlocking {
        val (usecase, repo) = useCase()
        val shotAt = localDate(2024, 8, 1)

        usecase(photoId = 1L, draft = PhotoProfileDraft(shotAt = shotAt))

        // 时区换算发生在 UI 层（CalendarDate.fromDatePickerMillis），
        // UseCase 只做校验；这里再换算一次会把日期整体推后一天
        assertEquals(shotAt, repo.lastProfile?.shotAt)
        assertTrue(
            CalendarDate.localDateOf(repo.lastProfile!!.shotAt!!, shanghai) == LocalDate.of(2024, 8, 1),
        )
    }

    // ---- 关联字段（D40） ----

    @Test
    fun `有帧号但没胶卷被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(filmRollId = null, frameNo = 12),
        )

        assertEquals(
            "有帧号无胶卷是 PRD 明令禁止的非法态，数据库层拦不住",
            PhotoProfileUpdateResult.Invalid(PhotoProfileError.FRAME_WITHOUT_ROLL),
            result,
        )
        assertEquals("校验失败不应触达仓库", 0, repo.updateCalls)
    }

    @Test
    fun `帧号不在所选卷里被拦下`() = runBlocking {
        val (usecase, repo) = useCase(frames = mapOf(1L to (1..24).toList()))

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(filmRollId = 1L, frameNo = 30),
        )

        assertEquals(
            PhotoProfileUpdateResult.Invalid(PhotoProfileError.FRAME_NOT_IN_ROLL),
            result,
        )
        assertEquals(0, repo.updateCalls)
    }

    @Test
    fun `帧号有效时回填 frameId 且写入帧号`() = runBlocking {
        val (usecase, repo) = useCase(frames = mapOf(1L to (1..36).toList()))

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(filmRollId = 1L, frameNo = 12),
        )

        assertEquals(PhotoProfileUpdateResult.Saved, result)
        val saved = repo.lastProfile!!
        assertEquals(1L, saved.filmRollId)
        assertEquals(12, saved.frameNo)
        // 强关联列必须指向真实的帧记录，否则详情页从 frame_records 取曝光参数会是空的
        assertTrue("frameId 必须被翻译出来", saved.frameId != null)
    }

    @Test
    fun `只挂卷不挂帧时 frameId 与帧号一起为 null`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(
            photoId = 1L,
            draft = PhotoProfileDraft(filmRollId = 1L, frameNo = null),
        )

        assertEquals("记得是这卷拍的、但不记得第几张，是合法状态", PhotoProfileUpdateResult.Saved, result)
        val saved = repo.lastProfile!!
        assertEquals(1L, saved.filmRollId)
        assertNull(saved.frameNo)
        assertNull("只挂卷不挂帧时不能留旧的 frameId", saved.frameId)
    }

    private class FakeFilmRollRepository(
        private val frames: Map<Long, List<Int>>,
    ) : FilmRollRepository {

        override fun observeShotRollCount(): Flow<Int> = flowOf(0)

        override fun observeRolls(): Flow<List<FilmRollSummary>> = flowOf(emptyList())

        override fun observeStockOptions(): Flow<List<FilmStockOption>> = flowOf(emptyList())

        override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> = flowOf(null)

        override fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>> =
            flowOf(emptyList())

        override suspend fun createRoll(creation: RollCreation): RollPersistResult =
            RollPersistResult.Created(rollId = 1L, frameCount = 36, reusedStock = false)

        override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption? =
            frames[rollId]
                ?.firstOrNull { it == frameNo }
                ?.let { FrameOption(frameId = rollId * 1000 + it, frameNo = it, occupied = false) }

        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> =
            throw UnsupportedOperationException("本用例不涉及批量归卷")

        /** 状态流转（D47）不在这几个用例的范围内；被调到就说明测试假设变了。 */
        override suspend fun advanceStatus(rollId: Long, date: Long?): RollAdvanceResult =
            throw UnsupportedOperationException("本用例不涉及状态流转")
    }

    private class FakePhotoRepository(
        private val recordExists: Boolean = true,
    ) : PhotoRepository {

        var lastProfile: PhotoProfile? = null
        var updateCalls = 0

        override fun observeCards(limit: Int): Flow<List<PhotoCard>> = flowOf(emptyList())

        // 搜索（D49）：这两个测试只关心写路径，搜索给空流即可（不参与断言）
        override fun search(query: String): Flow<List<PhotoSearchHit>> = flowOf(emptyList())

        override fun observeVisibleCount(): Flow<Int> = flowOf(0)

        override fun observeDetail(photoId: Long): Flow<PhotoDetail?> = flowOf(null)

        override suspend fun importPhotos(uris: List<String>): ImportResult =
            ImportResult(importedCount = 0, duplicateCount = 0, failedCount = 0)

        override suspend fun deletePhoto(
            photoId: Long,
            deleteOriginalFile: Boolean,
        ): FileDeletionOutcome = FileDeletionOutcome.NOT_REQUESTED

        override suspend fun updateProfile(photoId: Long, profile: PhotoProfile): Boolean {
            updateCalls++
            lastProfile = profile
            return recordExists
        }

        override fun observeUnassignedPhotos(): Flow<List<PhotoChoice>> = flowOf(emptyList())

        override suspend fun attachToFrame(
            photoId: Long,
            rollId: Long,
            frameId: Long,
            frameNo: Int,
        ): FrameAttachResult = FrameAttachResult.Failed

        override suspend fun attachBatchToFrames(
            rollId: Long,
            slots: List<FrameSlot>,
            photoIds: List<Long>,
        ): BatchAttachResult = throw UnsupportedOperationException("本用例不涉及批量挂帧")
    }
}
