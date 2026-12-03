package com.filmto.app.core.ui.layout

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 斜向摄影拼贴（Diagonal Editorial Collage）的几何计算，纯函数、无 Compose 依赖。
 *
 * ## 为什么不用瀑布流
 *
 * `LazyVerticalStaggeredGrid` 的排布是「把每个条目塞进第 N 条轨道」：
 * 卡片的 x 完全由列号决定，列宽是全局常量，两条轨道的接缝是一条**垂直直线**。
 * 在这种骨架上，`rotationZ` 只在绘制阶段歪一下，**不参与测量与摆放**，
 * 于是无论怎么调角度，读到的都是「一个竖直网格 + 每张卡歪了几度」。
 * 想要斜向构图，必须让 x 本身可以变——这就只能自己排。
 *
 * ## 本模块的做法
 *
 * 每次排一组（默认两张），组的横向位置、接缝位置、组内纵向错位都由**组序号**驱动的
 * 三角波给出，于是连续几组构成一段长斜坡，滚动时读到一条斜向的构图轴：
 *
 * - `groupDrift`：整组左右漂移，让照片靠近甚至贴到屏幕边缘；
 * - `seam`：两张照片之间的接缝左右滑动，直接消灭「两条固定轨道」；
 * - `stagger`：一张压上一张，让组的基线本身是斜的。
 *
 * 三者由同一个三角波驱动且**同向相关**——漂移向右时右侧那张也压低，
 * 合成起来才是「一个斜的构图」，而不是三处互相打架的随机偏移。
 *
 * ## 尺寸：从包围盒反解，不是先排再转
 *
 * 直接定卡片宽高再旋转，旋转后的包围盒会变宽，必须靠额外留白兜住，
 * 而留白量随角度变化，很容易算出「看起来够、实际差 2dp」的碰撞。
 * 这里反过来做：先给每张照片分配**旋转后包围盒**的宽度，再解出未旋转的卡片尺寸：
 *
 * ```
 * 包围盒宽 = W·|cosθ| + H·|sinθ|，且 H = W / aspect
 * ⇒ W = 包围盒宽 / (|cosθ| + |sinθ| / aspect)
 * ```
 *
 * 代价照实说：倾角越大的照片，卡片本身略小（4.8° 时约小 8%）。
 * 换来的是**零碰撞**与「组宽严格守恒」，不会因为角度变化在某个屏幕宽度下压图。
 */
data class CollagePhoto(
    val photoId: Long,
    /** 原始宽高比 W/H。**直接决定卡片比例与尺寸**（D26 原画幅，不吸附）。 */
    val rawAspectRatio: Float,
)

/** 一张照片在一组里的落位与姿态。坐标均为**旋转后包围盒**的左上角。 */
data class PhotoSlot(
    val photoId: Long,
    val xDp: Float,
    val yDp: Float,
    /** 未旋转的卡片尺寸；实际摆放时用它去 measure。 */
    val widthDp: Float,
    val heightDp: Float,
    val rotationDegrees: Float,
    val rotatedWidthDp: Float,
    val rotatedHeightDp: Float,
    /**
     * 叠放层级。当前排布保证同组两张的包围盒不相交，所以它不影响可见结果；
     * 保留是因为「允许有限重叠」是拼贴的合法手法，将来开这个口子时不必改数据结构。
     */
    val zIndex: Float,
)

/** 一组（1–2 张）的排布结果。 */
data class CollageGroup(
    val slots: List<PhotoSlot>,
    /** 组高（含旋转外扩与纵向错位），交给 LazyColumn 当条目高度。 */
    val heightDp: Float,
)

/**
 * 整组左右漂移的幅度。
 *
 * 它有两面：既决定照片能靠屏幕边缘多近，也**直接从内容宽度里扣掉两倍**。
 * 12dp 时白扣了 24dp（约两张卡宽度之和的 8%），照片因此偏小；
 * 6dp 让照片贴边时距屏幕边 10dp（页边距），仍算贴边，但把宽度还给了照片。
 */
private const val EDGE_DRIFT_DP = 6f

/**
 * 接缝摆幅，单位是「可用宽度的比例」。
 *
 * 0.04 对应可用宽 349dp 时接缝在 46%–54% 之间滑动，横向位移约 ±14dp：
 * 低于 0.02 肉眼读成「没对齐」，高于 0.08 会变成两张照片宽度打架。
 */
private const val SEAM_SWING = 0.055f

/**
 * 组内两张之间**包围盒之间**的间隙。视觉间隙 = 本值 + 两侧旋转外扩。
 *
 * 3dp 而不是更大的值：这里每加 1dp，两张照片就各少 0.5dp 宽。
 * 旋转外扩本身已经贡献了 6–8dp 的可见空隙，再叠大间隙只会让照片变小。
 */
