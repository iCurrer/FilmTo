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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.RollStatusChip
import com.filmto.app.core.ui.film.drawableResOrNull
import com.filmto.app.core.ui.film.labelRes
import com.filmto.app.domain.model.FrameCell
import com.filmto.app.domain.model.FilmRollDetail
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
 * ## 本轮仍不做状态流转
 *
 * 「送洗 / 取回」的按钮不在这一页。状态机（DATA_MODEL §5）要求每次流转都有
 * 对应的日期字段与前置条件校验，那是独立的一次改动；现在挂两个按钮，
 * 用户点了会得到"Cannot transition"或者更糟——静默什么都没发生。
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
}

@Composable
private fun DetailContent(
    detail: FilmRollDetail,
    onOpenFrame: (Int) -> Unit,
    onOpenPhoto: (Long) -> Unit,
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
            MetaPanel(detail = detail, modifier = Modifier.padding(bottom = 20.dp))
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
        detail.developedAt?.let { millis ->
            MetaRow(
                label = stringResource(R.string.roll_field_developed_at),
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
