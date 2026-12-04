package com.filmto.app.core.ui.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 「设置式」表单行：左侧图标 + 标签，右侧值。
 *
 * ## 与 `FormRows.kt` 的分工（不是重复实现）
 *
 * 两个文件看起来都在做"一行表单"，但**读法不同**：
 *
 * - `FormRows` 是**编辑式**：标签在左、值紧贴标签、无图标。眼睛从左往右扫，
 *   像在填一张表。档案编辑页用这一套。
 * - 本文件是**摘要式**：值右对齐、带字段图标、可进入的行在行尾给 chevron。
 *   眼睛先看右列的值（"这卷是什么"），需要改才往左找回标签。
 *
 * 判断依据不是风格偏好，而是**这一页的值是不是"挑进来的"**：建卷页七个字段里
 * 五个有默认值或来自选择器，用户多数时候只是在核对；编辑页每个字段都要现敲。
 *
 * 两条实现约束（都来自 DESIGN_BASELINE）：
 * 1. **触控目标 ≥ 48dp**（§4），所以 `IconButton` 一律 48dp，不为了行高好看缩到 40dp；
 * 2. **占位文字用 `onSurfaceVariant` 全值**，不叠 alpha。`InkSecondary @55%` 的
 *    合成对比度只有 1.95:1（§1.1），是"看起来更淡一点"的典型事故。
 */

/**
 * 一行的外壳：图标 + 标签 + 右侧槽位。
 *
 * `trailing` 拿到 `RowScope`，因为文本行需要 `Modifier.weight(1f)` 才能把值推到最右；
 * 而步进器不需要。统一由调用方决定，壳子不假设右侧是文本还是控件。
 *
 * @param minHeight 56dp：与 `FormRows` 的行高一致，两个页面的行间距在视觉上才是同一档。
 */
@Composable
fun SettingRow(
    @DrawableRes iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    minHeight: Dp = 56.dp,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            // 图标是装饰：标签已经把这个字段念出来了，读屏再念一次只是噪音
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            content = trailing,
        )
    }
}

/**
 * 可编辑的文本行（右对齐就地输入）。
 *
 * 右对齐是这一页的语言：值列对齐之后，用户扫一眼就能核对"品牌 Kodak / 型号 Gold 200"，
 * 左对齐会在标签宽度不一时锯齿状参差。输入框自身不画边框——整页只有备注是"输入框"，
 * 其余字段更像一列可改的值，给每个字段套一个描边盒子会让页面变成七张卡片（同 `FormRows` 的理由）。
 *
 * **读屏的已知缺口**：标签与输入框没有建立关联（Compose 没有 label 关联 API；M3 `TextField`
 * 的 `label` 参数带一套 56dp 描边容器，与本版式冲突）。读屏会先念标签、再念"编辑框 + 值"，
 * 顺序正确但没合并成一句。要修得等 `Modifier.semantics` 的文本域标签能力，本轮不猜 API。
 */
