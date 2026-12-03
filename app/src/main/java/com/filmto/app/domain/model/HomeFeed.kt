package com.filmto.app.domain.model

/** 首页统计条的三项数字（DESIGN_BASELINE §10）。 */
data class HomeSummary(
    val shotRollCount: Int,
    val photoCount: Int,
    val cameraCount: Int,
) {
    companion object {
        /** 空库状态下的取值：显示 0 而不是隐藏整项。 */
        val Zero = HomeSummary(shotRollCount = 0, photoCount = 0, cameraCount = 0)
    }
}

/** 首页一次完整渲染所需的数据：统计条 + 卡片列表。 */
data class HomeFeed(
    val summary: HomeSummary,
    val cards: List<PhotoCard>,
)
