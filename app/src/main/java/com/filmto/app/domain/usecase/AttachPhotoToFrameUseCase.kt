package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository

/**
 * 把一张照片挂到某一卷的某一帧上（D46）。
 *
 * ## 为什么入口是「卷 + 帧号」而不是 `frameId`
 *
 * 界面只知道用户点了网格里的第几格（帧号）。`frameId` 是数据库主键，让界面持有它
 * 意味着界面要相信一个自己没查过的值——一旦它和帧号对不上，照片就会被挂到
 * 另一帧上，而详情页显示的是帧号、取曝光参数用的是 `frameId`，两边会各说各话。
 * 所以这里用帧号做唯一入口，由 [FilmRollRepository.findFrame] 同时完成
 * 「这一卷有没有这一帧」的校验，翻译失败即拒绝，不存在猜的余地。
 *
 * ## 不做的事
 *
 * - **不查照片是否存在**：写入是 `UPDATE ... WHERE id = ?`，受影响行数为 0 自然
 *   说明照片没了，多一次 SELECT 只会多一个与写入不一致的窗口；
 * - **不判断这一帧是不是空的**：那是写入前的并发判空，必须在同一个事务里做
 *   （见 `PhotoRepository.attachToFrame` 的契约）。
 */
class AttachPhotoToFrameUseCase(
    private val photos: PhotoRepository,
    private val rolls: FilmRollRepository,
) {

    suspend operator fun invoke(
        photoId: Long,
        rollId: Long,
        frameNo: Int,
    ): FrameAttachResult {
        // 帧号 → frameId，顺带确认这一帧属于这一卷
        val frame = rolls.findFrame(rollId, frameNo)
            ?: return FrameAttachResult.FrameMissing
        return photos.attachToFrame(
            photoId = photoId,
            rollId = rollId,
            frameId = frame.frameId,
            frameNo = frame.frameNo,
        )
    }
}
