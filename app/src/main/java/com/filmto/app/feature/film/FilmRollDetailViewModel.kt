package com.filmto.app.feature.film

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.model.RollTransition
import com.filmto.app.domain.model.nextTransition
import com.filmto.app.domain.model.nextEmptyFrameAfter
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.usecase.AttachPhotoToFrameUseCase
import com.filmto.app.domain.usecase.ObserveFilmRollDetailUseCase
import com.filmto.app.domain.usecase.ObserveUnassignedPhotosUseCase
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 胶卷详情页的三种状态。
 *
 * [Missing] 是**独立状态**而不是 `Content(null)`：一卷被删掉之后（比如在另一台
 * 设备上、或者刚删完回来），页面要说"这一卷不存在"，而不是把封面画成空白、
 * 帧网格画成 0 格——后者看起来像"这卷刚建好还没拍"。
 */
sealed interface FilmRollDetailUiState {

    data object Loading : FilmRollDetailUiState

    data object Missing : FilmRollDetailUiState

    data class Content(val detail: FilmRollDetail) : FilmRollDetailUiState
}

/**
 * 帧关联选择器的状态（D46）。
 *
 * [Showing.choices] 为 null 表示**还在读库**，空列表才是"真的没有可关联的照片"。
 * 两者必须分开：合并成一个空列表的话，打开面板的第一帧就会闪出「没有可关联的照片」，
 * 而用户明明刚导入过——这种「先否定再纠正」的闪烁比多一个加载态更伤信任。
 */
sealed interface FramePickerUiState {

    data object Hidden : FramePickerUiState

    data class Showing(
        val frameNo: Int,
        val choices: List<PhotoChoice>?,
    ) : FramePickerUiState
}

/**
 * 胶卷详情（D42），D46 起兼任帧关联的写入方。
 *
 * ## 单实例 + `open(rollId)`
 *
 * 与照片详情页同一个模式（D21）：不为每一卷创建独立 ViewModel。
 * `viewModel(key = ...)` 会为每次进入留一个实例，连看五卷就有五个常驻对象。
 *
 * ## 为什么用 `flatMapLatest` 而不是 `combine`
 *
 * 详情是"一个 id 对应一条流"。用 `combine(idFlow, detailFlow)` 在切卷的瞬间
 * 会出现「新 id + 旧详情」的一帧，界面上表现为**先闪一下上一卷的封面**再换过来。
 * `flatMapLatest` 在 id 变化时取消上一条订阅，不会产生这种错配。
 *
 * ## 为什么候选照片不在页面打开时就订阅
 *
 * 「还没归帧的照片」是一条会随导入持续变化的查询，但它只在选择器打开时才有用。
 * 用 `flatMapLatest` 挂在 `pickerFrameNo` 上，面板关着时那条 Room 观察根本不存在；
 * 合并进 `uiState` 则会让详情页每帧都多持有一条无用的表观察。
 */
