package com.filmto.app.domain.repository

import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.FrameSlot
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoSearchHit
import kotlinx.coroutines.flow.Flow

/**
 * 照片档案的读取契约（domain 只定义接口，实现见 `data/repository`）。
 *
 * 所有方法返回 [Flow]：首页数据随导入、编辑、删除实时变化，一次性读取会导致界面停在旧快照。
 */
interface PhotoRepository {

    /**
     * 首页瀑布流卡片。
     *
     * 只返回主版本（含未关联帧的独立照片），一帧多扫描图时不会重复出现（DATA_MODEL §2 C2）。
     *
     * @param limit 单次加载上限。首页是"最近拍摄的若干张"而非全量列表，
     *   全量浏览由独立的分页入口承担。
     */
    fun observeCards(limit: Int): Flow<List<PhotoCard>>

    /** 照片总数，与 [observeCards] 的口径一致（只计主版本）。 */
    fun observeVisibleCount(): Flow<Int>

    /**
     * 按关键词搜索档案（D49）。
     *
     * **关键词为空（或只有空白）时返回空列表**，而不是"全库"——调用方据此把
     * "还没输入"与"搜了但没结果"画成两种完全不同的界面。空关键词返回全库的写法
     * 会让搜索页一打开就是一片结果，用户以为搜索失效了。
     *
     * 返回 [Flow]：搜索期间用户可能导入或编辑照片，结果必须跟着库自己更新，
     * 否则用户"按关键词找到那张、顺手改名、再搜就查不到刚改完的样子"。
     */
    fun search(query: String): Flow<List<PhotoSearchHit>>

    /**
     * 单张照片的完整详情。
     *
     * 返回 `Flow<PhotoDetail?>`：null 表示这条档案已经不存在（被删除）。
     * 用可空流而不是抛异常——"照片被删了"是正常状态，不是错误，
     * 页面要能安静地切到「已不存在」，而不是弹一个错误页让人重试。
     */
    fun observeDetail(photoId: Long): Flow<PhotoDetail?>

    /**
     * 批量导入照片。
     *
     * 参数是 URI 字符串而不是 `android.net.Uri`：domain 层不允许依赖 Android 类型（R1），
     * 解析与读取由 data 层完成。
     *
     * 实现约定：单张失败不影响其余，最终汇总计数返回；同一文件重复导入按 checksum 跳过。
     */
    suspend fun importPhotos(uris: List<String>): ImportResult

    /**
     * 删除一条照片档案（PRD F1「删除档案记录与删除原始图片是两个独立动作」）。
     *
     * 实现约定：
     * 1. **记录删除必须成功**，失败时抛异常由上层提示重试；文件清理是尽力而为；
     * 2. 同步清理影集关联与影集封面引用（本项目不用外键，DB 不会替我们做）；
     * 3. **不删除帧记录**——帧属于胶卷，照片只是它的一张扫描版本；
     * 4. 删除的是帧上的主版本时，把同帧最早的一条副版本提为主版本。
     *
     * @param deleteOriginalFile 用户是否显式要求删除应用内原始图片副本。
     *   **默认语义是保留**：档案类产品的承诺是"记录不丢"（DATA_MODEL §6）。
     */
    suspend fun deletePhoto(photoId: Long, deleteOriginalFile: Boolean): FileDeletionOutcome

    /**
     * 覆盖档案里用户可编辑的字段（D39 五个文本/日期字段，D40 补胶卷与帧号）。
     *
     * 写 `title` / `note` / `shotAt` / `developedAt` / `locationText`，以及关联三列
     * `filmRollId` / `frameId` / `frameNo`。`cameraId` 仍不在本方法的契约内——
     * `camera_devices` 是空表，没有建相机功能（D40）。
     *
     * [profile] 必须已经归一化（空串转 null、已 trim），并且关联三列已经过
     * 「帧号必须有卷」「帧号必须属于该卷」的校验。归一化与校验由
     * `UpdatePhotoProfileUseCase` 负责，这一层不重复做。
     *
     * @return false 表示目标记录已不存在。用布尔值而不是抛异常：
     *   编辑期间被别人删掉是正常的并发结果，不是错误。
     */
    suspend fun updateProfile(photoId: Long, profile: PhotoProfile): Boolean

    /**
     * 帧关联选择器的候选照片（D46）：还没有归帧的那些。
     *
     * 顺序与瀑布流一致（拍摄时间倒序，缺失时按导入时间），最近导入的扫描图排在最前。
     * 返回全量而不是带分页参数：扫描图是几十张的量级，而选择器需要"看得到全部
     * 还没归帧的照片"，分页会在用户以为挑完了之后还藏着几张。
     */
    fun observeUnassignedPhotos(): Flow<List<PhotoChoice>>

    /**
     * 把一张照片挂到某一帧上（D46）。
     *
     * 实现约定：
     * 1. **只允许挂到空帧**：目标帧已有照片时返回 [FrameAttachResult.FrameOccupied]，
     *    一个字段都不写。"后到者当副版本"看着更宽容，但副版本在首页与帧网格
     *    都不显示，用户会看到"关联成功了却什么都没有"；
     * 2. **判空与写入必须在同一个事务里**：界面上的空帧是点击那一刻的快照，
     *    中间的并发会让同帧出现两条主版本，而库层没有约束能兜住（DATA_MODEL §2 C2）；
     * 3. **只写关联三列 + 主版本标记**，用户填过的标题、备注、日期一律不碰。
     *
     * @param frameId 必须已经由「卷 + 帧号」校验过归属（`AttachPhotoToFrameUseCase`），
     *   这一层不重复查帧——多一次查询只会多一个与写入不一致的窗口。
     */
    suspend fun attachToFrame(
        photoId: Long,
        rollId: Long,
        frameId: Long,
        frameNo: Int,
    ): FrameAttachResult

    /**
     * 把一批照片挂到某一卷的若干帧上（D56），**整批一个事务**。
     *
     * 与 [attachToFrame] 的三点不同：
     * 1. **入参是落点列表**：`slots[i]` 是 `photoIds[i]` 的目标帧，由调用方
     *    （`AttachPhotosToRollUseCase`）按 `planFrameAssignment` 规划好；
     * 2. **一次事务写完**：逐张调 [attachToFrame] 会得到 N 个事务，中途失败
     *    留下半截网格——用户分不清哪几张是刚才挂的；
     * 3. **冲突即整批回退**：任何一个目标帧被占就什么都不写
     *    （[BatchAttachResult.FrameOccupied]），不做“挂得进多少算多少”。
     *
     * `photoIds` 可以比 `slots` 长（这卷装不下全部），多出来的部分不挂，
     * 差额通过 [BatchAttachResult.Attached] 的 `requested - assigned` 体现。
     */
    suspend fun attachBatchToFrames(
        rollId: Long,
        slots: List<FrameSlot>,
        photoIds: List<Long>,
    ): BatchAttachResult
}
