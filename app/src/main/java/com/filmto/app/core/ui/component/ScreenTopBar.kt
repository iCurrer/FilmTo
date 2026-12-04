package com.filmto.app.core.ui.component

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R

/**
 * 页面标准顶栏：可选返回 + 可选标题 + 右侧动作区。
 *
 * 抽取原因（D37）：详情页原本自己写了一份，而胶卷详情、影集详情、设置页需要的是
 * 完全相同的结构。留在某一个 feature 里，第二个使用方出现时必然复制一遍。
 *
 * 三条约束：
 * 1. **返回按钮固定在最左、触控区 48dp**（M3 `IconButton` 最小交互尺寸，也是
 *    PRD F1.1 对图标的统一要求），不允许某个页面为了"视觉平衡"缩小它；
 * 2. **标题为空时不占位**（PRD F1「未填字段不出空占位」）。标题区始终占 `weight(1f)`，
 *    空标题只是不画字，右侧动作区的位置不会因此跳动；
 * 3. **`onBack == null` 表示这是一级页面（D43）**：一级目的地由底部 Dock 承担全局返回，
 *    顶栏画返回箭头会误导用户"这里能退回上一级"。此时标题左移一个 16dp 页边距，
 *    不保留 48dp 的空白凹槽。
 *
 * D43 之前 `onBack` 是非空参数，胶卷列表页为了凑出一个返回箭头，只能把
 * 「点箭头回到首页」当成"返回"——而它其实是一次**切 tab**，不是退栈。
 *
 * @param onBack 为 null 时不画返回按钮（一级页面）。
 * @param actions 右侧动作槽。调用方自行决定放图标还是进度圈——顶栏不假设有几个动作。
 */
@Composable
fun ScreenTopBar(
    title: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    @StringRes backDescriptionRes: Int = R.string.common_back,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 56dp：与 M3 TopAppBar 的单行高度一致，比 48dp 的触控区多出的 8dp
            // 是上下呼吸量；标题用 titleLarge 时不会被挤到贴边
            .heightIn(min = 56.dp)
            // end 只留 4dp：右侧动作自带 48dp 触控区，其内部 padding 会形成视觉边距。
            // 若这里再留 16dp，图标会离屏幕边缘太远，和左侧返回键不对称。
            // start 也不在这里留：返回键自己带 4dp，没有返回键时标题直接用 16dp 页边距——
            // 统一在 Row 上留 4dp 会让一级页面的标题比内容缩进 4dp，看起来像没对齐
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(backDescriptionRes),
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                // 有返回键时标题紧跟其后（4dp 微调视觉对齐）；
                // 没有返回键时标题就是页面左边界，用 16dp 页边距（§4 档位），
                // 与下方内容的 16dp 缩进对齐
                .padding(start = if (onBack != null) 4.dp else 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (title != null) {
                Text(
                    text = title,
                    // titleLarge 而不是 headlineMedium：二级页的视觉主体是内容（照片、胶卷封面），
                    // 标题与首页同级会跟内容抢注意力
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        actions()
    }
}
