package com.filmto.app.core.ui.layout

import kotlin.math.ceil

/**
 * 二维照片画布的落位计算（D27），纯函数、无 Compose 依赖。
 *
 * ## 为什么要单独一层
 *
 * [computeCollageGroup] 只解决「一组里的两张照片怎么摆」，它假设组是横向占满一行的、
 * 且整页只有一个方向（垂直）。要做双向拖动的画布，还需要第二层：**组本身摆到哪**。
 * 两层职责分开，各自可测，改一层不会波及另一层。
 *
 * ## 为什么是 2 列而不是无限列
 *
 * 横向要能拖，内容宽就必须大于视口宽。最直觉的做法是「一屏塞三四组」，
 * 但那样每组只剩 90dp 上下，照片会退回「看不清」——刚花一轮把它放大回来，
 * 没有理由在这里又缩小。
 *
 * 所以这里让**每组仍接近一屏宽（视口 × 0.96）**，横向放 2 组：
 * 画布宽 ≈ 2 屏，一屏只能看到一列多一点，靠左右拖动探索。
 * 照片尺寸与单列版几乎相同（369dp 视口：345dp vs 340dp），换来的是二维自由度。
 *
 * ## 三个方向的斜向节奏（少一个就会读成普通网格）
 *
 * | 层次 | 驱动量 | 幅度 | 作用 |
 * | --- | --- | --- | --- |
 * | 组内两张 | 组序号 → 三角波 | 0–20dp | 组内一高一低 |
 * | 行内两列 | 列号（固定） | 20dp | 相邻两列错层，不并排 |
 * | 行与行之间 | 行号 → 三角波 | ±16dp | 整行左右摇摆，横向也有斜轴 |
 *
 * 三者叠加才有「照片散在一张二维桌面上」的观感；只做组内错位的话，
 * 行是平的、列是直的，一眼还是网格。
 */

/** 画布列数。2 是「组宽接近整屏」与「左右可拖」的唯一平衡点，改它等于换版式。 */
private const val CANVAS_COLUMNS = 2

/** 组宽占视口的比例。0.96 让照片贴着页边距，同时不与相邻列打架。 */
private const val GROUP_WIDTH_RATIO = 0.96f

/** 组宽上下限：过窄会让照片退回「看不清」，过宽在平板上变成两张海报。 */
private const val GROUP_WIDTH_MIN_DP = 240f
private const val GROUP_WIDTH_MAX_DP = 420f

/** 两列之间的水平间隙。 */
private const val COLUMN_GAP_DP = 10f

/** 行与行之间的垂直间隙。 */
private const val ROW_GAP_DP = 10f

/**
 * 整行左右摇摆的幅度。这是**横向**的斜向节奏来源：
 * 每行进出的横移量不同，行与行之间就形成一条左右摆动的斜轴。
 */
private const val ROW_DRIFT_DP = 16f

/** 左右摇摆的周期（行）。5 行 ≈ 10 组 ≈ 20 张照片走完一个来回。 */
private const val ROW_DRIFT_PERIOD = 5

/** 行内第二列相对第一列下沉的距离。 */
private const val COLUMN_STAGGER_DP = 20f

/**
 * 行内两列之间**间距**的摆动幅度。
 *
 * 这是单列版「接缝滑动」在二维版里的对应物。没有它，相邻两行的整行横移量可能相同
 * （三角波在峰值附近两行相等），两行左边缘就完全对齐，读起来像「两行一组」。
 * 让间距随行变化，接缝位置就永远对不上。
 *
 * 必须小于 [COLUMN_GAP_DP]，否则最小间距变负，两列会重叠。
 */
private const val COLUMN_SWING_DP = 6f

/** 间距摆动的周期（行）。取 3 与横移周期 5 互质，组合周期 15 行，避免两套节奏合拍。 */
private const val COLUMN_SWING_PERIOD = 3

/** 画布顶部留白，避免第一行紧贴标题区。 */
private const val CANVAS_TOP_PADDING_DP = 8f

/** 约束异常（嵌进无界容器）时的兜底视口宽。 */
private const val FALLBACK_VIEWPORT_DP = 360f

/** 画布的尺寸参数。随视口宽一次性算出，之后不再变。 */
data class CanvasMetrics(
    /** 每组的宽度。组内 `computeCollageGroup` 的 `availableWidthDp` 就是它。 */
    val groupWidthDp: Float,
    /** 画布总宽。**一定大于视口宽**，否则横向拖不动。 */
    val canvasWidthDp: Float,
    val columns: Int,
)

/** 一组在画布里的左上角坐标。 */
data class CanvasGroupPlacement(
    val index: Int,
    val xDp: Float,
    val yDp: Float,
)

/** 整张画布的落位结果。 */
data class CanvasLayout(
    val metrics: CanvasMetrics,
    val placements: List<CanvasGroupPlacement>,
    /** 画布总高，已含底部让位（Dock）的留白。 */
    val canvasHeightDp: Float,
)

