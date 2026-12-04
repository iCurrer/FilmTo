package com.filmto.app.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.repository.PhotoRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

/**
 * 搜索页状态持有者（D49）。
 *
 * ## 输入与查询是两件事
 *
 * `query` 只改输入框，`submit()` 才触发查询。搜索框每敲一个字就查库，
 * 等于把 `LIKE` 全表扫描绑到键盘事件上——输入「上海外滩」会扫五遍，
 * 前四遍的结果用户根本来不及看，而且每次都触发一次 `hazeSource` 级别的整屏重组。
 *
 * ## 为什么用 `flatMapLatest` 而不是每次 `submit` 起一个 `launch`
 *
 * 用户可能在第一次查询还没返回时改了词再搜。`launch` 会让两次查询的结果
 * 竞争写入同一个状态字段，慢的那次后到就会把新的结果覆盖成旧词的结果。
 * `flatMapLatest` 在提交新词时取消上一次订阅，**谁都不会写进过期的结果**。
 *
 * @param photos 只依赖仓储而不套 UseCase：`ARCHITECTURE §3.2` 禁止纯转发的 UseCase，
 *   而"搜哪个仓储、空词怎么处理"是这一页自己的取数规则。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoSearchViewModel(
    private val photos: PhotoRepository,
    /**
     * 输入节流窗口。
     *
     * 为什么不用 Runner 那一套（`TestDispatcher` + `Dispatchers.setMain`）：
     * `viewModelScope` 用的调度器由 Android 运行时提供，在纯 JVM 单测里不是虚拟时间，
     * 而 `setMain` 需要一个能替换全局 Main 的闸门（这意味着引入 `Dispatchers.setMain`，
     * 并且所有测试都要记得 `resetMain`）。把窗口作为构造参数，测试直接给 0 即可——
     * 生产值写在 [SUBMIT_DEBOUNCE_MS] 一处，行为差异只有一个数字。
     *
     * **调用方不得在生产代码里改这个值**：0 会让每次输入都查库（节流完全失效）。
     */
    private val debounceMillis: Long = SUBMIT_DEBOUNCE_MS,
    /**
     * 状态流的协程作用域。默认 `viewModelScope`；测试注入自己的 `TestScope`
     * 才能在虚拟时间里验证节流（`viewModelScope` 在纯 JVM 里是真实线程池，
     * `runTest` 推不动它，等待就变成真的睡觉）。
     */
    private val scope: CoroutineScope? = null,
    /** 查询所在调度器。测试注入测试调度器，生产用默认 IO。 */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    /** 输入框内容。与"已提交的词"分开，见类注释。 */
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    /** 已提交的关键词。空串表示还没搜过（对应 [PhotoSearchUiState.Idle]）。 */
    private val submitted = MutableStateFlow("")

    val uiState: StateFlow<PhotoSearchUiState> = submitted
        // 输入节流：用户连续敲字时，只有停顿 [SUBMIT_DEBOUNCE_MS] 之后的那次才真正查库。
        // 没有它，每敲一个字就是一次 LIKE 全表扫描 + 一屏重组；有它，输入「上海外滩」
        // 只查一次。`submit()`（键盘搜索键）也要过这一道——用同一个节流而不是两条路径，
        // 否则"点键盘"与"等停顿"会给出两种不同的结果时序
        .debounce(debounceMillis)
        .flatMapLatest { term -> stateFor(term) }
        .stateIn(
            // null → 用 viewModelScope：构造参数默认值里不能引用 this，
            // 所以在使用处兜底
            scope = scope ?: viewModelScope,
            // 旋转屏幕时保留上一次结果：Eagerly 会让离开页面的瞬间还继续查询，
            // WhileSubscribed(0) 会让旋屏期间重新扫一次库，两种都不划算
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PhotoSearchUiState.Idle(""),
        )

    fun onQueryChange(value: String) {
        _query.value = value
        // 清空输入框就回到"还没搜"：保留上一次结果会让用户以为清空没生效
        if (value.isBlank()) submitted.value = ""
    }

    fun submit() {
        val term = _query.value.trim()
        submitted.value = term
    }

    fun clear() {
        _query.value = ""
        submitted.value = ""
    }

    /**
     * 一个关键词对应的状态流。
     *
     * 空词**不发查询**：交出去会变成 `LIKE '%%'`，把全库当成命中返回，
     * 界面看起来就是"搜索没反应"。这一条在仓储层也守着，两处都删掉才会漏。
     */
    private fun stateFor(term: String): Flow<PhotoSearchUiState> {
        if (term.isBlank()) return flowOf(PhotoSearchUiState.Idle(term))

        return photos.search(term)
            // 查询落在 IO：`LIKE` 是全表扫描，放在主线程上会掉帧
            .flowOn(ioDispatcher)
            .map<List<PhotoSearchHit>, PhotoSearchUiState> { hits ->
                if (hits.isEmpty()) {
                    PhotoSearchUiState.Empty(term)
                } else {
                    PhotoSearchUiState.Results(
                        query = term,
                        hits = hits,
                        // 命中上限 = 仓储上限时视为截断。仓储若将来减小上限，
                        // 这里同步改一个常量即可（两处显式耦合，见 SEARCH_RESULT_LIMIT 注释）
                        capped = hits.size >= SEARCH_RESULT_LIMIT,
                    )
                }
            }
            // 先给 Searching 再给结果：没有它，慢查询期间界面停在 Idle 的"输入关键词"提示，
            // 用户会以为点了搜索没反应
            .onStart { emit(PhotoSearchUiState.Searching(term)) }
            .catch { emit(PhotoSearchUiState.Failed(term)) }
    }

    companion object {
        /**
         * 输入节流窗口。
         *
         * 200ms 是"打字停顿"的下限经验值：低于 150ms 时快速输入仍会逐字触发，
         * 高于 300ms 会让人感觉"点了搜索没反应"。只有键盘搜索键有额外延迟——
         * 那是用户显式提交，多等 200ms 是可接受的代价。
         */
        const val SUBMIT_DEBOUNCE_MS = 200L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { PhotoSearchViewModel(photos = container.photoRepository) }
        }
    }
}
