package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoDetailRow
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

    @Query("SELECT COUNT(*) FROM photo_assets")
    suspend fun count(): Int
}

@Dao
interface PhotoRecordDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: PhotoRecordEntity): Long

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
