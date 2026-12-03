package com.filmto.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.filmto.app.domain.model.ExportFormat
import com.filmto.app.domain.model.ExportStatus

/**
 * 影集与导出（对应 DATA_MODEL §3 的 Album / AlbumPhoto / ExportJob）。
 */

@Entity(tableName = "albums")
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val description: String? = null,
    /** 封面照片必须属于本影集；照片被移出时由 Repository 置空，不做级联。 */
    val coverPhotoRecordId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 影集与照片的多对多关系。
 *
 * 联合主键 `(albumId, photoRecordId)` 直接挡住重复加入；[sortOrder] 只在同一影集内有序，
 * 支持手动拖拽排序（F2）。删除影集只删容器行，不触碰 [PhotoRecordEntity]。
 */
@Entity(
    tableName = "album_photos",
    primaryKeys = ["albumId", "photoRecordId"],
    indices = [Index(value = ["photoRecordId"])],
)
data class AlbumPhotoEntity(
    val albumId: Long,
    val photoRecordId: Long,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 导出任务。放在数据库而不是内存，是为了让"进程被杀后任务仍可见并可重试"。
 *
 * [outputPath] 可能被用户或清理工具删掉，**不能作为文件是否存在的依据**——
 * 展示前必须实际探测文件，否则会出现"导出成功但点开空白"。
 */
@Entity(tableName = "export_jobs", indices = [Index(value = ["albumId"])])
data class ExportJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val albumId: Long,
    val format: ExportFormat,
    /** 模板标识，指向内置模板表，不存用户上传的模板文件路径。 */
    val templateId: String,
    val optionsJson: String? = null,
    val outputPath: String? = null,
    val status: ExportStatus = ExportStatus.QUEUED,
    val createdAt: Long,
    val updatedAt: Long,
)
