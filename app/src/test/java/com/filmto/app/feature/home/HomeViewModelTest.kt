package com.filmto.app.feature.home

import com.filmto.app.core.time.CalendarDate
import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.CameraDevice
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.FrameSlot
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.LayoutMode
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.repository.CameraRepository
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import com.filmto.app.domain.repository.SettingsRepository
import com.filmto.app.domain.usecase.AttachPhotosToRollUseCase
import com.filmto.app.domain.usecase.ImportPhotosUseCase
import com.filmto.app.domain.usecase.ObserveFilmRollsUseCase
import com.filmto.app.domain.usecase.ObserveHomeFeedUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 导入后归卷的 ViewModel 流程（D56）。
 *
 * 守三条会"静默死亡"的接线：
 * 1. 导入有新照片时效果里**必须带照片 id**——丢了它，「归卷」按钮点开是空弹层；
 * 2. 点「归卷」才开弹层，而不是导入完就弹——用户可能想先看导入了什么；
 * 3. 归卷后弹层必须关、结果必须出提示——否则用户不知道发生了什么。
 *
 * 批量落位的语义（第 i 张 → 第 i 个空位、冲突整批回退）在
 * `FrameAssignmentTest` / `AttachPhotosToRollUseCaseTest` / `BatchAttachIntegrityTest`，
 * 这里只接线。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @Before
    fun setUp() {
        // viewModelScope 用 Dispatchers.Main：纯 JVM 测试里要换掉，
        // 否则第一行 launch 就抛 "Main dispatcher had failed to initialize"
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `导入有新照片时提示带归卷动作和照片 id`() = runTest {
        val photos = FakePhotoRepository(
            importResult = ImportResult(
                importedCount = 2,
                duplicateCount = 0,
                failedCount = 0,
                importedPhotoIds = listOf(11L, 12L),
            ),
        )
        val vm = viewModel(photos = photos)
        val effects = mutableListOf<HomeEffect>()
        collectEffects(vm, effects)

        vm.onEvent(HomeEvent.ImportUris(listOf("a", "b")))

        val prompt = effects.single() as HomeEffect.PromptAssign
        assertEquals(listOf(11L, 12L), prompt.photoIds)
    }

    @Test
    fun `全是重复导入时不给归卷动作`() = runTest {
        val photos = FakePhotoRepository(
            importResult = ImportResult(importedCount = 0, duplicateCount = 3, failedCount = 0),
        )
        val vm = viewModel(photos = photos)
        val effects = mutableListOf<HomeEffect>()
        collectEffects(vm, effects)

        vm.onEvent(HomeEvent.ImportUris(listOf("a")))

        assertTrue(effects.single() is HomeEffect.ShowMessage)
    }

    @Test
    fun `点归卷才开弹层，关闭后回到 Hidden`() = runTest {
        val vm = viewModel()
        assertEquals(AssignSheetUiState.Hidden, vm.assignSheet.value)

        vm.openAssignSheet(listOf(1L, 2L, 3L))
        assertEquals(AssignSheetUiState.Showing(listOf(1L, 2L, 3L)), vm.assignSheet.value)

        vm.dismissAssignSheet()
        assertEquals(AssignSheetUiState.Hidden, vm.assignSheet.value)
    }

    @Test
    fun `归卷时关弹层并报出结果`() = runTest {
        val photos = FakePhotoRepository(
            batchResult = BatchAttachResult.Attached(
                assigned = 3,
                requested = 3,
                firstFrameNo = 1,
                lastFrameNo = 3,
            ),
        )
        val vm = viewModel(photos = photos)
        val effects = mutableListOf<HomeEffect>()
        collectEffects(vm, effects)
        vm.openAssignSheet(listOf(11L, 12L, 13L))

        vm.assignToRoll(rollId = 7)

        // 弹层先关：失败时让人重试的入口在提示里，不在原地的弹层里
        assertEquals(AssignSheetUiState.Hidden, vm.assignSheet.value)
        assertEquals(listOf(11L, 12L, 13L), photos.batchPhotoIds)
        assertEquals(7L, photos.batchRollId)
        assertTrue(effects.single() is HomeEffect.ShowMessage)
    }

    @Test
    fun `弹层没开时点归卷是无操作`() = runTest {
        val photos = FakePhotoRepository()
        val vm = viewModel(photos = photos)
        val effects = mutableListOf<HomeEffect>()
        collectEffects(vm, effects)

        vm.assignToRoll(rollId = 7)

        assertTrue(effects.isEmpty())
        assertEquals(null, photos.batchPhotoIds)
    }

    // ---- 装配 ----

    private fun viewModel(
        photos: FakePhotoRepository = FakePhotoRepository(),
        rolls: FakeFilmRollRepository = FakeFilmRollRepository(),
    ): HomeViewModel = HomeViewModel(
        observeHomeFeed = ObserveHomeFeedUseCase(
            photos = photos,
            rolls = rolls,
            cameras = FakeCameraRepository(),
        ),
        importPhotos = ImportPhotosUseCase(photos),
        observeRolls = ObserveFilmRollsUseCase(rolls),
        attachPhotosToRoll = AttachPhotosToRollUseCase(photos = photos, rolls = rolls),
        settings = FakeSettingsRepository(),
    )

    private fun collectEffects(vm: HomeViewModel, into: MutableList<HomeEffect>): Job =
        // 独立 scope：收集协程永不结束，不能挂在 runTest 的 scope 上（会等它到超时）。
        // Unconfined 让 send 即达，断言时已经收进列表
        CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).launch {
            vm.effects.collect { into += it }
        }

    // ---- 桩 ----

    private class FakePhotoRepository(
        private val importResult: ImportResult =
            ImportResult(importedCount = 0, duplicateCount = 0, failedCount = 0),
        private val batchResult: BatchAttachResult? = null,
    ) : PhotoRepository {

        var batchRollId: Long? = null
        var batchPhotoIds: List<Long>? = null

        override fun observeCards(limit: Int): Flow<List<PhotoCard>> = flowOf(emptyList())
        override fun search(query: String): Flow<List<PhotoSearchHit>> = flowOf(emptyList())
        override fun observeVisibleCount(): Flow<Int> = flowOf(0)
        override fun observeDetail(photoId: Long): Flow<PhotoDetail?> = flowOf(null)
        override fun observeUnassignedPhotos(): Flow<List<PhotoChoice>> = flowOf(emptyList())

        override suspend fun importPhotos(uris: List<String>): ImportResult = importResult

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
            batchPhotoIds = photoIds
            return batchResult ?: BatchAttachResult.Attached(
                assigned = minOf(slots.size, photoIds.size),
                requested = photoIds.size,
                firstFrameNo = slots.first().frameNo,
                lastFrameNo = slots[minOf(slots.size, photoIds.size) - 1].frameNo,
            )
        }
    }

    private class FakeFilmRollRepository : FilmRollRepository {
        override fun observeShotRollCount(): Flow<Int> = flowOf(0)
        override fun observeRolls(): Flow<List<FilmRollSummary>> = flowOf(emptyList())
        override fun observeStockOptions(): Flow<List<FilmStockOption>> = flowOf(emptyList())
        override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> = flowOf(null)
        override fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>> = flowOf(emptyList())
        override suspend fun createRoll(creation: RollCreation): RollPersistResult =
            throw UnsupportedOperationException("本用例不涉及建卷")

        override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption? =
            FrameOption(frameId = 1000L + frameNo, frameNo = frameNo, occupied = false)

        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> = (1..36).toList()

        override suspend fun advanceStatus(rollId: Long, date: Long?): RollAdvanceResult =
            throw UnsupportedOperationException("本用例不涉及状态流转")
    }

    private class FakeCameraRepository : CameraRepository {
        override fun observeActiveDeviceCount(): Flow<Int> = flowOf(0)
        override fun observeActiveDevices(): Flow<List<CameraDevice>> = flowOf(emptyList())
        override suspend fun addDevice(displayName: String): CameraDevice? =
            throw UnsupportedOperationException("本用例不涉及设备")
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val layoutMode: Flow<LayoutMode> = MutableStateFlow(LayoutMode.DEFAULT)
        override suspend fun setLayoutMode(mode: LayoutMode) = Unit
    }
}
