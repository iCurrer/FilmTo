package com.filmto.app.domain.model

/**
 * 照片详情页底部的同卷帧条（D61）。
 *
 * ## 只保留有照片的帧
 *
 * 帧条的目的是「从这一张翻到同卷的下一张」。空帧点下去会进入挂帧流程，
 * 与「翻卷」是两件事；把它画进条里，用户会以为那一格也能翻。空帧仍然在
 * 胶卷详情页的网格里可见，那里才是它的入口。
 *
 * ## 为什么按 photoId 找当前帧，而不是 frameNo
 *
 * 一帧可以挂多个扫描版本，详情页只展示主版本；`frameNo` 相同不代表
 * `photoId` 相同。用 `photoId` 匹配才能保证高亮的那一格就是当前这张。
 *
 * ## 少于两张就返回 null
 *
 * 只有一张照片时条上没有可切换的目标，画出来只是一条装饰，还会占掉
 * 图片区的高度。调用方据此整条不渲染。
 */
data class Filmstrip(
    val frames: List<FrameCell>,
    val selectedIndex: Int,
) {

    val selected: FrameCell get() = frames[selectedIndex]

    /** 前一张（帧号更小）的照片 id；已经在第一张时为 null。 */
    val previousPhotoId: Long? get() = frames.getOrNull(selectedIndex - 1)?.photoId

    /** 后一张（帧号更大）的照片 id；已经在最后一张时为 null。 */
    val nextPhotoId: Long? get() = frames.getOrNull(selectedIndex + 1)?.photoId
}

/**
 * 从整卷的帧里构建当前照片的帧条。
 *
 * @param frames 整卷的帧，按帧号升序（建卷时一次生成，见 [FilmRollDetail.frames]）。
 * @param currentPhotoId 当前详情页展示的照片 id。
 * @return null 表示没有可翻的邻帧：照片没有挂卷、当前照片不在帧上、
 *   或者整卷只有这一张有图。
 */
fun buildFilmstrip(frames: List<FrameCell>, currentPhotoId: Long): Filmstrip? {
    val occupied = frames.filter { it.photoId != null }
    val selectedIndex = occupied.indexOfFirst { it.photoId == currentPhotoId }
    if (selectedIndex < 0 || occupied.size < 2) return null
    return Filmstrip(frames = occupied, selectedIndex = selectedIndex)
}
