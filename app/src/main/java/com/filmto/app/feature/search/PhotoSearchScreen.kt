package com.filmto.app.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.theme.FilmtoTheme
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.PhotoSearchMatch

/**
 * 搜索页（D49，无状态）。
 *
 * ## 为什么是独立页面而不是首页顶栏里的浮层
 *
 * 首页的顶栏是「渐变玻璃 + 照片从底下穿过去」（D36）。在它上面展开输入框，
 * 键盘弹起时照片墙要整体上移（否则最后一行被键盘挡住），而它同时是 Dock 的
 * `hazeSource`——整页重排会让 Dock 的玻璃每帧重采一次。独立页面换来的是
 * 一条干净的列表和一次不需要担心的焦点问题。
 *
 * ## 为什么结果用单列列表而不是瀑布流
 *
 * 搜索的产物是**一行行"这是哪张"**，每行要带命中字段、胶卷、帧号三段文字。
 * 瀑布流塞不下这些字，而且它的交错节奏会让"第几行"失去意义——用户扫结果时
 * 需要的是可数的行。缩略图 56dp 足够认出来，点进去才是详情页的事。
 *
 * ## 五种状态必须都画得出来
 *
 * Idle（还没搜）/ Searching（正在搜）/ Results（有结果）/ Empty（搜了没有）/ Failed。
 * 把 Idle 与 Empty 合并成"列表为空"是最常见的偷懒，代价是用户清空输入框后
 * 看到"没有找到相关照片"，会以为自己搜错了东西。
 *
 * @param onBack 返回首页。系统返回键与外层宿主共用同一个动作。
 * @param onOpenPhoto 点结果进照片详情。导航属于宿主职责，所以走参数。
 */
@Composable
fun PhotoSearchScreen(
    query: String,
    state: PhotoSearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onOpenPhoto: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        SearchTopBar(
            query = query,
            onQueryChange = onQueryChange,
            onSubmit = onSubmit,
            onClear = onClear,
            onBack = onBack,
        )

        when (state) {
            is PhotoSearchUiState.Idle -> SearchHintBlock(
                title = stringResource(R.string.search_idle_title),
                description = stringResource(R.string.search_idle_description),
            )

            is PhotoSearchUiState.Searching -> LoadingState(
                descriptionRes = R.string.home_loading_a11y,
                modifier = Modifier.fillMaxSize(),
            )

            is PhotoSearchUiState.Empty -> SearchHintBlock(
                title = stringResource(R.string.search_empty_title),
                description = stringResource(R.string.search_empty_description),
            )

            is PhotoSearchUiState.Failed -> SearchHintBlock(
                title = stringResource(R.string.search_error_title),
                description = stringResource(R.string.search_error_description),
            )

            is PhotoSearchUiState.Results -> ResultList(
                state = state,
                onOpenPhoto = onOpenPhoto,
            )
        }
    }
}

/**
 * 顶栏：返回 + 输入框。
 *
 * 输入框自己承担「搜索」与「清空」两个图标动作，**没有单独的搜索按钮**：
 * 键盘上的"搜索"键就是提交，再放一个按钮等于同屏两个入口，
 * 而用户的手指已经在键盘上了。
 */
@Composable
private fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 16.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .padding(start = 4.dp)
                .size(48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
            placeholder = { Text(stringResource(R.string.search_hint)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                // 有内容才显示清除：空输入框上的清除图标点了没有任何反应
                if (query.isNotEmpty()) {
                    IconButton(onClick = onClear, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.search_clear_a11y),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            textStyle = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** 结果列表 + 一个"共几张"的表头。表头是列表的第一个 item，随内容一起滚走。 */
@Composable
private fun ResultList(
    state: PhotoSearchUiState.Results,
    onOpenPhoto: (Long) -> Unit,
) {
    val header = if (state.capped) {
        stringResource(R.string.search_result_count_capped, state.hits.size)
    } else {
        stringResource(R.string.search_result_count, state.hits.size)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "header") {
            Text(
                modifier = Modifier.padding(horizontal = 0.dp, vertical = 4.dp),
                text = header,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(items = state.hits, key = { hit -> hit.id }) { hit ->
            PhotoSearchResultRow(hit = hit, onClick = { onOpenPhoto(hit.id) })
        }
    }
}

@Preview(name = "搜索 · 有结果", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 780)
@Composable
private fun PhotoSearchResultsPreview() {
    // 预览里的样例只存在于 Preview，不进生产代码（AGENTS.md 禁止编造业务实体）
    val hits = listOf(
        PhotoSearchHit(
            id = 1,
            thumbnailPath = "",
            width = 1200,
            height = 800,
            title = "外滩夜里",
            note = "等了三趟车才拍到这张，快门 1 秒手持",
            stockLabel = "Kodak Portra 400",
            frameNo = 12,
            shotAt = 1_763_000_000_000,
            locationText = "上海",
            match = PhotoSearchMatch.NOTE,
            excerpt = "等了三趟车才拍到这张，快门 1 秒手持",
        ),
        PhotoSearchHit(
            id = 2,
            thumbnailPath = "",
            width = 1200,
            height = 1200,
            title = null,
            note = null,
            stockLabel = "Ilford HP5 Plus",
            frameNo = 20,
            shotAt = null,
            locationText = "杭州",
            match = PhotoSearchMatch.STOCK,
            excerpt = "Ilford HP5 Plus",
        ),
    )
    FilmtoTheme {
        PhotoSearchScreen(
            query = "Portra",
            state = PhotoSearchUiState.Results(query = "Portra", hits = hits, capped = false),
            onQueryChange = {},
            onSubmit = {},
            onClear = {},
            onOpenPhoto = {},
            onBack = {},
        )
    }
}

@Preview(name = "搜索 · 没搜到", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 500)
@Composable
private fun PhotoSearchEmptyPreview() {
    FilmtoTheme {
        PhotoSearchScreen(
            query = "海边",
            state = PhotoSearchUiState.Empty("海边"),
            onQueryChange = {},
            onSubmit = {},
            onClear = {},
            onOpenPhoto = {},
            onBack = {},
        )
    }
}

/**
 * 结果为空时的整块提示（Idle / Empty / Failed 三态共用）。
 *
 * 不复用 `MessageState`：那个组件要求一个必需的动作按钮，而这三态能做的动作
 * 都是「改关键词」——那件事输入框本身已能做，再放一个按钮等于同屏两个同义控件。
 */
@Composable
private fun SearchHintBlock(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 顶部留 64dp：不要让提示紧贴输入框，否则"正在输入"与"读结论"两件事挤在一起
            .padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            modifier = Modifier.padding(top = 8.dp),
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
