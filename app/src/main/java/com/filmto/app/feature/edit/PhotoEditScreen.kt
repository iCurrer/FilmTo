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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmto.app.R
import com.filmto.app.core.time.CalendarDate
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.ScreenTopBar
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 照片档案编辑页（D39）。
 *
 * 五个可写字段：标题、备注、拍摄日期、冲洗日期、拍摄地点。
 * **关联字段（胶卷、设备、帧号）不出现在本页**——`film_rolls` 与 `camera_devices` 目前
 * 是空表且没有建卷建相机功能，选择器会是一个永远点不开的空下拉（D39）。
 *
 * 版式：行式表单，左侧固定宽度标签、右侧无边框输入，行间一条 `HorizontalDivider`。
 * 不用 M3 `OutlinedTextField`：它的 56dp 容器 + 描边 + 浮动标签会让九个字段变成
 * 九张卡片，与项目「Apple 式极简、层级靠留白不靠线条」的语言冲突。
 *
 * @param isSaving 保存中：顶栏按钮换进度圈并禁用。不是防抖，是防止连点写两次。
 */
@Composable
fun PhotoEditScreen(
    state: PhotoEditUiState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onLocationChange: (String) -> Unit,
    onShotAtChange: (Long?) -> Unit,
    onDevelopedAtChange: (Long?) -> Unit,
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
                    onTitleChange = onTitleChange,
                    onNoteChange = onNoteChange,
                    onLocationChange = onLocationChange,
                    onShotAtChange = onShotAtChange,
                    onDevelopedAtChange = onDevelopedAtChange,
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
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onLocationChange: (String) -> Unit,
    onShotAtChange: (Long?) -> Unit,
    onDevelopedAtChange: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = content.form

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        TextFieldRow(
            label = stringResource(R.string.edit_field_title),
            value = form.title,
            onValueChange = onTitleChange,
            placeholder = stringResource(R.string.edit_field_title_hint),
        )
        FormDivider()

        TextFieldRow(
            label = stringResource(R.string.edit_field_note),
            value = form.note,
            onValueChange = onNoteChange,
            placeholder = stringResource(R.string.edit_field_note_hint),
            singleLine = false,
            minLines = 3,
        )
        FormDivider()

        DateRow(
            label = stringResource(R.string.edit_field_shot_at),
            value = form.shotAt,
            onValueChange = onShotAtChange,
        )
        FormDivider()

        DateRow(
            label = stringResource(R.string.edit_field_developed_at),
            value = form.developedAt,
            onValueChange = onDevelopedAtChange,
        )
        FormDivider()

        TextFieldRow(
            label = stringResource(R.string.edit_field_location),
            value = form.locationText,
            onValueChange = onLocationChange,
            placeholder = stringResource(R.string.edit_field_location_hint),
        )

        // 把"这里改不了什么"写明：否则用户会一直找胶卷和帧号的入口
        Text(
            text = stringResource(R.string.edit_scope_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 20.dp, bottom = 24.dp),
        )
    }
}

@Composable
private fun FormDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

/**
 * 一行文本编辑。
 *
 * 用 `BasicTextField` 而不是 M3 `TextField`：后者的最小高度 56dp 是给带描边的
 * 独立输入框设计的，在这里每个字段都变成一个高盒子，行高被撑到两倍。
 *
 * 标签固定宽度 72dp 而不是 `wrapContent`：五个字段标签长度不一（两字到四字），
 * 跟着内容走会让输入框左边缘参差不齐。
 */
@Composable
private fun TextFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(72.dp)
                .padding(top = if (singleLine) 0.dp else 10.dp),
        )

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
            ),
            // 光标用 primary：主题里它是墨色，与文字同族，不会跳出一个刺眼的强调色
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            singleLine = singleLine,
            minLines = minLines,
            decorationBox = { innerTextField ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

/**
 * 日期行。
 *
 * 与文本行不同，它整行是按钮：点哪里都开日历。右侧的 × 只在有值时出现，
 * 用于清空——没有这个按钮，用户删掉日期后没法回到「未填写」。
 *
 * 显示与存储都走本地时区当天 00:00，换算在 [CalendarDate] 里做：
 * DatePicker 给的是 UTC 零点，直接存会在东八区显示成「08:00」（D39）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRow(
    label: String,
    value: Long?,
    onValueChange: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    val formatter = remember(zone) { DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.getDefault()) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics { role = Role.Button }
            .clickable { showPicker = true }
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
            text = value?.let { millis ->
                // 用本地日期格式化，不用 Instant.toString：后者带 T 和 Z
                formatter.format(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())
            } ?: stringResource(R.string.edit_date_unset),
            style = MaterialTheme.typography.bodyLarge,
            color = if (value == null) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (value != null) {
            IconButton(
                onClick = { onValueChange(null) },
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

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = value?.let { CalendarDate.toDatePickerMillis(it, zone) },
        )

        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        // 只在用户真的点了确定时才写回：取消不该改动表单
                        pickerState.selectedDateMillis?.let {
                            onValueChange(CalendarDate.fromDatePickerMillis(it, zone))
                        }
                        showPicker = false
                    },
                ) {
                    Text(
                        text = stringResource(R.string.edit_date_confirm),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(
                        text = stringResource(R.string.edit_date_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}