private const val PAIR_GAP_DP = 3f

/** 组内纵向错位幅度。与漂移同向相关，是斜向构图的主要来源之一。 */
private const val STAGGER_DP = 20f

/**
 * 触发「矮的居中」的高度差比例。
 *
 * 0.3 = 两张高度差超过较高那张的 30% 时才居中。低于这个值，正常错位已经够好看，
 * 强行居中反而抹掉了斜向节奏。
 */
private const val HEIGHT_GAP_CENTER_RATIO = 0.3f

/**
 * 三角波周期（以组为单位）。
 *
 * 8 组 ≈ 16 张照片 ≈ 3000dp 滚动距离完成一个来回：
 * 每段斜坡足够长，读起来是「构图斜了」，而不是「画面在抖」。
 */
private const val DRIFT_PERIOD = 6

/** 可用宽度下限。低于它说明父容器约束异常（如嵌进无界容器），按此值兜底，不抛异常也不算出负数。 */
private const val MIN_WALL_WIDTH_DP = 160f
private const val FALLBACK_WIDTH_DP = 320f

// 倾角：1.2° 一档，共 9 档（−4.8°…+4.8°）。
// 低于 2° 看不出来等于白转；高于 5° 卡片上的小字明显歪、且会让包围盒迅速变宽。
private const val TILT_STEP_DEGREES = 1.2f
private const val TILT_BUCKETS = 9
private const val TILT_CENTER = 4

/**
 * 计算一组的排布。
 *
 * @param groupIndex 组序号（0 起）。**它只驱动组级参数**（漂移、接缝、错位）；
 *   每张照片的倾角由 `photoId` 决定、画幅由原图决定，所以数据变动时照片不会「换个角度」，
 *   只会沿斜轴轻微平移。
 * @param photos 该组的照片，1 或 2 张（2 张以上只取前 2 张，不静默堆叠）
 * @param availableWidthDp 照片墙的可用宽度（已扣掉页面左右边距）
 */
fun computeCollageGroup(
    groupIndex: Int,
    photos: List<CollagePhoto>,
    availableWidthDp: Float,
): CollageGroup {
    if (photos.isEmpty()) return CollageGroup(emptyList(), 0f)

    val width = if (availableWidthDp.isFinite() && availableWidthDp >= MIN_WALL_WIDTH_DP) {
        availableWidthDp
    } else {
        FALLBACK_WIDTH_DP
    }
    // 两侧各留一份漂移量，于是漂移到极限时照片正好贴边、但永不越界
    val usable = (width - 2f * EDGE_DRIFT_DP).coerceAtLeast(width * 0.5f)

    val wave = triangleWave(groupIndex, DRIFT_PERIOD)
    val baseX = EDGE_DRIFT_DP + wave * EDGE_DRIFT_DP
    val seam = (0.5f + SEAM_SWING * wave).coerceIn(0.3f, 0.7f)
    val stagger = wave * STAGGER_DP

    val members = photos.take(2)
    // 原画幅：直接用每张照片自己的比例，不做档位吸附（D26）。
    // 吸附会把 3:2 的横图改写成 3:4，配上 Crop 就是实打实的裁切；
    // 胶片档案的价值恰恰在于「这一帧本来是什么比例」。
    val aspects = FloatArray(members.size) { saneAspect(members[it].rawAspectRatio) }

    val gapHalf = PAIR_GAP_DP / 2f
    val firstBoxWidth = if (members.size == 1) {
        // 落单的最后一张不铺满整行：满行会像「这一组坏了」，也打断竖版为主的节奏
        usable * 0.5f - gapHalf
    } else {
        usable * seam - gapHalf
    }

    // 尺寸：先定包围盒宽，再反解未旋转的卡片宽高
    val widths = FloatArray(members.size)
    val heights = FloatArray(members.size)
    val rotatedWidths = FloatArray(members.size)
    val rotatedHeights = FloatArray(members.size)
    val tilts = FloatArray(members.size)
    members.forEachIndexed { index, photo ->
        val boxWidth = if (index == 0) firstBoxWidth else usable - firstBoxWidth - PAIR_GAP_DP
        val tilt = tiltFor(photo.photoId)
        val radians = Math.toRadians(tilt.toDouble())
        val cosAbs = abs(cos(radians)).toFloat()
        val sinAbs = abs(sin(radians)).toFloat()
        val cardWidth = boxWidth / (cosAbs + sinAbs / aspects[index])
        val cardHeight = cardWidth / aspects[index]

        tilts[index] = tilt
        widths[index] = cardWidth
        heights[index] = cardHeight
        rotatedWidths[index] = cardWidth * cosAbs + cardHeight * sinAbs
        rotatedHeights[index] = cardWidth * sinAbs + cardHeight * cosAbs
    }

    // 纵向：默认由三角波给出错位；但两张高度差过大时改为「矮的居中」——
    // 3:2 横版挨着 3:4 竖版会差 100dp，底部会空出一整块，读起来像渲染坏了，
    // 居中后留白上下对称，才读成「错落」。
    val tops = FloatArray(members.size)
    if (members.size == 2) {
        val base = if (stagger < 0f) -stagger else 0f
        tops[0] = base
        tops[1] = base + stagger

        val shortIndex = if (rotatedHeights[0] < rotatedHeights[1]) 0 else 1
        val tallHeight = rotatedHeights[1 - shortIndex]
        val shortHeight = rotatedHeights[shortIndex]
        if (tallHeight - shortHeight > tallHeight * HEIGHT_GAP_CENTER_RATIO) {
            tops[shortIndex] = (tallHeight - shortHeight) / 2f
            tops[1 - shortIndex] = 0f
        }
    }

    val slots = ArrayList<PhotoSlot>(members.size)
    var cursorX = baseX
    members.forEachIndexed { index, photo ->
        slots += PhotoSlot(
            photoId = photo.photoId,
            xDp = cursorX,
            yDp = tops[index],
            widthDp = widths[index],
            heightDp = heights[index],
            rotationDegrees = tilts[index],
            rotatedWidthDp = rotatedWidths[index],
            rotatedHeightDp = rotatedHeights[index],
            zIndex = index.toFloat(),
        )

        // 下一张从这一张的**包围盒右边界**之后开始：两张的可见区域因此绝不重叠
        cursorX += rotatedWidths[index] + PAIR_GAP_DP
    }

    val height = slots.maxOf { it.yDp + it.rotatedHeightDp }
    return CollageGroup(slots = slots, heightDp = height)
}

