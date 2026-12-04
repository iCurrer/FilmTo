package com.filmto.app.feature.film

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.RollStatusChip
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.labelRes
import com.filmto.app.core.ui.component.rememberDockOccupiedHeight
import com.filmto.app.core.ui.film.drawableResOrNull
import com.filmto.app.core.ui.film.labelRes
import com.filmto.app.core.ui.theme.CardShadowAmbient
import com.filmto.app.core.ui.theme.FilmtoTheme
import com.filmto.app.core.ui.theme.CardShadowSpot
import com.filmto.app.domain.model.FilmCover
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.RollCounts
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.model.RollListFilter
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 胶卷库（D40 建立，D43 改版为一级目的地）。
 *
 * ## 它是 tab，不是详情页的入口
 *
 * D40 时这一页是全屏二级页面：左上角返回箭头、没有底部 Dock。用户点 Dock 的「胶卷」，
 * 视觉上"跳走了"——底栏消失、多出一个返回箭头，再点返回又跳回首页。
 * 但底部导航的语义是**平级切换**，不是进栈。所以 D43 把三件事一起改了：
 *
 * 1. Dock 上移到 `FilmtoApp` 的 shell，首页与胶卷库共用同一个实例；
 * 2. 本页顶栏去掉返回箭头（`ScreenTopBar(onBack = null)`）——一级页面没有"上一级"；
 * 3. 底不画 Dock（画了就是第二条导航栏），内容底部只给 Dock 让位。
 *
 * ## 三段结构
 *
 * 顶栏（标题 + ＋） / 状态筛选条（全部 · 拍摄中 · 已冲洗） / 列表。
 *
 * 筛选条的三个数字来自**同一份卷列表**（`RollCounts`），不是三次查询：
 * 三个 chip 要同时显示数字，分三次算就是三次全表遍历，而且三次之间数据可能不同版。
 *
 * ## 卡片为什么带封面
 *
 * 型号是靠包装认的。同一个人手里可能同时有 Gold 200 和 ColorPlus 200——两张卡片
 * 文字只差一个词，扫一眼分不出来；封面是唯一的"一眼"识别依据。
 * 封面缺失（自定义型号）时画首字母占位，不留空框。
 *
 * @param onOpenRoll 点卡片进详情（二级页面，Dock 消失）。
 * @param onCreateClick 顶栏「＋」→ 新建胶卷（二级页面）。
 * @param onFilterSelect 切换筛选桶。选中项由 UiState 带着走，不在页面里存。
 * @param glassBackdrop shell 下发的 Dock 采样源：本页作为 source 注册，
 *   Dock 的玻璃才能采到卡片与页面底色（D43）。
 */
