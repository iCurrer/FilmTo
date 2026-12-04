package com.filmto.app.domain.model

/**
 * 相机设备的最小型（D42）。
 *
 * 只有 id 与显示名：建卷页的相机选择器只需要"这是哪台机器"，不需要品牌型号卡口。
 * 实体里有更多列（`format` / `note` / `imagePath`），等设备库页面（F3）真正需要时
 * 再往上抬字段——把九个字段全搬进 domain，换来的是选择器里八列没人读。
 *
 * [displayName] 必填（实体层约束）：用户可能只写"爸爸的 FM2"，不强制填品牌型号。
 */
data class CameraDevice(
    val id: Long,
    val displayName: String,
)
