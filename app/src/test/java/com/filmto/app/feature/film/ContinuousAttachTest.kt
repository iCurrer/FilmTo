package com.filmto.app.feature.film

import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.FrameCell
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
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import com.filmto.app.domain.usecase.AttachPhotoToFrameUseCase
import com.filmto.app.domain.usecase.ObserveFilmRollDetailUseCase
import com.filmto.app.domain.usecase.ObserveUnassignedPhotosUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 连续挂帧（D58）：挂成功一张后面板前进到下一空帧，而不是关掉。
 *
 * 这组用例守的是两个用户可感知的行为：
 * 1. **不关面板**：把 12 张扫描图逐帧挂进去不该开关 12 次面板；
 * 2. **候选列表不重查**：面板状态变化不能重建候选照片的 Room 观察，
 *    否则每次挂帧都重查一次库、闪一次 loading——这正是「快速选择很卡」的根因。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ContinuousAttachTest {

    private fun detail(filled: Set<Int>) = FilmRollDetail(
        id = 1L,
        brand = "乐凯",
        model = "彩色 200",
        iso = 200,
        format = "135",
        filmType = com.filmto.app.domain.model.FilmType.COLOR_NEGATIVE,
        cover = null,
        status = RollStatus.NOT_STARTED,
        nominalFrames = 5,
        loadedAt = null,
        sentAt = null,
        developedAt = null,
        returnedAt = null,
        note = null,
        cameraName = null,
        photoCount = filled.size,
        frames = (1..5).map { no ->
            FrameCell(
                frameNo = no,
                photoId = if (no in filled) no.toLong() else null,
                thumbnailPath = if (no in filled) "/t/$no.jpg" else null,
            )
        },
    )

    private fun vm(
        detailFlow: Flow<FilmRollDetail?>,
        scope: CoroutineScope,
        attachResult: FrameAttachResult = FrameAttachResult.Attached(1),
        onAttach: (Int) -> Unit = {},
        candidateObserveCount: () -> Int = { 0 },
    ): FilmRollDetailViewModel {
        val photos = object : PhotoRepository by stubPhoto() {
            override fun observeUnassignedPhotos(): Flow<List<PhotoChoice>> {
                candidateObserveCount()
                return flowOf(emptyList())
            }
            override suspend fun attachToFrame(photoId: Long, rollId: Long, frameId: Long, frameNo: Int): FrameAttachResult {
                onAttach(frameNo)
                return attachResult
            }
        }
        val rolls = object : FilmRollRepository by stubRolls() {
            override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> = detailFlow
            override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption =
                FrameOption(frameId = frameNo.toLong(), frameNo = frameNo, occupied = false)
        }
        return FilmRollDetailViewModel(
            observeDetail = ObserveFilmRollDetailUseCase(rolls),
            observeUnassignedPhotos = ObserveUnassignedPhotosUseCase(photos),
            attachPhotoToFrame = AttachPhotoToFrameUseCase(photos, rolls),
            rolls = rolls,
            scope = scope,
        )
    }

    @Test
    fun `挂成功后面板前进到下一空帧而不是关闭`() = runTest {
        val detail = MutableStateFlow<FilmRollDetail?>(detail(filled = setOf(1)))
        val scope = TestScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val viewModel = vm(detailFlow = detail, scope = scope, attachResult = FrameAttachResult.Attached(2))

        val states = mutableListOf<FramePickerUiState>()
        // uiState 必须有人订阅，WhileSubscribed 才会真正读 detail——
        // advanceToNextEmptyFrame 要读它的 value 找下一空帧
        val uiStates = mutableListOf<FilmRollDetailUiState>()
        val uiJob = backgroundScope.launchCollect(viewModel.uiState, uiStates)
        val job = backgroundScope.launchCollect(viewModel.picker, states)
        viewModel.open(1L)
        viewModel.openPicker(frameNo = 2)
        advanceUntilIdle()

        assertTrue(viewModel.picker.value is FramePickerUiState.Showing)
        assertEquals(2, (viewModel.picker.value as FramePickerUiState.Showing).frameNo)

        viewModel.attach(photoId = 100L)
        advanceUntilIdle()

        val after = viewModel.picker.value as FramePickerUiState.Showing
        // detail 快照里第 2 帧仍未填（fake 不模拟 Room 推送），但第 3 帧是空的 → 前进到 3
        assertEquals(3, after.frameNo)
        job.cancel()
        uiJob.cancel()
    }

    @Test
    fun `挂到卷尾最后一帧没有后续空帧时关闭面板`() = runTest {
        // 第 1-4 帧已填，只有第 5 帧空——挂完第 5 帧就到卷尾
        val detail = MutableStateFlow<FilmRollDetail?>(detail(filled = setOf(1, 2, 3, 4)))
        val scope = TestScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val viewModel = vm(detailFlow = detail, scope = scope, attachResult = FrameAttachResult.Attached(5))

        val states = mutableListOf<FramePickerUiState>()
        // uiState 必须有人订阅，WhileSubscribed 才会真正读 detail——
        // advanceToNextEmptyFrame 要读它的 value 找下一空帧
        val uiStates = mutableListOf<FilmRollDetailUiState>()
        val uiJob = backgroundScope.launchCollect(viewModel.uiState, uiStates)
        val job = backgroundScope.launchCollect(viewModel.picker, states)
        viewModel.open(1L)
        viewModel.openPicker(frameNo = 5)
        advanceUntilIdle()

        viewModel.attach(photoId = 100L)
        advanceUntilIdle()

        assertTrue(viewModel.picker.value is FramePickerUiState.Hidden)
        job.cancel()
        uiJob.cancel()
    }

    @Test
    fun `挂失败时留在当前帧不动`() = runTest {
        val detail = MutableStateFlow<FilmRollDetail?>(detail(filled = setOf(1)))
        val scope = TestScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val viewModel = vm(
            detailFlow = detail,
            scope = scope,
            attachResult = FrameAttachResult.FrameOccupied,
        )

        val states = mutableListOf<FramePickerUiState>()
        // uiState 必须有人订阅，WhileSubscribed 才会真正读 detail——
        // advanceToNextEmptyFrame 要读它的 value 找下一空帧
        val uiStates = mutableListOf<FilmRollDetailUiState>()
        val uiJob = backgroundScope.launchCollect(viewModel.uiState, uiStates)
        val job = backgroundScope.launchCollect(viewModel.picker, states)
        viewModel.open(1L)
        viewModel.openPicker(frameNo = 2)
        advanceUntilIdle()

        viewModel.attach(photoId = 100L)
        advanceUntilIdle()

        val after = viewModel.picker.value as FramePickerUiState.Showing
        assertEquals(2, after.frameNo)
        job.cancel()
        uiJob.cancel()
    }

    @Test
    fun `候选照片只在搭建流时订阅一次换帧不重查`() = runTest {
        val detail = MutableStateFlow<FilmRollDetail?>(detail(filled = setOf(1)))
        val scope = TestScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        var observeCount = 0
        val viewModel = vm(
            detailFlow = detail,
            scope = scope,
            attachResult = FrameAttachResult.Attached(2),
            candidateObserveCount = { observeCount++ },
        )

        val states = mutableListOf<FramePickerUiState>()
        // uiState 必须有人订阅，WhileSubscribed 才会真正读 detail——
        // advanceToNextEmptyFrame 要读它的 value 找下一空帧
        val uiStates = mutableListOf<FilmRollDetailUiState>()
        val uiJob = backgroundScope.launchCollect(viewModel.uiState, uiStates)
        val job = backgroundScope.launchCollect(viewModel.picker, states)
        advanceUntilIdle()
        val baseline = observeCount

        // 连续换 3 次帧（模拟挂 3 张后的推进）：候选观察不该被重建
        viewModel.open(1L)
        viewModel.openPicker(frameNo = 2)
        advanceUntilIdle()
        viewModel.openPicker(frameNo = 3)
        advanceUntilIdle()
        viewModel.openPicker(frameNo = 4)
        advanceUntilIdle()

        assertEquals(baseline, observeCount)
        job.cancel()
        uiJob.cancel()
    }

    /**
     * 真机「连点几张后卡 3 秒」的根因回归。
     *
     * 界面消费 effects 时每条都 `showSnackbar`——它挂起直到提示消失，期间不取流。
     * 这里用一个**故意卡住的消费者**模拟那个窗口：它收下第一条后永久挂起，
     * 等价于真机上 Snackbar 显示 3 秒期间消费者不动。
     *
     * 旧实现成功也走挂起式 `emit`，buffer 只有 1 格：第 2 张第一条占满 buffer、
     * 消费者又卡着，第 3 张的 emit 挂起 → 锁不释放 → 后续全在入口被吞。
     * 现实现成功完全不进副作用通道，4 张必须全部写入并推进到卷尾。
     */
    @Test
    fun `消费者被Snackbar挂起时连续挂多张不被卡住`() = runTest {
        val detail = MutableStateFlow<FilmRollDetail?>(detail(filled = emptySet()))
        val scope = TestScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        var attachCount = 0
        val viewModel = vm(
            detailFlow = detail,
            scope = scope,
            attachResult = FrameAttachResult.Attached(2),
            onAttach = { attachCount++ },
        )

        val uiStates = mutableListOf<FilmRollDetailUiState>()
        val uiJob = backgroundScope.launchCollect(viewModel.uiState, uiStates)
        // 收下第一条后永久挂起，模拟 showSnackbar 期间消费者停止取流
        val blocker = backgroundScope.launch {
            viewModel.effects.collect { kotlinx.coroutines.awaitCancellation() }
        }
        viewModel.open(1L)
        viewModel.openPicker(frameNo = 2)
        advanceUntilIdle()

        repeat(4) { index ->
            viewModel.attach(photoId = 100L + index)
            advanceUntilIdle()
        }

        assertEquals(4, attachCount)
        assertTrue(viewModel.picker.value is FramePickerUiState.Hidden)
        blocker.cancel()
        uiJob.cancel()
    }

    /** 成功不产生 Snackbar 副作用：36 张不该弹 36 条排队提示。 */
    @Test
    fun `连续挂成功不产生Snackbar副作用`() = runTest {
        val detail = MutableStateFlow<FilmRollDetail?>(detail(filled = emptySet()))
        val scope = TestScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val viewModel = vm(
            detailFlow = detail,
            scope = scope,
            attachResult = FrameAttachResult.Attached(2),
        )

        val uiStates = mutableListOf<FilmRollDetailUiState>()
        val uiJob = backgroundScope.launchCollect(viewModel.uiState, uiStates)
        val effects = mutableListOf<FrameAttachResult>()
        val effectJob = backgroundScope.launch { viewModel.effects.collect { effects += it } }
        viewModel.open(1L)
        viewModel.openPicker(frameNo = 2)
        advanceUntilIdle()

        repeat(3) { index ->
            viewModel.attach(photoId = 300L + index)
            advanceUntilIdle()
        }

        assertTrue(effects.isEmpty())
        effectJob.cancel()
        uiJob.cancel()
    }

    private fun stubPhoto(): PhotoRepository = object : PhotoRepository {
        override fun observeCards(limit: Int): Flow<List<PhotoCard>> = error("未使用")
        override fun observeVisibleCount(): Flow<Int> = error("未使用")
        override fun search(query: String): Flow<List<PhotoSearchHit>> = error("未使用")
        override fun observeDetail(photoId: Long): Flow<PhotoDetail?> = error("未使用")
        override fun observeUnassignedPhotos(): Flow<List<PhotoChoice>> = error("未使用")
        override suspend fun importPhotos(uris: List<String>): ImportResult = error("未使用")
        override suspend fun updateProfile(photoId: Long, profile: PhotoProfile): Boolean = error("未使用")
        override suspend fun attachToFrame(photoId: Long, rollId: Long, frameId: Long, frameNo: Int): FrameAttachResult = error("未使用")
        override suspend fun attachBatchToFrames(rollId: Long, slots: List<FrameSlot>, photoIds: List<Long>): BatchAttachResult = error("未使用")
        override suspend fun deletePhoto(photoId: Long, deleteOriginalFile: Boolean): FileDeletionOutcome = error("未使用")
    }

    private fun stubRolls(): FilmRollRepository = object : FilmRollRepository {
        override fun observeShotRollCount(): Flow<Int> = error("未使用")
        override fun observeRolls(): Flow<List<FilmRollSummary>> = error("未使用")
        override fun observeStockOptions(): Flow<List<FilmStockOption>> = error("未使用")
        override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> = error("未使用")
        override fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>> = error("未使用")
        override suspend fun createRoll(creation: RollCreation): RollPersistResult = error("未使用")
        override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption = error("未使用")
        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> = error("未使用")
        override suspend fun advanceStatus(rollId: Long, date: Long?): RollAdvanceResult = error("未使用")
    }
}

/** 收集 flow 到列表，返回可取消的 job。 */
@OptIn(ExperimentalCoroutinesApi::class)
private fun <T> CoroutineScope.launchCollect(
    flow: Flow<T>,
    sink: MutableList<T>,
): Job = launch {
    flow.collect { sink += it }
}
