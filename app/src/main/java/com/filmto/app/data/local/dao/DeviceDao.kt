package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.CameraDeviceEntity
import com.filmto.app.data.local.model.CameraDeviceDetailRow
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

    /**
     * 设备库列表（D51）：**含已归档**，并带上"这台拍过多少卷"。
     *
     * 为什么必须带引用数：归档是唯一的移除方式，而"能不能移除"取决于它有没有
     * 被用过。让界面再单独查一次是 N+1；而这一个 `LEFT JOIN + GROUP BY`
     * 就把列表和计数一起给了（设备通常个位数，代价可忽略）。
     *
     * 排序把未归档放前面、同组按名字：用户打开设备页第一眼要看的是"我现在有什么"，
     * 归档的那些是历史，应该在下面。
     */
    @Query(
        """
        SELECT d.id AS id,
               d.displayName AS displayName,
               d.brand AS brand,
               d.model AS model,
               d.deviceType AS deviceType,
               d.format AS format,
               d.note AS note,
               d.archivedAt AS archivedAt,
               COUNT(r.id) AS usedRollCount
        FROM camera_devices d
        LEFT JOIN film_rolls r ON r.cameraId = d.id
        GROUP BY d.id
        ORDER BY (d.archivedAt IS NOT NULL) ASC, d.displayName ASC
        """,
    )
    fun observeDeviceDetails(): Flow<List<CameraDeviceDetailRow>>

    @Query("SELECT * FROM camera_devices WHERE id = :id")
    suspend fun findById(id: Long): CameraDeviceEntity?

    /** 同名判定（D51）：设备页里同名两台无法区分，所以保存前要拦。大小写不敏感。 */
    @Query("SELECT * FROM camera_devices WHERE displayName = :displayName COLLATE NOCASE AND id != :excludeId LIMIT 1")
    suspend fun findByName(displayName: String, excludeId: Long): CameraDeviceEntity?

    /**
     * 保存一台设备（D51）。
     *
     * 单条 UPDATE 只写用户可编辑的六列 + `updatedAt`，**不碰 `archivedAt`**：
     * 归档状态只能由 [archive] 改，混进「保存」里会让"编辑一台归档设备"悄悄把它复活。
     *
     * @return 受影响行数。0 表示记录已不存在（并发删除）。
     */
    @Query(
        """
        UPDATE camera_devices
        SET displayName = :displayName,
            brand = :brand,
            model = :model,
            deviceType = :deviceType,
            format = :format,
            note = :note,
            updatedAt = :now
        WHERE id = :id
        """,
    )
    suspend fun updateProfile(
        id: Long,
        displayName: String,
        brand: String?,
        model: String?,
        deviceType: String,
        format: String?,
        note: String?,
        now: Long,
    ): Int

    /**
     * 归档（D51）。只写 `archivedAt` 与 `updatedAt`。
     *
     * 已归档的再归档一次会得到 0 行（`archivedAt IS NULL` 条件不命中），
     * 上层据此提示"已经归档过"，而不是把时间戳刷新一遍。
     */
    @Query("UPDATE camera_devices SET archivedAt = :now, updatedAt = :now WHERE id = :id AND archivedAt IS NULL")
    suspend fun archive(id: Long, now: Long): Int

    /** 设备被多少卷引用（D51）。归档前判定是否需要二次确认。 */
    @Query("SELECT COUNT(*) FROM film_rolls WHERE cameraId = :id")
    suspend fun countRollsUsing(id: Long): Int
}
