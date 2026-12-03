package com.filmto.app.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.layout.computeRotatedGridGeometry
import com.filmto.app.core.ui.theme.FilmtoTheme
import com.filmto.app.domain.model.HomeSummary
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.feature.home.component.DockHeight
import com.filmto.app.feature.home.component.DockMargin
import com.filmto.app.feature.home.component.FilmtoDock
import com.filmto.app.feature.home.component.HomeHeader
import com.filmto.app.feature.home.component.HomeStatsBar
import com.filmto.app.feature.home.component.PhotoCardItem
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.time.LocalDate
import java.time.ZoneOffset

/** 瀑布流左右外边距。 */
private val GridScreenPadding = 16.dp

/**
 * 列间距 / 行间距（DESIGN_BASELINE §5）。
 *
 * 因为整个网格作为一个整体旋转，卡片之间不再需要额外补偿角部外扩：
 * 旋转是刚体变换，相邻卡片的相对距离不变。12dp 就是真正的视觉间隙。
 */
private val CardSpacing = 12.dp

/**
 * 瀑布流整体的倾斜角（负值 = 逆时针，内容向右上翘）。
 *
 * 这是 D11 的「斜向排布 + 斜向滚动」，不是「每张卡自己转一点」：
 * 整个网格容器一起旋转，于是两列共同构成一条斜轴，滚动方向也随之倾斜。
 *
 * 8° 是起点值：低于 6° 在长列表里会被读成「没对齐」，高于 12° 会让卡片里的
 * 中文小字明显歪斜、深度观感变成「整页拍歪了」。真机校准后回写。
 */
private const val GridRotationDegrees = -8f

/** FAB 尺寸：Snackbar 要让出它的高度，避免提示条压住 FAB。 */
private val FabSize = 56.dp

/**
 * 单次最多选择的张数。
 *
 * 上限不是为了限制功能，而是为了让单次导入的耗时与内存可控：
 * 一次 200 张的复制与缩略图生成会让用户以为应用卡死，也没有进度可看（M1 尚未做进度条）。
 */
private const val MAX_IMPORT_ITEMS = 30

