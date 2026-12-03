package com.filmto.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.filmto.app.domain.model.DeviceType

/**
 * 设备与镜头（对应 DATA_MODEL §3 的 CameraDevice / Lens）。
 *
 * 被历史记录引用后**只允许归档不允许物理删除**（ARCHITECTURE §3.3 数据归属原则）：
 * 删除设备会让历史照片失去"这是哪台机器拍的"，等于破坏追溯链。
 * 归档 = 填 [CameraDeviceEntity.archivedAt]，列表默认不显示，历史记录仍能解析出名称。
 */

@Entity(tableName = "camera_devices", indices = [Index(value = ["archivedAt"])])
data class CameraDeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val brand: String? = null,
    val model: String? = null,
    /** 展示名必填：用户可能只写"爸爸的 FM2"，不强制填品牌型号。 */
    val displayName: String,
    val deviceType: DeviceType = DeviceType.CAMERA,
    /** 画幅或卡口，如 "135" / "120" / "M42"。用文本以容纳用户自定义写法。 */
    val format: String? = null,
    val note: String? = null,
    val imagePath: String? = null,
    val archivedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "lenses", indices = [Index(value = ["archivedAt"])])
data class LensEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val brand: String? = null,
    val model: String? = null,
    /** 卡口，如 "M42" / "EF" / "F"。 */
    val mount: String? = null,
    val note: String? = null,
    val archivedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
