package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.PresetFilmStocks
import com.filmto.app.domain.model.mergeFilmStocks
import com.filmto.app.domain.repository.FilmRollRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 型号选择器的数据源（D42）：预置库 + 用户自建过的型号，合并去重。
 *
 * 合并放在 domain 而不是 UI：这是"型号库由哪些部分组成"的业务定义，
 * 不是某个页面的排版。选择器、将来的型号库页面、搜索都要用同一份列表，
 * 各自合并一次迟早会出现"选择器里能搜到、型号库页面里没有"。
 */
class ObserveFilmStocksUseCase(
    private val rolls: FilmRollRepository,
) {

    operator fun invoke(): Flow<List<FilmStockOption>> =
        rolls.observeStockOptions().map { customs ->
            mergeFilmStocks(presets = PresetFilmStocks.all, customs = customs)
        }
}
