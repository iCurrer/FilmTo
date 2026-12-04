package com.filmto.app.core.ui.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filmto.app.domain.model.RollStatus

/**
 * 胶卷状态胶囊（D43，从详情页抽出）。
 *
 * 「这一卷到哪一步了」在胶卷列表卡片与胶卷详情页上是**同一件事**，
 * 两处各写一个胶囊的结果是「列表里 26dp 高、详情里 30dp 高」这种说不清由来的差异，
 * 而且改配色时必有一处漏掉。
 *
 * 规格（DESIGN_BASELINE §13.5）：`surfaceVariant` 底 / `labelMedium` / `CircleShape`。
 * 不用颜色区分五个状态：`primary` 只有一枚，给「拍摄中」上色就等于给其余四个
 * 降级成灰，而「已拍完」和「冲洗中」同样需要被看见。层级靠**位置**（在卡片右侧、
 * 与日期同一行）而不是靠颜色。
 *
 * 状态 → 文案的映射在 `RollStatusLabel.kt`，不在这里再写一遍 when。
 */
@Composable
fun RollStatusChip(
    status: RollStatus,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = stringResource(status.labelRes()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}