/**
 * 首页（无状态）。
 *
 * 结构对应 DESIGN_BASELINE §10 的六个区块。Screen 只接收 UiState 与事件回调，
 * 不发请求、不做业务判断，因此任意状态都能被 @Preview 直接渲染。
 *
 * **容器边界（重要）**：`PhotoGrid` 是全页唯一被旋转的容器。顶栏、统计条、FAB、
 * Dock、Snackbar 全是它的兄弟节点，一律水平摆放。禁止把 `HomeHeader` 或 `FilmtoDock`
 * 挪进 `PhotoGrid` 里——那会把导航栏一起转 8°，读不了也点不准（D22）。
 *
 * @param onPhotoClick 点击卡片后的导航动作。**导航属于宿主职责**，所以走参数而不走
 *   [HomeEvent]：ViewModel 不该知道路由，否则它就得持有一个"页面去哪"的知识，
 *   而这个知识只有 `FilmtoApp` 才知道。
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    onPhotoClick: (Long) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    // 悬浮元素（FAB / Dock / Snackbar）都要避开系统导航区
    val navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockOccupiedHeight = DockHeight + DockMargin + navigationBarInset

    // 毛玻璃采样源。必须挂在「会滚到 Dock 底下的内容」上：Dock 采样的是已绘制的像素，
    // 没有 hazeSource 标记时采样为空，Dock 会退化成一整块白板而不是玻璃。
    val hazeState = rememberHazeState()

    // 空库时，空态里已经有一个「导入照片」主按钮；再叠一个 FAB 就是同屏两个同义 CTA，
    // 用户会犹豫该点哪个。空态保留按钮、隐去 FAB。
    val showImportFab = !(state is HomeUiState.Content && state.cards.isEmpty())

    // Photo Picker：不需要任何存储权限（D05），系统代理选择，用户取消则不产生任何回调数据
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_IMPORT_ITEMS),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onEvent(HomeEvent.ImportUris(uris.map { uri -> uri.toString() }))
        }
    }
    val requestImport: () -> Unit = {
        importLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            HomeHeader(
                onSearchClick = { onEvent(HomeEvent.SearchClick) },
                onSettingsClick = { onEvent(HomeEvent.SettingsClick) },
            )

            when (state) {
                // 三态都留出 Dock 的占位：否则在小屏或大字体的设备上，
                // 空态按钮与「重试」会被悬浮 Dock 压住一半
                HomeUiState.Loading -> LoadingContent(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = dockOccupiedHeight),
                )

                HomeUiState.Failed -> FailedContent(
                    onRetryClick = { onEvent(HomeEvent.RetryClick) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = dockOccupiedHeight),
                )

                is HomeUiState.Content -> {
                    HomeStatsBar(
                        summary = state.summary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    )

                    if (state.cards.isEmpty()) {
                        EmptyContent(
                            onImportClick = requestImport,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(bottom = dockOccupiedHeight),
                        )
                    } else {
                        PhotoGrid(
                            cards = state.cards,
                            contentBottomPadding = dockOccupiedHeight + 16.dp,
                            onCardClick = onPhotoClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .hazeSource(hazeState),
                        )
                    }
                }
            }
        }

        if (showImportFab) {
            ImportButton(
                onClick = requestImport,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = dockOccupiedHeight + 16.dp),
            )
        }

        FilmtoDock(
            selected = HomeTab.HOME,
            onSelect = { tab -> onEvent(HomeEvent.TabSelect(tab)) },
            glassBackdrop = hazeState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = DockMargin)
                // Dock 是浮层，不参与 Column 的 padding 分配：导航区 inset 必须自己吃掉，
                // 否则系统手势条会压住第三个入口
                .navigationBarsPadding(),
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // 让出 FAB：两者原本用同一个 bottom，Snackbar 会在 FAB 出现时直接盖住它
                .padding(horizontal = 16.dp)
                .padding(bottom = dockOccupiedHeight + FabSize + 12.dp),
        )
    }
}

/**
 * 斜向双列瀑布流（D11 / D20）。
 *
 * **做法：旋转整个滚动容器，而不是旋转每张卡片。**
 * 卡片各自加 `rotationZ` 只会得到「两列各歪一个方向」；把 `LazyVerticalStaggeredGrid`
 * 整体旋转 θ，两列才共同构成一条斜轴，滚动方向也随之倾斜——这才是「整个斜着」。
 *
 * 代价与对策，三条都必须成立否则会露出破绽：
 * 1. **必须放大内层**。矩形旋转后包围盒变大，若内层仍等于视口尺寸，四个角会露出空白。
 *    内层尺寸按包围盒公式反算，多出来的部分用 `contentPadding` 吃掉。
 * 2. **列宽要守住**。多出的宽度若直接变成内容宽度，卡片会从 174dp 胀到 230dp 左右，
 *    一屏少看到一张。所以把 `(gridWidth − viewportWidth) / 2` 全部塞进左右 padding，
 *    旋转后的列宽仍等于正交版的 `(viewportWidth − 32 − 12) / 2`。
 * 3. **命中区由 Compose 自动反变换**。`graphicsLayer` 的旋转变换会参与 pointer input
 *    的坐标逆变换，所以点击命中依然准确，不需要额外做倾斜命中检测。
 *
 * 视觉代价照实说：卡片内的文字会跟着倾斜 θ。这是「整体斜」的必然结果，
 * 不倾斜文字就只能倾斜排布（自绘布局），那是另一套成本。
 *
 * **边界**：`graphicsLayer` 只挂在 `LazyVerticalStaggeredGrid` 上，`BoxWithConstraints`
 * 之外的一切（顶栏、统计条、FAB、Dock、Snackbar）都不在旋转层里。所谓「整个斜着」
 * 指的是**整块瀑布流**作为一个刚体旋转，不是整个屏幕旋转——导航栏跟着转就不是设计，
 * 是故障。
 */
