package com.filmto.app.feature.film.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.domain.model.CameraDevice

/**
 * 相机选择器（D42）。
 *
 * ## 空表是常态，不是异常
 *
 * `camera_devices` 从建库起就是空的（设备库页面还没做）。所以这里的第一屏
 * 大概率是空态，而空态的处理方式是**就地加一台**，不是"请先去设备库添加"——
 * 那句提示会把用户送进一个还不存在的页面。加完之后立即选中并关闭，
 * 这一卷就能接着建下去。
 *
 * ## 允许不选
 *
 * 需求明确"允许暂时为空"。所以底部常驻一个「这一卷先不选」，
 * 而不是靠 × 清除——清除只在"已经选了"时才有意义，跳过在两种状态下都成立。
 *
 * ## 同样禁用拖拽手势
 *
 * 与 `FilmStockPickerSheet` 是同一缺陷类：全高（这里是 0.7）Sheet 内嵌
 * `LazyColumn`，列表滚到顶后位移会交给 Sheet，与 `skipPartiallyExpanded`
 * 叠加成锚点反复切换。改回默认值会让上滑抖动复现，理由详见该文件顶部 KDoc。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraPickerSheet(
    cameras: List<CameraDevice>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var adding by rememberSaveable { mutableStateOf(false) }
    var draftName by rememberSaveable { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 见文件顶部 KDoc：全高 Sheet 内嵌 LazyColumn 时，拖拽与列表滚动互斥。
        sheetGesturesEnabled = false,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight(0.7f)
                .imePadding()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.camera_picker_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (adding) {
                AddCameraForm(
                    name = draftName,
                    onNameChange = { draftName = it },
                    onCancel = {
                        adding = false
                        draftName = ""
                    },
                    onConfirm = {
                        onAdd(draftName)
                        adding = false
                        draftName = ""
                    },
                )
            } else {
                if (cameras.isEmpty()) {
                    EmptyCameras(onAdd = { adding = true }, modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        items(items = cameras, key = { it.id }) { device ->
                            CameraRow(
                                name = device.displayName,
                                selected = device.id == selectedId,
                                onClick = { onSelect(device.id) },
                            )
                        }
                    }
                    TextButton(
                        onClick = { adding = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.camera_picker_add),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                TextButton(
                    onClick = { onSelect(null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.camera_picker_skip),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraRow(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = stringResource(R.string.stock_picker_selected),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun EmptyCameras(
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.camera_picker_empty_title),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.camera_picker_empty_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp),
        )
        Button(
            onClick = onAdd,
            shape = CircleShape,
            modifier = Modifier
                .padding(top = 20.dp)
                .height(48.dp),
        ) {
            Text(
                text = stringResource(R.string.camera_picker_add),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun AddCameraForm(
    name: String,
    onNameChange: (String) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val valid = name.isNotBlank()
    Column(modifier = Modifier.fillMaxHeight()) {
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text(stringResource(R.string.camera_picker_add)) },
            placeholder = { Text(stringResource(R.string.camera_add_placeholder)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
        if (!valid && name.isNotEmpty()) {
            Text(
                text = stringResource(R.string.camera_add_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.camera_add_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Button(
                onClick = onConfirm,
                enabled = valid,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Text(
                    text = stringResource(R.string.camera_add_confirm),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Box(modifier = Modifier.height(24.dp))
    }
}
