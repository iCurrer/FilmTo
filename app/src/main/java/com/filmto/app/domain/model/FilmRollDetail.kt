package com.filmto.app.domain.model

/**
 * 胶卷详情页的展示模型（D42）。
 *
 * 帧列表与档案信息在同一个模型里，因为它们在界面上是**同一件事的两面**：
 * 「这卷拍了多少」由帧算出来，而帧本身要画成网格。分成两个 UiState 会让
 * "照片数"和"网格里有几张图"来自两条不同的流，导入过程中会出现"写着 12 张、
 * 网格里只有 11 格有图"的一帧窗口。
 *
 * @param cover 封面标识。null 表示这卷的型号没有封面（用户自定义型号），界面画占位。
 * @param cameraName 相机显示名。null 表示建卷时没选相机，**不是**数据缺失——
 *   用户被允许跳过这一项（需求：允许暂时为空）。
 * @param frames 整卷的帧，按帧号升序，长度等于 [nominalFrames]（建卷时一次生成）。
 * @param sentAt 送洗日期（D47）。只在「送洗」那一步写入，`SHOT` 及之前恒为 null。
 * @param returnedAt 取回日期（D47）。与 [developedAt] 是两个含义：`developedAt` 可能来自
 *   建卷时的补录（用户只记得洗好的日期），而 `returnedAt` 只由「取回」那一步写入。
 */
data class FilmRollDetail(
    val id: Long,
    val brand: String,
    val model: String,
    val iso: Int,
    val format: String,
    val filmType: FilmType,
    val cover: FilmCover?,
    val status: RollStatus,
    val nominalFrames: Int,
    val loadedAt: Long?,
    val sentAt: Long?,
    val developedAt: Long?,
    val returnedAt: Long?,
    val note: String?,
    val cameraName: String?,
    val photoCount: Int,
    val frames: List<FrameCell>,
) {

    val displayName: String get() = filmDisplayName(brand, model) ?: model

    /** 有照片的帧数。"12 / 36"里的 12 用这个而不是 [photoCount]：一帧多扫描版本时两者不等。 */
    val shotFrameCount: Int get() = frames.count { it.photoId != null }
}

/**
 * 帧网格的一格。
 *
 * [photoId] 为 null 是**正常状态**：用户很少拍满整卷，空格必须画出来。
 * [thumbnailPath] 可能为 null 而 [photoId] 非空——照片文件被外部清理掉的情况
 * 在真机上一定会遇到，那时画占位底色，不要让整格消失。
 *
 * [thumbnailPath] 是**绝对路径**（D46），可直接交给 `File` / 图片加载器。
 * 数据库里存的是相对路径，转换在 Repository 里做一次；界面不许自己拼（R2），
 * 也不许假设它已经是绝对路径以外的任何形式。
 */
data class FrameCell(
    val frameNo: Int,
    val photoId: Long?,
    val thumbnailPath: String?,
)

/**
 * 连续挂帧时，当前帧之后的**下一格空帧**（D58）。
 *
 * ## 为什么只往后找，不回头
 *
 * 用户从一个空帧开始挑照片，语义是「从这一格往后依次填」。回到前面已经跳过的
 * 空帧会让面板跳回用户视线上方，他以为刚才点错了。填到卷尾就关面板——
 * 前面剩下的空帧是用户主动跳过的，留给他自己回头点。
 *
 * ## 为什么用 photoId 判空而不是 thumbnailPath
 *
 * 照片文件可能被外部清理，`thumbnailPath` 为 null 但 `photoId` 非空——那一格
 * **已经有照片**，只是图丢了。按缩略图判空会把照片挂到一格已有照片的位置，
 * 在事务里撞上 `FrameOccupied`，用户看到一次莫名其妙的失败。
 *
 * @param frames 本卷的帧，帧号通常升序；这里不依赖顺序，直接取最小的大于 [afterFrameNo] 的空号。
 * @return null 表示后面没有空帧——调用方据此关闭选择器。
 */
fun nextEmptyFrameAfter(frames: List<FrameCell>, afterFrameNo: Int): Int? =
    frames
        .filter { it.frameNo > afterFrameNo && it.photoId == null }
        .minByOrNull { it.frameNo }
        ?.frameNo
