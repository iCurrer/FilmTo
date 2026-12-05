package com.filmto.app.feature.film

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.FormDivider
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.SettingDateRow
import com.filmto.app.core.ui.component.SettingNoteField
import com.filmto.app.core.ui.component.SettingPickerRow
import com.filmto.app.core.ui.component.SettingStepperRow
import com.filmto.app.domain.model.CameraDevice
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.RollLimits
import com.filmto.app.feature.film.component.CameraPickerSheet
import com.filmto.app.feature.film.component.FilmStockCoverCard
import com.filmto.app.feature.film.component.FilmStockPickerSheet

/**
 * 新建胶卷页（D42 重写）。
 *
 * ## 交互模型：先选型号，再补三件事
 *
 * 页面自上而下是「这是什么卷 → 装在哪台机器上 → 什么时候装的 → 什么时候洗的」。
 * 胶卷的固有属性（ISO / 类型 / 画幅 / 默认张数）**全部由型号带入**，
 * 用户在这一页只填"这一卷独有"的信息。这是它与 D40/D41 那版最根本的差别：
 * 那一版要用户为每一卷重抄一遍型号规格，抄错一次 ISO 就永久写进档案。
 *
 * ## 顶栏不放「保存」
 *
 * 与 D41 同一条结论：底部「创建胶卷」是唯一提交动作，同一动作不出现两次。
 *
 * ## 底部按钮常驻
 *
 * `Scaffold` 的 `bottomBar` 而不是列表末尾的一个按钮：这一页内容会随键盘与
 * 字号变高，把提交按钮放在滚动末尾意味着小屏用户每次都要划到底。
 * 常驻按钮 + `imePadding()` 保证键盘弹出时它仍在手指能到的地方。
 *
 * @param form 当前表单。所有字段都是受控的，页面自己不存草稿。
 * @param onBack 返回。**不在这里清表单**——清理是 Route 的职责，
 *   因为创建成功与手动返回两条路径都要清，而这里只有一条。
 */
@Composable
fun RollCreateScreen(
    form: RollCreateForm,
    stocks: List<FilmStockOption>,
    cameras: List<CameraDevice>,
    /** 型号 → 剩余库存（D55）。未登记库存的型号不显示这一行。 */
    remainingByKey: Map<String, Int>,
    isSubmitting: Boolean,
    onBack: () -> Unit,
    onStockSelected: (FilmStockOption) -> Unit,
    onCameraSelected: (Long?) -> Unit,
    onCameraAdded: (String) -> Unit,
    onLoadedAtChange: (Long?) -> Unit,
    onDevelopedAtChange: (Long?) -> Unit,
    onFramesStep: (Int) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    var showStockPicker by rememberSaveable { mutableStateOf(false) }
    var showCameraPicker by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    // 有输入时返回先问一句。系统返回键与顶栏返回走同一个判断，
    // 否则两条路会给出不同行为（一个弹窗、一个直接走）
    val requestBack: () -> Unit = {
        if (form.hasInput) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = form.hasInput) { showDiscardDialog = true }

    val cameraName = cameras.firstOrNull { it.id == form.cameraId }?.displayName.orEmpty()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(modifier = Modifier.statusBarsPadding()) {
                ScreenTopBar(
                    title = stringResource(R.string.roll_create_title),
                    onBack = requestBack,
                )
            }
        },
        bottomBar = {
            SubmitBar(isSubmitting = isSubmitting, onSubmit = onSubmit)
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .imePadding(),
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            FilmStockCoverCard(
                stock = form.stock,
                onChangeClick = { showStockPicker = true },
            )

            Spacer(modifier = Modifier.height(16.dp))

            SettingPickerRow(
                iconRes = R.drawable.ic_field_camera,
                label = stringResource(R.string.roll_field_camera),
                value = cameraName,
                placeholder = stringResource(R.string.roll_field_camera_hint),
                onClick = { showCameraPicker = true },
            )
            FormDivider()

            SettingDateRow(
                iconRes = R.drawable.ic_field_date,
                label = stringResource(R.string.roll_field_loaded_at),
                value = form.loadedAt,
                onValueChange = onLoadedAtChange,
                placeholder = stringResource(R.string.roll_loaded_at_hint),
            )
            FormDivider()

            SettingStepperRow(
                iconRes = R.drawable.ic_field_frames,
                label = stringResource(R.string.roll_field_frames),
                valueText = stringResource(R.string.roll_frames_value, form.frames),
                onStep = onFramesStep,
                decreaseDescription = stringResource(R.string.roll_frames_decrease),
                increaseDescription = stringResource(R.string.roll_frames_increase),
                // 边界处禁用按钮只是提示"到头了"，真正的夹取在 framesStepped
                canDecrease = form.frames > RollLimits.FRAMES_RANGE.first,
                canIncrease = form.frames < RollLimits.FRAMES_RANGE.last,
            )
            FormDivider()

            SettingDateRow(
                iconRes = R.drawable.ic_field_date,
                label = stringResource(R.string.roll_field_developed_at),
                value = form.developedAt,
                onValueChange = onDevelopedAtChange,
                placeholder = stringResource(R.string.roll_field_developed_at_hint),
            )

            if (form.developedAt != null) {
                Text(
                    text = stringResource(R.string.roll_developed_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            SettingNoteField(
                iconRes = R.drawable.ic_field_note,
                label = stringResource(R.string.roll_field_note),
                value = form.note,
                onValueChange = onNoteChange,
                placeholder = stringResource(R.string.roll_field_note_hint),
                maxLength = RollLimits.MAX_NOTE_LENGTH,
                modifier = Modifier.padding(top = 12.dp),
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showStockPicker) {
        FilmStockPickerSheet(
            stocks = stocks,
            selectedKey = form.stock?.key,
            remainingByKey = remainingByKey,
            onSelect = { option ->
                onStockSelected(option)
                showStockPicker = false
            },
            onDismiss = { showStockPicker = false },
        )
    }

    if (showCameraPicker) {
        CameraPickerSheet(
            cameras = cameras,
            selectedId = form.cameraId,
            onSelect = { id ->
                onCameraSelected(id)
                showCameraPicker = false
            },
            onAdd = onCameraAdded,
            onDismiss = { showCameraPicker = false },
        )
    }

    if (showDiscardDialog) {
        DiscardDialog(
            onDismiss = { showDiscardDialog = false },
            onConfirm = {
                showDiscardDialog = false
                onBack()
            },
        )
    }
}

/**
 * 底部提交区。
 *
 * 提交中把文案换成进度圈而不是只把按钮变灰：这一页的创建会写 36 行帧记录，
 * 慢设备上有一两秒等待，一个灰掉的按钮说不清"是在处理还是卡住了"。
 *
 * 禁用态把容器降到 35% 不透明：内容是进度圈不是文字，不受 §1.1 的对比度约束；
 * 用 M3 默认的 `onSurface @12%` 会让按钮在浅底上直接消失。
 */
@Composable
private fun SubmitBar(
    isSubmitting: Boolean,
    onSubmit: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Text(
                        text = stringResource(R.string.roll_create_action_busy),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.roll_create_action_bottom),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscardDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.roll_create_discard_title)) },
        text = { Text(text = stringResource(R.string.roll_create_discard_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(text = stringResource(R.string.roll_create_discard_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.roll_create_discard_cancel))
            }
        },
    )
}
