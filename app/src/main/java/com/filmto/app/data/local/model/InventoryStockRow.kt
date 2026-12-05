package com.filmto.app.data.local.model

/** 库存列表投影：型号资料 + 当前剩余量 + 该型号的累计建卷数。 */
data class InventoryStockRow(
    val stockId: Long,
    val brand: String,
    val model: String,
    val format: String,
    val iso: Int,
    val filmType: String,
    val coverKey: String?,
    val remaining: Int?,
    val usedRollCount: Int,
)