class FilmRollDetailViewModel(
    private val observeDetail: ObserveFilmRollDetailUseCase,
    private val observeUnassignedPhotos: ObserveUnassignedPhotosUseCase,
    private val attachPhotoToFrame: AttachPhotoToFrameUseCase,
    /**
     * 状态流转的写入口（D47）。
     *
     * **这里直接用仓储而不是包一层 UseCase**：`ARCHITECTURE §3.2` 明确
     * 「简单转发不要建 UseCase」。流转的规则判定（下一步是谁、要不要日期、
     * 日期能不能是未来）已经在 domain 的纯函数 `planRollAdvance` 里，
     * 这里再套一个只做转发的类，除了多一个文件没有任何收益。
     */
    private val rolls: FilmRollRepository,
    /**
     * 状态流的协程作用域。默认 `viewModelScope`；测试注入自己的 `TestScope`。
     * 构造参数默认值里不能引用 this，所以在使用处用 `scope ?: viewModelScope` 兜底。
     */
    private val scope: CoroutineScope? = null,
) : ViewModel() {

    private val effectiveScope get() = scope ?: viewModelScope

    private val rollId = MutableStateFlow<Long?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<FilmRollDetailUiState> = rollId
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(FilmRollDetailUiState.Loading)
            } else {
                observeDetail(id).map { detail ->
                    if (detail == null) FilmRollDetailUiState.Missing
                    else FilmRollDetailUiState.Content(detail)
                }
            }
        }
        .stateIn(
            scope = effectiveScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = FilmRollDetailUiState.Loading,
        )

    /**
     * 候选照片常驻订阅（D58）。
     *
     * ## 为什么不挂在 pickerFrameNo 上
     *
     * 旧实现用 `pickerFrameNo.flatMapLatest { observeUnassignedPhotos() }`：每次挂帧
     * 成功都改 `pickerFrameNo`，于是**整条 Room 观察被取消重订阅**——重查一次库、
     * 先发一条 `choices = null` 让面板闪 loading。连续挂 12 张就是 12 次重查 + 12 次闪屏，
     * 这是「快速选择很卡」的主因。
     *
     * 候选照片是"这一卷还没归帧的图"，与当前停在第几帧无关，本来就该只订阅一次。
     * 挂帧成功后 Room 会自动推新列表（那张图不再满足 `frameId IS NULL`），
     * 列表自己收缩，不需要重建订阅。
     *
     * 用 [SharingStarted.WhileSubscribed] 而不是 Eagerly：详情页没打开时不做无用查询；
     * 打开一次后 5 秒的宽限覆盖旋屏与短暂切走。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val candidatePhotos: StateFlow<List<PhotoChoice>?> = observeUnassignedPhotos()
        .map { it as List<PhotoChoice>? }
        .stateIn(
            scope = effectiveScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null,
        )

    /** 打开中的选择器对应的帧号；null 表示面板关着。 */
    private val pickerFrameNo = MutableStateFlow<Int?>(null)

    /**
     * 面板状态 = 帧号 × 候选列表。
     *
     * 帧号与候选**分开两条流**：连续挂帧只改帧号（面板标题换一行、不闪 loading），
     * 新照片导入只推候选（列表自己多几格），两条路互不重查对方的数据。
     */
    val picker: StateFlow<FramePickerUiState> = pickerFrameNo
        .combine(candidatePhotos) { frameNo, choices ->
            if (frameNo == null) {
                FramePickerUiState.Hidden
            } else {
                FramePickerUiState.Showing(frameNo = frameNo, choices = choices)
            }
        }
        .stateIn(
            scope = effectiveScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = FramePickerUiState.Hidden,
        )

    /**
     * 挂帧**失败**走副作用而不是 UiState：放进状态会在旋屏后重放成
     * 「又提示一次这一帧已被占用」，而那件事已经发生过了（同 D38 的删除结果）。
     *
     * 成功不再发这里：连续挂帧时帧号前进 + 网格出图就是反馈，每挂一张弹一次
     * 会把 36 张变成 36 条排队提示。副作用只留给「用户必须知道为什么没挂上」的失败。
     *
     * 发送方一律用 [MutableSharedFlow.tryEmit]：Snackbar 显示期间消费者暂停收流，
     * 挂起式的 `emit` 撞上满 buffer 会把持锁的协程卡住（详见 [attach] 的 KDoc）。
     */
    private val _effects = MutableSharedFlow<FrameAttachResult>(extraBufferCapacity = 1)
    val effects: SharedFlow<FrameAttachResult> = _effects.asSharedFlow()

    /**
     * 待确认的状态流转（D47）。null 表示没有弹窗。
     *
     * 存 `RollTransition` 而不是「目标状态」：目标由状态机算，界面只负责
     * 「问用户同不同意走这一步」，包括要不要让他选一个日期（[RollTransition.needsDate]）。
     */
    private val _advanceDialog = MutableStateFlow<RollTransition?>(null)
    val advanceDialog: StateFlow<RollTransition?> = _advanceDialog.asStateFlow()

    /**
     * 流转结果同样走副作用（同挂帧）：放进 UiState 会在旋屏后重放成
     * 「又把状态改了一次」或「又提示一次已归档」。
     */
    private val _advanceEffects = MutableSharedFlow<RollAdvanceResult>(extraBufferCapacity = 1)
    val advanceEffects: SharedFlow<RollAdvanceResult> = _advanceEffects.asSharedFlow()

    /** 防重复提交。连点两下时第二次会命中乐观锁并弹「状态刚变了」，而用户没做错任何事。 */
    private val advancing = AtomicBoolean(false)

    /**
     * 防重复点击。用户连点同一张缩略图两下时，第二次请求会在第一次写入之后到达，
     * 于是必然返回 `FrameOccupied` 并弹一句"这一帧已经有照片了"——
     * 而用户压根没做错什么。用原子标志在入口挡掉，不靠结果去纠错。
     *
     * D58 起成功后**不关面板、前进到下一空帧**，所以这里的锁必须以「写入完成 +
     * 帧号已推进」为释放点：先放锁再推进，快速连点的第二下会读到旧帧号、
     * 挂到刚填过的那一帧上，反而制造它本该挡掉的 `FrameOccupied`。
     */
    private val attaching = AtomicBoolean(false)

    fun open(id: Long) {
        rollId.value = id
        // 换卷必须关掉上一次的选择器（同 D39 铁律③「open 与 leave 必须配对」）：
        // 面板里的帧号属于上一卷，留着它会让下一卷出现"关联到不存在的一帧"
        pickerFrameNo.value = null
        // 流转确认框同理：留着它会让「确认送洗」落到刚打开的下一卷上
        _advanceDialog.value = null
    }

    fun openPicker(frameNo: Int) {
        pickerFrameNo.value = frameNo
    }

    fun closePicker() {
        pickerFrameNo.value = null
    }

    /**
     * 把选中的照片挂到当前面板对应的帧上（D58 起支持连续挂帧）。
     *
     * 只接受「面板打开时记下的帧号」，不接受调用方传帧号：面板与帧号同源，
     * 分两处传就有机会对不上，而这一对不上就是照片挂错帧。
     *
     * ## 成功后前进而不是关面板
     *
     * 挂完第 13 帧就自动把面板移到第 14 帧，用户接着点下一张即可；
     * 一直挂到卷尾没有空帧才关。这样"把 12 张扫描图逐帧挂进去"不再需要
     * 12 次「关面板 → 找空帧 → 重新打开 → 等查库」。
     *
     * 下一帧从 [uiState] 的帧列表算：它随 Room 自动更新，刚挂的那张已变成非空，
     * 所以 `nextEmptyFrameAfter` 天然跳过它。失败则留在原地——失败的原因
     * （帧被占 / 照片没了）要让用户看见并在原地重选。
     *
     * ## 为什么成功不再发 Snackbar、失败必须用 tryEmit
     *
     * 真机「连点几张后卡住 3 秒才能继续」的根因不在数据库，在副作用通道：
     * 界面消费 [effects] 时每条都 `showSnackbar`，它**挂起**直到提示消失，期间
     * 不再从流里取数。旧实现在这里用挂起式 `emit`，buffer 只有 1 格——快速连点
     * 到第 3 张时 buffer 满、消费者又忙，`emit` 挂起，于是 `finally` 里的放锁
     * 永远到不了，后续点击全部在入口被吞。等到 Snackbar 显示完（约 3 秒）才解封。
     *
     * 两处一起堵死这个窗口：成功不进副作用通道（帧号前进已经是反馈）；
     * 失败用 [MutableSharedFlow.tryEmit]——buffer 满就丢弃这条提示而不是挂住协程。
     * 连续挂帧时丢掉一两条重复提示，比把整个界面锁死可接受得多。
     */
    fun attach(photoId: Long) {
        val frameNo = pickerFrameNo.value ?: return
        val id = rollId.value ?: return
        if (!attaching.compareAndSet(false, true)) return

        effectiveScope.launch {
            try {
                val result = attachPhotoToFrame(photoId = photoId, rollId = id, frameNo = frameNo)
                when (result) {
                    is FrameAttachResult.Attached -> advanceToNextEmptyFrame(afterFrameNo = frameNo)
                    else -> _effects.tryEmit(result)
                }
            } finally {
                // 帧号推进必须在放锁之前完成，理由见 [attaching] 的 KDoc
                attaching.set(false)
            }
        }
    }

    private fun advanceToNextEmptyFrame(afterFrameNo: Int) {
        val detail = (uiState.value as? FilmRollDetailUiState.Content)?.detail
        val next = detail?.let { nextEmptyFrameAfter(it.frames, afterFrameNo) }
        // detail 还没刷新（Room 异步）时 next 为 null：此时不能关面板，
        // 否则用户挂成功一张、面板却消失了。保留当前帧号，让下一次 Room 推送
        // 更新列表；找不到空帧才是在一个已刷新的 detail 上确认的卷尾。
        if (next != null) {
            pickerFrameNo.value = next
        } else if (detail != null && detail.frames.none { it.frameNo > afterFrameNo && it.photoId == null }) {
            pickerFrameNo.value = null
        }
    }

    /**
     * 请求推进到状态机的下一步（D47）。
     *
     * 状态从 [uiState] 里读而不是由界面传：界面上的按钮是根据它自己那一帧
     * 的 `detail.status` 画的，而用户可能在这一帧之后切到别的应用、
     * 在别处改了这一卷。以 ViewModel 持有的最新值为准，过期的快照最多
     * 让请求落到乐观锁上（得到一个诚实的 `StatusChanged`），而不是写错。
     *
     * 终态（`RETURNED`）返回 null，不弹任何东西——这一态本来就不画按钮。
     */
    fun requestAdvance() {
        val detail = (uiState.value as? FilmRollDetailUiState.Content)?.detail ?: return
        _advanceDialog.value = detail.status.nextTransition()
    }

    fun dismissAdvance() {
        _advanceDialog.value = null
    }

    /**
     * 确认流转。
     *
     * @param date 需要日期的一步由界面从日历里选；前两步传 null。
     *   需要日期却没拿到时不提交，也不关弹窗——让用户补选，而不是把 null
     *   递下去换回一句「请先选日期」。
     */
    fun confirmAdvance(date: Long?) {
        val transition = _advanceDialog.value ?: return
        if (transition.needsDate && date == null) return
        val id = rollId.value ?: return

        // 先关弹窗再提交：结果无论如何都会以 Snackbar 出现，
        // 而弹窗留在屏幕上会让用户以为没点成功、再点一次
        _advanceDialog.value = null

        if (!advancing.compareAndSet(false, true)) return

        effectiveScope.launch {
            try {
                // 不需要日期的一步不把界面上的值传下去：写进哪个日期列都是错的
                val result = rolls.advanceStatus(
                    rollId = id,
                    date = if (transition.needsDate) date else null,
                )
                _advanceEffects.emit(result)
            } finally {
                advancing.set(false)
            }
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                FilmRollDetailViewModel(
                    observeDetail = container.observeFilmRollDetailUseCase,
                    observeUnassignedPhotos = container.observeUnassignedPhotosUseCase,
                    attachPhotoToFrame = container.attachPhotoToFrameUseCase,
                    rolls = container.filmRollRepository,
                )
            }
        }
    }
}
