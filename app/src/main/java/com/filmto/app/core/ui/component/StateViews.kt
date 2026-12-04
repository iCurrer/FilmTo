package com.filmto.app.core.ui.component

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 跨 feature 共用的「整页状态」组件。
 *
 * 抽取原因（D37）：此前首页与照片详情页各自写了一份加载态，函数体逐字相同；
 * 空态 / 失败态 / 详情页的「档案已不存在」又是同构的三份（标题 + 说明 + 一个动作）。
 * 这些组件与具体业务语义无关，留在各自的 feature 里意味着**改一次版式要改五处**。
 *
 * 为什么放在 `core/ui/component` 而不是 `feature/xxx/component`：
 * 它们是页面骨架的一部分，不是某个业务模块的私有件。任何一个新页面（胶卷列表、
 * 影集、导出）需要的都是同一套三态，放 feature 下必然被复制第二次。
 */

/**
 * 整页加载态。
 *
 * `fillMaxSize` 写在内部而不是要求调用方传：调用方通常只给 `weight(1f)`，
 * 而 `Box` 默认按内容包裹，不加满尺寸会让指示器贴在左上角。
 */
@Composable
fun LoadingState(
    @StringRes descriptionRes: Int,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(descriptionRes)
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            // 进度圈本身没有文字，读屏只能念出"进度条"；补一句业务语义
            modifier = Modifier.semantics { contentDescription = description },
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * 动作的视觉强调档位。
 *
 * 两档不是风格偏好，而是**语义差异**：
 * - [PRIMARY]：「库里什么都没有，你需要做一个动作」——空态的唯一出路，用实心胶囊按钮；
 * - [TEXT]：「这里出问题了 / 这条路走不通」——重试与返回都是次要动作，
 *   用文字按钮，避免在失败页上放一个比正文更抢眼的实心按钮。
 */
enum class MessageEmphasis { PRIMARY, TEXT }

/**
 * 居中消息块：标题 + 说明 + 单个动作。
 *
 * 对应四种场景：首页空态（PRIMARY）、首页读取失败（TEXT）、详情读取失败（TEXT）、
 * 详情「档案已不存在」（TEXT）。
 *
 * 刻意只接受**一个**动作：这两个场景里用户真正能做的事都只有一件，
 * 给两个按钮会让人先停下来读按钮，而不是读说明。
 */
@Composable
fun MessageState(
    @StringRes titleRes: Int,
    @StringRes descriptionRes: Int,
    @StringRes actionLabelRes: Int,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: MessageEmphasis = MessageEmphasis.TEXT,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            // 32dp 是两侧留白：说明文字在窄屏上会被迫折成很多短行，
            // 留白太少时整块读起来像一段被挤压的报错
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            modifier = Modifier.padding(top = 8.dp),
            text = stringResource(descriptionRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        when (emphasis) {
            MessageEmphasis.PRIMARY -> Button(
                // 24dp：与说明之间要有一眼可见的层级差，否则按钮像正文的一部分
                modifier = Modifier.padding(top = 24.dp),
                onClick = onAction,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    text = stringResource(actionLabelRes),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            MessageEmphasis.TEXT -> TextButton(
                modifier = Modifier.padding(top = 8.dp),
                onClick = onAction,
            ) {
                Text(
                    text = stringResource(actionLabelRes),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
