package com.filmto.app.feature.film

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filmto.app.R
import com.filmto.app.core.time.CalendarDate
import com.filmto.app.core.ui.component.FilmtoDatePickerDialog
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.RollStatusChip
import com.filmto.app.core.ui.component.actionLabelRes
import com.filmto.app.core.ui.component.dateLabelRes
import com.filmto.app.core.ui.film.drawableResOrNull
import com.filmto.app.core.ui.film.labelRes
import com.filmto.app.domain.model.FrameCell
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.model.RollTransition
import com.filmto.app.domain.model.nextTransition
import com.filmto.app.feature.film.component.FramePhotoPickerSheet
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 胶卷详情页（D42），D46 起承担帧关联入口。
 *
 * ## 整页只滚一次
 *
 * 头部（封面 + 元信息 + 帧标题）与帧网格在**同一个** `LazyVerticalGrid` 里，
 * 头部用 `GridItemSpan(maxLineSpan)` 占满整行。分开做（外层 Column + 内层网格）
 * 需要给网格算一个固定高度，而帧数是 1–120，算不出来——算错的后果是
 * 要么底部被截断，要么中间留一块空白。
 *
 * ## 帧号只在空格里显示
 *
 * 有照片的格子已经是一张图，再叠一个数字会遮住画面。用户要核对"这是第几帧"时，
 * 看的是它在网格里的位置（3 列，第 n 格就是第 n 帧），读屏则通过
 * `contentDescription` 念出帧号——两条路都不缺信息。
 *
 * ## 每一格都可点，但两件事不同（D46）
 *
 * - **空帧**：关联一张还没归帧的照片（[onOpenFrame]）；
 * - **有图的帧**：打开那张照片（[onOpenPhoto]）。
 *
 * 有图的帧**不允许**在这里被再挂一张：首页瀑布流与帧网格都只画主版本，
 * 后挂的那张会变成两处都看不见的幽灵记录。换图回到照片自己的档案编辑页。
 *
 * ## 状态流转只有一个入口（D47）
 *
 * 页面上**只有一个**推进按钮，文案由当前状态决定（开始拍摄 / 拍完了 / 送去冲洗 /
 * 取回成片）。状态机是单向的，跳级与回退在 `RollTransition` 里就没有类型可表达，
 * 所以这里不需要「取消送洗」「撤销取回」这类按钮——它们会造出一个
 * 数据上无法与正常路径区分的历史。
 *
 * 需要日期的两步（送洗 / 取回）先弹日历；前两步弹确认框。
 * 所有四步都在按钮下方写一句「状态只能向前，确认后不能撤回」：
 * 这是用户唯一需要事先知道的事实。
 */
