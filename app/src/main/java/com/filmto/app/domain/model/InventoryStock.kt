package com.filmto.app.domain.model

/**
 * 一个胶卷型号的库存概览（D55）。
 *
 * 用户侧只有"一个型号一个剩余数"，没有批次、来源或 FIFO。
 * [remaining] 为 null 表示从未登记库存，与"登记过但已经用完"的 0 必须区分：
 * 前者不能再做盘点校正，后者可以重新入库。
 */
data class InventoryStock(
    val stockId: Long,
    val brand: String,
    val model: String,
    val format: String,
    val iso: Int,
    val filmType: FilmType,
    val cover: FilmCover?,
    val remaining: Int?,
    val usedRollCount: Int,
) {
    val displayName: String get() = filmDisplayName(brand, model) ?: model
    val isLow: Boolean get() = remaining != null && remaining <= LOW_STOCK_THRESHOLD

    private companion object {
        const val LOW_STOCK_THRESHOLD = 2
    }
}

/** 库存写入结果。输入非法与记录不存在必须与真正的存储失败分开。 */
sealed interface InventorySaveResult {
    data object Saved : InventorySaveResult
    data object Invalid : InventorySaveResult
    data object NotFound : InventorySaveResult
    data object Failed : InventorySaveResult
}

/** 库存数量的唯一校验口径：入库 1–9999，盘点后的剩余量 0–9999。 */
object InventoryQuantity {
    const val MAX = 9_999

    fun purchase(value: String): Int? = parse(value)?.takeIf { it in 1..MAX }

    fun remaining(value: String): Int? = parse(value)?.takeIf { it in 0..MAX }

    private fun parse(value: String): Int? = value.trim().toIntOrNull()
}
