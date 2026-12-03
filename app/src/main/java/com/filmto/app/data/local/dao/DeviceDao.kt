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
}
