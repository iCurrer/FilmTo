package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FrameSlot
import com.filmto.app.domain.model.planFrameAssignment
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository

/**
 * 把一批照片挂到某一卷上（D56）——「导入后归卷」的主路径。
 *
 * ## 三步走，每步都可单测
 *
 * 1. 查这卷的空位（`FilmRollRepository.findEmptyFrameNos`）；
 * 2. 用纯函数 [planFrameAssignment] 规划「第 i 张 → 第 i 个空位」；
 * 3. 帧号翻成 `frameId` 后交给 [PhotoRepository.attachBatchToFrames] 一次写完。
 *
 * 第 2 步是唯一会出错的地方，所以它不碰数据库、不碰 Android——
 * 规则变了改一个纯函数，测试跟着改，不用跑真机。
 *
 * ## photoIds 的顺序契约
 *
 * **必须按扫描顺序（帧号升序）传入**。导入链路天然满足：Photo Picker 的勾选顺序
 * 就是导入顺序，也就是扫描仪的出图顺序。传别的顺序不会报错，但落点会跟着乱——
 * 这个函数只保证「第 i 张落到第 i 个空位」，猜不出第 i 张本来该是第几帧。
 *
 * ## 不做的事
 *
 * - **不校验照片属于谁**：被归帧过的照片在写入层被 `AND frameId IS NULL` 挡掉，
 *   多一次 SELECT 只会多一个与写入不一致的窗口；
 * - **不校验卷的状态**：冲洗中、已归档都能挂。冲扫回来的图恰恰是在「已送洗」
 *   之后才产生的，限制状态等于把主路径堵死；
 * - **不处理“这卷装不下全部”的补救**：装不下的部分留在未归帧里，用户可以
 *   再建一卷继续归，或者手动挂。自动分卷会让用户不知道照片去哪了。
 */
class AttachPhotosToRollUseCase(
    private val photos: PhotoRepository,
    private val rolls: FilmRollRepository,
) {

    suspend operator fun invoke(photoIds: List<Long>, rollId: Long): BatchAttachResult {
        if (photoIds.isEmpty()) return BatchAttachResult.NothingToAttach

        val emptyFrameNos = rolls.findEmptyFrameNos(rollId)
        val plannedNos = planFrameAssignment(emptyFrameNos, photoIds.size)
        if (plannedNos.isEmpty()) return BatchAttachResult.NoEmptyFrames

        // 帧号 → frameId。翻译失败说明这一帧在规划之后消失了（并发删卷？），
        // 与「空位不够」同一种处理：什么都不写，让用户重新看一眼。
        val slots = ArrayList<FrameSlot>(plannedNos.size)
        for (frameNo in plannedNos) {
            val frame = rolls.findFrame(rollId, frameNo) ?: return BatchAttachResult.NoEmptyFrames
            slots += FrameSlot(frameId = frame.frameId, frameNo = frame.frameNo)
        }

        return photos.attachBatchToFrames(rollId = rollId, slots = slots, photoIds = photoIds)
    }
}
