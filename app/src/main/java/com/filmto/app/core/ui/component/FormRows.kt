package com.filmto.app.core.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.time.CalendarDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 行式表单的三个原子件：分隔线、文本行、日期行。
 *
 * 抽取原因：档案编辑页与建卷页是**同一套版式语言**——左侧固定宽度标签、
 * 右侧无边框输入、行间一条淡分隔线。第一版把这三个件写在编辑页里，
 * 建卷页出现时只能整段复制，而其中 60 行是注释解释过的边界
 * （为什么不用 `OutlinedTextField`、为什么标签定宽、为什么日期要换时区）。
 * 复制一份之后改一处漏一处，两页的输入体验就会不一致。
 *
 * ## 为什么不用 M3 `OutlinedTextField`
 *
 * 它的 56dp 容器 + 描边 + 浮动标签是给"独立的一两个输入框"设计的。
 * 一整页七八个字段各变成一个高盒子，读起来像七张卡片，
 * 与项目「Apple 式极简、层级靠留白不靠线条」的语言冲突。
 *
 * @param labelWidth 标签列宽。定宽而不是 `wrapContent`：标签字数从两字到四字不等，
 *   跟着内容走会让右侧输入框的左边缘参差不齐。
 */

/** 行间分隔线。`outlineVariant` 再降到 40%：全浓度会让每一行都像一格的表格。 */
@Composable
fun FormDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

/**
 * 一行文本编辑。
 *
 * @param keyboardType 数字字段传 [KeyboardType.Number]，让系统直接给数字键盘——
 *   比让用户打了字母再报错友好。
 */
@Composable
fun FormTextFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    labelWidth: androidx.compose.ui.unit.Dp = 72.dp,
    keyboardType: KeyboardType = KeyboardType.Text,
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
                .width(labelWidth)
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
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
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
 * 用于清空——**没有这个按钮，用户删掉日期后没法回到「未填写」**，
 * 因为 `DatePicker` 只能选一个新日期，没有"不选"这个选项。
 *
 * 显示与存储都走本地时区当天 00:00，换算在 [CalendarDate] 里做：
 * `DatePicker` 给的是 UTC 零点，直接存会在东八区显示成「08:00」（D39）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormDateRow(
    label: String,
    value: Long?,
    onValueChange: (Long?) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    labelWidth: androidx.compose.ui.unit.Dp = 72.dp,
    clearDescription: String? = null,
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
            modifier = Modifier.width(labelWidth),
        )

        Text(
            text = value?.let { millis ->
                // 用本地日期格式化，不用 Instant.toString：后者带 T 和 Z
                formatter.format(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())
            } ?: placeholder,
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
                    contentDescription = clearDescription
                        ?: stringResource(R.string.edit_date_clear),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showPicker) {
        FilmtoDatePickerDialog(
            initialValue = value,
            onDismiss = { showPicker = false },
            onConfirm = onValueChange,
        )
    }
}

/**
 * 日期选择对话框：两个日期行（本文件的 [FormDateRow]、`SettingRows.kt` 的 `SettingDateRow`）共用。
 *
 * 抽出来的唯一理由是**时区换算只许写一份**：`DatePicker` 返回 UTC 零点，
 * 直接存会在东八区显示成当天 `08:00`（D39）。两份实现里漏掉一次换算，
 * 就会有一半页面的日期显示成 08:00，而且只有真机才看得出来。
 *
 * @param onConfirm 只在用户点了「确定」时回调；取消不该改动表单。
 * @param title 可选的标题（D47）。同一套日历要用来选「送洗日期」与「取回日期」，
 *   没有标题时用户只看到「确定 / 取消」，答不出自己正在选哪个日期。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilmtoDatePickerDialog(
    initialValue: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    title: String? = null,
) {
    val zone = remember { ZoneId.systemDefault() }
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialValue?.let { CalendarDate.toDatePickerMillis(it, zone) },
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let {
                        onConfirm(CalendarDate.fromDatePickerMillis(it, zone))
                    }
                    onDismiss()
                },
            ) {
                Text(
                    text = stringResource(R.string.edit_date_confirm),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.edit_date_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    ) {
        // 标题放在 content 里而不是依赖 `DatePickerDialog.title`：本项目的 M3 版本
        // 没有那个参数（编译期就会报「No parameter with name 'title'」）。
        // content 是 ColumnScope，标题与日历上下叠放即可
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp),
            )
        }
        DatePicker(state = pickerState)
    }
}
