package com.filmto.app.feature.film.component

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.film.drawableRes
import com.filmto.app.core.ui.film.labelRes
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.RollLimits
import com.filmto.app.domain.model.filterFilmStocks

/**
 * 胶卷型号选择器（D42）。
 *
 * ## 为什么是 Sheet 而不是新页面
 *
 * 选型号是建卷页里的**一步**，不是一次独立的造访。推开一个新页面意味着
 * 返回栈要记三层（列表 → 建卷 → 选择器），而且选完之后建卷页的表单状态
 * 要在页面销毁重建中保住。Sheet 不出栈，表单原地不动。
 *
 * ## 分类只给四种
 *
 * 全部 / 彩色负片 / 黑白负片 / 自定义。预置库里只有前两类（反转片按 D42
 * 的决定留给自定义），所以再摆「彩色反转片」会点开一个空列表——
 * 空分类比没有分类更让人以为"这个 App 没有反转片"。
 *
 * ## 自定义型号不猜类型
 *
 * 用户手填的型号 `filmType` 一律 `UNKNOWN`。从品牌型号猜"彩色/黑白"会猜错，
 * 而猜错的后果是整卷的色彩描述错误——比诚实的"未标注"严重得多。
 *
 * ## 为什么禁用 Sheet 的拖拽手势（`sheetGesturesEnabled = false`）
 *
 * 这个 Sheet 是 92% 全高、内容是一个 `LazyColumn`，两条滚动通道会打架：
 * 列表滚到顶部后，剩余位移交给 Sheet 自己，而 `skipPartiallyExpanded = true`
 * 取消了中间锚点——只剩「展开」与「隐藏」两个位置，位移一进入 Sheet 就开始在
 * 「被拖动 / 回弹 / 判隐藏」之间反复切换锚点。表现出来是列表上滑时弹窗整体高频震颤，
 * 连遮罩都在闪（遮罩透明度按 Sheet 偏移插值，看起来像整个窗口在抖）。
 *
 * **这是「全高 Sheet + 内部可滚动列表」的固有冲突，手势与列表滚动只能保一个。**
 * 保留列表滚动，关闭拖拽；关闭路径仍有三条：点遮罩、系统返回键、
 * `onDismissRequest`（由建卷页把 `showStockPicker` 置 false）。
 *
 * 不要为了"手感"把 `sheetGesturesEnabled` 改回默认值——症状会原样回来。
 * 若将来确实要恢复下拉关闭，前提是先把高度从分数填充改为显式像素高度并重设
 * `positionalThreshold`，且必须真机验证，不能只靠阅读代码。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmStockPickerSheet(
    stocks: List<FilmStockOption>,
    selectedKey: String?,
    onSelect: (FilmStockOption) -> Unit,
    onDismiss: () -> Unit,
    /**
     * 型号对齐键（`stockIdentityKey`）→ 剩余库存（D55）。缺失表示"没登记过"，那一行不显示库存。
     *
     * 键不能用 `FilmStockOption.key`：预置型号的 key 是常量 slug，数据库里没有这个值。
     * 不传体积更大的 `InventoryStock`：选择器只画一句「剩 N 卷」，
     * 把已用量、封面这些无关字段一起塞进来，会让这个纯展示组件依赖库存模型。
     */
    remainingByKey: Map<String, Int> = emptyMap(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    var filterIndex by rememberSaveable { mutableIntStateOf(0) }
    var customMode by rememberSaveable { mutableStateOf(false) }
    val filters = StockListFilter.entries
    val filter = filters[filterIndex.coerceIn(filters.indices)]

    val visible = remember(stocks, query, filter) {
        val byCategory = when (filter) {
            StockListFilter.ALL -> stocks
            StockListFilter.COLOR -> stocks.filter { it.filmType == FilmType.COLOR_NEGATIVE }
            StockListFilter.BW -> stocks.filter { it.filmType == FilmType.BW_NEGATIVE }
            StockListFilter.CUSTOM -> stocks.filter { !it.isPreset }
        }
        filterFilmStocks(byCategory, query, type = null)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 见文件顶部 KDoc：全高 Sheet 内嵌 LazyColumn 时，拖拽与列表滚动互斥。
        sheetGesturesEnabled = false,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight(0.92f)
                .imePadding()
                .padding(horizontal = 16.dp),
        ) {
            if (customMode) {
                CustomStockForm(
                    onBack = { customMode = false },
                    onConfirm = onSelect,
                )
            } else {
                PickerContent(
                    query = query,
                    onQueryChange = { query = it },
                    filter = filter,
                    filters = filters,
                    onFilterChange = { filterIndex = filters.indexOf(it) },
                    stocks = visible,
                    selectedKey = selectedKey,
                    remainingByKey = remainingByKey,
                    onSelect = onSelect,
                    onOpenCustom = { customMode = true },
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.PickerContent(
    query: String,
    onQueryChange: (String) -> Unit,
    filter: StockListFilter,
    filters: List<StockListFilter>,
    onFilterChange: (StockListFilter) -> Unit,
    stocks: List<FilmStockOption>,
    selectedKey: String?,
    remainingByKey: Map<String, Int>,
    onSelect: (FilmStockOption) -> Unit,
    onOpenCustom: () -> Unit,
) {
    Text(
        text = stringResource(R.string.stock_picker_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 12.dp),
    )

    SearchField(query = query, onQueryChange = onQueryChange)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        filters.forEach { item ->
            FilterChip(
                selected = item == filter,
                onClick = { onFilterChange(item) },
                label = { Text(stringResource(item.labelRes)) },
            )
        }
    }

    if (stocks.isEmpty()) {
        EmptySearchResult(modifier = Modifier.weight(1f))
    } else {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(items = stocks, key = { it.key }) { option ->
                StockRow(
                    option = option,
                    selected = option.key == selectedKey,
                    remaining = remainingByKey[option.identityKey],
                    onClick = { onSelect(option) },
                )
            }
        }
    }

    TextButton(
        onClick = onOpenCustom,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Text(
            text = stringResource(R.string.stock_picker_custom),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * 搜索框。
 *
 * 用 `BasicTextField` 而不是 `OutlinedTextField`：后者带 56dp 描边容器与
 * floating label，在 Sheet 里会变成一块独立的卡；这里要的是"一条能打字的胶囊"。
 */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stock_picker_search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.stock_picker_search_clear),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 一行型号：缩略图 + 名字 + 规格 + 选中勾。
 *
 * 缩略图 56×40（原图 3:2，Crop 后正好不留白边）。**不用方形**：
 * 方形裁掉左右会把罐头切成两半，用户认不出是哪一卷。
 */
@Composable
private fun StockRow(
    option: FilmStockOption,
    selected: Boolean,
    remaining: Int?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val coverRes = option.cover?.drawableRes()
            if (coverRes != null) {
                Image(
                    painter = painterResource(coverRes),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    text = option.displayName.take(1).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 8.dp),
        ) {
            Text(
                text = option.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    R.string.roll_spec_line,
                    option.format,
                    option.iso,
                    stringResource(option.filmType.labelRes()),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // 已登记库存才画（D55）。没登记就整行不出现——摆一个"剩 0 卷"
            // 会让从没录过库存的用户以为自己的卷被扣光了
            inventoryRemainingText(remaining)?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (remaining == 0) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        }

        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = stringResource(R.string.stock_picker_selected),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun EmptySearchResult(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.stock_picker_empty_search),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.stock_picker_empty_search_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, start = 32.dp, end = 32.dp),
        )
    }
}

/**
 * 自定义型号表单。
 *
 * 五个字段全是用户现敲，所以用 `OutlinedTextField`（有边框）而不是
 * 建卷页那套"右对齐无边框"的行：这里没有默认值可核对，用户需要看见
 * "这是一个要填的空"。
 *
 * 校验只做确定性错误（空、非数字、越界），与 `CreateFilmRollUseCase` 同一套边界，
 * 但**不代替它**——真正落库前 UseCase 还会再校验一次。
 */
@Composable
private fun CustomStockForm(
    onBack: () -> Unit,
    onConfirm: (FilmStockOption) -> Unit,
) {
    var brand by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }
    var iso by rememberSaveable { mutableStateOf(RollLimits.DEFAULT_ISO.toString()) }
    var format by rememberSaveable { mutableStateOf(RollLimits.DEFAULT_FORMAT) }
    var frames by rememberSaveable { mutableStateOf(RollLimits.DEFAULT_FRAMES.toString()) }

    val isoValue = iso.toIntOrNull()
    val framesValue = frames.toIntOrNull()
    val brandError = brand.isBlank()
    val modelError = model.isBlank()
    val isoError = isoValue == null || isoValue !in RollLimits.ISO_RANGE
    val framesError = framesValue == null || framesValue !in RollLimits.FRAMES_RANGE
    val valid = !brandError && !modelError && !isoError && !framesError && format.isNotBlank()

    Column(modifier = Modifier.fillMaxHeight()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text(
                    text = stringResource(R.string.stock_picker_back),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        Text(
            text = stringResource(R.string.stock_picker_custom),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.stock_picker_custom_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = brand,
                onValueChange = { if (it.length <= RollLimits.MAX_BRAND_LENGTH) brand = it },
                label = { Text(stringResource(R.string.stock_custom_brand)) },
                singleLine = true,
                isError = brand.isNotEmpty() && brandError,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { if (it.length <= RollLimits.MAX_MODEL_LENGTH) model = it },
                label = { Text(stringResource(R.string.stock_custom_model)) },
                singleLine = true,
                isError = model.isNotEmpty() && modelError,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = iso,
                    onValueChange = { iso = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(R.string.stock_custom_iso)) },
                    singleLine = true,
                    isError = iso.isNotEmpty() && isoError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = format,
                    onValueChange = { if (it.length <= RollLimits.MAX_FORMAT_LENGTH) format = it },
                    label = { Text(stringResource(R.string.stock_custom_format)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = frames,
                    onValueChange = { frames = it.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(R.string.stock_custom_frames)) },
                    singleLine = true,
                    isError = frames.isNotEmpty() && framesError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            if (brand.isEmpty() || model.isEmpty()) {
                // 不写具体哪个空：两个都空时分别提示会刷屏，一句"品牌和型号是必填"够了
                Text(
                    text = stringResource(
                        if (brand.isBlank()) {
                            R.string.stock_custom_error_brand
                        } else {
                            R.string.stock_custom_error_model
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (iso.isNotEmpty() && isoError) {
                Text(
                    text = stringResource(R.string.stock_custom_error_iso),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (frames.isNotEmpty() && framesError) {
                Text(
                    text = stringResource(R.string.stock_custom_error_frames),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        Button(
            onClick = {
                onConfirm(
                    FilmStockOption(
                        key = "custom:${brand.trim().lowercase()}|${model.trim().lowercase()}",
                        brand = brand.trim(),
                        model = model.trim(),
                        iso = isoValue ?: RollLimits.DEFAULT_ISO,
                        // 类型不猜：见本文件顶部注释
                        filmType = FilmType.UNKNOWN,
                        format = format.trim(),
                        defaultFrameCount = framesValue ?: RollLimits.DEFAULT_FRAMES,
                        cover = null,
                        isPreset = false,
                    ),
                )
            },
            enabled = valid,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(
                text = stringResource(R.string.stock_custom_confirm),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Box(modifier = Modifier.height(12.dp))
    }
}

/** 选择器的四个分类。顺序即 chip 顺序。 */
private enum class StockListFilter(@param:StringRes val labelRes: Int) {
    ALL(R.string.stock_filter_all),
    COLOR(R.string.film_type_color_negative),
    BW(R.string.film_type_bw_negative),
    CUSTOM(R.string.stock_filter_custom),
}
