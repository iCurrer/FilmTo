package com.filmto.app.feature.film.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.film.drawableRes
import com.filmto.app.core.ui.film.drawableResOrNull
import com.filmto.app.core.ui.film.labelRes
import com.filmto.app.domain.model.FilmStockOption

/**
 * 建卷页顶部的胶卷封面块（D42）。
 *
 * ## 为什么封面不做"可更换"的按钮堆在图上
 *
 * 设计稿在封面右下角放了一个「更换封面」按钮。这里把入口拆成两个：
 * **点整张图**（大面积、拇指够得到）与右下方的**文字按钮「更换」**。
 * 图上的浮动按钮会遮住产品本体，而这张图是整页唯一的主视觉。
 *
 * ## 为什么图下方重复型号名
 *
 * 图里的罐头本身就印着 "Kodak Gold 200"，但那是**位图里的文字**：读屏读不到、
 * 搜索搜不到、自定义型号（无封面）更是完全没有。所以型号名必须在图上以文本形式
 * 出现一次，它是这一块的可访问名称，不是装饰。
 *
 * ## 图片比例 2:1 而不是原图的 3:2
 *
 * 原图 3:2 在 358dp 宽度下是 239dp 高，加上下面的信息行会占掉近半屏。
 * `ContentScale.Crop` 裁掉上下各 12.5%——胶卷主体在画面中段，裁掉的是台面与背景，
 * 主体完整。
 */
@Composable
fun FilmStockCoverCard(
    stock: FilmStockOption?,
    onChangeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val changeLabel = stringResource(R.string.roll_cover_change)
    val changeA11y = stringResource(R.string.roll_cover_change_a11y)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_ASPECT_RATIO)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .semantics {
                    role = Role.Button
                    // 整块图是一个按钮，只说"更换胶卷型号"——不必念出里面有什么
                    contentDescription = changeA11y
                }
                .clickable(onClick = onChangeClick),
        ) {
            val coverRes = stock?.cover.drawableResOrNull()
            if (coverRes != null) {
                Image(
                    painter = painterResource(coverRes),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                CoverPlaceholder(name = stock?.displayName)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.padding(end = 12.dp)) {
                Text(
                    text = stock?.displayName ?: stringResource(R.string.roll_field_film_stock_hint),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (stock == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (stock != null) {
                    Text(
                        text = stringResource(
                            R.string.roll_spec_line,
                            stock.format,
                            stock.iso,
                            stringResource(stock.filmType.labelRes()),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(onClick = onChangeClick) {
                Text(text = changeLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * 没有封面图时的占位（自定义型号）。
 *
 * 画型号名的首字而不是一个通用胶卷图标：用户自建过好几个型号时，
 * "K / F / I"至少能让他认出自己选的是哪一个，一个统一的图标什么信息都没有。
 */
@Composable
private fun CoverPlaceholder(name: String?) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = name?.trim()?.take(1)?.uppercase().orEmpty()
                .ifEmpty { stringResource(R.string.roll_cover_placeholder) },
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
        )
    }
}

/** 封面图宽高比。2:1 见 `FilmStockCoverCard` 的注释。 */
private const val COVER_ASPECT_RATIO = 2f
