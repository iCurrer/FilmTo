package com.filmto.app.domain.repository

import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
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
}