@Composable
fun FilmRollListScreen(
    state: FilmRollListUiState,
    onCreateClick: () -> Unit,
    onOpenRoll: (Long) -> Unit,
    onRetry: () -> Unit,
    onFilterSelect: (RollListFilter) -> Unit,
    glassBackdrop: HazeState,
    modifier: Modifier = Modifier,
) {
    // 滚动位置在这里持有（rememberSaveable 内部实现）：进详情再返回时由
    // `SaveableStateHolder` 按 ROUTE_FILM 这个 key 还原，用户回到原来的那几行
    val listState = rememberLazyListState()
    val currentFilter = (state as? FilmRollListUiState.Content)?.filter
    // 切桶回到顶部。不回去的话：在「全部」滚到第 15 卷，点「已冲洗」（只有 2 卷），
    // 列表会停在一个不存在的位置上，用户看到一片空白，以为这一栏坏了。
    //
    // 判据是"本页存活期间是否真的切过桶"而不是"当前是哪个桶"：`remember` 的初值就是
    // 进来时的桶，所以二级页面返回（整页重建）不会被弹回顶部，滚动位置照旧还原。
    var lastShownFilter by remember { mutableStateOf(currentFilter) }
    LaunchedEffect(currentFilter) {
        if (currentFilter != null && lastShownFilter != null && currentFilter != lastShownFilter) {
            listState.scrollToItem(0)
        }
        lastShownFilter = currentFilter
    }
    // Dock 是浮层，不参与布局：列表底部必须自己让出它的高度，
    // 否则最后一张卡永远被压在玻璃底下
    val dockOccupiedHeight = rememberDockOccupiedHeight()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // 整页作为 Dock 的采样源，而不是只给列表：载入中 / 失败态 / 空态
            // 没有 LazyColumn 可挂，Dock 会采到一片空白，看起来像一块白板
            .hazeSource(glassBackdrop),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            ScreenTopBar(
                title = stringResource(R.string.film_title),
                // 一级页面：没有返回箭头（D43）
                onBack = null,
            ) {
                IconButton(
                    onClick = onCreateClick,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.film_action_create),
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            when (state) {
                FilmRollListUiState.Loading -> LoadingState(
                    descriptionRes = R.string.film_loading_a11y,
                    modifier = Modifier.weight(1f),
                )

                FilmRollListUiState.Failed -> MessageState(
                    titleRes = R.string.film_error_title,
                    descriptionRes = R.string.film_error_description,
                    actionLabelRes = R.string.film_error_action,
                    onAction = onRetry,
                    modifier = Modifier.weight(1f),
                )

                is FilmRollListUiState.Content ->
                    // 一卷都没建过：不画筛选条。三个 chip 全写 0 是在展示"什么都没有"，
                    // 而这一屏真正该做的是让用户去建第一卷
                    if (state.counts.all == 0) {
                        MessageState(
                            titleRes = R.string.film_empty_title,
                            descriptionRes = R.string.film_empty_description,
                            actionLabelRes = R.string.film_action_create,
                            onAction = onCreateClick,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        RollFilterRow(
                            counts = state.counts,
                            selected = state.filter,
                            onSelect = onFilterSelect,
                        )

                        if (state.rolls.isEmpty()) {
                            // 建过卷、但这一桶是空的（比如还没洗完一卷）。
                            // 不给"重试"——数据没出错，只是不在这一栏
                            FilterEmptyState(
                                onShowAll = { onFilterSelect(RollListFilter.ALL) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            RollList(
                                rolls = state.rolls,
                                listState = listState,
                                bottomPadding = dockOccupiedHeight + 16.dp,
                                onOpenRoll = onOpenRoll,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
            }
        }
    }
}

/**
 * 状态筛选条。
 *
 * 三个 chip 横向排列，**数字写进 label**（「全部 12」）而不是做成右侧徽标：
 * 徽标要么挤掉文字、要么让 chip 高度不一致，三个并排时看起来像没对齐。
 *
 * 外层套 `horizontalScroll`：`fontScale 2.0` 时三个 chip 在 360dp 屏上放不下，
 * 硬挤会把"已冲洗"截断成"已冲"。
 */
@Composable
private fun RollFilterRow(
    counts: RollCounts,
    selected: RollListFilter,
    onSelect: (RollListFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filters = remember {
        listOf(
            RollListFilter.ALL to R.string.film_filter_all,
            RollListFilter.SHOOTING to R.string.film_filter_shooting,
            // 第四个桶（D47）：不做状态流转时它是空桶，做了之后「在冲印店」的卷
            // 必须有地方可去，否则用户点遍几个 chip 都找不到自己那卷
            RollListFilter.DEVELOPING to R.string.film_filter_developing,
            RollListFilter.DEVELOPED to R.string.film_filter_developed,
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        filters.forEach { (filter, labelRes) ->
            val count = when (filter) {
                RollListFilter.ALL -> counts.all
                RollListFilter.SHOOTING -> counts.shooting
                RollListFilter.DEVELOPING -> counts.developing
                RollListFilter.DEVELOPED -> counts.developed
            }
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = {
                    Text(
                        text = stringResource(
                            R.string.film_filter_with_count,
                            stringResource(labelRes),
                            count,
                        ),
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

/** 这一桶是空的。给一条回到「全部」的出口，否则用户会以为卷被删了。 */
@Composable
private fun FilterEmptyState(
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.film_filter_empty_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onShowAll) {
            Text(stringResource(R.string.film_filter_empty_action))
        }
    }
}

@Composable
private fun RollList(
    rolls: List<FilmRollSummary>,
    listState: LazyListState,
    bottomPadding: Dp,
    onOpenRoll: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(rolls, key = { it.id }) { roll ->
            RollCard(roll = roll, onClick = { onOpenRoll(roll.id) })
        }
    }
}

/**
 * 一卷的卡片（D43）。
 *
 * 三行信息 + 一块封面，顺序是「一眼认出来 → 规格对不对 → 到哪一步了」：
 *
 * | 位置 | 内容 | 为什么在这个位置 |
 * | --- | --- | --- |
 * | 左 | 型号封面 `72×48` | 型号靠包装认。同品牌不同型号的文字只差一个词 |
 * | 右上 | 「12 张 / 36 帧」 | 全卡唯一会变的数字，放惯用手一侧（右上）|
 * | 第 1 行 | 品牌 + 型号 | 主键 |
 * | 第 2 行 | `135 · ISO 400 · 彩色负片` | 一卷一卷比对规格时看的就是这三个 |
 * | 第 3 行 | 状态胶囊 + 装卷日期 | 状态决定"这卷还能不能继续拍"，日期用于区分同型号的两卷 |
 *
 * 日期放在第三行右侧而不是单独一行：它是最弱的线索，但缺了它用户分不清
 * "今年这卷"和"去年那卷"（同型号可能有好几卷）。
 */
@Composable
private fun RollCard(
    roll: FilmRollSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val zone = remember { ZoneId.systemDefault() }
    val formatter = remember(zone) { DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.getDefault()) }

    val statusLabel = stringResource(roll.status.labelRes())
    val progressLabel = stringResource(
        R.string.film_card_progress,
        roll.photoCount,
        roll.nominalFrames,
    )
    val specLabel = stringResource(
        R.string.roll_spec_line,
        roll.format,
        roll.iso,
        stringResource(roll.filmType.labelRes()),
    )
    val dateLabel = roll.loadedAt?.let { millis ->
        formatter.format(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())
    } ?: stringResource(R.string.film_card_no_date)

    // 合并成一个无障碍节点：读屏逐段念「12 张」「36 帧」「135」没有意义，
    // 整卷应该被念成一句话
    val description = "${roll.displayName}，$statusLabel，$progressLabel，$dateLabel"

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
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RollCover(roll = roll)
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = roll.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        // 「12 张 / 36 帧」而不是「12/36」：两个数字含义不同，
                        // 一个是已导入的照片数、一个是这一卷能拍多少张，光看比值分不清
                        text = progressLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Text(
                    text = specLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Row(
                    modifier = Modifier.padding(top = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RollStatusChip(status = roll.status)
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * 卡片左侧的型号封面。
 *
 * `72×48`（3:2）与封面原图同比例，`Crop` 不会切掉罐头两端——这是 `56×40` 那个
 * 尺寸能认出型号的前提（§13.3）。列表里给得比选择器大一档：这里没有名字说明，
 * 图就是唯一识别依据。
 *
 * 自定义型号没有封面，画首字母占位而不是空框：空框会被读成"图挂了"。
 */
@Composable
private fun RollCover(roll: FilmRollSummary) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .width(72.dp)
            .height(48.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val coverRes = roll.cover.drawableResOrNull()
        if (coverRes != null) {
            Image(
                painter = painterResource(coverRes),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = roll.displayName.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
    }
}

/**
 * 版式校准预览（D43）。
 *
 * 三张样例卷**只存在于 Preview**，不进生产代码也不进数据库（AGENTS.md 禁止编造业务实体）。
 * 用途是在没有真机的时候核对：封面 `72×48` 与三行文字的基线、chip 与日期的行距、
 * 以及"最后一屏最后一张卡"能否完整滚到 Dock 之上。
 *
 * 故意放了两卷同型号（Gold 200 / ColorPlus 200）：这两张卡文字只差一个词，
 * 封面是否真的能被认出来，就看这一屏。
 */
@Preview(name = "胶卷库 · 有内容", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 780)
@Composable
private fun FilmRollListContentPreview() {
    val rolls = listOf(
        FilmRollSummary(
            id = 1,
            brand = "Kodak",
            model = "Gold 200",
            format = "135",
            iso = 200,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.GOLD_200,
            nominalFrames = 36,
            status = RollStatus.SHOOTING,
            loadedAt = 1_763_000_000_000,
            sentAt = null,
            returnedAt = null,
            photoCount = 12,
        ),
        FilmRollSummary(
            id = 2,
            brand = "Kodak",
            model = "ColorPlus 200",
            format = "135",
            iso = 200,
            filmType = FilmType.COLOR_NEGATIVE,
            cover = FilmCover.COLORPLUS_200,
            nominalFrames = 36,
            status = RollStatus.RETURNED,
            loadedAt = 1_762_000_000_000,
            sentAt = null,
            returnedAt = null,
            photoCount = 36,
        ),
        // 自定义型号 + 未填装卷日期：验证首字母占位与「未记装卷日期」
        FilmRollSummary(
            id = 3,
            brand = "",
            model = "分装卷",
            format = "135",
            iso = 400,
            filmType = FilmType.UNKNOWN,
            cover = null,
            nominalFrames = 24,
            status = RollStatus.NOT_STARTED,
            loadedAt = null,
            sentAt = null,
            returnedAt = null,
            photoCount = 0,
        ),
    )
    FilmtoTheme {
        FilmRollListScreen(
            state = FilmRollListUiState.Content(
                rolls = rolls,
                counts = RollCounts(all = 3, shooting = 2, developing = 0, developed = 1),
                filter = RollListFilter.ALL,
            ),
            onCreateClick = {},
            onOpenRoll = {},
            onRetry = {},
            onFilterSelect = {},
            glassBackdrop = rememberHazeState(),
        )
    }
}

/** 筛选桶为空：不能显示"还没有胶卷"，那是另一件事。 */
@Preview(name = "胶卷库 · 桶为空", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 560)
@Composable
private fun FilmRollListFilterEmptyPreview() {
    FilmtoTheme {
        FilmRollListScreen(
            state = FilmRollListUiState.Content(
                rolls = emptyList(),
                counts = RollCounts(all = 4, shooting = 4, developing = 0, developed = 0),
                filter = RollListFilter.DEVELOPED,
            ),
            onCreateClick = {},
            onOpenRoll = {},
            onRetry = {},
            onFilterSelect = {},
            glassBackdrop = rememberHazeState(),
        )
    }
}
