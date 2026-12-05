package com.filmto.app.feature.film

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.core.time.CalendarDate
import com.filmto.app.domain.model.CameraDevice
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.PresetFilmStocks
import com.filmto.app.domain.model.RollCreationResult
import com.filmto.app.domain.model.stockIdentityKey
import com.filmto.app.domain.repository.CameraRepository
import com.filmto.app.domain.repository.InventoryRepository
import com.filmto.app.domain.usecase.AttachPhotosToRollUseCase
import com.filmto.app.domain.usecase.CreateFilmRollUseCase
import com.filmto.app.domain.usecase.ObserveFilmStocksUseCase
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 建卷页的状态持有者（D40，D42 改为「选型号驱动」）。
 *
 * ## 为什么表单直接用 `MutableStateFlow` 而不是 sealed UiState
 *
 * 这一页只有"在填"一种状态（没有 Loading / NotFound），表单本身就是全部状态。
 * 套一层 `data object Editing` 只会让每次输入都多一次 `as?` 强转。
 * 型号列表与相机列表各自一条 `StateFlow`——它们只在打开选择器时被读，
 * 塞进同一个 UiState 会让每次敲备注都重算两个列表的 equals。
 *
 * ## 默认值里的"今天"为什么在这里注入
 *
 * `RollCreateForm` 是 data class，默认值不能读时钟：那样每次 `copy()` 都会
 * 偷偷把日期变成"现在"，用户选了 11 月 20 日、接着去改张数，日期就跳回今天。
 * 所以 clocks 只在建表单与 `leave()` 两处调用，其余时刻表单里的日期值一直是
 * 用户选的那个。
 *
 * ## 离开必须 reset
 *
 * 建卷页的 ViewModel 是单实例（D21 的理由：`viewModel(key=...)` 会为每次进入
 * 留下一个实例），所以第二次进来会看到上次填了一半的表单。`leave()` 负责清空，
 * 与编辑页的 `open`/`leave` 配对是同一类问题。
 */
