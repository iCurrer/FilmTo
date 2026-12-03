package com.filmto.app.feature.detail

import com.filmto.app.domain.model.PhotoDetail

/**
 * 照片详情页的可见状态。
 *
 * 四态是**互斥**的，所以用 sealed interface 而不是几个布尔标志（同 `HomeUiState`）：
 * `NotFound` 与 `Failed` 必须分开——前者是"这条档案没了"，用户只能返回；
 * 后者是"读不出来"，重试有意义。合成一个"出错了"会让用户对着已删除的照片一直点重试。
 */
sealed interface PhotoDetailUiState {

    data object Loading : PhotoDetailUiState

    data class Content(val detail: PhotoDetail) : PhotoDetailUiState

    /** 档案已不存在（被删除，或路由带了一个失效的 id）。**不是错误**，不提供重试。 */
    data object NotFound : PhotoDetailUiState

    /** 读取失败（数据库异常）。提供重试。 */
    data object Failed : PhotoDetailUiState
}
