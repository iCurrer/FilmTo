package com.filmto.app.feature.detail

/**
 * 照片详情页的一次性副作用（事件）。
 *
 * 与 `HomeEffect` 同构：这类"发生即过去"的结果不能放进 UiState——UiState 会随旋屏
 * 重放，用户会看到同一条提示弹两次，或者页面在重建时又执行一次返回。
 */
sealed interface PhotoDetailEffect {

    /** 档案已删除，且没有残留文件。路由层据此返回上一页。 */
    data object Deleted : PhotoDetailEffect

    /**
     * 档案已删除，但用户勾选的「删除原始图片副本」失败。
     *
     * 此时**不**自动返回：记录已经没了，页面已落到「照片已不存在」，
     * 正好是说明"还剩一个文件需要你手动清理"的地方。若同时返回首页，
     * 这条信息就没有任何地方可以显示。
     */
    data object FileCleanupFailed : PhotoDetailEffect

    /** 删除本身失败（数据库异常），档案仍在。页面保持不动，只提示可重试。 */
    data object DeleteFailed : PhotoDetailEffect
}
