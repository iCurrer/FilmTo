package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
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
}
