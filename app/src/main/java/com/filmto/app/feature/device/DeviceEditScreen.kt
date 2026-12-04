package com.filmto.app.feature.device

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.FormDivider
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.SettingNoteField
import com.filmto.app.core.ui.component.SettingTextRow
import com.filmto.app.core.ui.theme.FilmtoTheme
import com.filmto.app.domain.model.DeviceLimits
import com.filmto.app.domain.model.DeviceType

/**
 * 设备编辑页（F3，D51）。
 *
 * ## 版式与建卷页同一套
 *
 * 用的正是 §13.2 那套「摘要式行」（`SettingRows`）：图标 + 标签 + 右对齐值。
 * 理由也一样——这一页的值多半是**有默认值或可跳过的**，用户主要在核对；
 * 与档案编辑页那种「每个字段都要现敲」的编辑式行（`FormRows`）刻意分开。
 *
 * ## 类型为什么用两个 chip 而不是下拉
 *
 * 只有两种取值。下拉要点两下且把当前值藏起来；两个 chip 一眼看到全部选项，
 * 与胶卷库的筛选条也是同一种语言（`FilterChip`）。
 *
 * ## 归档入口在页底、不在卡片
 *
 * 删除类操作不该是卡片上的常驻按钮——设备页的主任务是"看一眼我有什么"。
 * 放进编辑页底部，用户已经明确"我进来改这台"，此时给出归档是合理的。
 * 归档后整页返回列表：留在原页面会让用户以为"还能撤销"。
 */
@Composable
fun DeviceEditScreen(
    form: DeviceEditForm,
    isSaving: Boolean,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onTypeChange: (DeviceType) -> Unit,
    onBrandChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onFormatChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onArchive: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        ScreenTopBar(
            title = stringResource(
                if (form.isNew) R.string.device_edit_create_title else R.string.device_edit_update_title,
            ),
            onBack = onBack,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // 已归档的设备要说明"保存不会让它复活"：否则用户改完保存，回列表还挂在
            // 归档区，会以为没保存成功
            if (form.isArchived) {
                Text(
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    text = stringResource(R.string.device_edit_archive_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SettingTextRow(
                        iconRes = R.drawable.ic_field_camera,
                        label = stringResource(R.string.device_field_name),
                        value = form.name,
                        onValueChange = onNameChange,
                        placeholder = stringResource(R.string.device_field_name_placeholder),
                        maxLength = DeviceLimits.MAX_NAME_LENGTH,
                    )
                    FormDivider()
                    TypeRow(selected = form.deviceType, onSelect = onTypeChange)
                    FormDivider()
                    SettingTextRow(
                        iconRes = R.drawable.ic_field_brand,
                        label = stringResource(R.string.device_field_brand),
                        value = form.brand,
                        onValueChange = onBrandChange,
                        placeholder = stringResource(R.string.device_field_brand_placeholder),
                        maxLength = DeviceLimits.MAX_BRAND_LENGTH,
                    )
                    FormDivider()
                    SettingTextRow(
                        iconRes = R.drawable.ic_field_camera,
                        label = stringResource(R.string.device_field_model),
                        value = form.model,
                        onValueChange = onModelChange,
                        placeholder = stringResource(R.string.device_field_model_placeholder),
                        maxLength = DeviceLimits.MAX_MODEL_LENGTH,
                    )
                    FormDivider()
                    SettingTextRow(
                        iconRes = R.drawable.ic_field_lens,
                        label = stringResource(R.string.device_field_format),
                        value = form.format,
                        onValueChange = onFormatChange,
                        placeholder = stringResource(R.string.device_field_format_placeholder),
                        maxLength = DeviceLimits.MAX_FORMAT_LENGTH,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SettingNoteField(
                        iconRes = R.drawable.ic_field_note,
                        label = stringResource(R.string.device_field_note),
                        value = form.note,
                        onValueChange = onNoteChange,
                        placeholder = stringResource(R.string.device_field_note_placeholder),
                        maxLength = DeviceLimits.MAX_NOTE_LENGTH,
                    )
                }
            }

            // 归档只在"已存在"时出现。新增一台还没保存的设备没有可归档的对象
            if (onArchive != null) {
                TextButton(
                    onClick = onArchive,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.device_edit_archive),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // 底部主按钮：与建卷页同一个规格（52dp 胶囊、h=16/v=12、imePadding）
        Button(
            onClick = onSave,
            enabled = form.canSubmit && !isSaving,
            shape = RoundedCornerShape(52.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(52.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Text(
                    text = stringResource(R.string.device_edit_save),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/** 类型行：两个 chip，与筛选条同一种语言。 */
@Composable
private fun TypeRow(
    selected: DeviceType,
    onSelect: (DeviceType) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.device_field_type),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        DeviceType.entries.forEach { type ->
            androidx.compose.material3.FilterChip(
                selected = type == selected,
                onClick = { onSelect(type) },
                label = { Text(stringResource(type.labelRes()), maxLines = 1) },
            )
        }
    }
}

@Preview(name = "设备编辑 · 新增", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 760)
@Composable
private fun DeviceEditPreview() {
    FilmtoTheme {
        DeviceEditScreen(
            form = DeviceEditForm(
                id = null,
                name = "爸爸的 FM2",
                brand = "Nikon",
                model = "FM2",
                format = "F 卡口",
                isLoading = false,
            ),
            isSaving = false,
            onBack = {},
            onNameChange = {},
            onTypeChange = {},
            onBrandChange = {},
            onModelChange = {},
            onFormatChange = {},
            onNoteChange = {},
            onSave = {},
            onArchive = null,
        )
    }
}
