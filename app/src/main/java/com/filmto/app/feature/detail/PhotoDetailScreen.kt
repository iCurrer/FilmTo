package com.filmto.app.feature.detail

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filmto.app.R
import com.filmto.app.core.ui.theme.FilmtoTheme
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
 */
@Composable
fun PhotoDetailScreen(
    state: PhotoDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 系统返回键与左上角返回同一个动作：详情页没有"部分退出的子状态"，
    // 也就不需要拦截确认
    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        DetailTopBar(
            title = (state as? PhotoDetailUiState.Content)?.detail?.title,
            onBack = onBack,
        )

        when (state) {
            PhotoDetailUiState.Loading -> LoadingContent(modifier = Modifier.weight(1f))

            PhotoDetailUiState.NotFound -> CenterMessage(
                titleRes = R.string.detail_missing_title,
                descriptionRes = R.string.detail_missing_description,
                actionRes = R.string.detail_missing_action,
                onAction = onBack,
                modifier = Modifier.weight(1f),
            )

            PhotoDetailUiState.Failed -> CenterMessage(
                titleRes = R.string.detail_error_title,
                descriptionRes = R.string.detail_error_description,
                actionRes = R.string.detail_error_action,
                onAction = onRetry,
                modifier = Modifier.weight(1f),
            )

            is PhotoDetailUiState.Content -> DetailContent(
                detail = state.detail,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 顶栏：返回 + 照片标题（未填则不占位）。
 *
 * 触控区 48dp（M3 `IconButton` 的最小交互尺寸，也是 PRD F1.1 对图标的同一条要求）。
 * 标题用 `titleLarge` 而不是 `headlineMedium`：详情页的视觉主体是照片本身，
 * 标题如果和首页标题同级，会跟照片抢注意力。
 */
@Composable
private fun DetailTopBar(
    title: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.detail_back),
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }

        if (title != null) {
            Text(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .weight(1f),
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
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
 * 图片区。
 *
 * `ContentScale.Fit` 而不是 `Crop`：详情页的唯一职责是让用户看清这张照片，
 * 裁掉边缘就等于篡改了档案内容。留一点内边距避免照片紧贴屏幕硬边。
 *
 * 文件缺失是真实会发生的状态（用户在系统侧清理过存储、或还原了数据库但没还原媒体目录），
 * 所以额外做一次存在性检查并给出说明——直接交给图片加载器只会留下一块灰底，
 * 用户无法区分"正在加载"和"文件没了"。
 */
@Composable
private fun PhotoStage(
    detail: PhotoDetail,
    modifier: Modifier = Modifier,
) {
    val path = detail.imagePath
    val fileExists by produceState<Boolean?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) { path.isNotBlank() && File(path).isFile }
    }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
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
                .verticalScroll(rememberScrollState())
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

@Composable
private fun LoadingContent(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.detail_loading_a11y)
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.semantics { contentDescription = description },
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun CenterMessage(
    @StringRes titleRes: Int,
    @StringRes descriptionRes: Int,
    @StringRes actionRes: Int,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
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
        TextButton(
            modifier = Modifier.padding(top = 8.dp),
            onClick = onAction,
        ) {
            Text(text = stringResource(actionRes), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** 间隙常量：分组之间 20dp、组内靠标签与行的 10dp 顶部留白形成节奏（4dp 网格）。 */
private val SECTION_GAP = 20.dp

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

@StringRes
private fun RollStatus.labelRes(): Int = when (this) {
    RollStatus.NOT_STARTED -> R.string.detail_roll_status_not_started
    RollStatus.SHOOTING -> R.string.detail_roll_status_shooting
    RollStatus.SHOT -> R.string.detail_roll_status_shot
    RollStatus.DEVELOPING -> R.string.detail_roll_status_developing
    RollStatus.RETURNED -> R.string.detail_roll_status_returned
}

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
        )
    }
}
