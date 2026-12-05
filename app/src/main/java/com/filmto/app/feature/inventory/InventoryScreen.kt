package com.filmto.app.feature.inventory

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.film.drawableResOrNull
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * 胶卷库存页（D55）。
 *
 * ## 只回答一个问题：我还能拍几卷
 *
 * 不记店铺、不记单价、不记批次（用户拍板的三条口径）。界面也跟着收窄：
 * 每行只有型号 + 剩余 + 已用，点开是入库（累加）或校正（设成 N）。
 * 不做流水页——记录留在数据库里供追溯，界面上展示没人看的流水只会让
 * 这页看起来复杂。
 *
 * ## 未登记的型号也列出来
 *
 * 预置型号在买胶卷之前就存在。只列已登记的行，第一次进这页的人面对的是
 * 空页面 + 找不到"从哪登记"。未登记的排在后面、标灰，本身就是一张清单。
 */
@Composable
fun InventoryScreen(
    rows: List<InventoryRowUi>,
    onBack: () -> Unit,
    onPurchase: (InventoryRowUi, String) -> Unit,
    onCorrect: (InventoryRowUi, String) -> Unit,
    snackbarHostState: SnackbarHostState,
    glassBackdrop: HazeState,
    modifier: Modifier = Modifier,
) {
    var editingRow by remember { mutableStateOf<InventoryRowUi?>(null) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            // 一级页面注册成 Dock 的采样源（D43/D52），漏了会让这页的 Dock 退化成白板
            .hazeSource(glassBackdrop),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding(),
        ) {
            ScreenTopBar(
                title = stringResource(R.string.more_inventory),
                onBack = onBack,
            )

            if (rows.isEmpty()) {
                // 合并了预置型号后这页几乎不会空；真走到这里说明数据层没读到型号。
                // 不给按钮：这一页的唯一出路就是重进（Flow 会自己重订阅），
                // 摆一个「重试」按钮在这是假动作
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.inventory_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.inventory_empty_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 24.dp,
                    ),
                ) {
                    items(rows, key = { it.option.key }) { row ->
                        InventoryRow(
                            row = row,
                            onClick = { editingRow = row },
                        )
                    }
                }
            }
        }
    }

    editingRow?.let { row ->
        InventoryEditSheet(
            row = row,
            onPurchase = { text ->
                onPurchase(row, text)
                editingRow = null
            },
            onCorrect = { text ->
                onCorrect(row, text)
                editingRow = null
            },
            onDismiss = { editingRow = null },
        )
    }
}

@Composable
private fun InventoryRow(
    row: InventoryRowUi,
    onClick: () -> Unit,
) {
    val registered = row.remaining != null
    Surface(
        color = if (registered) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(40.dp),
            ) {
                Image(
                    painter = painterResource(
                        row.option.cover.drawableResOrNull() ?: R.drawable.ic_film_canister,
                    ),
                    contentDescription = null,
                    modifier = Modifier.padding(8.dp),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = row.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.inventory_used, row.usedRollCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (registered) {
                        stringResource(R.string.inventory_remaining, row.remaining!!)
                    } else {
                        stringResource(R.string.inventory_unregistered)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (row.isLow) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (row.isLow) {
                    Text(
                        text = stringResource(R.string.inventory_low),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/**
 * 入库 / 校正的输入弹层。
 *
 * 两个按钮共用一个数字框：它们互斥（一次动作只能是一个数），拆成两个弹层
 * 会让"改个数量"变成两步导航。校正只对已登记的型号有意义——未登记时
 * 「校正剩余」整个藏掉，而不是点了再报错。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InventoryEditSheet(
    row: InventoryRowUi,
    onPurchase: (String) -> Unit,
    onCorrect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var quantity by remember { mutableStateOf("") }
    val registered = row.stockId != null && row.remaining != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = row.displayName,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (registered) {
                    stringResource(R.string.inventory_remaining, row.remaining!!) +
                        " · " +
                        stringResource(R.string.inventory_used, row.usedRollCount)
                } else {
                    stringResource(R.string.inventory_unregistered)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            OutlinedTextField(
                value = quantity,
                onValueChange = { quantity = it.filter(Char::isDigit).take(4) },
                label = { Text(stringResource(R.string.inventory_dialog_quantity_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = { onPurchase(quantity) },
                enabled = quantity.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
            ) {
                Text(text = stringResource(R.string.inventory_dialog_purchase))
            }

            if (registered) {
                OutlinedButton(
                    onClick = { onCorrect(quantity) },
                    enabled = quantity.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 24.dp),
                ) {
                    Text(text = stringResource(R.string.inventory_dialog_correct))
                }
            } else {
                Spacer(modifier = Modifier.padding(bottom = 24.dp))
            }
        }
    }
}
