package com.filmto.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.StockChangeReason

/**
 * 型号库与库存（对应 DATA_MODEL §3 的 FilmStock / InventoryBatch / StockMovement）。
 *
 * 三层分离的理由（D08）：型号是"资料"，批次是"现有量"，流水是"变动历史"。
 * 把三者塞进一张表会让"盘点"这种不落在任何批次的变动无处安放（DATA_MODEL §2 C3）。
 */

/** 胶卷型号资料。用户手工维护的字典表，不做联网补全。 */
@Entity(
    tableName = "film_stocks",
    indices = [Index(value = ["brand", "model"], unique = true)],
)
data class FilmStockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val brand: String,
    val model: String,
    val filmType: FilmType = FilmType.UNKNOWN,
    /** 画幅，如 "135" / "120" / "4x5"。文本以容纳小众规格。 */
    val format: String,
    val iso: Int,
    /** 标称张数（135 多为 36，120 视画幅而定），建卷时作为默认帧数。 */
    val nominalFrames: Int,
    /**
     * 封面图的资源标识（D42），如 `"gold_200"`。
     *
     * **存标识不存路径**：封面是打包进 APK 的 drawable，它的资源 id 每次构建都会变、
     * 也没有可用作路径的文件名；把 `resId` 直接落库会在下次构建后指向另一张图。
     * 标识到 drawable 的映射只写一份，在 `core/ui/film/FilmCover.kt`。
     *
     * **非空即预置**：预置型号（`PresetFilmStocks`）带封面，用户自定义的型号为 null，
     * 界面画占位。将来若允许给自定义型号配封面，这个推论就要改成显式的 `isPreset` 列。
     */
    val coverKey: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 购入批次。只记录**当前可用量**，历史变动不在此表，避免双写不一致。
 *
 * 金额一律用「分」的 Long 存储（[unitPriceCents]），不用 Double：
 * 浮点数会让几次加减后出现 0.01 级别误差，库存金额对不上账。
 */
@Entity(tableName = "inventory_batches", indices = [Index(value = ["filmStockId"])])
data class InventoryBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val filmStockId: Long,
    /** 当前可用量，由 [StockMovementEntity] 的流水累加维护。 */
    val quantity: Int,
    val purchaseDate: Long? = null,
    val expiryDate: Long? = null,
    val unitPriceCents: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 库存流水。任何数量变化都必须落一条，禁止只改剩余量。
 *
 * [batchId] 可空（C3）：盘点、赠送这类变动发生在型号层面，不属于某个批次。
 * [filmStockId] 必填，保证任何流水都能汇总回型号。
 */
@Entity(
    tableName = "stock_movements",
    indices = [
        Index(value = ["filmStockId", "createdAt"]),
        Index(value = ["batchId"]),
    ],
)
data class StockMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val filmStockId: Long,
    val batchId: Long? = null,
    /** 带符号：购入为正，消耗/损坏为负。 */
    val changeQty: Int,
    val reason: StockChangeReason,
    /** 因建卷而消耗时回指该卷，便于从胶卷详情追溯库存来源。 */
    val linkedRollId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
