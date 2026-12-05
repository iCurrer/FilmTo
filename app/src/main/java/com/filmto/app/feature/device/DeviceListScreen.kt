package com.filmto.app.feature.device

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.rememberDockOccupiedHeight
import com.filmto.app.core.ui.theme.ArchivedSurface
import com.filmto.app.core.ui.theme.CardShadowAmbient
import com.filmto.app.core.ui.theme.CardShadowSpot
import com.filmto.app.core.ui.theme.FilmtoTheme
import com.filmto.app.domain.model.CameraDeviceDetail
import com.filmto.app.domain.model.DeviceType
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * 设备库（F3，D51）。
 *
 * ## 视觉与首页、胶卷库同一套
 *
 * 这一页不是"新发明一个风格"，而是照抄胶卷库已有的那套语言：
 *
 * | 元素 | 与哪一页一致 |
 * | --- | --- |
 * | 白底 + `18.dp` 圆角 + 8dp 双层淡投影的卡片 | 胶卷库卡片（§13.1） |
 * | 左封面 72×48 / 圆角 10dp | 胶卷库卡片（这里是图标位，尺寸与圆角照抄） |
 * | 三行信息：主标题 / 规格 / 状态 | 胶卷库卡片 |
 * | 顶栏 `ScreenTopBar` + 右侧 48dp「＋」 | 胶卷库 |
 * | 整页 `hazeSource` 让 Dock 采到像素 | 胶卷库（D43） |
 * | 底部让出 `rememberDockOccupiedHeight()` | 胶卷库（唯一算法） |
 *
 * **不做筛选条**：设备通常个位数，分桶会让每桶只剩一两项。
 *
 * ## 为什么没有"删除"
 *
 * PRD F3 的硬约束：被引用过的设备物理删除会让历史档案失去设备名。
 * 所以卡片上只有"归档"，且归档入口在编辑页而不是卡片右滑——卡片右滑需要用户
 * 先知道有这个手势，而设备页的删除是低频操作，不值得为它加一条隐藏路径。
 */
@Composable
fun DeviceListScreen(
    state: DeviceListUiState,
    onCreateClick: () -> Unit,
    onOpenDevice: (CameraDeviceDetail) -> Unit,
    onRetry: () -> Unit,
    glassBackdrop: HazeState,
    modifier: Modifier = Modifier,
) {
    val dockOccupiedHeight = rememberDockOccupiedHeight()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // 整页作为采样源：载入 / 失败 / 空态没有列表可挂，只给列表挂会让 Dock 采到白板
            .hazeSource(glassBackdrop),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            ScreenTopBar(
                title = stringResource(R.string.device_title),
                onBack = null,
            ) {
                IconButton(onClick = onCreateClick, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.device_action_create),
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            when (state) {
                DeviceListUiState.Loading -> LoadingState(
                    descriptionRes = R.string.device_loading_a11y,
                    modifier = Modifier.weight(1f),
                )

                DeviceListUiState.Failed -> MessageState(
                    titleRes = R.string.device_error_title,
                    descriptionRes = R.string.device_error_description,
                    actionLabelRes = R.string.device_error_action,
                    onAction = onRetry,
                    modifier = Modifier.weight(1f),
                )

                is DeviceListUiState.Content ->
                    if (state.isEmpty) {
                        MessageState(
                            titleRes = R.string.device_empty_title,
                            descriptionRes = R.string.device_empty_description,
                            actionLabelRes = R.string.device_action_create,
                            onAction = onCreateClick,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        DeviceList(
                            state = state,
                            bottomPadding = dockOccupiedHeight + 16.dp,
                            onOpenDevice = onOpenDevice,
                            modifier = Modifier.weight(1f),
                        )
                    }
            }
        }
    }
}

@Composable
private fun DeviceList(
    state: DeviceListUiState.Content,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onOpenDevice: (CameraDeviceDetail) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.active.isNotEmpty()) {
            item(key = "header-active") {
                SectionLabel(stringResource(R.string.device_section_active))
            }
            items(state.active, key = { it.id }) { device ->
                DeviceCard(device = device, onClick = { onOpenDevice(device) })
            }
        }

        if (state.archived.isNotEmpty()) {
            item(key = "header-archived") {
                SectionLabel(
                    text = stringResource(R.string.device_section_archived),
                    modifier = Modifier.padding(top = if (state.active.isEmpty()) 0.dp else 10.dp),
                )
            }
            items(state.archived, key = { it.id }) { device ->
                DeviceCard(device = device, onClick = { onOpenDevice(device) })
            }
        }
    }
}

