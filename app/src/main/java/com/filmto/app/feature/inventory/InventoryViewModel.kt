package com.filmto.app.feature.inventory

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filmto.app.R
import com.filmto.app.core.di.AppContainer
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.InventoryQuantity
import com.filmto.app.domain.model.InventorySaveResult
import com.filmto.app.domain.model.PresetFilmStocks
import com.filmto.app.domain.model.mergeFilmStocks
import com.filmto.app.domain.model.stockIdentityKey
import com.filmto.app.domain.repository.InventoryRepository
import com.filmto.app.domain.usecase.ObserveFilmStocksUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 库存页的一行（D55）：型号资料 + 那个唯一的数量。
 *
 * @param stockId 已登记过的型号行 id。null 表示「预置型号还没入过库」——
 *   这时只有 [option] 可用，盘点无从谈起，只能做第一次入库。
 */
data class InventoryRowUi(
    val option: FilmStockOption,
    val stockId: Long?,
    val remaining: Int?,
    val usedRollCount: Int,
) {
    val displayName: String get() = option.displayName
    val isLow: Boolean get() = remaining != null && remaining <= LOW_STOCK_THRESHOLD

    private companion object {
        const val LOW_STOCK_THRESHOLD = 2
    }
}

/**
 * 库存页状态持有者（D55/D56）。
 *
 * ## 列表 = 预置 + 自建的型号全集，数量左连接
 *
 * 库存的登记对象是"型号"，而型号在用户买胶卷之前就存在（预置库）。
 * 只列已登记的行会让第一次进这页的人面对一个空页面，找不到"从哪登记"；
 * 把型号全集列出来、未登记的标灰，本身就是一张"你可能想记一笔"的清单。
 *
 * 已登记的排在前面：这一页的主要用途是看"还剩几卷"，不是浏览型号库。
 */
class InventoryViewModel(
    private val inventory: InventoryRepository,
    observeStocks: ObserveFilmStocksUseCase,
) : ViewModel() {

    /**
     * 型号全集（预置 + 自建）→ 剩余量左连接。
     *
     * 对齐键一律走 `stockIdentityKey`（D55 的教训）：预置型号的 `key` 是常量 slug，
     * 与数据库行唯一共同的标识就是品牌 + 型号，两边各拼一次就等着静默失联。
     */
    val rows: StateFlow<List<InventoryRowUi>> = combine(
        observeStocks(),
        inventory.observeStocks(),
    ) { options, stocks ->
        val byKey = stocks.associateBy { stockIdentityKey(it.brand, it.model) }
        mergeFilmStocks(presets = PresetFilmStocks.all, customs = options)
            .map { option ->
                val hit = byKey[stockIdentityKey(option.brand, option.model)]
                InventoryRowUi(
                    option = option,
                    stockId = hit?.stockId,
                    remaining = hit?.remaining,
                    usedRollCount = hit?.usedRollCount ?: 0,
                )
            }
            .sortedWith(
                compareBy<InventoryRowUi> { it.remaining == null }
                    .thenBy { it.displayName.lowercase() },
            )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
    )

    private val _effects = Channel<InventoryEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    /** 入库累加（D55）：数量加到现有剩余上，预置型号第一次入库时才落库。 */
    fun purchase(option: FilmStockOption, quantityText: String) {
        val quantity = InventoryQuantity.purchase(quantityText)
        if (quantity == null) {
            _effects.trySend(InventoryEffect.Invalid)
            return
        }
        viewModelScope.launch {
            _effects.send(saveEffect(inventory.purchase(option, quantity)))
        }
    }

    /** 盘点校正：直接设成这个数，变化量可正可负。 */
    fun correct(stockId: Long, quantityText: String) {
        val quantity = InventoryQuantity.remaining(quantityText)
        if (quantity == null) {
            _effects.trySend(InventoryEffect.Invalid)
            return
        }
        viewModelScope.launch {
            _effects.send(saveEffect(inventory.setRemaining(stockId, quantity)))
        }
    }

    private fun saveEffect(result: InventorySaveResult): InventoryEffect = when (result) {
        InventorySaveResult.Saved -> InventoryEffect.Saved
        InventorySaveResult.Invalid -> InventoryEffect.Invalid
        InventorySaveResult.NotFound -> InventoryEffect.SaveFailed
        InventorySaveResult.Failed -> InventoryEffect.SaveFailed
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                InventoryViewModel(
                    inventory = container.inventoryRepository,
                    observeStocks = container.observeFilmStocksUseCase,
                )
            }
        }
    }
}

/** 一次性副作用：保存结果只报一次，不进状态（旋屏不该重播）。 */
sealed interface InventoryEffect {
    data object Saved : InventoryEffect
    data object Invalid : InventoryEffect
    data object SaveFailed : InventoryEffect
}

@StringRes
fun InventoryEffect.messageRes(): Int = when (this) {
    InventoryEffect.Saved -> R.string.inventory_saved
    InventoryEffect.Invalid -> R.string.inventory_invalid
    InventoryEffect.SaveFailed -> R.string.inventory_save_failed
}