/**
 * 按视口宽度算出画布尺寸。
 *
 * 组宽夹在 `240..420dp`：手机竖屏算出约 `345dp`（与单列版一致），
 * 平板算出 `420dp` 后画布约 `870dp`，仍然只能靠拖动看全，而不会变成两张巨幅海报。
 */
fun computeCanvasMetrics(viewportWidthDp: Float): CanvasMetrics {
    val viewport = if (viewportWidthDp.isFinite() && viewportWidthDp > 0f) {
        viewportWidthDp
    } else {
        FALLBACK_VIEWPORT_DP
    }
    val groupWidth = (viewport * GROUP_WIDTH_RATIO).coerceIn(GROUP_WIDTH_MIN_DP, GROUP_WIDTH_MAX_DP)
    val canvasWidth = CANVAS_COLUMNS * groupWidth +
        (CANVAS_COLUMNS - 1) * COLUMN_GAP_DP +
        2 * COLUMN_SWING_DP +
        // 左右各留一份横移量，让整行漂到极限时也不越界
        2 * ROW_DRIFT_DP

    return CanvasMetrics(
        groupWidthDp = groupWidth,
        canvasWidthDp = canvasWidth,
        columns = CANVAS_COLUMNS,
    )
}

/**
 * 把每一组放到二维画布上。
 *
 * 行高取该行各组的**自然高度最大值**再加一档列错位，
 * 于是矮的那组下方会留白（视觉上是「这张小一点的照片」），而不是把下一行顶上来。
 *
 * @param groupHeightsDp 每组的高度，来自 `CollageGroup.heightDp`
 * @param bottomPaddingDp 画布末尾的让位高度，通常是 Dock 高度 + 外边距
 */
fun computeCanvasLayout(
    groupHeightsDp: List<Float>,
    metrics: CanvasMetrics,
    bottomPaddingDp: Float = 0f,
): CanvasLayout {
    if (groupHeightsDp.isEmpty()) {
        return CanvasLayout(metrics = metrics, placements = emptyList(), canvasHeightDp = bottomPaddingDp)
    }

    val rowCount = ceil(groupHeightsDp.size / metrics.columns.toFloat()).toInt()
    val placements = arrayOfNulls<CanvasGroupPlacement>(groupHeightsDp.size)
    var cursorY = CANVAS_TOP_PADDING_DP

    for (row in 0 until rowCount) {
        val start = row * metrics.columns
        val end = minOf(start + metrics.columns, groupHeightsDp.size)

        // 行高取本行最矮的那组也不裁：整行按最高那组的高度推进
        var tallest = 0f
        for (index in start until end) {
            if (groupHeightsDp[index] > tallest) tallest = groupHeightsDp[index]
        }

        val rowShift = triangleWave(row, ROW_DRIFT_PERIOD) * ROW_DRIFT_DP
        // 与横移用不同周期：两行横移量碰巧相同（三角波在峰值附近会这样）时，
        // 间距仍然不同，接缝不会对齐
        val stride = metrics.groupWidthDp + COLUMN_GAP_DP +
            triangleWave(row, COLUMN_SWING_PERIOD) * COLUMN_SWING_DP

        for (index in start until end) {
            val column = index - start
            placements[index] = CanvasGroupPlacement(
                index = index,
                xDp = ROW_DRIFT_DP + column * stride + rowShift,
                yDp = cursorY + column * COLUMN_STAGGER_DP,
            )
        }

        cursorY += tallest + COLUMN_STAGGER_DP + ROW_GAP_DP
    }

    return CanvasLayout(
        metrics = metrics,
        placements = placements.filterNotNull(),
        canvasHeightDp = cursorY - ROW_GAP_DP + bottomPaddingDp,
    )
}

/**
 * 算出当前视口里应该被组合出来的组。
 *
 * 这是二维画布唯一的「惰性」来源。不用 `LazyLayout`：它的滚动状态是一维的，
 * 硬套二维要绕开 `scrollToItem` 的语义，反而比自己算可见集合更容易出错。
 * 这里只是矩形相交判断，O(组数) 纯算术，200 张照片也只有 100 次比较。
 *
 * @param offsetXDp / offsetYDp 画布相对视口的偏移，**负值表示内容向左/上移**
 * @param overscanDp 预加载边距，避免拖动时边缘条目来不及组合而闪一下
 */
fun visibleGroupIndices(
    layout: CanvasLayout,
    groupHeightsDp: List<Float>,
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    offsetXDp: Float,
    offsetYDp: Float,
    overscanDp: Float = 0f,
): List<Int> {
    if (layout.placements.isEmpty()) return emptyList()

    // 视口在「画布坐标系」里的范围：偏移为负时，画布的可视起点是正数
    val left = -offsetXDp - overscanDp
    val right = -offsetXDp + viewportWidthDp + overscanDp
    val top = -offsetYDp - overscanDp
    val bottom = -offsetYDp + viewportHeightDp + overscanDp

    return layout.placements
        .filter { placement ->
            val groupRight = placement.xDp + layout.metrics.groupWidthDp
            val groupBottom = placement.yDp + groupHeightsDp[placement.index]
            groupRight > left && placement.xDp < right &&
                groupBottom > top && placement.yDp < bottom
        }
        .map { it.index }
}
