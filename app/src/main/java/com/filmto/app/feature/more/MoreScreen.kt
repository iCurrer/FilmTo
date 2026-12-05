package com.filmto.app.feature.more

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.filmto.app.R
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.rememberDockOccupiedHeight

/**
 * 「更多」页（D17 的第三个 Dock 入口，D51 首次落点）。
 *
 * ## 为什么现在才做
 *
 * D42 起「新建影集」点了一直只弹提示，因为它没有落点。设备库是第一个真正
 * 需要"藏"到某个入口下的模块——它不该占 Dock（D60 起 Dock 四个位置：
 * 首页/影集/胶卷/更多，都是一级目的地），也不该塞进设置页（设置是偏好，设备是数据）。
 *
 * ## 这一页只放"有真实落点"的项
 *
 * 影集（D60 起有了自己的一级 tab，内容仍空）、备份都还没做，所以不列。
 * 列了然后点了弹提示，等于给用户看一张
 * 假菜单——比不列更糟。**这一页会随着模块落地变长**，那是它该有的样子。
 *
 * ## 视觉
 *
 * 与设置页同一套分组卡片（`Surface` + `16.dp` 圆角 + `HorizontalDivider`），
 * 因为这一页的性质就是"一份入口清单"，不需要任何视觉重量。
 */
@Composable
fun MoreScreen(
    onOpenDevices: () -> Unit,
    onOpenInventory: () -> Unit,
    glassBackdrop: HazeState,
    modifier: Modifier = Modifier,
) {
    val dockOccupiedHeight = rememberDockOccupiedHeight()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // 一级页面必须把自己注册成 Dock 的采样源（D43/D52）：
            // 小胶囊是 clear glass，采的是这个 state。漏注册的表现不是"跳变"，
            // 而是**那个页面上的 Dock 看起来是另一个东西**——主人报的
            // 「除了首页外其他页面的 dock 也是矩形的」里，有一半就是这里漏了
            .hazeSource(glassBackdrop)
            .statusBarsPadding(),
    ) {
        ScreenTopBar(
            title = stringResource(R.string.more_title),
            onBack = null,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SectionLabel(text = stringResource(R.string.more_section_library))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column {
                    MoreEntry(
                        iconRes = R.drawable.ic_field_camera,
                        title = stringResource(R.string.more_devices),
                        description = stringResource(R.string.more_devices_desc),
                        onClick = onOpenDevices,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    MoreEntry(
                        iconRes = R.drawable.ic_film_canister,
                        title = stringResource(R.string.more_inventory),
                        description = stringResource(R.string.more_inventory_desc),
                        onClick = onOpenInventory,
                    )
                }
            }

            // 给 Dock 让位：这一页没有列表，但最后一项仍可能被玻璃压住
            Column(modifier = Modifier.padding(bottom = dockOccupiedHeight + 16.dp)) {}
        }
    }
}

/** 一行入口：图标 + 标题 + 说明 + chevron。整行可点，触控高度 ≥ 56dp。 */
@Composable
private fun MoreEntry(
    iconRes: Int,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            // 装饰：标题已经说明这是什么
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                modifier = Modifier.padding(top = 2.dp),
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        modifier = Modifier.padding(start = 4.dp),
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
