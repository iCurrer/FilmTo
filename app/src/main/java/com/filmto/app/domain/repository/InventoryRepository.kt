package com.filmto.app.domain.repository

import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.InventorySaveResult
import com.filmto.app.domain.model.InventoryStock
import kotlinx.coroutines.flow.Flow

/**
 * 最简库存契约（D55）：型号资料与数量分离，但用户不接触批次。
 *
 * 所有数量变化都必须同时写 `stock_movements`；建卷自动扣减不经过这个接口，
 * 因为它必须与"建型号、建卷、建帧"共享 `OfflineFilmRollRepository` 的同一个事务。
 */
interface InventoryRepository {

    /** 已落库型号的剩余量与累计建卷数。剩余量为 null 表示尚未登记库存。 */
    fun observeStocks(): Flow<List<InventoryStock>>

    /** 入库若干卷。预置型号第一次入库时才按需落库，规则与建卷一致。 */
    suspend fun purchase(stock: FilmStockOption, quantity: Int): InventorySaveResult

    /** 盘点校正到指定剩余量；变化量可正可负，零变化不产生假流水。 */
    suspend fun setRemaining(stockId: Long, quantity: Int): InventorySaveResult
}
