package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoChoiceRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.local.model.PhotoSearchRow
import kotlinx.coroutines.flow.Flow

/**
 * 照片相关的数据访问。
 *
 * 约定：
 * 1. 只写 UI 真正需要的查询，不做"以后可能用到"的预置（避免死代码与假接口）；
 * 2. 写操作用 `OnConflictStrategy.ABORT` 而不是 REPLACE——REPLACE 会静默丢掉原行，
 *    在档案类应用里等于无声数据丢失，冲突应显式失败由上层处理；
 * 3. 会随数据变化更新的读数返回 [Flow]，一次性读取才用挂起函数。
 */
@Dao
interface PhotoAssetDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(asset: PhotoAssetEntity): Long

    /** 重复导入判定（F1）：同 checksum 即视为同一张图，直接返回已存在的记录。 */
    @Query("SELECT * FROM photo_assets WHERE checksum = :checksum LIMIT 1")
    suspend fun findByChecksum(checksum: String): PhotoAssetEntity?

    /**
     * 删除档案前按主键取回资产行（D38）。
     *
     * 必须先取再删：文件路径存在资产行里，行删掉之后就再也找不到该删哪些文件了。
     */
    @Query("SELECT * FROM photo_assets WHERE id = :id")
    suspend fun findById(id: Long): PhotoAssetEntity?

    @Query("DELETE FROM photo_assets WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM photo_assets")
    suspend fun count(): Int
}