class RollCreateViewModel(
    private val createRoll: CreateFilmRollUseCase,
    observeStocks: ObserveFilmStocksUseCase,
    private val cameras: CameraRepository,
    private val inventory: InventoryRepository,
    private val attachPhotosToRoll: AttachPhotosToRollUseCase,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    /**
     * 导入后归卷要随建卷落位的那批照片 id（D56）。
     *
     * 放在 ViewModel 而不是 `SavedStateHandle`：进程被杀重建时，
     * 用户面对的是"要不要重新填这张表"，不是"上次那 36 张扫描图还没归卷"。
     */
    private var pendingAssignPhotoIds: List<Long> = emptyList()

    private val _form = MutableStateFlow(initialForm())
    val form: StateFlow<RollCreateForm> = _form.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)

    /** 提交中。界面据此禁用「创建」并换进度圈，避免连点建出两卷。 */
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    /**
     * 型号选择器的数据：预置库 + 用户自建过的。
     *
     * 初值给 [PresetFilmStocks.all] 而不是空表：第一帧就画出 10 条，
     * 用户点开选择器不会看到一闪而过的空列表。
     */
    val stocks: StateFlow<List<FilmStockOption>> = observeStocks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = PresetFilmStocks.all,
        )

    /** 可选用的相机。空表是**正常状态**：用户可能一台都还没登记。 */
    val cameraDevices: StateFlow<List<CameraDevice>> = cameras.observeActiveDevices()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList(),
        )

    /**
     * 型号 key → 剩余库存（D55）。
     *
     * 键与 `FilmStockOption.key` 对齐（均为 `brand|model` 小写），因为库存行可能来自
     * 预置型号，而预置型号在数据库里没有"稳定 id"——用品牌型号拼才是唯一共同的键。
     *
     * **读取失败一律当"没有库存"**：这只是一句提示，让整页在选择器上崩掉或卡在
     * 载入态是不划算的。`catch` 发一个空表，用户最多看不到「剩 N 卷」。
     */
    val inventoryRemaining: StateFlow<Map<String, Int>> = inventory
        .observeStocks()
        .map { list ->
            list.mapNotNull { stock ->
                stock.remaining?.let { stockIdentityKey(stock.brand, stock.model) to it }
            }.toMap()
        }
        .catch { error ->
            Log.w(TAG, "读取库存失败，按无库存处理", error)
            emit(emptyMap())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyMap(),
        )

    private val _effects = MutableSharedFlow<RollCreateEffect>(extraBufferCapacity = 1)
    val effects: SharedFlow<RollCreateEffect> = _effects.asSharedFlow()

    /** 选中型号。ISO / 类型 / 画幅 / 默认张数一次带入，张数重置为该型号标称值。 */
    fun onStockSelected(option: FilmStockOption) = update { it.withStock(option) }

    /**
     * 张数加减一。
     *
     * 边界夹取在 `framesStepped` 里，这里不重复判断——界面传什么都只会得到 1–120。
     */
    fun onFramesStep(delta: Int) = update { it.framesStepped(delta) }

    fun onCameraSelected(deviceId: Long?) = update { it.copy(cameraId = deviceId) }

    fun onLoadedAtChange(value: Long?) = update { it.copy(loadedAt = value) }

    fun onDevelopedAtChange(value: Long?) = update { it.copy(developedAt = value) }

    fun onNoteChange(value: String) = update { it.copy(note = value) }

    /**
     * 快速添加一台相机并立即选中它。
     *
     * 建卷页是用户第一次有机会登记相机的地方（设备库页面还没做），
     * 所以"选不到就现场加一台"必须是同一步动作——让他跳出去建完再回来，
     * 这一卷就先建不成了。
     *
     * 空名由仓库拒绝（返回 null），这里直接返回，界面保持原样。
     */
    fun addCamera(displayName: String) {
        val name = displayName.trim()
        if (name.isEmpty()) return
        viewModelScope.launch {
            try {
                val device = cameras.addDevice(name) ?: return@launch
                update { it.copy(cameraId = device.id) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "添加相机失败", error)
                _effects.emit(RollCreateEffect.Failed)
            }
        }
    }

    /** 离开页面时清空。不清的话下次进来会看到上一卷的残留输入。 */
    fun leave() {
        _form.value = initialForm()
        pendingAssignPhotoIds = emptyList()
    }

    /**
     * 导入后归卷的「新建一卷」路径（D56）：建完自动把这批照片排进新卷。
     *
     * 只在建卷**成功后**才落位：校验失败时用户还要回来改表单，
     * 这批照片必须原封不动地留着，不能被一次失败的提交消耗掉。
     */
    fun setPendingAssign(photoIds: List<Long>) {
        pendingAssignPhotoIds = photoIds
    }

    /**
     * 提交。
     *
     * 归一化与校验全在 `CreateFilmRollUseCase`，这里只搬运与分发——
     * 页面不重复实现"空串算不算填了""ISO 超没超范围"这类规则。
     */
    fun submit() {
        if (_isSubmitting.value) return
        val current = _form.value

        viewModelScope.launch {
            _isSubmitting.value = true
            try {
                when (val result = createRoll(current.toDraft())) {
                    is RollCreationResult.Created -> {
                        // 建完顺手归卷（D56）：只在真的带了照片时才走这一步
                        val assignResult = pendingAssignPhotoIds
                            .takeIf { it.isNotEmpty() }
                            ?.let { ids ->
                                val outcome = attachPhotosToRoll(ids, result.rollId)
                                pendingAssignPhotoIds = emptyList()
                                outcome
                            }
                        _effects.emit(
                            RollCreateEffect.Created(
                                rollId = result.rollId,
                                frameCount = result.frameCount,
                                reusedStock = result.reusedStock,
                                assignResult = assignResult,
                            ),
                        )
                    }

                    is RollCreationResult.Invalid ->
                        _effects.emit(RollCreateEffect.Invalid(result.error))

                    is RollCreationResult.StockConflict -> _effects.emit(
                        RollCreateEffect.StockConflict(
                            modelName = current.stock?.displayName.orEmpty(),
                            existingIso = result.existingIso,
                            existingFormat = result.existingFormat,
                        ),
                    )

                    RollCreationResult.Failed -> _effects.emit(RollCreateEffect.Failed)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // UseCase 已经把写库异常收成 Failed，走到这里说明是 ViewModel 自身的问题
                Log.e(TAG, "建卷失败", error)
                _effects.emit(RollCreateEffect.Failed)
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    private fun initialForm(): RollCreateForm = RollCreateForm(
        stock = PresetFilmStocks.default,
        frames = PresetFilmStocks.default.defaultFrameCount,
        // 装卷日期默认今天（需求 §4）。上界与校验一致取"今天零点"而不是此刻。
        loadedAt = CalendarDate.todayStart(zone, now()),
    )

    private inline fun update(transform: (RollCreateForm) -> RollCreateForm) {
        _form.value = transform(_form.value)
    }

    companion object {
        private const val TAG = "RollCreateViewModel"

        /** 列表流停订阅后保留 5 秒：旋屏会短暂销毁重组，重新订阅时不必再查一次库。 */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                RollCreateViewModel(
                    createRoll = container.createFilmRollUseCase,
                    observeStocks = container.observeFilmStocksUseCase,
                    cameras = container.cameraRepository,
                    inventory = container.inventoryRepository,
                    attachPhotosToRoll = container.attachPhotosToRollUseCase,
                )
            }
        }
    }
}
