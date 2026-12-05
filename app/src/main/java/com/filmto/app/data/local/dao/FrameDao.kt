package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.FrameRecordEntity
import com.filmto.app.data.local.model.FrameCellRow
import com.filmto.app.data.local.model.FrameChoiceRow
import kotlinx.coroutines.flow.Flow

/**
 * 帧记录的数据访问（D40）。
 *
 * ## 为什么建卷时就生成 N 条帧，而不是等用户记帧时再插
 *
 * `frame_records` 上有 `(filmRollId, frameNo)` 唯一约束，这是"一帧一号、禁止重号"
 * 的最终防线。如果帧记录按需创建，照片挂帧时就得先判断"第 12 帧存在吗、不存在就建"，
 * 而**判存在与建帧之间没有任何锁**——两次并发挂帧会撞唯一约束抛异常，
 * 或者在没开事务的路径上直接插重复号。
 *
 * 建卷时一次生成全部帧，之后挂照片只是"挑一条已经存在的帧"，天然不会重号。
 * 代价是建卷要写 36 行，相对于一次用户主动点击可以忽略。
 *
 * ## 空帧是正常状态
 *
 * 用户不一定拍满 36 张，没拍的帧就是没有照片的帧。[FrameChoiceRow.photoId]
 * 为 null 表示空帧，不是数据缺失。
 */
@Dao
interface FrameRecordDao {

    /**
     * 批量插入整卷的帧。
     *
     * `ABORT` 而不是 `IGNORE`：同卷同帧号重复说明调用方算错了帧数，
     * 静默跳过会让卷的帧数与标称值不一致，而用户无从发现。
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(frames: List<FrameRecordEntity>)

    /**
     * 某一卷的全部帧（按帧号升序）。
     *
     * 目前只有单测与将来的胶卷详情页用；编辑页的帧选择器走 [observeChoices]，
     * 因为那个还需要"这一帧有没有照片"的信息。
     */
    @Query("SELECT * FROM frame_records WHERE filmRollId = :rollId ORDER BY frameNo ASC")
    fun observeByRoll(rollId: Long): Flow<List<FrameRecordEntity>>

    /**
     * 编辑页的帧选择项。
     *
     * `photoId` 用相关子查询取该帧上的任一张照片，`ORDER BY isPrimaryForFrame DESC`
     * 保证优先拿到主版本。这一列不是为了展示照片缩略图，而是让选择器能区分
     * 「空帧」与「已被占用的帧」：一帧挂多张扫描版本是合法场景
     * （DATA_MODEL §2 C2），用户可以往已占用的帧里再加一张，但需要先看到它不是空的。
     */
    @Query(
        """
        SELECT f.id AS frameId,
               f.frameNo AS frameNo,
               (
                   SELECT p.id FROM photo_records p
                   WHERE p.frameId = f.id
                   ORDER BY p.isPrimaryForFrame DESC, p.createdAt ASC
                   LIMIT 1
               ) AS photoId
        FROM frame_records f
        WHERE f.filmRollId = :rollId
        ORDER BY f.frameNo ASC
        """,
    )
    fun observeChoices(rollId: Long): Flow<List<FrameChoiceRow>>

    /**
     * 按「卷 + 帧号」定位一条帧。
     *
     * 保存照片档案时用它把用户选的帧号翻译成 `frameId`：库里同时存
     * `frameId`（强关联）与 `filmRollId + frameNo`（弱关联），两者必须指向同一帧，
     * 否则详情页从 `frameId` 取曝光参数、从 `frameNo` 显示帧号，会显示出错位的信息。
     */
    @Query("SELECT * FROM frame_records WHERE filmRollId = :rollId AND frameNo = :frameNo LIMIT 1")
    suspend fun findByRollAndFrame(rollId: Long, frameNo: Int): FrameRecordEntity?

    @Query("SELECT COUNT(*) FROM frame_records WHERE filmRollId = :rollId")
    suspend fun countByRoll(rollId: Long): Int

    /**
     * 本卷还没挂照片的帧号（升序，D56）。
     *
     * 批量归卷要"从第 1 帧起找连续空位"，这个查询只负责列出空位，
     * 具体停在哪一格由纯函数 `planFrameAssignment` 决定——分界规则要能被单测钉住，
     * 写进 SQL 就只能靠真机看结果。
     */
    @Query(
        """
        SELECT f.frameNo FROM frame_records f
        WHERE f.filmRollId = :rollId
          AND NOT EXISTS (SELECT 1 FROM photo_records p WHERE p.frameId = f.id)
        ORDER BY f.frameNo ASC
        """,
    )
    suspend fun findEmptyFrameNos(rollId: Long): List<Int>

    /**
     * 详情页的帧网格（D42）：每格的帧号 + 主版本缩略图。
     *
     * 缩略图用**相关子查询**而不是两个 LEFT JOIN：一帧可以挂多张扫描版本
     * （DATA_MODEL §2 C2），JOIN 会让同一帧在结果里出现多行，网格里就会冒出重复的格子。
     * 子查询按 `isPrimaryForFrame DESC, createdAt ASC` 取一张，与 [observeChoices] 同一口径。
     */
    @Query(
        """
        SELECT f.frameNo AS frameNo,
               (
                   SELECT p.id FROM photo_records p
                   WHERE p.frameId = f.id
                   ORDER BY p.isPrimaryForFrame DESC, p.createdAt ASC
                   LIMIT 1
               ) AS photoId,
               (
                   SELECT a.thumbnailPath FROM photo_records p
                   INNER JOIN photo_assets a ON a.id = p.assetId
                   WHERE p.frameId = f.id
                   ORDER BY p.isPrimaryForFrame DESC, p.createdAt ASC
                   LIMIT 1
               ) AS thumbnailPath
        FROM frame_records f
        WHERE f.filmRollId = :rollId
        ORDER BY f.frameNo ASC
        """,
    )
    fun observeCells(rollId: Long): Flow<List<FrameCellRow>>
}
