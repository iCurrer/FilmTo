package com.filmto.app.domain.model

/**
 * 照片详情页的展示模型（PRD F1 / F1.1「点击进照片详情」）。
 *
 * 与 [PhotoCard] 的分工：卡片只要 5 个能画在图片上的字段，详情页要**整条追溯链**——
 * 照片 → 胶卷 → 型号 → 设备 → 帧参数。所以这里显式带上胶卷与帧的字段，
 * 而不是留一个 `photoId` 让 UI 再去查三次（那会把三次取数的时序问题丢给界面）。
 *
 * 所有可空字段都对应「用户可以不填」：`shotAt` / `locationText` / `aperture` 等。
 * 约定：**值为 null 时界面整行不渲染**，不显示 `--`、不显示空占位（PRD F1）。
 */
data class PhotoDetail(
    val id: Long,
    /** 原图的绝对路径（私有目录副本，D12）。空串表示资产记录里没有路径。 */
    val imagePath: String,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    /** MIME 类型，如 `image/jpeg`。 */
    val mimeType: String,
    val title: String?,
    val note: String?,
    val shotAt: Long?,
    /** 冲洗（取回）日期。胶片链路特有字段，数字拍摄没有这个概念。 */
    val developedAt: Long?,
    val locationText: String?,
    val frameNo: Int?,
    /** 形如 `Kodak Portra 400`；无胶卷关联时为 null。 */
    val filmStockLabel: String?,
    /** 画幅，如 `135` / `120`。来自型号资料。 */
    val filmFormat: String?,
    val filmIso: Int?,
    /** 胶卷 id。非空表示这张照片已挂到某一卷上——追溯链中段是否成立看这个字段。 */
    val rollId: Long?,
    val rollStatus: RollStatus?,
    /** 设备展示名（`displayName`），不是品牌型号拼接：用户可能只写「爸爸的 FM2」。 */
    val cameraName: String?,
    // ---- 帧级曝光参数。存的是带单位的文本（DATA_MODEL §3），UI 原样显示不解析 ----
    val aperture: String?,
    val shutter: String?,
    val exposureComp: String?,
) {

    /**
     * 真实宽高比，**不做夹取**。
     *
     * 卡片要夹到 `0.6..1.6` 是为了保住文字叠层与瀑布流节奏；详情页正好相反——
     * 用户来这里是看这张照片长什么样的，全景图被夹成 8:5 就等于给照片加了个假裁切。
     */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            width.toFloat() / height.toFloat()
        } else {
            DEFAULT_ASPECT_RATIO
        }

    private companion object {
        const val DEFAULT_ASPECT_RATIO = 3f / 4f
    }
}
