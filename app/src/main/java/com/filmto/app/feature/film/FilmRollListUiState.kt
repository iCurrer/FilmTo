package com.filmto.app.feature.film

import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.RollCounts
import com.filmto.app.domain.model.RollListFilter

/**
 * 胶卷库状态（D40 建立，D43 加入筛选与统计）。
 *
 * 空列表仍然是 `Content` 而不是单独的 `Empty`：空态与有内容态共用同一套
 * 「读到了、数据是这些」的语义，页面只需判断 `counts.all == 0`。
 * 但这一个判断**必须用 counts 而不是 rolls**——[Content.rolls] 已经按筛选桶过滤过，
 * 它为空可能只是"这一桶没卷"，不是"一卷都没有"。D43 之前两者是同一个列表，
 * 这个区别不存在；加了筛选之后把它们混用，会出现"已冲洗为空但页面显示还没建过卷"。
 */
sealed interface FilmRollListUiState {

    data object Loading : FilmRollListUiState

    /**
     * @param rolls 已按 [filter] 过滤，顺序沿用数据库（装卷日期倒序，未填按创建时间）。
     * @param counts 三个桶各自的卷数，供筛选条同时显示。
     * @param filter 当前选中的桶。
     */
    data class Content(
        val rolls: List<FilmRollSummary>,
        val counts: RollCounts,
        val filter: RollListFilter,
    ) : FilmRollListUiState

    data object Failed : FilmRollListUiState
}
