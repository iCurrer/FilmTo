package com.filmto.app.feature.detail

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filmto.app.R
import com.filmto.app.core.ui.component.LoadingState
import com.filmto.app.core.ui.component.MessageState
import com.filmto.app.core.ui.component.ScreenTopBar
import com.filmto.app.core.ui.component.labelRes
import com.filmto.app.core.ui.theme.FilmtoTheme
import com.filmto.app.domain.model.Filmstrip
import com.filmto.app.domain.model.FrameCell
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.RollStatus
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 照片详情页（PRD F1.1「点击进照片详情」）。
 *
 * 结构：顶栏（唯一水平、唯一的导航入口）+ 图片区 + 元数据面板。
 * **没有 Dock**：详情是二级页面，底部导航属于一级页面；在详情页再放一个 Dock，
 * 用户会以为能用它横跳到「胶卷」，而实际上会丢掉当前的浏览位置。
 *
 * 四态齐全：Loading / Content / NotFound / Failed。`NotFound` 单独存在是因为
 * "这条档案被删了"与"读取失败"对用户的动作完全不同——能做的只有返回，重试没有意义。
 * 删除成功后页面自然从 Content 落到 NotFound，所以不需要额外的「已删除」态。
 *
 * @param onDelete 确认删除后的回调，参数表示是否同时删除应用内原始图片副本（D38）。
 *   删除本身由 ViewModel 执行，本页只负责采集用户意图并展示结果。
 * @param onEdit 进入档案编辑页（D39）。与删除一样只在 [PhotoDetailUiState.Content] 下可用。
 * @param isDeleting 删除进行中：禁用入口并换成进度圈，避免连点产生第二次删除请求。
 * @param filmstrip 同卷帧条（D61）。null 时整条不渲染；空帧不进入帧条，
 *   只有一张照片的卷也不渲染。
 * @param onOpenPhoto 帧条点按 / 图片左右滑时切换到同卷的另一张照片。
 */
