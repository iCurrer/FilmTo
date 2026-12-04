package com.filmto.app.feature.home.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.filmto.app.domain.model.PhotoCard
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/** 列数。2 是手机竖屏上的默认，也是这个应用的内容节奏。 */
private const val COLUMNS = 2

/** 卡片之间的间隙。10dp：比 8 松一点，白边相纸叠在一起时不至于糊成一片。 */
private val ItemSpacing = 10.dp

/**
 * 普通模式：两列瀑布流（D29）。
 *
 * ## 为什么这里可以用 `LazyVerticalStaggeredGrid`
 *
 * 沉浸模式（[InfinitePhotoCanvas]）不能用它，原因是网格的 x 由列号决定、
 * 接缝是一条垂直线，斜向构图在那里做不出来（D25）。
 * **但这里恰恰要的就是整齐**：档案模式的用途是「一眼看清我拍了多少、有哪些」，
 * 交错的斜轴反而会让人扫不出顺序。用错了工具是灾难，用对了就是省下一整套自研布局。
 *
 * ## 不旋转
 *
 * 倾斜是沉浸模式的语言。这里每张照片都水平摆正——「普通模式」四个字就是这个意思。
 * 真在这里加 `rotationZ` 还会撞上另一个问题：瀑布流的条目贴边，旋转后的角会越过
 * 父容器被裁掉，或者在列间互相侵入。
 *
 * ## 画幅仍然是原生的（D26）
 *
 * `aspectRatio` 直接用 `rawAspectRatio`，不做档位吸附。所以一张 XPan 的 1:2.7
 * 就是一条长卡，一张 6×6 就是方的。卡片内图片用 `Fit`，因此不会裁掉任何画面；
 * 万一比例算错，表现是留白而不是静默裁切——暴露问题比掩盖问题好。
 *
 * @param state 由宿主持有，切换模式再切回来时滚动位置还在原处
 * @param contentTopPadding 顶部让位。网格铺满整屏（含状态栏区域），这个值等于顶栏
 *   的实测高度，让第一排照片的顶边正好落在顶栏下沿（D36）。滚动后照片会从顶栏底下
 *   穿过去，被顶栏的渐变玻璃糊掉——这是刻意的沉浸效果，不是遮挡 bug
 * @param contentBottomPadding 底部让位，让最后一行能滚到 Dock 上方
 */
@Composable
fun StaggeredPhotoGrid(
    cards: List<PhotoCard>,
    state: LazyStaggeredGridState,
    contentTopPadding: androidx.compose.ui.unit.Dp,
    contentBottomPadding: androidx.compose.ui.unit.Dp,
    onPhotoClick: (Long) -> Unit,
    glassBackdrop: HazeState,
    modifier: Modifier = Modifier,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(COLUMNS),
        state = state,
        modifier = modifier
            .fillMaxSize()
            .hazeSource(glassBackdrop),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentTopPadding,
            bottom = contentBottomPadding,
        ),
        verticalItemSpacing = ItemSpacing,
        horizontalArrangement = Arrangement.spacedBy(ItemSpacing),
    ) {
        items(
            items = cards,
            // key 用照片 id：导入新照片时，已有的卡片不会被重新绑定到别的数据上，
            // 图片也不会在滚动中重新解码一次
            key = { card -> card.id },
        ) { card ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // 原画幅（D26）：容器比例直接取原图比例，不吸附、不裁切
                    .aspectRatio(card.rawAspectRatio),
            ) {
                PhotoCardItem(
                    card = card,
                    onClick = { onPhotoClick(card.id) },
                )
            }
        }
    }
}

/** 供宿主在模式切换后恢复滚动位置时创建。 */
@Composable
fun rememberStaggeredGridState(): LazyStaggeredGridState = rememberLazyStaggeredGridState()