@Composable
private fun PhotoGrid(
    cards: List<PhotoCard>,
    contentBottomPadding: Dp,
    onCardClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val geometry = computeRotatedGridGeometry(
            viewportWidthDp = maxWidth.value,
            viewportHeightDp = maxHeight.value,
            angleDegrees = GridRotationDegrees,
        )

        LazyVerticalStaggeredGrid(
            // Adaptive 而不是 Fixed(2)：竖屏仍是 2 列，折叠屏展开、平板与横屏会自动升到 4–5 列。
            // Fixed(2) 在横屏会出现单张卡片宽达 400dp 的荒谬版式。
            columns = StaggeredGridCells.Adaptive(minSize = 156.dp),
            modifier = Modifier
                // requiredSize 而不是 size：父约束只有视口那么大，必须让内层主动超出
                .requiredSize(width = geometry.widthDp.dp, height = geometry.heightDp.dp)
                .align(Alignment.Center)
                .graphicsLayer { rotationZ = GridRotationDegrees },
            contentPadding = PaddingValues(
                start = geometry.horizontalInsetDp.dp + GridScreenPadding,
                end = geometry.horizontalInsetDp.dp + GridScreenPadding,
                // 顶部同理多吃一份 verticalInset：旋转后内容的上边界是斜的，
                // 不留够会在左上角最早露出空白
                top = geometry.verticalInsetDp.dp + 12.dp,
                bottom = geometry.verticalInsetDp.dp + contentBottomPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(CardSpacing),
            verticalItemSpacing = CardSpacing,
        ) {
            itemsIndexed(
                items = cards,
                key = { _, card -> card.id },
            ) { _, card ->
                PhotoCardItem(
                    card = card,
                    onClick = { onCardClick(card.id) },
                )
            }
        }
    }
}

@Composable
private fun LoadingContent(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.home_loading_a11y)
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.semantics { contentDescription = description },
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun EmptyContent(
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            modifier = Modifier.padding(top = 8.dp),
            text = stringResource(R.string.home_empty_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            modifier = Modifier.padding(top = 24.dp),
            onClick = onImportClick,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Text(
                modifier = Modifier.padding(horizontal = 8.dp),
                text = stringResource(R.string.home_empty_action),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun FailedContent(
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.home_error_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            modifier = Modifier.padding(top = 8.dp),
            text = stringResource(R.string.home_error_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(
            modifier = Modifier.padding(top = 8.dp),
            onClick = onRetryClick,
        ) {
            Text(
                text = stringResource(R.string.home_error_action),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** 56dp 黑色实心 FAB。强调靠实心与尺寸，不靠颜色（D01）。 */
@Composable
private fun ImportButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(
        modifier = modifier,
        onClick = onClick,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = stringResource(R.string.home_import),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Preview(name = "首页 · 空态", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 860)
@Composable
private fun HomeScreenEmptyPreview() {
    FilmtoTheme {
        HomeScreen(
            state = HomeUiState.Content(summary = HomeSummary.Zero, cards = emptyList()),
            onEvent = {},
            onPhotoClick = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

/**
 * 有内容时的版式校准预览。
 *
 * 这里的样例卡片**只存在于 Preview**，不进生产代码、也不进数据库（AGENTS.md 禁止编造业务实体）。
 * 它的用途是让你在没有真机的时候，也能在 Studio 里核对列宽、卡片高度、文字叠层与 Dock 占位。
 *
 * `thumbnailPath` 故意留空：没有图片时卡片显示 `surfaceVariant` 灰底，
 * 正好露出「图片缺失时界面长什么样」——这个状态在真机上一定会遇到。
 */
@Preview(name = "首页 · 有内容", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 860)
@Composable
private fun HomeScreenContentPreview() {
    val shotAt = LocalDate.of(2026, 11, 20)
        .atStartOfDay(ZoneOffset.systemDefault())
        .toInstant()
        .toEpochMilli()
    val cards = listOf(
        PhotoCard(
            id = 1,
            thumbnailPath = "",
            width = 1200,
            height = 1500,
            filmStockLabel = "Kodak Portra 400",
            shotAt = shotAt,
            locationText = "上海",
            frameNo = 12,
        ),
        PhotoCard(
            id = 2,
            thumbnailPath = "",
            width = 1200,
            height = 960,
            filmStockLabel = "Ilford HP5 Plus",
            shotAt = shotAt,
            locationText = null,
            frameNo = 20,
        ),
        // 三个元数据全空 + 全景比例：验证「不画渐变」与「宽高比夹取」两条规则
        PhotoCard(
            id = 3,
            thumbnailPath = "",
            width = 6000,
            height = 1000,
            filmStockLabel = null,
            shotAt = null,
            locationText = null,
            frameNo = null,
        ),
    )
    FilmtoTheme {
        HomeScreen(
            state = HomeUiState.Content(
                summary = HomeSummary(shotRollCount = 3, photoCount = 42, cameraCount = 2),
                cards = cards,
            ),
            onEvent = {},
            onPhotoClick = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}
