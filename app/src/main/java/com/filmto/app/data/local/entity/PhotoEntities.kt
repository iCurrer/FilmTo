package com.filmto.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 照片实体层（对应 DATA_MODEL §3 的 PhotoAsset / PhotoRecord / PhotoVersion）。
 *
 * 命名约定：实体类以 `Entity` 结尾，只存在于 data 层，不向上暴露给 UI（ARCHITECTURE R5）。
 *
 * **本文件不使用 Room 外键**：级联删除在档案类应用里风险过高——删一个影集或一卷胶卷
 * 就静默删掉照片记录，属于不可接受的连带损失。参照完整性由 Repository 在事务内维护，
 * 详见 DATA_MODEL §4。
 */

/** 原始文件的索引记录。文件本体在私有目录（D12），`originalUri` 仅用于溯源。 */
@Entity(
    tableName = "photo_assets",
    indices = [
        Index(value = ["checksum"], unique = true),
        Index(value = ["localPath"], unique = true),
    ],
)
data class PhotoAssetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    /** Photo Picker 返回的 URI，仅溯源用；UI 加载图片一律走 [localPath]。 */
    val originalUri: String,
    /** 私有目录副本的相对路径（相对 filesDir/media/），换机/改存储路径时不失效。 */
    val localPath: String,
    val thumbnailPath: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val fileSize: Long,
    /** 内容摘要，重复导入的唯一判据。 */
    val checksum: String,
    val importedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 用户可见的照片档案。
 *
 * 关联双通道（DATA_MODEL §2 C1）：
 * - [frameId] 指向拍摄记录，是**强关联**，两者共存时以它为准；
 * - [filmRollId] + [frameNo] 是弱关联，只服务于「没有拍摄记录的历史照片补档」。
 *
 * [isPrimaryForFrame] 用于「一帧多扫描版本」场景（C2）：同一 [frameId] 下有且仅有一条为 true，
 * 由 UseCase 维护，瀑布流只展示主版本。
 */
@Entity(
    tableName = "photo_records",
    indices = [
        Index(value = ["shotAt"]),
        Index(value = ["frameId"]),
        Index(value = ["filmRollId"]),
        Index(value = ["cameraId"]),
        Index(value = ["assetId"]),
    ],
)
data class PhotoRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val assetId: Long,
    val title: String? = null,
    val note: String? = null,
    val shotAt: Long? = null,
    val developedAt: Long? = null,
    val locationText: String? = null,
    val filmRollId: Long? = null,
    val frameId: Long? = null,
    val frameNo: Int? = null,
    val cameraId: Long? = null,
    val isPrimaryForFrame: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** 非破坏性编辑的配方版本。原图永不覆盖（D07），渲染结果只是可重建的缓存。 */
@Entity(
    tableName = "photo_versions",
    indices = [Index(value = ["photoRecordId"])],
)
data class PhotoVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val photoRecordId: Long,
    /** 父版本，用于撤销栈还原；根版本为 null。 */
    val parentVersionId: Long? = null,
    /** 编辑参数 JSON，读取时必须 `ignoreUnknownKeys = true`（DATA_MODEL §7）。 */
    val editParamsJson: String,
    /** 渲染产物路径，可删除后按配方重建，故允许为空。 */
    val renderedPath: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