@Composable
fun FilmRollDetailScreen(
    state: FilmRollDetailUiState,
    onBack: () -> Unit,
    picker: FramePickerUiState,
    onOpenFrame: (Int) -> Unit,
    onOpenPhoto: (Long) -> Unit,
    onDismissPicker: () -> Unit,
    onPickPhoto: (Long) -> Unit,
    advanceDialog: RollTransition?,
    onRequestAdvance: () -> Unit,
    onDismissAdvance: () -> Unit,
    onConfirmAdvance: (Long?) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenTopBar(
                title = stringResource(R.string.roll_detail_title),
                onBack = onBack,
            )

            when (state) {
                FilmRollDetailUiState.Loading -> LoadingState(
                    descriptionRes = R.string.roll_detail_loading_a11y,
                    modifier = Modifier.weight(1f),
                )

                FilmRollDetailUiState.Missing -> MessageState(
                    titleRes = R.string.roll_detail_missing_title,
                    descriptionRes = R.string.roll_detail_missing_description,
                    actionLabelRes = R.string.common_back,
                    onAction = onBack,
                    modifier = Modifier.weight(1f),
                )

                is FilmRollDetailUiState.Content -> DetailContent(
                    detail = state.detail,
                    onOpenFrame = onOpenFrame,
                    onOpenPhoto = onOpenPhoto,
                    onRequestAdvance = onRequestAdvance,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 挂帧失败要说清原因（帧被占了 / 照片没了），否则用户只看到"点了没反应"
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }

    if (picker is FramePickerUiState.Showing) {
        FramePhotoPickerSheet(
            state = picker,
            onPick = onPickPhoto,
            onDismiss = onDismissPicker,
        )
    }

    if (advanceDialog != null) {
        AdvanceDialog(
            transition = advanceDialog,
            onDismiss = onDismissAdvance,
            onConfirm = onConfirmAdvance,
        )
    }
}

@Composable
private fun DetailContent(
    detail: FilmRollDetail,
    onOpenFrame: (Int) -> Unit,
    onOpenPhoto: (Long) -> Unit,
    onRequestAdvance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(FRAME_COLUMNS),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            CoverHeader(detail = detail, modifier = Modifier.padding(bottom = 16.dp))
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            MetaPanel(detail = detail, modifier = Modifier.padding(bottom = 16.dp))
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            StatusAction(
                status = detail.status,
                onAdvance = onRequestAdvance,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.roll_detail_frames_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    // 用 shotFrameCount 而不是 photoCount：一帧多扫描版本时两者不等，
                    // 网格里能画出来的格子数才是用户看到的东西
                    text = stringResource(
                        R.string.roll_detail_frames_count,
                        detail.shotFrameCount,
                        detail.nominalFrames,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        items(items = detail.frames, key = { it.frameNo }) { cell ->
            FrameItem(
                cell = cell,
                // 空帧 → 关联照片；有图 → 打开那张照片。两件事不能合并：
                // 一个是写入，一个是读取，用户在两种格子上期待的动作本来就不同
                onClick = {
                    val photoId = cell.photoId
                    if (photoId != null) onOpenPhoto(photoId) else onOpenFrame(cell.frameNo)
                },
            )
        }
    }
}

@Composable
private fun CoverHeader(
    detail: FilmRollDetail,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val coverRes = detail.cover.drawableResOrNull()
            if (coverRes != null) {
                Image(
                    painter = painterResource(coverRes),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    text = detail.displayName.take(1).uppercase(),
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.roll_spec_line,
                        detail.format,
                        detail.iso,
                        stringResource(detail.filmType.labelRes()),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RollStatusChip(status = detail.status)
        }
    }
}

/**
 * 元信息。
 *
 * 只画**有值**的行（PRD F1「未填字段不出空占位」）：相机没选就不出现那一行，
 * 而不是显示"未记相机"——那会让页面看起来像缺了东西，其实用户是有意跳过的。
 * 例外是备注为空时整块不出现，理由相同。
 */
@Composable
private fun MetaPanel(
    detail: FilmRollDetail,
    modifier: Modifier = Modifier,
) {
    val zone = remember { ZoneId.systemDefault() }
    val formatter = remember(zone) { DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.getDefault()) }
    fun format(millis: Long): String =
        formatter.format(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())

    Column(modifier = modifier.fillMaxWidth()) {
        detail.cameraName?.takeIf { it.isNotBlank() }?.let { name ->
            MetaRow(
                label = stringResource(R.string.roll_field_camera),
                value = name,
            )
        }
        detail.loadedAt?.let { millis ->
            MetaRow(
                label = stringResource(R.string.roll_field_loaded_at),
                value = format(millis),
            )
        }
        detail.sentAt?.let { millis ->
            MetaRow(
                label = stringResource(R.string.roll_field_sent_at),
                value = format(millis),
            )
        }
        // 「冲洗」与「取回」在正常流转里是同一天（取回即冲洗完成），两行同值看起来像重复。
        // 但两者语义不同：`developedAt` 可能来自建卷时的补录（用户只记得洗好的日期），
        // 那时没有取回日。所以规则是「同值只画冲洗，不同值两行都画」——既不重复，也不丢信息
        detail.developedAt?.takeIf { it != detail.returnedAt }?.let { millis ->
            MetaRow(
                label = stringResource(R.string.roll_field_developed_at),
                value = format(millis),
            )
        }
        detail.returnedAt?.let { millis ->
            MetaRow(
                label = stringResource(R.string.roll_field_returned_at),
                value = format(millis),
            )
        }
        if (!detail.note.isNullOrBlank()) {
            MetaRow(
                label = stringResource(R.string.roll_field_note),
                value = detail.note.orEmpty(),
            )
        }
    }
}

@Composable
private fun MetaRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 状态推进按钮（D47）。
 *
 * 终态（已归档）什么都不画：那里没有"下一步"，画一个灰按钮等于承诺一个不存在的动作。
 *
 * 按钮下方那行小字不是免责声明，是**操作前提**：状态机单向且不可回退
 * （`DATA_MODEL §5`），用户点之前必须知道这一下之后回不去了。
 */
@Composable
private fun StatusAction(
    status: RollStatus,
    onAdvance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val next = status.nextTransition()
    if (next == null) return

    Column(modifier = modifier.fillMaxWidth()) {
        Button(
            onClick = onAdvance,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(next.actionLabelRes()))
        }
        Text(
            text = stringResource(R.string.roll_advance_irreversible),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * 流转确认（D47）。
 *
 * 需要日期的两步走日历，其余两步走确认框。**两步都必须有第二次点击**：
 * 「拍完了」一旦误触，这一卷就再也回不到「拍摄中」，而误触在滚动页面时很容易发生。
 */
@Composable
private fun AdvanceDialog(
    transition: RollTransition,
    onDismiss: () -> Unit,
    onConfirm: (Long?) -> Unit,
) {
    if (transition.needsDate) {
        // 默认选中今天：`DatePicker` 没有初始选中值时「确定」按钮拿不到值，
        // 点了会静默关窗，用户会以为坏了。绝大多数情况就是"今天送洗 / 今天取回"
        val today = remember {
            CalendarDate.todayStart(ZoneId.systemDefault(), System.currentTimeMillis())
        }
        FilmtoDatePickerDialog(
            initialValue = today,
            onDismiss = onDismiss,
            onConfirm = { date -> onConfirm(date) },
            title = transition.dateLabelRes()?.let { stringResource(it) },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = stringResource(
                        R.string.roll_advance_confirm_title,
                        stringResource(transition.actionLabelRes()),
                    ),
                )
            },
            text = {
                // 不在这里念目标状态名：按钮上已经是动词（「拍完了」），再念一遍
                // 状态名只是换个说法重复同一件事；用户真正需要知道的是"回不去"
                Text(text = stringResource(R.string.roll_advance_confirm_body))
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(null) }) {
                    Text(stringResource(R.string.roll_advance_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.edit_date_cancel))
                }
            },
        )
    }
}

