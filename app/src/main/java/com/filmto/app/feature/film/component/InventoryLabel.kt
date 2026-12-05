package com.filmto.app.feature.film.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.filmto.app.R

/**
 * 剩余库存的一句文案（D55）。
 *
 * 型号选择器与库存页共用：两处各写一份，会出现"选择器说 3 卷、库存页说该补了"
 * 这种同一份数据两种口径的分裂。**未登记库存（null）返回 null，整行不画**——
 * 编一个"0 卷"会让从没录过库存的用户以为自己的卷丢了。
 */
@Composable
fun inventoryRemainingText(remaining: Int?): String? = when {
    remaining == null -> null
    remaining == 0 -> stringResource(R.string.inventory_remaining_empty)
    remaining <= LOW_STOCK_THRESHOLD -> stringResource(R.string.inventory_remaining_low, remaining)
    else -> stringResource(R.string.inventory_remaining, remaining)
}

/**
 * 低库存阈值。
 *
 * 取 2 而不是 1：一卷用掉之后就只剩 0，那时提示"该补了"其实已经晚了——
 * 用户是拿着手机在店里，需要的是"还能撑两次拍摄"的提前量。
 */
internal const val LOW_STOCK_THRESHOLD = 2
