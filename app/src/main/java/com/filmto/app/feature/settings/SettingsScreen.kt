package com.filmto.app.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.domain.model.LayoutMode

/**
 * 设置页（D29）。
 *
 * ## 版式
 *
 * 刻意做成「一页纸」：一个分组、两项选择、一句脚注，没有分组导航、没有二级页。
 * Apple 式设置在只有两三个选项时就是这种形态——分组本身是装饰，不是信息。
 *
 * ## 为什么用单选而不是开关
 *
 * 一个开关只能表达「是/否」，而排布方式是两种并列的形态，没有哪一种是「开」。
 * 用开关会让「关掉无界」听起来像「关掉某个功能」，而实际是「换回另一种排法」。
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onSelectLayoutMode: (LayoutMode) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        // 顶栏刻意做成只有一行文字的高度：这一页没有可操作项，做大标题栏是浪费
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.padding(start = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_back),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        Text(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SectionLabel(text = stringResource(R.string.settings_section_wall))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column {
                    LayoutModeRow(
                        title = stringResource(R.string.settings_layout_staggered),
                        description = stringResource(R.string.settings_layout_staggered_desc),
                        selected = state.layoutMode == LayoutMode.STAGGERED,
                        onClick = { onSelectLayoutMode(LayoutMode.STAGGERED) },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    LayoutModeRow(
                        title = stringResource(R.string.settings_layout_unbounded),
                        description = stringResource(R.string.settings_layout_unbounded_desc),
                        selected = state.layoutMode == LayoutMode.UNBOUNDED,
                        onClick = { onSelectLayoutMode(LayoutMode.UNBOUNDED) },
                    )
                }
            }

            Text(
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 32.dp),
                text = stringResource(
                    R.string.settings_unbounded_hint,
                    LayoutMode.UNBOUNDED_MIN_PHOTOS,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 分组标题。小一号、灰一档：它标识归属，不该跟内容抢注意力。 */
@Composable
private fun SectionLabel(text: String) {
    Text(
        modifier = Modifier.padding(start = 4.dp),
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * 一行排布方式。
 *
 * 整行可点（不只是文字），因为手指点的是"这一项"，不是某个字；
 * 命中区域小会让人反复点不中。
 */
@Composable
private fun LayoutModeRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val selectedLabel = stringResource(R.string.settings_layout_selected)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick, role = Role.RadioButton)
            .semantics {
                this.selected = selected
                if (selected) contentDescription = "$title，$description，$selectedLabel"
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                modifier = Modifier.padding(top = 2.dp),
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        // 选中标记：自绘勾。不引图标库，也不用 RadioButton——
        // 单选圆点在 iOS 语汇里是"多选一"，而这里的两项是两种形态，勾更准确
        if (selected) {
            SelectedMark()
        } else {
            Spacer(modifier = Modifier.size(MARK_SIZE))
        }
    }
}

private val MARK_SIZE = 18.dp

@Composable
private fun SelectedMark() {
    val color = MaterialTheme.colorScheme.onBackground
    Canvas(modifier = Modifier.size(MARK_SIZE)) {
        val path = Path().apply {
            moveTo(size.width * 0.14f, size.height * 0.54f)
            lineTo(size.width * 0.40f, size.height * 0.79f)
            lineTo(size.width * 0.88f, size.height * 0.21f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}