@Dao
interface PhotoRecordDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: PhotoRecordEntity): Long

    /**
     * 删除档案时按主键取回原始行（D38）。
     *
     * 需要 `frameId` 与 `isPrimaryForFrame` 两个字段来决定删除后是否补位主版本，
     * 所以不能只取 id 直接删。
     */
    @Query("SELECT * FROM photo_records WHERE id = :id")
    suspend fun findById(id: Long): PhotoRecordEntity?

    @Query("DELETE FROM photo_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    /**
     * 同帧下最早的一条副版本（D38 补位用）。
     *
     * 只有一帧挂多张扫描版本时才可能返回非空。取最早的而不是最新的：
     * 补位是"恢复这一帧的代表图"，先导入的那张通常是用户认定的主体。
     */
    @Query(
        """
        SELECT * FROM photo_records
        WHERE frameId = :frameId AND isPrimaryForFrame = 0
        ORDER BY createdAt ASC
        LIMIT 1
        """,
    )
    suspend fun findEarliestSecondary(frameId: Long): PhotoRecordEntity?

    /** 把指定记录提为该帧的主版本。调用方负责保证同帧内不会出现两个 true。 */
    @Query("UPDATE photo_records SET isPrimaryForFrame = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markPrimary(id: Long, updatedAt: Long)

    /**
     * 覆盖档案里用户可编辑的字段（D39 五个文本/日期字段，D40 补关联三列）。
     *
     * **不用 `@Update(entity)`**：那要先读出实体、改完再整行写回，而读与写之间
     * `isPrimaryForFrame` / `frameId` / `assetId` 都可能被删除补位、导入关联等
     * 并发操作改掉，整行写回会把它们覆盖回旧值。只写下面这几列，其余列一律不碰。
     *
     * 关联三列（`filmRollId` / `frameId` / `frameNo`）由 `UpdatePhotoProfileUseCase`
     * 校验后传入：帧号必须属于该卷，且 `frameId` 与 `frameNo` 同进同退。
     * `cameraId` 仍不在本方法内——`camera_devices` 是空表，没有建相机功能（D40）。
     *
     * @return 受影响行数。0 表示记录已不存在（并发删除），上层据此提示而不是假装成功。
     */
    @Query(
        """
        UPDATE photo_records
        SET title = :title,
            note = :note,
            shotAt = :shotAt,
            developedAt = :developedAt,
            locationText = :locationText,
            filmRollId = :filmRollId,
            frameId = :frameId,
            frameNo = :frameNo,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateProfile(
        id: Long,
        title: String?,
        note: String?,
        shotAt: Long?,
        developedAt: Long?,
        locationText: String?,
        filmRollId: Long?,
        frameId: Long?,
        frameNo: Int?,
        updatedAt: Long,
    ): Int

    /**
     * 帧关联选择器的候选照片（D46）：**还没有归帧**的照片。
     *
     * 判据是 `frameId IS NULL` 而不是 `filmRollId IS NULL`：一张照片可以只挂了卷
     * 但还没落到具体帧（D40 允许这种弱关联），它仍然是"待归帧"的候选。
     *
     * 已归帧的照片**不进候选**。若允许把别的帧上的照片拉过来，用户会在胶卷详情页
     * 里悄悄拆掉另一卷/另一帧的关联，而那个页面上没有任何痕迹说明照片被搬走了。
     * 换帧要回到照片自己的档案编辑页做——那里能看到"当前是哪一卷第几帧"。
     *
     * 顺序按拍摄时间、缺失时按导入时间倒序，与瀑布流同一口径：最近导入的扫描图
     * 通常就是用户刚想归帧的那批。
     */
    @Query(
        """
        SELECT p.id AS id,
               a.thumbnailPath AS thumbnailPath,
               a.width AS width,
               a.height AS height,
               p.shotAt AS shotAt
        FROM photo_records p
        INNER JOIN photo_assets a ON a.id = p.assetId
        WHERE p.frameId IS NULL
        ORDER BY COALESCE(p.shotAt, p.createdAt) DESC
        """,
    )
    fun observeUnassigned(): Flow<List<PhotoChoiceRow>>

    /**
     * 某一帧上已有几条照片记录（D46）。
     *
     * 只用于挂帧前判断「这一帧还是空的吗」。必须与写入在**同一个事务**里：
     * 界面上的空帧是点击那一刻的快照，两次点击之间可能有别的入口把它填上了，
     * 直接写会造出同帧两条 `isPrimaryForFrame = 1`，而数据库层没有任何约束能阻止
     * （DATA_MODEL §2 C2 把这条不变量交给 UseCase 维护）。
     */
    @Query("SELECT COUNT(*) FROM photo_records WHERE frameId = :frameId")
    suspend fun countByFrame(frameId: Long): Int

    /**
     * 把一张照片挂到某一帧上（D46）。
     *
     * 三列同进同退（D40 铁律⑤）：`filmRollId` / `frameId` / `frameNo` 一起写。
     * 只写这三列加 `isPrimaryForFrame` 与 `updatedAt`——标题、备注、拍摄日期等
     * 用户填过的内容一个都不能碰，所以**不用 `@Update(entity)` 整行写回**
     * （理由同 [updateProfile]）。
     *
     * @return 受影响行数。0 表示照片已被并发删除，上层据此提示而不是假装成功。
     */
    @Query(
        """
        UPDATE photo_records
        SET filmRollId = :filmRollId,
            frameId = :frameId,
            frameNo = :frameNo,
            isPrimaryForFrame = :isPrimary,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun attachToFrame(
        id: Long,
        filmRollId: Long,
        frameId: Long,
        frameNo: Int,
        isPrimary: Boolean,
        updatedAt: Long,
    ): Int

    /**
     * 批量挂帧（D56）：一次 UPDATE 把若干照片写到各自目标帧。
     *
     * 只处理**还没归帧**的行（`frameId IS NULL`）：`IN` 条件配合这一层过滤，
     * 让"照片在选中之后被别人归了帧"变成一条不受影响的行，而不是被悄悄改到新帧上——
     * 那等于在用户背后把一张照片从别的卷里抽走。
     *
     * 调用方必须在同一个事务里先做过空位判定；这条语句本身不判空。
     *
     * `frameId` 与 `frameNo` 必须一起写（D40 铁律⑤）：只写帧号会留下
     * 「有帧号没帧记录」的行，详情页会显示一个永远点不开的帧号。
     *
     * @return 实际更新的行数。小于入参数量说明有照片已被删除或已被归帧。
     */
    @Query(
        """
        UPDATE photo_records
        SET filmRollId = :filmRollId,
            frameId = :frameId,
            frameNo = :frameNo,
            isPrimaryForFrame = 1,
            updatedAt = :updatedAt
        WHERE id = :photoId AND frameId IS NULL
        """,
    )
    suspend fun attachToFrameByNo(
        photoId: Long,
        filmRollId: Long,
        frameId: Long,
        frameNo: Int,
        updatedAt: Long,
    ): Int

    /**
     * 首页「照片总数」。
     *
     * 只统计主版本（含未关联帧的独立照片）：一帧挂多张扫描图时，用户心理上仍然只有"一张照片"，
     * 把副版本也计入会让总数虚高（DATA_MODEL §2 C2）。
     */
    @Query("SELECT COUNT(*) FROM photo_records WHERE isPrimaryForFrame = 1 OR frameId IS NULL")
    fun observeVisibleCount(): Flow<Int>

    /**
     * 首页瀑布流卡片。
     *
     * 关联路径：照片 → 资产（取缩略图与尺寸）→ 胶卷（可为空）→ 型号（可为空）。
     * 用 LEFT JOIN 而不是 INNER JOIN：无胶卷关联的历史补档照片必须也能出现在瀑布流里，
     * 否则用户导入完照片却看不到任何东西。
     *
     * 排序用 `COALESCE(shotAt, createdAt)`：未填拍摄日期的照片按导入时间排，
     * 始终排在按拍摄日期排的后面是不可能的——只能保证"有日期的按日期、没日期的按导入顺序"混排。
     */
    @Query(
        """
        SELECT p.id AS id,
               a.thumbnailPath AS thumbnailPath,
               a.width AS width,
               a.height AS height,
               s.brand AS filmBrand,
               s.model AS filmModel,
               p.shotAt AS shotAt,
               p.locationText AS locationText,
               p.frameNo AS frameNo
        FROM photo_records p
        INNER JOIN photo_assets a ON a.id = p.assetId
        LEFT JOIN film_rolls r ON r.id = p.filmRollId
        LEFT JOIN film_stocks s ON s.id = r.filmStockId
        WHERE p.isPrimaryForFrame = 1 OR p.frameId IS NULL
        ORDER BY COALESCE(p.shotAt, p.createdAt) DESC
        LIMIT :limit
        """,
    )
    fun observeCards(limit: Int): Flow<List<PhotoCardRow>>

    /**
     * 档案搜索（D49）。
     *
     * ## 为什么不复用 `observeCards`
     *
     * 卡片投影只取"画在卡片上的字段"，而搜索必须能命中**备注**与**标题**——
     * 恰恰是卡片不画的两列。用卡片投影去搜，用户会搜到"这条明明有这段文字"却搜不出来。
     *
     * ## 关键词的两种形态（`LIKE` + 内存二次过滤）
     *
     * 用户可能输入「上海 夜景」。这里取**最长的一个词**（`longestTerm`）做 `LIKE`：
     * 取最长而不是取第一个，是因为它通常最能缩小范围，且不会被"a 上海"这类
     * 一个字母开头的前缀拖成全库扫描。
     *
     * 剩下的词交给 [matchSearchRow] 在内存里判——**不能**拼成
     * `LIKE '%a%' AND LIKE '%b%'`，那要么写死词数、要么拼动态 SQL；而 SQL 侧放宽、
     * 内存侧收紧，正好让"多词"也能工作，且两处规则只靠一个纯函数对齐
     * （`PhotoSearch.matches`，同一个对象被内存侧使用）。
     *
     * ## 口径与瀑布流一致
     *
     * 只搜主版本（`isPrimaryForFrame = 1`）与未归帧的独立照片：副版本在首页与帧网格
     * 都不显示，搜到它等于给用户一个点不进去的幽灵结果。`ORDER BY` 也同
     * `observeCards`，保证"搜到的第一条"与"首页最上面那张"是同一张。
     *
     * @param longestTerm 已由 `PhotoSearch.normalizeQuery` 处理过的**单词**（不会含空白、非空）。
     * @param limit 结果上限。搜索页是"找到那一张"，不是浏览全库。
     */
    @Query(
        """
        SELECT p.id AS id,
               a.thumbnailPath AS thumbnailPath,
               a.width AS width,
               a.height AS height,
               p.title AS title,
               p.note AS note,
               s.brand AS filmBrand,
               s.model AS filmModel,
               p.shotAt AS shotAt,
               p.locationText AS locationText,
               p.frameNo AS frameNo
        FROM photo_records p
        INNER JOIN photo_assets a ON a.id = p.assetId
        LEFT JOIN film_rolls r ON r.id = p.filmRollId
        LEFT JOIN film_stocks s ON s.id = r.filmStockId
        WHERE (p.isPrimaryForFrame = 1 OR p.frameId IS NULL)
          AND (p.title LIKE '%' || :longestTerm || '%' COLLATE NOCASE
               OR p.note LIKE '%' || :longestTerm || '%' COLLATE NOCASE
               OR p.locationText LIKE '%' || :longestTerm || '%' COLLATE NOCASE
               OR s.brand LIKE '%' || :longestTerm || '%' COLLATE NOCASE
               OR s.model LIKE '%' || :longestTerm || '%' COLLATE NOCASE)
        ORDER BY COALESCE(p.shotAt, p.createdAt) DESC
        LIMIT :limit
        """,
    )
    fun searchCards(longestTerm: String, limit: Int): Flow<List<PhotoSearchRow>>

    /**
     * 单张照片的完整详情（PRD F1.1「点击进照片详情」）。
     *
     * 6 张表全部用 `LEFT JOIN`：详情页必须能打开「只有照片、没有任何关联」的历史补档，
     * 用 INNER JOIN 会让这类照片点了没反应。`assetId` 是唯一例外——它由 Repository
     * 在事务里保证存在，缺了资产记录的照片本来就没有图可看。
     *
     * 返回可空：记录被删除后流会发射 null，页面据此切到「照片已不存在」，
     * 而不是停在一个永远不更新的 Content 状态上。
     */
    @Query(
        """
        SELECT p.id AS id,
               a.localPath AS localPath,
               a.width AS width,
               a.height AS height,
               a.fileSize AS fileSize,
               a.mimeType AS mimeType,
               p.title AS title,
               p.note AS note,
               p.shotAt AS shotAt,
               p.developedAt AS developedAt,
               p.locationText AS locationText,
               p.frameNo AS frameNo,
               s.brand AS filmBrand,
               s.model AS filmModel,
               s.format AS filmFormat,
               s.iso AS filmIso,
               p.filmRollId AS rollId,
               r.status AS rollStatus,
               c.displayName AS cameraName,
               f.aperture AS aperture,
               f.shutter AS shutter,
               f.exposureComp AS exposureComp
        FROM photo_records p
        INNER JOIN photo_assets a ON a.id = p.assetId
        LEFT JOIN film_rolls r ON r.id = p.filmRollId
        LEFT JOIN film_stocks s ON s.id = r.filmStockId
        LEFT JOIN camera_devices c ON c.id = p.cameraId
        LEFT JOIN frame_records f ON f.id = p.frameId
        WHERE p.id = :photoId
        """,
    )
    fun observeDetail(photoId: Long): Flow<PhotoDetailRow?>
}