/** 分组标题：与设置页同一个规格（小一号、灰一档），它标识归属，不跟内容抢注意力。 */
@Composable
private fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        modifier = modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * 一台设备的卡片。三行与胶卷库卡片同构：
 *
 * | 位置 | 内容 | 为什么 |
 * | --- | --- | --- |
 * | 左 | 48dp 图标块（机身 / 镜头两种线稿） | 类型是扫一眼就能分的东西，不必占一行字 |
 * | 第 1 行 | 显示名 | 用户起的名字，是唯一"找这台"的依据 |
 * | 第 2 行 | 品牌 · 型号 · 卡口 | 一卷一卷比对规格时看的就是这三个 |
 * | 第 3 行 | 「N 卷」或「没用过」 | 决定它能不能归档、也说明它在库里有多重 |
 *
 * 已归档的卡片走 [ArchivedSurface] 底 + 灰字：归档不是删除，它还在，只是不再参与新建。
 *
 * **不能用 `surfaceVariant`**（真机验收 D51 修复）：`#F2F2F2` 在 `#FAFAFA` 的页面上
 * 只差 1.073:1，卡片边界直接消失，看起来像"没画出来"。`#EDEDED` 是 1.122:1。
 *
 * 也不用 `alpha` 整体压淡——那会把图标与文字一起糊成一片，读起来像"坏了"。
 */
@Composable
private fun DeviceCard(
    device: CameraDeviceDetail,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val specText = device.specParts.joinToString(stringResource(R.string.device_spec_separator))
    val usageText = if (device.usedRollCount == 0) {
        stringResource(R.string.device_card_unused)
    } else {
        stringResource(R.string.device_card_usage, device.usedRollCount)
    }
    val typeText = stringResource(device.deviceType.labelRes())
    val description = listOfNotNull(
        device.displayName,
        typeText,
        specText.takeIf { it.isNotEmpty() },
        usageText,
        if (device.isArchived) stringResource(R.string.device_card_archived) else null,
    ).joinToString("，")

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .shadow(
                elevation = 8.dp,
                shape = shape,
                clip = false,
                ambientColor = CardShadowAmbient,
                spotColor = CardShadowSpot,
            ),
        shape = shape,
        color = if (device.isArchived) ArchivedSurface else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeviceIconBlock(device = device)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (device.isArchived) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (specText.isNotEmpty()) {
                    Text(
                        modifier = Modifier.padding(top = 2.dp),
                        text = specText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    modifier = Modifier.padding(top = 4.dp),
                    text = usageText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 左侧图标块。
 *
 * 尺寸 `72×48`、圆角 `10.dp` 与胶卷库卡片的封面位完全一致——两页并排看时
 * 左边缘是同一列，用户不会觉得"这两页不是一套"。
 *
 * 背景用 `surfaceVariant` 而不是彩色：设备没有封面图，彩色块会让列表看起来
 * 像一堆标签，而这一页真正的内容是名字。
 *
 * ## 已归档时的图标块（真机验收 D51 修复）
 *
 * 原来已归档卡片用 `surface`（纯白 `#FFFFFF`）当图标块底色，而卡片底是
 * [ArchivedSurface] `#EDEDED`——**图标块比卡片更亮**，凹陷感变成了"凸起一块白方糖"。
 * 真机量到的正是 255 vs 237。
 *
 * 现在归档态用 `surfaceVariant`（`#F2F2F2`），比卡片底深一档（1.046:1），
 * 与在用态的"浅底嵌在深底里"方向一致。
 */
@Composable
private fun DeviceIconBlock(device: CameraDeviceDetail) {
    Box(
        modifier = Modifier
            .size(width = 72.dp, height = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                // 两种状态都用 surfaceVariant：归档卡片的底已经比它深，
                // 反过来用 surface 会让图标块比卡片更亮（真机上是"凸起一块白方糖"）
                MaterialTheme.colorScheme.surfaceVariant,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                when (device.deviceType) {
                    DeviceType.CAMERA -> R.drawable.ic_field_camera
                    DeviceType.LENS -> R.drawable.ic_field_lens
                },
            ),
            // 类型已由读屏文案里的"机身 / 镜头"念出，图标再念一次是重复
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(name = "设备库 · 有内容", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 700)
@Composable
private fun DeviceListPreview() {
    val active = listOf(
        CameraDeviceDetail(
            id = 1,
            displayName = "爸爸的 FM2",
            brand = "Nikon",
            model = "FM2",
            deviceType = DeviceType.CAMERA,
            format = "F 卡口",
            note = null,
            usedRollCount = 6,
            isArchived = false,
        ),
        CameraDeviceDetail(
            id = 2,
            displayName = "50mm 定焦",
            brand = "Nikkor",
            model = "50mm f/1.8",
            deviceType = DeviceType.LENS,
            format = "F 卡口",
            note = null,
            usedRollCount = 0,
            isArchived = false,
        ),
    )
    val archived = listOf(
        CameraDeviceDetail(
            id = 3,
            displayName = "Pentax PC35AF-M",
            brand = "Pentax",
            model = null,
            deviceType = DeviceType.CAMERA,
            format = "135",
            note = null,
            usedRollCount = 3,
            isArchived = true,
        ),
    )
    FilmtoTheme {
        DeviceListScreen(
            state = DeviceListUiState.Content(active = active, archived = archived),
            onCreateClick = {},
            onOpenDevice = {},
            onRetry = {},
            glassBackdrop = rememberHazeState(),
        )
    }
}

@Preview(name = "设备库 · 空态", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 600)
@Composable
private fun DeviceListEmptyPreview() {
    FilmtoTheme {
        DeviceListScreen(
            state = DeviceListUiState.Content(active = emptyList(), archived = emptyList()),
            onCreateClick = {},
            onOpenDevice = {},
            onRetry = {},
            glassBackdrop = rememberHazeState(),
        )
    }
}
