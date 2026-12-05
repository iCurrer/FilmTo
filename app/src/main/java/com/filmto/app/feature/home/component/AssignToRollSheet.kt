package com.filmto.app.feature.home.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.domain.model.FilmRollSummary

/**
 * 导入后归卷的目标卷选择（D56）。
 *
 * ## 只列卷，不列帧
 *
 * 批量归卷的落点由 `planFrameAssignment` 按扫描顺序自动排（第 i 张 → 第 i 个空位），
 * 用户在这里只回答一个问题：**这是哪一卷的扫描图**。挑帧是逐帧关联
 * （帧网格）该做的事，摆进批量入口会让"一键归 36 张"退化成 36 次选择。
 *
 * ## 每行给「已挂 N / M 张」而不是「剩 X 格」
 *
 * 「剩几格」要数空帧（照片数 ≠ 已占帧数：一帧可挂多张扫描版本），
 * 而这里要传达的只是"这卷大概还装得下"。拿 `photoCount` 与 `nominalFrames`
 * 两个已有字段对比就够了，为一句话多一次全表统计不值。
 *
 * ## 不在这里建卷的表单
 *
 * 「新建一卷」只负责导航（回到宿主的建卷流程）：建卷有型号、相机、日期
 * 十来个字段，塞进这个 Sheet 会让"选个目标"变成"填一份表"。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignToRollSheet(
    rolls: List<FilmRollSummary>,
    photoCount: Int,
    onPick: (Long) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight(0.8f)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.assign_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.assign_sheet_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            if (rolls.isEmpty()) {
                Text(
                    text = stringResource(R.string.assign_sheet_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    items(rolls, key = { it.id }) { roll ->
                        RollRow(roll = roll, onClick = { onPick(roll.id) })
                    }
                }
            }

            // 新建入口常驻：没有卷时它是唯一的出路，有卷时它是"这批是新拍的一卷"的出路
            Button(
                onClick = onCreateNew,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                Text(text = stringResource(R.string.assign_sheet_new_roll))
            }

            Text(
                text = stringResource(R.string.assign_sheet_photo_count, photoCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun RollRow(
    roll: FilmRollSummary,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = roll.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.assign_sheet_roll_meta,
                        roll.photoCount,
                        roll.nominalFrames,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