@Composable
fun SettingTextRow(
    @DrawableRes iconRes: Int,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    maxLength: Int = Int.MAX_VALUE,
) {
    SettingRow(iconRes = iconRes, label = label, modifier = modifier) {
        BasicTextField(
            value = value,
            // 截断在输入处而不是提交时：超长提交会得到一句"太长了"，但用户看不出是哪几个字
            onValueChange = { if (it.length <= maxLength) onValueChange(it) },
            modifier = Modifier.weight(1f),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
            ),
            // 光标用 primary：主题里它是墨色，与文字同族
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            decorationBox = { innerTextField ->
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

/**
 * 日期行：整行可点，尾部 chevron 表示"会开一个选择器"。
 *
 * 有值时多一个 × ——**没有它用户回不到「未填写」**：`DatePicker` 只能选一个新日期，
 * 没有"不选"这个选项（D39 同一个问题）。× 放在 chevron 左边，因为它是"改值"的前置动作，
 * 关掉整行入口会让用户以为这一行不能改了。
 */
@Composable
fun SettingDateRow(
    @DrawableRes iconRes: Int,
    label: String,
    value: Long?,
    onValueChange: (Long?) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    @StringRes clearDescriptionRes: Int = R.string.edit_date_clear,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    val formatter = remember(zone) {
        DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.getDefault())
    }

    SettingRow(
        iconRes = iconRes,
        label = label,
        modifier = modifier
            // role 给整行一个「按钮」的身份，但**不合并子节点**：
            // 合并会把尾部那个 × 一起吞掉，读屏再也点不到「清除日期」
            .semantics { role = Role.Button }
            .clickable { showPicker = true },
    ) {
        Text(
            text = value?.let { millis ->
                // 用本地日期格式化，不用 Instant.toString：后者带 T 和 Z
                formatter.format(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())
            } ?: placeholder,
            style = MaterialTheme.typography.bodyLarge,
            color = if (value == null) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.End,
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
                    contentDescription = stringResource(clearDescriptionRes),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
 * 步进器行：`− 36 张 +`。
 *
 * ## 为什么张数用步进器而不是输入框
 *
 * 这个字段 99% 的取值是 12 / 24 / 36 / 120 这几个整数，而且**有硬边界**（1–120，D40）。
 * 文本输入要处理空串、字母、越界三种错，还要弹一次数字键盘；步进器把这三个错误
 * 直接变成不可达状态——按钮在边界上禁用，用户看到的就是"到头了"。
 *
 * 按钮是 48dp（不是视觉上更紧凑的 40dp）：基线 §4 的触控下限，也是这一页唯一需要连点的地方。
 *
 * @param valueText 已带单位的显示文本（"36 张"）。单位放在胶囊里而不是行尾，
 *   是为了让"这是一个可调的数量"看起来像一个整体控件，而不是标签 + 数字 + 两个圆点。
 */
@Composable
fun SettingStepperRow(
    @DrawableRes iconRes: Int,
    label: String,
    valueText: String,
    onStep: (Int) -> Unit,
    decreaseDescription: String,
    increaseDescription: String,
    modifier: Modifier = Modifier,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true,
) {
    SettingRow(iconRes = iconRes, label = label, modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton(
                    iconRes = R.drawable.ic_step_minus,
                    description = decreaseDescription,
                    enabled = canDecrease,
                    onClick = { onStep(-1) },
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    // 44dp 下限：两位数（"120 张"）不加宽度会把胶囊挤到按钮里
                    modifier = Modifier.widthIn(min = 44.dp),
                )
                StepButton(
                    iconRes = R.drawable.ic_step_plus,
                    description = increaseDescription,
                    enabled = canIncrease,
                    onClick = { onStep(1) },
                )
            }
        }
    }
}

/**
 * 步进器的一个圆钮。
 *
 * 禁用态用 `onSurfaceVariant @38%`：这是**图标**不是文字，不受 §1.1 的文字对比度约束；
 * 用 `InkTertiary` 全值也够，但和"能点"的兄弟按钮区分不开。
 */
@Composable
private fun StepButton(
    @DrawableRes iconRes: Int,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            modifier = Modifier.size(18.dp),
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            },
        )
    }
}

/**
 * 选择器行：整行可点，点开一个 Sheet / Dialog 挑一个值。
 *
 * 与 [SettingDateRow] 的区别只在"打开什么"：日期行内部管一个 DatePicker，
 * 这一行把打开动作交给调用方——型号选择器和相机选择器是两块完全不同的大组件，
 * 塞进一个通用行里会让这个文件变成"什么都能开"的万能壳。
 *
 * [mergeDescendants] 在这里是对的（与日期行相反）：这一行**只有一个动作**，
 * 尾部只有装饰性 chevron，没有第二个可点元素。不合并的话读屏会停两次
 * （标签一次、值一次）。
 */
@Composable
fun SettingPickerRow(
    @DrawableRes iconRes: Int,
    label: String,
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingRow(
        iconRes = iconRes,
        label = label,
        modifier = modifier
            .semantics(mergeDescendants = true) { role = Role.Button }
            .clickable(onClick = onClick),
    ) {
        Text(
            text = value.ifEmpty { placeholder },
            style = MaterialTheme.typography.bodyLarge,
            color = if (value.isEmpty()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 备注：标签行 + 一块下沉底色的多行输入区 + 右下角字数。
 *
 * 备注是这一页**唯一**画盒子出来的字段：它是自由文本，长度与内容都不可预期，
 * 一个没有边界的多行区域会让用户不知道"能写到哪里"。其余字段是可核对的短值，不需要盒子。
 *
 * 字数上限在 [maxLength] 处硬截断，同时在右下角显示 `已写/上限`——
 * 只截断不显示计数的话，用户会以为键盘坏了。
 */
@Composable
fun SettingNoteField(
    @DrawableRes iconRes: Int,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    maxLength: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp),
            )
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 96dp ≈ 四行 23dp 行高：少于四行时这块区域看起来像个单选题的输入框
                        .heightIn(min = 96.dp),
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = { if (it.length <= maxLength) onValueChange(it) },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        minLines = 4,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    )
                }
                Text(
                    text = stringResource(R.string.setting_note_counter, value.length, maxLength),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 8.dp),
                )
            }
        }
    }
}
