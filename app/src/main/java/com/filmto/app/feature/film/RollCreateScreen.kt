package com.filmto.app.feature.film

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.FormDateRow
import com.filmto.app.core.ui.component.FormDivider
import com.filmto.app.core.ui.component.FormTextFieldRow
import com.filmto.app.core.ui.component.ScreenTopBar

/**
 * 新建胶卷页（D40）。
 *
 * 七个字段：品牌、型号、感光度、画幅、可拍张数、装卷日期、备注。
 *
 * 版式与其他表单页共用 `core/ui/component/FormRows.kt` 的三个原子件
 * （行式布局、定宽标签、可清空的日期行），不是复制粘贴出来的第二套。
 *
 * ## 为什么品牌与型号分开填
 *
 * `film_stocks` 上有 `(brand, model)` 唯一索引，而这正是"复用型号"的判据：
 * 用户建第二卷 Portra 400 时，只要品牌与型号都对上，就会复用同一条型号资料，
 * 不会在型号库里堆出一堆 `Kodak Portra 400` / `kodak portra 400` / `Portra 400`。
 * 合成一栏填的话，这个判断就退化成了字符串猜测。
 *
 * ## 提交流程
 *
 * 创建 = 查或建型号 → 建卷 → 按「可拍张数」一次生成整卷的帧，三步在同一个事务里
 * （D40）。所以这个按钮会写 1 + 1 + 36 行，比普通表单重，提交期间要禁用。
 *
 * @param isSubmitting 提交中：顶栏换成进度圈并禁用，避免连点建出两卷。
 */
@Composable
fun RollCreateScreen(
    form: RollCreateForm,
    onBack: () -> Unit,
    onBrandChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onIsoChange: (String) -> Unit,
    onFormatChange: (String) -> Unit,
    onFramesChange: (String) -> Unit,
    onLoadedAtChange: (Long?) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    isSubmitting: Boolean = false,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    // 有输入时返回要二次确认。没填过就直接走——每次都拦会让对话框变成噪音，
    // 用户几轮之后条件反射地点「放弃」，真丢东西那一次也照样点
    val requestBack: () -> Unit = {
        if (form.hasInput) showDiscardDialog = true else onBack()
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
                title = stringResource(R.string.roll_create_title),
                onBack = requestBack,
                actions = {
                    SubmitAction(
                        isSubmitting = isSubmitting,
                        onClick = onSubmit,
                    )
                },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                FormTextFieldRow(
                    label = stringResource(R.string.roll_field_brand),
                    value = form.brand,
                    onValueChange = onBrandChange,
                    placeholder = stringResource(R.string.roll_field_brand_hint),
                )
                FormDivider()

                FormTextFieldRow(
                    label = stringResource(R.string.roll_field_model),
                    value = form.model,
                    onValueChange = onModelChange,
                    placeholder = stringResource(R.string.roll_field_model_hint),
                )
                FormDivider()

                // 数字字段给数字键盘：比让用户打了字母再报「要填数字」友好得多
                FormTextFieldRow(
                    label = stringResource(R.string.roll_field_iso),
                    value = form.iso,
                    onValueChange = onIsoChange,
                    placeholder = stringResource(R.string.roll_field_iso_hint),
                    keyboardType = KeyboardType.Number,
                )
                FormDivider()

                FormTextFieldRow(
                    label = stringResource(R.string.roll_field_format),
                    value = form.format,
                    onValueChange = onFormatChange,
                    placeholder = stringResource(R.string.roll_field_format_hint),
                )
                FormDivider()

                FormTextFieldRow(
                    label = stringResource(R.string.roll_field_frames),
                    value = form.nominalFrames,
                    onValueChange = onFramesChange,
                    placeholder = stringResource(R.string.roll_field_frames_hint),
                    keyboardType = KeyboardType.Number,
                )
                FormDivider()

                FormDateRow(
                    label = stringResource(R.string.roll_field_loaded_at),
                    value = form.loadedAt,
                    onValueChange = onLoadedAtChange,
                    placeholder = stringResource(R.string.edit_date_unset),
                )
                FormDivider()

                FormTextFieldRow(
                    label = stringResource(R.string.roll_field_note),
                    value = form.note,
                    onValueChange = onNoteChange,
                    placeholder = stringResource(R.string.roll_field_note_hint),
                    singleLine = false,
                    minLines = 2,
                )

                // 说明"创建时会写什么"，因为用户看不到帧被生成，但之后选帧时会用到
                Text(
                    text = stringResource(R.string.roll_create_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 20.dp, bottom = 24.dp),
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
            title = { Text(text = stringResource(R.string.roll_create_discard_title)) },
            text = { Text(text = stringResource(R.string.roll_create_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.roll_create_discard_confirm),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(
                        text = stringResource(R.string.roll_create_discard_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
        )
    }
}

/**
 * 顶栏的创建动作。
 *
 * 用文字而不是对勾图标：这是本页唯一的提交动作，图标要用户猜。
 * **不禁用**（除提交中）：与编辑页不同，这里没有"没改动"的概念——
 * 空表单提交会得到「品牌不能为空」这种可行动的提示，比一个灰掉的按钮
 * 让用户猜"为什么不能点"更好。
 */
@Composable
private fun SubmitAction(
    isSubmitting: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = !isSubmitting,
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        if (isSubmitting) {
            val description = stringResource(R.string.roll_create_action_busy)
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .semantics { contentDescription = description },
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(R.string.roll_create_action),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