/**
 * 比例合法性兜底（D26：原画幅，不吸附）。
 *
 * 这里**不做任何视觉归一**：3:2 就按 3:2 画，6×6 就按 1:1 画。
 * 只挡住坏数据——尺寸为 0（缩略图生成失败）或非有限值时回退到 3:4，
 * 否则卡片宽高会算出 0 或 NaN。
 *
 * 常见比例（135 的 3:2、120 的 1:1 与 4:3、XPan 的 1:2.7）之间的高度差本来就大，
 * 这是照片墙的真实节奏，不是需要被「修正」的缺陷。夹取上限只在 [CollagePhoto] 的
 * 入口侧（`PhotoCard.rawAspectRatio`）做，目的是防一组长得撑满整屏，不是改画幅。
 */
private fun saneAspect(raw: Float): Float =
    if (raw.isFinite() && raw > 0.01f) raw else 0.75f

/**
 * 由照片 id 推出稳定倾角。
 *
 * **必须只依赖 id**：依赖下标会在增删数据时让所有角度整体错位，
 * 依赖随机数会在重组时抖动——两者都会让滚动中的照片「自己动起来」。
 *
 * 打散方式用 lowbias32（乘法 + 异或移位的混淆器），而不是「乘以一个奇数再取模」：
 * 后者对连续 id 恒等于一个固定步长（16807×k mod 9 永远是同一个跳法），
 * 于是相邻照片的角度会排成等差阶梯——16 张照片连着看，就是一条斜着一路歪下去的表格。
 * 混淆器让相邻 id 的结果互不相关，才谈得上「有规律但不机械」。
 */
private fun tiltFor(photoId: Long): Float {
    val bucket = (mixHash(photoId.toInt()) ushr 1) % TILT_BUCKETS - TILT_CENTER
    return bucket * TILT_STEP_DEGREES
}

/**
 * lowbias32：三次「异或右移 + 乘奇数」，把一个int摊成雪崩分布的另一个 int。
 *
 * 用途只是打散，不追求密码学强度。选它是因为实现只有 6 行、无状态、跨平台确定。
 */
private fun mixHash(value: Int): Int {
    var x = value
    x = x xor (x ushr 16)
    x *= 0x7FEB352D
    x = x xor (x ushr 15)
    x *= -0x7B935975 // 0x846CA68B
    x = x xor (x ushr 16)
    return x
}

/**
 * 三角波：`index` 每推进 [period]/2 组，返回值从 −1 走到 +1 再走回 −1。
 *
 * 用它而不是正弦：三角波是等速的斜坡，连续几组的偏移量等量递增，
 * 读起来是一条**直的**斜线；正弦在两端趋平，观感上像「呼吸」而不是「构图」。
 */
internal fun triangleWave(index: Int, period: Int): Float {
    if (period <= 0) return 0f
    val wrapped = ((index % period) + period) % period
    val phase = wrapped / period.toFloat()
    return 1f - 4f * abs(phase - 0.5f)
}

