package com.filmto.app.feature.film

import com.filmto.app.domain.model.FilmRollSummary

/**
 * 胶卷列表页状态（D40）。
 *
 * 空列表用 `Content(emptyList())` 而不是单独的 `Empty`：空态与有内容态共用同一套
 * 「读到了、数据是这些」的语义，多一个状态就多一处 `when` 分支要处理，
 * 而页面只需要判断 `rolls.isEmpty()`。
 */
sealed interface FilmRollListUiState {

    data object Loading : FilmRollListUiState

    /** @param rolls 按装卷日期倒序，未填日期的按创建时间。 */
    data class Content(val rolls: List<FilmRollSummary>) : FilmRollListUiState

    data object Failed : FilmRollListUiState
}
