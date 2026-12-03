package com.filmto.app.feature.gallery

/**
 * 图库页的完整可见状态。
 *
 * 约定：
 * 1. 一个页面只有一个 UiState，用 sealed interface 表达互斥状态，禁止并存的多个 Boolean 标志；
 * 2. UiState 必须不可变（data class / data object），由 ViewModel 单向产出；
 * 3. 不携带文案字面量：文案属于 UI 资源，由 Screen 通过 `stringResource` 解析；
 * 4. 不持有 Context、ViewModel 或任何 Android 视图对象。
 */
sealed interface GalleryUiState {

    /** 首帧或重新装载中。 */
    data object Loading : GalleryUiState

    /**
     * 暂无内容。
     * 当前阶段表示「基线已建立、业务未接入」，策划书定稿后由真实数据替换此分支。
     */
    data object Empty : GalleryUiState
}
