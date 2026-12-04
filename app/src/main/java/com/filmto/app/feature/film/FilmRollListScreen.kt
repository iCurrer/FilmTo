package com.filmto.app.feature.film

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.labelRes
import com.filmto.app.core.ui.theme.CardShadowAmbient
import com.filmto.app.core.ui.theme.CardShadowSpot
import com.filmto.app.domain.model.FilmRollSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 胶卷列表页（D40）。
 *
 * Dock 第二个入口的落点。三个状态：读、空、失败；有内容时每卷一张卡片。
 *
 * 卡片用「白底 + 双层淡投影」而不是行分隔线，与首页统计条同一套材质语言：
 * 每一卷是独立的实体，不是一张表里的一行——行式列表会让用户以为能横滑删除或批量选中。
 *
 * **暂不支持点击进详情**：胶卷详情页（卷内 36 格缩略图、状态流转、送洗记录）属于
 * 下一步，本轮只到「能看到自己建过哪些卷」。所以卡片**不挂 clickable**——
 * 挂一个空 lambda 会让卡片产生涟漪反馈，用户以为点进去了只是没反应。
 *
 * @param onCreateClick 「新建胶卷」。空态与右下 FAB 共用同一个回调，两处不能出现不同行为。
 */
@Composable
fun FilmRollListScreen(
    state: FilmRollListUiState,
    onBack: () -> Unit,
    onCreateClick: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rolls = (state as? FilmRollListUiState.Content)?.rolls

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            ScreenTopBar(
                title = stringResource(R.string.film_title),
                onBack = onBack,
            )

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
                    if (state.rolls.isEmpty()) {
                        // 空态里已经有一个主按钮，就不再叠 FAB——同屏两个同义 CTA
                        // 会让用户犹豫该点哪个（首页也是这个处理）
                        MessageState(
                            titleRes = R.string.film_empty_title,
                            descriptionRes = R.string.film_empty_description,
                            actionLabelRes = R.string.film_action_create,
                            onAction = onCreateClick,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        RollList(
                            rolls = state.rolls,
                            modifier = Modifier.weight(1f),
                        )
                    }
            }
        }

        if (rolls != null && rolls.isNotEmpty()) {
            FloatingActionButton(
                onClick = onCreateClick,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 20.dp),
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.film_action_create),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun RollList(
    rolls: List<FilmRollSummary>,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(rolls, key = { it.id }) { roll ->
            RollCard(roll = roll)
        }
    }
}

/**
 * 一卷的卡片。
 *
 * 两行：型号 + 进度，第二行是「画幅 · ISO · 状态 · 装卷日期」。
 * 日期放在第二行末尾而不是单独一行：它是最不重要的信息，
 * 但缺了它用户无法判断"这是哪一卷"（同型号可能有好几卷）。
 */
@Composable
private fun RollCard(
    roll: FilmRollSummary,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val zone = remember { ZoneId.systemDefault() }
    val formatter = remember(zone) { DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.getDefault()) }

    val statusLabel = stringResource(roll.status.labelRes())
    val dateLabel = roll.loadedAt?.let { millis ->
        formatter.format(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())
    } ?: stringResource(R.string.film_card_no_date)

    // 合并成一个无障碍节点：读屏逐段念「12 张」「36 帧」「135」没有意义，
    // 整卷应该被念成一句话
    val description = "${roll.displayName}，$statusLabel，$dateLabel"

    Surface(
        modifier = modifier
            .fillMaxWidth()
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
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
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
                    text = stringResource(
                        R.string.film_card_progress,
                        roll.photoCount,
                        roll.nominalFrames,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = listOf(
                    roll.format,
                    "ISO ${roll.iso}",
                    statusLabel,
                    dateLabel,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
