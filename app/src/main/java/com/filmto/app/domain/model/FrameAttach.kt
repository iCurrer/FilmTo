package com.filmto.app.domain.model

/**
 * 帧关联选择器的一张候选照片（D46）。
 *
 * 「候选」的定义只有一个：**还没有归帧**（`frameId` 为空）。已经挂着帧的照片
 * 不出现在这里——否则用户在胶卷详情页点两下就能把另一卷的照片抽走，
 * 而那一页不会留下任何"照片被搬走了"的痕迹。换帧属于照片自己的档案编辑。
 *
 * @param thumbnailPath 缩略图**绝对路径**，可直接交给 `File` / 图片加载器。
 *   数据库存的是相对路径，拼接在 Repository 完成（D46 / `absoluteMediaPath`）。
 */
data class PhotoChoice(
    val id: Long,
    val thumbnailPath: String,
    val width: Int,
    val height: Int,
    /** 拍摄时间，可空。为空时选择器不做日期分组，只按导入顺序排。 */
    val shotAt: Long?,
)

/**
 * 把一张照片挂到某一帧的结果（D46）。
 *
 * 分五种而不是返回 `Boolean`：每种情况下用户的下一步完全不同——
 * 成功要关掉选择器并看到那一格出现图；帧已被占用要重读网格而不是假装成功；
 * 照片不存在要提示重进；帧不存在说明这一卷的数据坏了，得说清而不是静默。
 * 压成一个布尔值，页面只能弹一句"关联失败"。
 */
sealed interface FrameAttachResult {

    /** 已挂上，且已成为这一帧的主版本。[frameNo] 用于给用户一个明确的落点。 */
    data class Attached(val frameNo: Int) : FrameAttachResult

    /** 这一卷里没有这个帧号。正常情况下不会发生，出现即说明界面与库不同步。 */
    data object FrameMissing : FrameAttachResult

    /**
     * 这一帧在选中之后、写入之前被别人占了（另一个入口 / 并发导入）。
     *
     * 允许"后到者变成副版本"是更省事的写法，但副版本在首页与帧网格里都不显示
     * （两处都只取主版本），等于照片被挂进了一个看得见帧、看不见图的地方。
     * 所以这里选择拒绝：让用户重新看一眼这一帧现在是什么，再决定怎么处理。
     */
    data object FrameOccupied : FrameAttachResult

    /** 照片在选中之后被删掉了。 */
    data object PhotoMissing : FrameAttachResult

    /** 写库失败（磁盘满、约束冲突等）。与上面几种分开：这是可以重试的。 */
    data object Failed : FrameAttachResult
}