@Composable
fun PhotoDetailScreen(
    state: PhotoDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDelete: (deleteOriginalFile: Boolean) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    isDeleting: Boolean = false,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    filmstrip: Filmstrip? = null,
    onOpenPhoto: (Long) -> Unit = {},
) {
    // 系统返回键与左上角返回同一个动作：详情页没有"部分退出的子状态"，
    // 也就不需要拦截确认
    BackHandler(onBack = onBack)

    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }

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
            ScreenTopBar(
                title = (state as? PhotoDetailUiState.Content)?.detail?.title,
                onBack = onBack,
                actions = {
                    // 只有真有档案时才有东西可删可改；NotFound / Failed 下不显示这两个入口，
                    // 否则用户会对着一片空白点删除
                    if (state is PhotoDetailUiState.Content) {
                        // 编辑在左、删除在右：破坏性动作靠边，与系统级「更多」菜单的排序一致
                        EditAction(onClick = onEdit)
                        DeleteAction(
                            isDeleting = isDeleting,
                            onClick = { showDeleteDialog = true },
                        )
                    }
                },
            )

            when (state) {
                PhotoDetailUiState.Loading ->
                    LoadingState(descriptionRes = R.string.detail_loading_a11y, modifier = Modifier.weight(1f))

                PhotoDetailUiState.NotFound -> MessageState(
                    titleRes = R.string.detail_missing_title,
                    descriptionRes = R.string.detail_missing_description,
                    actionLabelRes = R.string.detail_missing_action,
                    onAction = onBack,
                    modifier = Modifier.weight(1f),
                )

                PhotoDetailUiState.Failed -> MessageState(
                    titleRes = R.string.detail_error_title,
                    descriptionRes = R.string.detail_error_description,
                    actionLabelRes = R.string.detail_error_action,
                    onAction = onRetry,
                    modifier = Modifier.weight(1f),
                )

                is PhotoDetailUiState.Content -> DetailContent(
                    detail = state.detail,
                    filmstrip = filmstrip,
                    onOpenPhoto = onOpenPhoto,
                    modifier = Modifier.weight(1f),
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

    if (showDeleteDialog) {
        DeleteConfirmDialog(
            onDismiss = { showDeleteDialog = false },
            onConfirm = { deleteOriginalFile ->
                // 先关对话框再发起：删除成功时页面会落到 NotFound，
                // 留一个还开着的对话框盖在"照片已不存在"上会让人以为没删掉
                showDeleteDialog = false
                onDelete(deleteOriginalFile)
            },
        )
    }
}

/**
 * 顶栏的编辑入口（D39）。
 *
 * 用 `Outlined.Edit` 与删除图标保持同一套线性语言。没有加文字标签：
 * 顶栏右侧空间在窄屏上只够两个 48dp 触控区，加字会把标题挤成省略号。
 */
@Composable
private fun EditAction(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = stringResource(R.string.edit_title),
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 顶栏的删除入口。
 *
 * 用 `Outlined.Delete` 而不是实心垃圾桶：与项目「线性优先」的图标语言一致（UI_REVIEW P2-4）。
 * 删除中把图标换成进度圈并禁用点击——这里不是防抖，是防止**第二次删除请求**落在
 * 已经不存在记录上，那会走到 NotFound 分支并弹一个看不懂的失败提示。
 */
@Composable
private fun DeleteAction(
    isDeleting: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = !isDeleting,
        modifier = Modifier.size(48.dp),
    ) {
        if (isDeleting) {
            val description = stringResource(R.string.detail_delete_in_progress)
            CircularProgressIndicator(
                modifier = Modifier
                    .size(20.dp)
                    .semantics { contentDescription = description },
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.detail_delete),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * 删除确认对话框（D38）。
 *
 * 三条设计约束，都来自「不可逆操作」这个前提：
 *
 * 1. **必须写明影响范围**，而不是只问"确定删除吗"。用户要能判断"我的胶卷会不会一起没了"，
 *    否则只能赌一把；
 * 2. **删除原始文件是独立选项，默认关闭**。默认删文件等于替用户做了一个不可撤销的决定，
 *    而档案类产品的承诺是"记录不丢"（DATA_MODEL §6）；
 * 3. **确认按钮用 error 色**，与普通确认区分开——这是整个应用里唯一一个会真的丢数据的按钮。
 */
@Composable
private fun DeleteConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: (deleteOriginalFile: Boolean) -> Unit,
) {
    // 默认不勾：先给"只删档案"这条安全路径
    var deleteOriginalFile by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.detail_delete_dialog_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.detail_delete_dialog_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // 整行可点：Checkbox 本体只有约 20dp，单点小方块低于 48dp 触控要求
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .toggleable(
                            value = deleteOriginalFile,
                            role = Role.Checkbox,
                            onValueChange = { deleteOriginalFile = it },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = deleteOriginalFile,
                        // null：点击由父级 toggleable 统一处理，否则一次点击会翻转两次
                        onCheckedChange = null,
                    )
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(
                            text = stringResource(R.string.detail_delete_keep_file),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.detail_delete_keep_file_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(deleteOriginalFile) }) {
                Text(
                    text = stringResource(R.string.detail_delete_confirm),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.detail_delete_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
}

/**
 * 图片 + 元数据。
 *
 * 竖屏上图下信息、横屏左右分栏：横屏若仍上下堆叠，图片区只剩 200dp 左右，
 * 照片会缩成一条；分栏后图片能占满高度，信息在侧边滚动。
 */
@Composable
private fun DetailContent(
    detail: PhotoDetail,
    filmstrip: Filmstrip?,
    onOpenPhoto: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // 先算出来再进 Column：进 Column 后隐式接收者变成 ColumnScope，
        // 再访问 maxHeight 会被解析失败（BoxWithConstraintsScope 被遮蔽）
        val panelMaxHeight = maxHeight * 0.45f

        if (maxWidth > maxHeight) {
            Row(modifier = Modifier.fillMaxSize()) {
                PhotoStage(
                    detail = detail,
                    filmstrip = filmstrip,
                    onOpenPhoto = onOpenPhoto,
                    modifier = Modifier
                        .weight(1.35f)
                        .fillMaxHeight(),
                )
                MetadataPanel(
                    detail = detail,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                PhotoStage(
                    detail = detail,
                    filmstrip = filmstrip,
                    onOpenPhoto = onOpenPhoto,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                MetadataPanel(
                    detail = detail,
                    modifier = Modifier
                        .fillMaxWidth()
                        // 面板最多占屏高 45%：字段多时自己滚动，而不是把照片挤没
                        .heightIn(max = panelMaxHeight),
                )
            }
        }
    }
}

/**
 * 图片区 + 同卷帧条（D61）。
 *
 * `ContentScale.Fit` 而不是 `Crop`：详情页的唯一职责是让用户看清这张照片，
 * 裁掉边缘就等于篡改了档案内容。留一点内边距避免照片紧贴屏幕硬边。
 *
 * 文件缺失是真实会发生的状态（用户在系统侧清理过存储、或还原了数据库但没还原媒体目录），
 * 所以额外做一次存在性检查并给出说明——直接交给图片加载器只会留下一块灰底，
 * 用户无法区分"正在加载"和"文件没了"。
 *
 * 帧条只占图片区底部，不进入元数据面板：它回答的是"这一卷还有哪些照片"，
 * 与"这张照片的字段"是两件事。左右滑手势挂在图片区，滑到边界时不做任何事
 * （不循环、不弹提示）——翻到卷尾就是卷尾。
 */
@Composable
private fun PhotoStage(
    detail: PhotoDetail,
    filmstrip: Filmstrip?,
    onOpenPhoto: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val path = detail.imagePath
    val fileExists by produceState<Boolean?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) { path.isNotBlank() && File(path).isFile }
    }

    val swipeThreshold = with(LocalDensity.current) { FILMSTRIP_SWIPE_THRESHOLD.toPx() }
    // `pointerInput` 的 block 只在 key 变化时重建，直接读组合参数会拿到捕获瞬间的旧值（D43 ⑦）。
    // 用 rememberUpdatedState 读当前帧条与回调，手势进行中不会被重建打断。
    val currentFilmstrip = rememberUpdatedState(filmstrip)
    val currentOnOpenPhoto = rememberUpdatedState(onOpenPhoto)

    Column(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(detail.id) {
                    var dragTotal = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragTotal += dragAmount
                        },
                        onDragEnd = {
                            val strip = currentFilmstrip.value
                            val open = currentOnOpenPhoto.value
                            when {
                                dragTotal > swipeThreshold -> strip?.previousPhotoId?.let(open)
                                dragTotal < -swipeThreshold -> strip?.nextPhotoId?.let(open)
                            }
                            dragTotal = 0f
                        },
                        onDragCancel = { dragTotal = 0f },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            when {
                fileExists == false -> Text(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    text = stringResource(R.string.detail_image_missing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                path.isNotBlank() -> AsyncImage(
                    model = File(path),
                    contentDescription = stringResource(R.string.detail_image_a11y),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                )
            }
        }

        if (filmstrip != null) {
            FilmstripBar(
                filmstrip = filmstrip,
                currentPhotoId = detail.id,
                onOpenPhoto = onOpenPhoto,
            )
        }
    }
}

/**
 * 同卷帧条（D61）。
 *
 * 只画有照片的帧（[buildFilmstrip] 已经过滤），当前这张用 2dp 主色描边高亮。
 * 初始滚动位置让当前帧大约落在第三格：切到卷尾时不会只看到一格、右边全是空的。
 *
 * 条本身可横向滚动；点一格切换照片。图片区左右滑也走同一个回调，
 * 两条路径共用 [Filmstrip.previousPhotoId] / [Filmstrip.nextPhotoId]。
 */
@Composable
private fun FilmstripBar(
    filmstrip: Filmstrip,
    currentPhotoId: Long,
    onOpenPhoto: (Long) -> Unit,
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (filmstrip.selectedIndex - FILMSTRIP_LEAD_ITEMS).coerceAtLeast(0),
    )

    // 切换照片时路由 key 会重建，`rememberLazyListState` 的 initial 值只在重建那一刻取；
    // ViewModel 的帧条可能晚一拍才带上新的 selectedIndex，所以这里再跟一次。
    // 只在选中项变化时跑，用户手动横滚帧条不会被拽回来。
    LaunchedEffect(filmstrip.selectedIndex) {
        val target = (filmstrip.selectedIndex - FILMSTRIP_LEAD_ITEMS).coerceAtLeast(0)
        if (listState.firstVisibleItemIndex != target) {
            listState.scrollToItem(target)
        }
    }

    Surface(color = MaterialTheme.colorScheme.surface) {
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = filmstrip.frames, key = { it.frameNo }) { cell ->
                FilmstripItem(
                    cell = cell,
                    selected = cell.photoId == currentPhotoId,
                    onClick = {
                        val photoId = cell.photoId
                        if (photoId != null && photoId != currentPhotoId) {
                            onOpenPhoto(photoId)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun FilmstripItem(
    cell: FrameCell,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    val description = if (selected) {
        stringResource(R.string.detail_filmstrip_current_a11y, cell.frameNo)
    } else {
        stringResource(R.string.detail_filmstrip_item_a11y, cell.frameNo)
    }

    Column(
        modifier = Modifier
            .width(56.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!cell.thumbnailPath.isNullOrBlank()) {
                AsyncImage(
                    model = File(cell.thumbnailPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = cell.frameNo.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = cell.frameNo.toString(),
            modifier = Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
        )
    }
}

/**
 * 元数据面板。
 *
 * 分组顺序固定为 拍摄 → 胶卷 → 文件 → 备注，对应「照片 → 胶卷 → 设备/时间/参数」
 * 这条追溯链的阅读顺序（PRD §1）。**空分组整组不渲染**——只显示标题没有内容，
 * 等于告诉用户"这里有东西但你看不到"（PRD F1「未填字段不出空占位」）。
 */
@Composable
private fun MetadataPanel(
    detail: PhotoDetail,
    modifier: Modifier = Modifier,
) {
    // 格式化器随语言环境重建：写成文件级常量会在切换语言后继续用旧 Locale
    val locale: Locale = LocalConfiguration.current.locales[0]
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("yyyy.MM.dd", locale) }
    val dateTimeFormatter = remember(locale) { DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm", locale) }
    val context = LocalContext.current

    // 帧条切照片时详情页组合不再重建，滚动位置要自己复位；
    // 否则从字段多的照片切到字段少的照片会停在一片空白上。
    val scrollState = rememberScrollState()
    LaunchedEffect(detail.id) { scrollState.scrollTo(0) }

    val shootItems = buildList {
        detail.shotAt?.let {
            add(MetaItem(R.string.detail_label_date, formatShotTime(it, dateFormatter, dateTimeFormatter)))
        }
        detail.developedAt?.let {
            add(MetaItem(R.string.detail_label_developed, formatShotTime(it, dateFormatter, dateTimeFormatter)))
        }
        detail.locationText?.let { add(MetaItem(R.string.detail_label_location, it)) }
        detail.cameraName?.let { add(MetaItem(R.string.detail_label_camera, it)) }
        // 三项曝光参数合成一行：分三行时每个值只有三四个字符，右侧留白刺眼，
        // 且胶片用户习惯连起来读「f/2.8 · 1/125 · +1EV」
        val exposure = listOfNotNull(detail.aperture, detail.shutter, detail.exposureComp)
            .joinToString(separator = " · ")
        if (exposure.isNotEmpty()) {
            add(MetaItem(R.string.detail_label_exposure, exposure, monospace = true))
        }
    }

    val rollItems = buildList {
        detail.filmStockLabel?.let { add(MetaItem(R.string.detail_label_stock, it)) }
        detail.filmFormat?.let { add(MetaItem(R.string.detail_label_format, it)) }
        detail.filmIso?.let { add(MetaItem(R.string.detail_label_iso, it.toString())) }
        detail.frameNo?.let {
            add(MetaItem(R.string.detail_label_frame, stringResource(R.string.detail_frame_value, it)))
        }
        detail.rollStatus?.let { add(MetaItem(R.string.detail_label_roll_status, stringResource(it.labelRes()))) }
    }

    val fileItems = buildList {
        add(MetaItem(R.string.detail_label_size, stringResource(R.string.detail_size_value, detail.width, detail.height)))
        if (detail.fileSizeBytes > 0L) {
            add(MetaItem(R.string.detail_label_file_size, Formatter.formatFileSize(context, detail.fileSizeBytes)))
        }
        mimeLabel(detail.mimeType)?.let { add(MetaItem(R.string.detail_label_format_file, it)) }
    }

    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            MetaSection(titleRes = R.string.detail_section_shoot, items = shootItems)
            MetaSection(
                titleRes = R.string.detail_section_film,
                items = rollItems,
                modifier = Modifier.padding(top = SECTION_GAP),
            )
            MetaSection(
                titleRes = R.string.detail_section_file,
                items = fileItems,
                modifier = Modifier.padding(top = SECTION_GAP),
            )

            detail.note?.let { note ->
                Column(modifier = Modifier.padding(top = SECTION_GAP)) {
                    Text(
                        text = stringResource(R.string.detail_label_note),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        modifier = Modifier.padding(top = 8.dp),
                        text = note,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** 一个字段：标签 + 值。`monospace` 仅用于曝光参数（Type.kt 的等宽约定）。 */
private data class MetaItem(
    @param:StringRes val labelRes: Int,
    val value: String,
    val monospace: Boolean = false,
)

@Composable
private fun MetaSection(
    @StringRes titleRes: Int,
    items: List<MetaItem>,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        items.forEach { item ->
            MetaRow(item = item)
        }
    }
}

@Composable
private fun MetaRow(item: MetaItem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .padding(top = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = stringResource(item.labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            modifier = Modifier.weight(1.7f),
            text = item.value,
            // 值统一 bodyLarge；曝光参数保持等宽但**不降字号**——正文里 11sp 会看不清，
            // 等宽的目的（数字对齐、字符易辨）用字体族即可达成
            style = if (item.monospace) {
                MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyLarge
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** 间隙常量：分组之间 20dp、组内靠标签与行的 10dp 顶部留白形成节奏（4dp 网格）。 */
private val SECTION_GAP = 20.dp

/** 图片区左右滑切换照片的位移阈值。低于这个值视为误触，不切图。 */
private val FILMSTRIP_SWIPE_THRESHOLD = 56.dp

/** 帧条初始滚动时，当前帧前面保留的格数：切到卷尾时不会只看到一格。 */
private const val FILMSTRIP_LEAD_ITEMS = 2

/**
 * 拍摄/冲洗日期格式化。
 *
 * 只精确到日期时不显示时辰：用户手动填的日期通常落在当天 00:00，
 * 若一律按 `yyyy.MM.dd HH:mm` 输出，满屏都是 `00:00` 这种看起来像"零点拍的"的假时间。
 */
private fun formatShotTime(
    epochMillis: Long,
    dateFormatter: DateTimeFormatter,
    dateTimeFormatter: DateTimeFormatter,
): String {
    val zoned = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
    return if (zoned.hour == 0 && zoned.minute == 0) {
        dateFormatter.format(zoned)
    } else {
        dateTimeFormatter.format(zoned)
    }
}

/** `image/jpeg` → `JPEG`。取不到子类型时返回 null，界面整行不渲染。 */
private fun mimeLabel(mimeType: String): String? =
    mimeType.substringAfterLast('/').takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)

/**
 * 有内容的版式校准预览。
 *
 * 样例数据只存在于 Preview（AGENTS.md 禁止在生产代码里编造业务实体）。
 * `imagePath` 留空是为了让「文件缺失」那条降级路径在 Studio 里就能看到——
 * 它在真机上一定会发生。
 */
@Preview(name = "详情 · 有内容", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 860)
@Composable
private fun PhotoDetailContentPreview() {
    val shotAt = Instant.parse("2026-11-20T10:24:00Z").toEpochMilli()
    FilmtoTheme {
        PhotoDetailScreen(
            state = PhotoDetailUiState.Content(
                detail = PhotoDetail(
                    id = 1,
                    imagePath = "",
                    width = 1200,
                    height = 1500,
                    fileSizeBytes = 2_411_724,
                    mimeType = "image/jpeg",
                    title = "外滩的第三个黄昏",
                    note = "Portra 400 迫冲到 800，傍晚光比太大，暗部还是压得太狠。",
                    shotAt = shotAt,
                    developedAt = shotAt,
                    locationText = "上海 · 外滩",
                    frameNo = 12,
                    filmStockLabel = "Kodak Portra 400",
                    filmFormat = "135",
                    filmIso = 400,
                    rollId = 3,
                    rollStatus = RollStatus.RETURNED,
                    cameraName = "Nikon FM2",
                    aperture = "f/2.8",
                    shutter = "1/125",
                    exposureComp = "+1EV",
                ),
            ),
            onBack = {},
            onRetry = {},
            onDelete = {},
            onEdit = {},
            // 预览里用空缩略图，直接展示帧条的占位与高亮；真实数据来自 Room
            filmstrip = Filmstrip(
                frames = listOf(
                    FrameCell(frameNo = 10, photoId = 1, thumbnailPath = null),
                    FrameCell(frameNo = 11, photoId = 2, thumbnailPath = null),
                    FrameCell(frameNo = 12, photoId = 3, thumbnailPath = null),
                    FrameCell(frameNo = 13, photoId = 4, thumbnailPath = null),
                    FrameCell(frameNo = 14, photoId = 5, thumbnailPath = null),
                ),
                selectedIndex = 0,
            ),
            onOpenPhoto = {},
        )
    }
}

/** 只有文件的极简档案：验证「空分组整组不渲染」，页面不能出现三个只有标题的空段。 */
@Preview(name = "详情 · 无关联", backgroundColor = 0xFFFAFAFA, showBackground = true, heightDp = 860)
@Composable
private fun PhotoDetailBarePreview() {
    FilmtoTheme {
        PhotoDetailScreen(
            state = PhotoDetailUiState.Content(
                detail = PhotoDetail(
                    id = 2,
                    imagePath = "",
                    width = 3000,
                    height = 2000,
                    fileSizeBytes = 0L,
                    mimeType = "image/png",
                    title = null,
                    note = null,
                    shotAt = null,
                    developedAt = null,
                    locationText = null,
                    frameNo = null,
                    filmStockLabel = null,
                    filmFormat = null,
                    filmIso = null,
                    rollId = null,
                    rollStatus = null,
                    cameraName = null,
                    aperture = null,
                    shutter = null,
                    exposureComp = null,
                ),
            ),
            onBack = {},
            onRetry = {},
            onDelete = {},
            onEdit = {},
        )
    }
}
