package com.filmto.app.feature.film.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filmto.app.R
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.feature.film.FramePickerUiState
import java.io.File

/**
 * 帧关联选择器（D46）：把还没归帧的照片挂到指定的一帧上。
 *
 * ## 为什么只列「还没归帧」的照片
 *
 * 候选的定义在数据层（`PhotoRecordDao.observeUnassigned`）。已经挂着帧的照片
 * 不出现在这里：允许从这一页把别的帧上的照片拉走，等于在**这一页**就能拆掉
 * 另一卷的关联，而那个页面不会留下任何"照片被搬走了"的痕迹。换帧回到照片自己的
 * 档案编辑页做——那里能看到它当前属于哪一卷第几帧。
 *
 * ## 为什么关掉拖拽手势
 *
 * 与型号 / 相机选择器同一个固有问题（D44）：内容是可滚动列表时，拖拽与滚动互斥，
 * 全高 Sheet 在两者之间反复切换锚点会表现为整窗震颤。保留列表滚动，关闭手势。
 * 关闭路径仍是三条：点遮罩、系统返回键、`onDismissRequest`。
 *
 * ## 加载态与空态必须分开
 *
 * [FramePickerUiState.Showing.choices] 为 null 是"还在读库"，空列表是"真的没有"。
 * 合并的话，面板打开的第一帧就会闪出「没有可关联的照片」，而用户明明刚导入过。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FramePhotoPickerSheet(
    state: FramePickerUiState.Showing,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 见文件顶部 KDoc 与 D44：手势与列表滚动只能保一个，保滚动
        sheetGesturesEnabled = false,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight(0.7f)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.roll_frame_picker_title, state.frameNo),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.roll_frame_picker_hint),
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when {
                state.choices == null -> LoadingState(
                    descriptionRes = R.string.roll_frame_picker_loading,
                    modifier = Modifier.weight(1f),
                )

                state.choices.isEmpty() -> EmptyChoices(modifier = Modifier.weight(1f))

                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(PICKER_COLUMNS),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(items = state.choices, key = { it.id }) { choice ->
                        ChoiceCell(choice = choice, onPick = onPick)
                    }
                }
            }
        }
    }
}

/**
 * 一张候选照片。
 *
 * 整个格子是点击区（不是只点图）：缩略图只有一百来 dp，让用户瞄准图片本身
 * 比瞄准格子难得多。读屏念一句「关联这张照片」——帧号已经在面板标题里念过，
 * 不必每格重复。
 */
@Composable
private fun ChoiceCell(
    choice: PhotoChoice,
    onPick: (Long) -> Unit,
) {
    val description = stringResource(R.string.roll_frame_picker_item_a11y)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onPick(choice.id) }
            .semantics { contentDescription = description },
    ) {
        AsyncImage(
            model = File(choice.thumbnailPath),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 空态。刻意不复用 `MessageState`：那个组件的契约是「标题 + 说明 + 一个动作」，
 * 而这里没有用户能执行的动作——能做的只有先去导入。硬塞一个「知道了」
 * 等于给一个假出口。
 */
@Composable
private fun EmptyChoices(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.roll_frame_picker_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.roll_frame_picker_empty_description),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** 3 列：与胶卷详情页的帧网格同一列数，选中的图和格子里的图大小一致。 */
private const val PICKER_COLUMNS = 3