/**
 * 帧网格的一格。
 *
 * [FrameCell.thumbnailPath] 非空但文件不存在时（外部清理过），`AsyncImage` 会画空白，
 * 那一格会变成一个和"未拍"一模一样的灰块。这在数据层修不了（检测文件存在要 IO），
 * 所以退而求其次：**未拍的格子画帧号、有照片的格子不画**，两者在视觉上仍然可分。
 *
 * 两种格子都可点（D46），读屏文案必须说明点下去会发生什么——只说"第 12 帧"，
 * 用户不知道这一格是能关联照片还是能看图。
 */
@Composable
private fun FrameItem(
    cell: FrameCell,
    onClick: () -> Unit,
) {
    val occupied = cell.photoId != null
    val description = if (occupied) {
        stringResource(R.string.roll_detail_frame_a11y, cell.frameNo)
    } else {
        stringResource(R.string.roll_detail_frame_empty_a11y, cell.frameNo)
    }

    Box(
        modifier = Modifier
            .aspectRatio(FRAME_ASPECT_RATIO)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClickLabel = null, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (occupied && !cell.thumbnailPath.isNullOrBlank()) {
            AsyncImage(
                model = File(cell.thumbnailPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = cell.frameNo.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
    }
}

/** 3 列：135 的 3:2 画幅在 3 列下每格约 108×72dp，能看清画面又不至于一屏只有 6 格。 */
private const val FRAME_COLUMNS = 3

/** 135 是 3:2；120 方画幅会被 Crop 裁掉两侧，可接受（网格是索引，不是相册）。 */
private const val FRAME_ASPECT_RATIO = 1.5f
