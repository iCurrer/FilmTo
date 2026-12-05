package com.filmto.app.feature.album

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.rememberDockOccupiedHeight
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * 「影集」一级页面（D60）：**目前只是占位**，不接数据、不建影集、不放功能入口。
 *
 * ## 为什么宁可空着也不先摆一排按钮
 *
 * 影集的数据层只有删除时的引用清理（[AlbumDao]），建/读/改都还没有。
 * 若这里先摆「新建影集」再点了弹提示，用户会把它当成 bug——
 * 和首页那个「新建影集」只弹 pending 提示是同一个教训。
 * 所以这一版只说清楚「还没有」，等 F2 落地再把内容填进来。
 *
 * ## 骨架仍然做全
 *
 * 虽然没内容，它仍是**一级页面**：有 Dock、没有返回箭头，并且必须注册
 * [hazeSource]——漏注册的表现不是"这里没玻璃"，而是整个页面的小胶囊
 * 采到空 state，看起来像导航坏了（D52 的旧缺陷）。
 * 底部留白也走 [rememberDockOccupiedHeight]，与另外三个一级页同源。
 *
 * [AlbumDao]: com.filmto.app.data.local.dao.AlbumDao
 */
@Composable
fun AlbumScreen(
    glassBackdrop: HazeState,
    modifier: Modifier = Modifier,
) {
    val dockOccupiedHeight = rememberDockOccupiedHeight()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .hazeSource(glassBackdrop)
            .statusBarsPadding(),
    ) {
        ScreenTopBar(
            title = stringResource(R.string.album_title),
            onBack = null,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 32.dp,
                    end = 32.dp,
                    bottom = dockOccupiedHeight,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.album_placeholder_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    modifier = Modifier.padding(top = 8.dp),
                    text = stringResource(R.string.album_placeholder_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
