package com.filmto.app.feature.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmto.app.R
import com.filmto.app.core.ui.component.FormDateRow
import com.filmto.app.core.ui.component.FormDivider
import com.filmto.app.core.ui.component.FormTextFieldRow
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.ScreenTopBar

/**
 * 照片档案编辑页（D39 / D40）。
 *
 * 七个可写字段：标题、备注、拍摄日期、冲洗日期、拍摄地点，以及 D40 补上的
 * **所属胶卷**与**帧号**。相机仍不在本页——`camera_devices` 是空表且没有建相机功能，
 * 做出来会是一个永远点不开的空下拉。
 *
 * 版式：行式表单，左侧固定宽度标签、右侧无边框输入，行间一条 `HorizontalDivider`。
 * 不用 M3 `OutlinedTextField`：它的 56dp 容器 + 描边 + 浮动标签会让七个字段变成
 * 七张卡片，与项目「Apple 式极简、层级靠留白不靠线条」的语言冲突。
 *
 * @param options 胶卷与帧的下拉数据源。与 `state` 分开传入：它们在换卷时变化，
 *   而 `state` 只在表单值变化时变。
 * @param isSaving 保存中：顶栏按钮换进度圈并禁用。不是防抖，是防止连点写两次。
 */
@Composable
fun PhotoEditScreen(
    state: PhotoEditUiState,
    options: PhotoEditOptions,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onLocationChange: (String) -> Unit,
    onShotAtChange: (Long?) -> Unit,
    onDevelopedAtChange: (Long?) -> Unit,
    onRollSelect: (Long?) -> Unit,
    onFrameSelect: (Int?) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isSaving: Boolean = false,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    val content = state as? PhotoEditUiState.Content

    // 有未保存改动时返回要二次确认。没改过就直接走——每次都拦会让对话框变成噪音，
    // 用户几轮之后就条件反射地点「放弃」，真丢东西那一次也照样点
    val requestBack: () -> Unit = {
        if (content?.isDirty == true) showDiscardDialog = true else onBack()
    }

    BackHandler(onBack = requestBack)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding(),
        ) {
            ScreenTopBar(
                title = stringResource(R.string.edit_title),
                onBack = requestBack,
                actions = {
                    SaveAction(
                        enabled = content?.isDirty == true,
                        isSaving = isSaving,
                        onClick = onSave,
                    )
                },
            )

            when (state) {
                PhotoEditUiState.Loading ->
                    LoadingState(
                        descriptionRes = R.string.edit_loading_a11y,
                        modifier = Modifier.weight(1f),
                    )

                PhotoEditUiState.NotFound -> MessageState(
                    titleRes = R.string.edit_photo_gone,
                    descriptionRes = R.string.edit_photo_gone_description,
                    actionLabelRes = R.string.common_back,
                    onAction = onBack,
                    modifier = Modifier.weight(1f),
                )

                PhotoEditUiState.Failed -> MessageState(
                    titleRes = R.string.detail_error_title,
                    descriptionRes = R.string.detail_error_description,
                    actionLabelRes = R.string.detail_error_action,
                    onAction = onRetry,
                    modifier = Modifier.weight(1f),
                )

                is PhotoEditUiState.Content -> EditFormContent(
                    content = state,
                    options = options,
                    onTitleChange = onTitleChange,
                    onNoteChange = onNoteChange,
                    onLocationChange = onLocationChange,
                    onShotAtChange = onShotAtChange,
                    onDevelopedAtChange = onDevelopedAtChange,
                    onRollSelect = onRollSelect,
                    onFrameSelect = onFrameSelect,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(text = stringResource(R.string.edit_discard_title)) },
            text = { Text(text = stringResource(R.string.edit_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.edit_discard_confirm),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(
                        text = stringResource(R.string.edit_discard_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
        )
    }
}

/**
 * 顶栏的保存动作。
 *
 * 用文字而不是对勾图标：这是本页唯一的提交动作，图标要用户猜。
 * 没有改动时禁用——没有东西可保存，可点的「保存」会让人以为还有未落地的修改。
 */
@Composable
private fun SaveAction(
    enabled: Boolean,
    isSaving: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled && !isSaving,
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        if (isSaving) {
            val description = stringResource(R.string.edit_saving)
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .semantics { contentDescription = description },
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(R.string.edit_action_save),
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                },
            )
        }
    }
}

