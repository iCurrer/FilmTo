package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.CameraDeviceEntity
import kotlinx.coroutines.flow.Flow

/** 相机设备的数据访问。已归档设备不计入首页统计。 */
@Dao
interface CameraDeviceDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(device: CameraDeviceEntity): Long

    /** 首页「相机设备」：未归档的设备数。归档不等于删除，历史记录仍能解析出名称。 */
    @Query("SELECT COUNT(*) FROM camera_devices WHERE archivedAt IS NULL")
    fun observeActiveCount(): Flow<Int>

    /**
     * 建卷页的相机选择器（D42）。
     *
     * 按 `displayName` 排序而不是创建时间：用户在这一列里是"找那台机器"，
     * 名字是唯一能扫的东西。只取未归档的——归档设备不该出现在"这卷用哪台拍"里，
     * 但历史记录仍能解析出它的名字（归档只是填 `archivedAt`，不删行）。
     */
    @Query("SELECT * FROM camera_devices WHERE archivedAt IS NULL ORDER BY displayName ASC")
    fun observeActive(): Flow<List<CameraDeviceEntity>>
}