@Composable
private fun EditFormContent(
    content: PhotoEditUiState.Content,
    options: PhotoEditOptions,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onLocationChange: (String) -> Unit,
    onShotAtChange: (Long?) -> Unit,
    onDevelopedAtChange: (Long?) -> Unit,
    onRollSelect: (Long?) -> Unit,
    onFrameSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = content.form

    var showRollPicker by rememberSaveable { mutableStateOf(false) }
    var showFramePicker by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        FormTextFieldRow(
            label = stringResource(R.string.edit_field_title),
            value = form.title,
            onValueChange = onTitleChange,
            placeholder = stringResource(R.string.edit_field_title_hint),
        )
        FormDivider()

        FormTextFieldRow(
            label = stringResource(R.string.edit_field_note),
            value = form.note,
            onValueChange = onNoteChange,
            placeholder = stringResource(R.string.edit_field_note_hint),
            singleLine = false,
            minLines = 3,
        )
        FormDivider()

        FormDateRow(
            label = stringResource(R.string.edit_field_shot_at),
            value = form.shotAt,
            onValueChange = onShotAtChange,
            placeholder = stringResource(R.string.edit_date_unset),
        )
        FormDivider()

        FormDateRow(
            label = stringResource(R.string.edit_field_developed_at),
            value = form.developedAt,
            onValueChange = onDevelopedAtChange,
            placeholder = stringResource(R.string.edit_date_unset),
        )
        FormDivider()

        FormTextFieldRow(
            label = stringResource(R.string.edit_field_location),
            value = form.locationText,
            onValueChange = onLocationChange,
            placeholder = stringResource(R.string.edit_field_location_hint),
        )
        FormDivider()

        // 没建过卷时这一行禁用而不是隐藏：隐藏会让用户以为「这张照片不能挂卷」，
        // 禁用加一句"还没有胶卷"才说明是缺前置数据
        ChoiceRow(
            label = stringResource(R.string.edit_field_roll),
            value = options.rolls
                .firstOrNull { it.id == form.filmRollId }
                ?.label,
            placeholder = if (options.rolls.isEmpty()) {
                stringResource(R.string.edit_roll_empty)
            } else {
                stringResource(R.string.edit_roll_unset)
            },
            enabled = options.rolls.isNotEmpty(),
            onClick = { showRollPicker = true },
            onClear = if (form.filmRollId != null) ({ onRollSelect(null) }) else null,
        )
        FormDivider()

        // 帧号依赖卷：没选卷时禁用并直接写出原因，点下去没反应会被当成 bug
        ChoiceRow(
            label = stringResource(R.string.edit_field_frame),
            value = form.frameNo?.let { stringResource(R.string.edit_frame_label, it) },
            placeholder = if (form.filmRollId == null) {
                stringResource(R.string.edit_frame_need_roll)
            } else {
                stringResource(R.string.edit_frame_unset)
            },
            enabled = form.filmRollId != null && options.frames.isNotEmpty(),
            onClick = { showFramePicker = true },
            onClear = if (form.frameNo != null) ({ onFrameSelect(null) }) else null,
        )

        // 把"这里改不了什么"写明：否则用户会一直找相机与曝光参数的入口
        Text(
            text = stringResource(R.string.edit_scope_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 20.dp, bottom = 24.dp),
        )
    }

    if (showRollPicker) {
        PickerDialog(
            title = stringResource(R.string.edit_roll_pick_title),
            entries = options.rolls.map { roll ->
                PickerEntry(key = roll.id, label = roll.label, trailing = roll.detail)
            },
            selectedKey = form.filmRollId,
            onPick = { key ->
                onRollSelect(key)
                showRollPicker = false
            },
            onDismiss = { showRollPicker = false },
        )
    }

    if (showFramePicker) {
        PickerDialog(
            title = stringResource(R.string.edit_frame_pick_title),
            entries = options.frames.map { frame ->
                PickerEntry(
                    key = frame.frameNo.toLong(),
                    label = stringResource(R.string.edit_frame_label, frame.frameNo),
                    // 已占用不是禁止，是提示：一帧挂多张扫描版本是合法场景（DATA_MODEL §2 C2）
                    trailing = if (frame.occupied) {
                        stringResource(R.string.edit_frame_occupied)
                    } else {
                        null
                    },
                )
            },
            selectedKey = form.frameNo?.toLong(),
            onPick = { key ->
                onFrameSelect(key?.toInt())
                showFramePicker = false
            },
            onDismiss = { showFramePicker = false },
        )
    }
}

/**
 * 一个下拉选项。
 *
 * @param key 选中后回传给调用方。null 表示「不关联」那一项。
 * @param trailing 右侧的次要信息（卷的「135 · ISO 400」、帧的「已有照片」）。
 */
private data class PickerEntry(
    val key: Long?,
    val label: String,
    val trailing: String? = null,
)

/**
 * 通用选择对话框（D40）。
 *
 * 用 `AlertDialog` + `LazyColumn` 而不是 M3 `ExposedDropdownMenuBox`：
 * 后者要求把锚点 Composable 包在 Box 里并由它管理展开位置，会把"行式表单"
 * 的每一行都改写成带锚点的结构。这里只需要「点整行 → 弹列表 → 选一项」，
 * 一个对话框就够，也不用处理下拉菜单在小屏上被键盘顶飞的问题。
 *
 * 第一项固定是「不关联」：没有它，用户选错了卷就再也回不到"独立照片"状态。
 * 帧的选择器同样需要它——用户可能只想挂卷、不记得第几张。
 */
@Composable
private fun PickerDialog(
    title: String,
    entries: List<PickerEntry>,
    selectedKey: Long?,
    onPick: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                item {
                    PickerRow(
                        label = stringResource(R.string.edit_choice_clear),
                        trailing = null,
                        selected = selectedKey == null,
                        onClick = { onPick(null) },
                    )
                }
                items(entries, key = { it.key ?: -1L }) { entry ->
                    PickerRow(
                        label = entry.label,
                        trailing = entry.trailing,
                        selected = entry.key == selectedKey,
                        onClick = { onPick(entry.key) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.edit_choice_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
}

@Composable
private fun PickerRow(
    label: String,
    trailing: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/**
 * 一行「点开选择」。
 *
 * 与 [DateRow] 同构：整行是按钮，右侧有值时出现 ×。
 * 禁用时不用 `clickable(enabled = false)` 而是干脆不挂 `clickable`——
 * 后者会保留涟漪反馈，用户以为点到了只是没反应。
 */
@Composable
private fun ChoiceRow(
    label: String,
    value: String?,
    placeholder: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onClear: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(
                if (enabled) {
                    Modifier
                        .semantics { role = Role.Button }
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )

        Text(
            text = value ?: placeholder,
            style = MaterialTheme.typography.bodyLarge,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                value == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (onClear != null) {
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.edit_date_clear),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
