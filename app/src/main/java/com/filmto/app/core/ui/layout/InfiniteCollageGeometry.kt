package com.filmto.app.core.ui.layout

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin

/**
 * 无界拼贴画布的世界几何（D28 建立，D32 改为单张散布），纯函数、无 Compose 依赖。
 *
 * ## 这一版改了什么
 *
 * D28 的世界单元是「**一组两张并排**」：4 列 × 12 组 × 2 张。
 * 用户看了真机后指出「不再是以两列，两列的去随机添加」，也就是这个成对结构被看穿了。
 *
 * 原因很具体：一组内两张贴死 3dp，组与组之间松开 12dp 起步。
 * 眼睛对这种「紧贴 / 松开」的交替极其敏感，于是每一对被读成左右两条轨道上的两个点，
 * 一屏三对就是两条竖轨。**这是结构问题，不是间距没调好。**
 *
 * D32 取消「组」这一层：每个单元只有一张照片，横向位置、纵向间距各自抖动。
 *
 * ## 世界怎么组织
 *
 * 世界是**列**的循环：横向 [WORLD_COLUMNS] 列走完回到第 0 列；
 * 每条列**竖向独立循环**，周期是该列所有单元高与间距之和。
 *
 * 列独立循环而不是「按行推进」，是因为一张 3:4 竖片的包围盒高（约 216dp）
 * 和一张 3:2 横片（约 121dp）差 95dp。按行推进时矮的那张下方必然空出一整条——
 * 那是用户上一轮报的「照片间隔过大」，D28 已根治，这一版沿用。
 *
 * ## 三种抖动各自负责什么
 *
 * | 抖动 | 作用 | 少了它会怎样 |
 * | --- | --- | --- |
 * | 单元横向 [CELL_DRIFT_DP] | 让同一列的照片不排在一条直线上 | 一列就是一条竖轨，「两列」的观感原样回来 |
 * | 单元纵向间距 [CELL_GAP_MIN_DP]–[CELL_GAP_MAX_DP] | 让列内节奏不等距 | 每列变成等距的串，读起来像表格 |
 * | 低频斜向坡（[slopeOffsetDp]） | 整片画面沿斜向缓慢漂移 | 均匀但散乱，没有构图方向 |
 *
 * 前两个负责「均匀」，第三个负责「斜向」。用户明确要求两者都要。
 *
 * ## 斜向坡为什么用正弦而不是三角波
 *
 * 三角波是等速斜坡，读起来是直斜线——但它在**循环接缝处会跳变**：
 * 各列的循环高度不同（照片比例不同），无法让一个固定周期整除所有列高。
 *
 * 正弦用「本列的循环高」当周期，天然在接缝处闭合（`sin(0) == sin(2π)`），
 * 而且一屏只走了约四分之一个周期，这段内正弦接近线性，斜率感与三角波无异。
 * 这是「斜向」与「无限循环」两个需求之间唯一不打架的解法。
 *
 * ## 有限照片怎么撑起无界
 *
 * 见 [buildSlotPhotos]：多轮置换，而不是 `photos[i % n]`。
 */

/** 横向循环周期（列）。8 列 × 约 188dp ≈ 1502dp ≈ 4 屏，与单列版的世界宽度相当。 */
private const val WORLD_COLUMNS = 8

/**
 * 每条列竖向的单元数（每单元 1 张照片）。
 *
 * 16 让世界共有 128 个槽位：20 张照片铺 128 槽位 = 6.4 轮，
 * 同一张照片的两次出现至少隔 20 个槽位，穿过几屏才可能重逢。
 *
 * D28 是 12，改大的原因：单元从 2 张变 1 张后总槽位腰斩，若不同时加长，
 * 重复间隔会从 96 缩到 48，循环感反而更强。
 */
private const val CELLS_PER_COLUMN = 16

/** 每个单元的卡片数。1 = 单张散布（D32）。改成 2 会退回成对铺。 */
const val CARDS_PER_CELL = 1

/** 照片包围盒基准宽 = 视口 × 0.46。369dp 视口算出 169.7dp，与成对版的 165dp 相当。 */
private const val CARD_WIDTH_RATIO = 0.46f

/** 窄屏下限：再小照片就看不清了。 */
private const val CARD_WIDTH_MIN_DP = 130f

/** 平板上限：不该变成一张海报。 */
private const val CARD_WIDTH_MAX_DP = 205f

private const val FALLBACK_VIEWPORT_DP = 360f

/**
 * 列距在「照片包围盒宽」之外额外留的间隙。
 *
 * 18dp 要同时覆盖两件事：① 两列各自向中间抖动 12dp 时的靠拢；
 * ② 斜向坡造成的列间横向错位。因此相邻照片最坏会**压边约 6–12dp**，
 * 这是 D32 明确允许的（白边相纸压住一角读起来是「叠放」，不是「排版撞车」）。
 */
private const val COLUMN_GAP_DP = 18f

/**
 * 单元在列内的横向抖动幅度。
 *
 * 12dp 是「刚好打散竖轨、又不会让相邻列互相侵入太多」的量：
 * 低于 8dp 一列照片左边缘还是排得整整齐齐；高于 18dp 就需要更大列距，
 * 一屏看到不足 1.8 列，「跨列」的观感消失。
 */
private const val CELL_DRIFT_DP = 12f

/** 单元之间的纵向间距下限。低于 12dp 上下两张会挤成一条。 */
private const val CELL_GAP_MIN_DP = 14f

/** 纵向间距上限。这也是「列内节奏不等距」的来源。 */
private const val CELL_GAP_MAX_DP = 30f

/** 抖动与间距的取值档数。1000 档对 12dp 的幅度是 0.012dp 一档，肉眼看不出量化。 */
private const val SAMPLE_STEPS = 1000

/**
 * 低频斜向坡的横向振幅。
 *
 * 60dp 在 360dp 视口上是六分之一屏宽——一屏之内能明显看出左右在走斜坡，
 * 但不至于让照片排成一条明显的斜线。
 */
private const val SLOPE_AMPLITUDE_DP = 60f

/**
 * 各列纵向相位的错开步长（占该列循环高的比例）。
 *
 * 0.23 是个质数感的小数：乘 0…7 后分别是 0 / 0.23 / 0.46 / 0.69 / 0.92 / 0.15 / 0.38 / 0.61，
 * 彼此差得远，八列不会在某个高度上又撞到一起。
 */
private const val COLUMN_PHASE_STEP = 0.23f

/** 单帧最多生成的可见单元数。正常一屏约 12 个，设 64 是防御异常视口把内存打满。 */
private const val MAX_VISIBLE_INSTANCES = 64

/** 画布随视口宽变化的尺寸参数。视口宽变化时重算一次，之后不变。 */
data class InfiniteMetrics(
    /** 单张照片的**包围盒**基准宽。[computeSoloCard] 的宽度入参就是它。 */
    val cardWidthDp: Float,
    /** 相邻两列的基准距离。已含横向抖动的靠拢余量，因此任何抖动下压边都不超过预算。 */
    val columnStrideDp: Float,
    /** 世界横向循环一圈的宽度。 */
    val worldWidthDp: Float,
    val columnCount: Int,
)

/** 世界里的一个单元：一张照片的排布结果。 */
data class InfiniteGroup(
    /** 该单元在本列内的序号（0..CELLS_PER_COLUMN-1），同时是循环内的定位键。 */
    val indexInColumn: Int,
    /** 该单元的全局槽位号，作为倾角扰动种子的一部分，也是取图的索引。 */
    val slotBase: Int,
    val collage: CollageGroup,
    /**
     * 相对列基准 x 的横向抖动。
     *
     * 建世界时算好存在这里，而不是在可见性计算里现算：那段代码每次拖动跨格都要
     * 为每个单元跑一次哈希，而抖动只跟 `(行, 列, 种子)` 有关，一辈子算一次就够。
     */
    val driftDp: Float,
    /**
     * 低频斜向坡的横向偏移。
     *
     * 同理预存。它只依赖「本列内的纵向位置」——`(cycleY × 循环高 + 相位 + top) % 循环高`
     * 里的 `cycleY` 项会被模掉，所以同一条列的所有循环副本共用同一个值。
     * 放在可见性计算里就是每帧上百次 `sin`，那是白白烧 CPU。
     */
    val slopeDp: Float,
)

/** 世界里的一条列。 */
data class InfiniteColumn(
    val index: Int,
    /** 列的基准 x。单元还会在此基础上做 [CELL_DRIFT_DP] 的抖动。 */
    val xDp: Float,
    val groups: List<InfiniteGroup>,
    /** 每单元顶部相对列内容起点的 y，长度 = 单元数 + 1，末位是内容总高。用于二分定位。 */
    val topOffsetsDp: FloatArray,
    /** 该列竖向循环一圈的高度（含每单元后面的间隙）。 */
    val cycleHeightDp: Float,
    /** 该列内容相对世界 y 原点的相位偏移。各列不同，避免横向连成一条直线。 */
    val phaseOffsetDp: Float,
) {
    // FloatArray 在 data class 里按引用比较，这里不看内部数组：
    // 两个列对象只要 index 与几何参数相同就该视为等价，否则重组会以为自己拿到了新数据
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InfiniteColumn) return false
        return index == other.index &&
            xDp == other.xDp &&
            cycleHeightDp == other.cycleHeightDp &&
            phaseOffsetDp == other.phaseOffsetDp &&
            groups == other.groups
    }

    override fun hashCode(): Int {
        var result = index
        result = 31 * result + xDp.hashCode()
        result = 31 * result + cycleHeightDp.hashCode()
        result = 31 * result + phaseOffsetDp.hashCode()
        result = 31 * result + groups.hashCode()
        return result
    }
}

/** 整个世界的几何。照片集合或视口宽变化时重建一次。 */
data class InfiniteWorld(
    val metrics: InfiniteMetrics,
    val columns: List<InfiniteColumn>,
) {
    val isEmpty: Boolean get() = columns.isEmpty()
}

/**
 * 屏幕上要画的一个单元。
 *
 * ## 为什么必须有 [instanceKey]
 *
 * 这是拖动流畅度的关键，删掉必卡。`visibleGroupInstances` 的输出顺序是
 * 「横周期 → 列 → 竖周期 → 行」。视口一移动，最前面的几个单元离开视口，
 * 后面的全部前移一位。而 `Layout` 的 content 是按顺序组合的——
 * 没有 key 时 Compose 按**索引**匹配节点，于是第 i 个节点拿到的 `instance` 换成了别人，
 * 20 张卡的 `card` 参数同时变化，`AsyncImage` 逐个重新解析 model。
 *
 * 加上 key 之后，Compose 按 key 匹配：离开的被销毁、进入的新建，
 * **中间那些只是被移动**，参数没变就整个跳过重组。拖动时每跨一格只付出「进出的几个单元」的代价。
 *
 * key 用 Long 位域而不是字符串：字符串每次重算都要分配，而这个列表每 100dp 就要重算一次。
 *
 * ## 为什么手写 equals 而不是交给 data class
 *
 * `derivedStateOf` 每次重算后要做 `!=` 判断决定是否通知下游。data class 生成的 equals
 * 会走 `group` 的深比较（`InfiniteGroup` → `CollageGroup` → `List<PhotoSlot>` → 每个槽位的字段），
 * 每次上百个字段比较。而同一个世界里的同一单元，两份副本指向的是**同一个对象引用**，
 * 引用比较就够了。世界重建时对象全换，equals 自然会返回 false，触发重组。
 *
 * [instanceKey] 刻意不参与 equals：它是身份不是视觉。两份副本若恰好落在同一个像素位置，
 * 谁被复用都看不出差别。
 */
class InfiniteGroupInstance(
    val group: InfiniteGroup,
    /** 相对世界原点的左上角 x。渲染时减去世界偏移即得屏幕坐标。 */
    val xDp: Float,
    /** 相对世界原点的左上角 y。 */
    val yDp: Float,
    /** 这一份副本的稳定身份：`(横周期, 竖周期, 列号, 行号)` 的位域打包。 */
    val instanceKey: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InfiniteGroupInstance) return false
        return group === other.group && xDp == other.xDp && yDp == other.yDp
    }

    override fun hashCode(): Int {
        var result = System.identityHashCode(group)
        result = 31 * result + xDp.hashCode()
        result = 31 * result + yDp.hashCode()
        return result
    }

    override fun toString(): String = "InfiniteGroupInstance(x=$xDp, y=$yDp)"
}

/**
 * 把副本坐标与单元位置压进一个 Long，作为 Compose 的 key。
 *
 * 位域不重叠：行 0–15 位、列 16–23 位、竖周期 24–43 位、横周期 44–63 位。
 * 用 xor 而不是 or 无所谓（位域不交叠），但左移后高位会盖掉符号位——
 * 这对 key 唯一性没有影响，负的周期号同样得到互不相同的值。
 */
private fun packInstanceKey(cycleX: Int, cycleY: Int, column: Int, row: Int): Long =
    (cycleX.toLong() shl 44) xor
        (cycleY.toLong() shl 24) xor
        (column.toLong() shl 16) xor
        row.toLong()

/**
 * 按视口宽度算出世界规模。
 *
 * 照片宽沿用「视口 × 0.46」——与成对版单张的 165dp 持平。
 * 单张散布多出来的空间全部还给**间距与抖动**，而不是拿去放大照片：
 * 用户要的是「散得开」，不是「再大一点」。
 */
fun computeInfiniteMetrics(viewportWidthDp: Float): InfiniteMetrics {
    val viewport = if (viewportWidthDp.isFinite() && viewportWidthDp > 0f) {
        viewportWidthDp
    } else {
        FALLBACK_VIEWPORT_DP
    }
    val cardWidth = (viewport * CARD_WIDTH_RATIO).coerceIn(CARD_WIDTH_MIN_DP, CARD_WIDTH_MAX_DP)
    val stride = cardWidth + COLUMN_GAP_DP

    return InfiniteMetrics(
        cardWidthDp = cardWidth,
        columnStrideDp = stride,
        worldWidthDp = stride * WORLD_COLUMNS,
        columnCount = WORLD_COLUMNS,
    )
}

/**
 * 把有限照片铺成无界世界。
 *
 * @param photos 照片（只要有 id 与比例）。空集合返回空世界，调用方据此回退到空态。
 * @param seed 世界种子。由宿主在**冷启动时随机一次**并沿整个会话保持（D33）：
 *   同一次使用里布局稳定，重新打开应用才换一套。若每次进入首页都重新取种子，
 *   用户刚记住的那张照片下一屏就找不到了。
 */
fun buildInfiniteWorld(
    photos: List<CollagePhoto>,
    metrics: InfiniteMetrics,
    seed: Int = 0,
): InfiniteWorld {
    if (photos.isEmpty()) return InfiniteWorld(metrics, columns = emptyList())

    val totalSlots = metrics.columnCount * CELLS_PER_COLUMN * CARDS_PER_CELL
    val slotPhotos = buildSlotPhotos(photos = photos, totalSlots = totalSlots, seed = seed)

    val columns = ArrayList<InfiniteColumn>(metrics.columnCount)
    for (col in 0 until metrics.columnCount) {
        // 列级不再左右摆动：D28 的列摆动是**整列平移**，而整列平移正是「竖轨」的成因。
        // 打散改为每单元独立抖动，同一列的照片因此不在一条直线上。
        val columnX = col * metrics.columnStrideDp

        // 分两遍：先把高度与 tops 算出来（间隙依赖种子），才知道本列的循环高；
        // 循环高定下来后才能算斜向坡（它以循环高为周期）和第 0 列以外的相位。
        // 一遍做不了，所以卡片先存在数组里复用，不重复反解尺寸
        val cards = arrayOfNulls<CollageGroup>(CELLS_PER_COLUMN)
        val tops = FloatArray(CELLS_PER_COLUMN + 1)
        var cursorY = 0f

        for (row in 0 until CELLS_PER_COLUMN) {
            val slot = col * CELLS_PER_COLUMN + row
            val source = slotPhotos[slot]
            val seeded = CollagePhoto(
                photoId = source.photoId,
                rawAspectRatio = source.rawAspectRatio,
                // slotSeed 让同一张照片在不同槽位有不同倾角（D28），
                // 这是「照片被复用」之后还不显得重复的前提
                slotSeed = slot,
            )
            val card = computeSoloCard(seeded, metrics.cardWidthDp)

            cards[row] = CollageGroup(slots = listOf(card), heightDp = card.rotatedHeightDp)
            tops[row] = cursorY
            cursorY += card.rotatedHeightDp + cellGapDp(row, col, seed)
        }
        tops[CELLS_PER_COLUMN] = cursorY

        val cycleHeight = cursorY
        // 第 0 列不偏移：启动时左上角正好是第一张，而不是半截照片
        val phase = if (col == 0) 0f else cycleHeight * (COLUMN_PHASE_STEP * col % 1f)

        val groups = ArrayList<InfiniteGroup>(CELLS_PER_COLUMN)
        for (row in 0 until CELLS_PER_COLUMN) {
            groups += InfiniteGroup(
                indexInColumn = row,
                slotBase = col * CELLS_PER_COLUMN + row,
                collage = cards[row]!!,
                driftDp = cellDriftDp(row, col, seed),
                // 斜向坡只依赖「本列内的纵向位置」，与第几个循环副本无关
                // （`(cycleY * 循环高 + 相位 + top) % 循环高` 里的 cycleY 项会被模掉），
                // 所以在建世界时算一次就够。放到可见性计算里会让每帧多出上百次 sin
                slopeDp = slopeOffsetDp(phase + tops[row], cycleHeight),
            )
        }

        columns += InfiniteColumn(
            index = col,
            xDp = columnX,
            groups = groups,
            topOffsetsDp = tops,
            cycleHeightDp = cycleHeight,
            phaseOffsetDp = phase,
        )
    }

    return InfiniteWorld(metrics = metrics, columns = columns)
}

/**
 * 单元在列内的横向抖动，范围 `[-CELL_DRIFT_DP, +CELL_DRIFT_DP]`。
 *
 * 用「行号 × 大质数 异或 列号」再混淆，而不是直接用行号：
 * 直接用行号会让相邻两行的抖动值高度相关（同一列的抖动变成一条平滑曲线），
 * 看上去仍像在走轨道，只是轨道弯了。
 *
 * 掺入 [seed]：不掺的话每次启动只是「同一片骨架换照片」，间距与抖动一模一样，
 * 用户细看会发现位置没变、只有内容变了。掺了之后每次启动是另一片世界。
 * 抖动幅度不变，所以压边预算与其他几何约束都不受影响。
 */
private fun cellDriftDp(row: Int, column: Int, seed: Int): Float {
    val mixed = mixHash(row * 0x9E3779B1.toInt() xor mixHash(column + 1) xor seed)
    // ushr 保证非负：取模在负数上会得到负值，抖动区间会偏向一侧
    val unit = (mixed ushr 1) % (SAMPLE_STEPS + 1)
    val ratio = unit / SAMPLE_STEPS.toFloat()
    return ratio * 2f * CELL_DRIFT_DP - CELL_DRIFT_DP
}

/** 单元之间的纵向间距，在 [CELL_GAP_MIN_DP]..[CELL_GAP_MAX_DP] 之间按行/列/种子稳定取值。 */
private fun cellGapDp(row: Int, column: Int, seed: Int): Float {
    val mixed = mixHash(row * 0x85EBCA6B.toInt() xor mixHash(column + 977) xor seed)
    val unit = (mixed ushr 1) % (SAMPLE_STEPS + 1)
    val ratio = unit / SAMPLE_STEPS.toFloat()
    return CELL_GAP_MIN_DP + ratio * (CELL_GAP_MAX_DP - CELL_GAP_MIN_DP)
}

/**
 * 低频斜向坡：把整片画面沿世界 y 缓慢横向推移。
 *
 * ## 为什么用「本列循环高」当周期
 *
 * 各列的循环高度不同（照片比例不同），这是无法统一的。用本列高度当周期，
 * 正弦在接缝处天然闭合（`sin(0) == sin(2π)`），循环点没有跳变。
 * 若改用固定周期（比如 1500dp），接缝处会出现几十 dp 的横向断裂——
 * 拖动到那里画面会「错一下」。
 *
 * ## 为什么是正弦而不是三角波
 *
 * 三角波是等速斜坡，读起来是直斜线，但同样无法在各列不同的循环高上闭合。
 * 正弦在一屏（约四分之一个周期）内已经接近线性，斜向感与三角波无异，
 * 而它天生连续可导，没有拐点。
 *
 * @param worldYDp 单元的绝对世界 y
 * @param cycleHeightDp 该列的循环高度（同时是坡的周期）
 */
private fun slopeOffsetDp(worldYDp: Float, cycleHeightDp: Float): Float {
    if (!worldYDp.isFinite() || cycleHeightDp <= 0f) return 0f
    val raw = worldYDp % cycleHeightDp
    val phaseY = if (raw < 0f) raw + cycleHeightDp else raw
    val angle = 2.0 * Math.PI * phaseY / cycleHeightDp
    return (SLOPE_AMPLITUDE_DP * sin(angle)).toFloat()
}

/**
 * 把照片铺满 [totalSlots] 个槽位：**多轮置换**，而不是 `photos[i % n]`。
 *
 * ## 为什么直接取模不行
 *
 * 取模会让画面变成一条**平移的循环带**：n=20 张时，一屏看得到 6–8 张，
 * 拖两屏就转回一圈，用户立刻读出「这是一个循环列表」。更糟的是顺序完全一样，
 * 第 1 张永远在第 1 格，图案只是平移了整数个周期。
 *
 * ## 这里的做法
 *
 * 每一轮是**全部照片的一个置换**（不同轮用不同种子洗牌），轮与轮首尾相接。
 * 于是任何一张照片的两次出现至少隔 n 个槽位，中间的内容又因为换了置换而完全不同。
 *
 * 额外修一处：轮与轮的接缝上，如果上一轮最后一张恰好等于下一轮第一张，
 * 相邻槽位就会出现重复。这时把下一轮的首位与中段某位交换，代价是那一位的间隔缩短，
 * 但相邻重复是肉眼可见的，小幅缩短无人察觉。
 */
internal fun buildSlotPhotos(
    photos: List<CollagePhoto>,
    totalSlots: Int,
    seed: Int,
): List<CollagePhoto> {
    if (photos.isEmpty() || totalSlots <= 0) return emptyList()

    val result = ArrayList<CollagePhoto>(totalSlots)
    val rounds = ceil(totalSlots / photos.size.toFloat()).toInt()

    for (round in 0 until rounds) {
        val permuted = shuffledRound(photos, seed + round)
        if (result.isNotEmpty() && permuted.size > 1 &&
            permuted.first().photoId == result.last().photoId
        ) {
            val swapWith = permuted.size / 2
            val head = permuted[0]
            permuted[0] = permuted[swapWith]
            permuted[swapWith] = head
        }
        val remaining = totalSlots - result.size
        result.addAll(permuted.take(remaining))
        if (result.size >= totalSlots) break
    }
    return result
}

/**
 * 一轮的确定性洗牌（Fisher–Yates + 线性同余）。
 *
 * 不用 `Random(seed)`：它的实现细节属于标准库，将来换版本可能变，
 * 而这里的结果要**跨会话稳定**（同一个种子必须洗出同一个顺序，否则照片位置会漂）。
 * 自己写一个 LCG，行为就锁死在这几行里。
 */
private fun shuffledRound(photos: List<CollagePhoto>, seed: Int): MutableList<CollagePhoto> {
    val list = photos.toMutableList()
    var state = seed * 0x9E3779B1.toInt() + 0x85EBCA6B.toInt()
    for (i in list.lastIndex downTo 1) {
        state = state * 1664525 + 1013904223
        // ushr 保证非负：取模在负数上会得到负下标
        val j = (state ushr 1) % (i + 1)
        val tmp = list[i]
        list[i] = list[j]
        list[j] = tmp
    }
    return list
}

/**
 * 算出视口里（含预加载边距）要画的单元实例。
 *
 * 复杂度是 O(可见单元数 · log 单元数 + 候选列副本数)，与照片总数无关——
 * 这是无界画布能成立的前提。
 *
 * @param worldXDp 视口左上角在世界坐标里的 x。**无界，可以是任意正负数。**
 * @param worldYDp 视口左上角在世界坐标里的 y。
 * @param overscanDp 预加载边距，让拖进来的单元已经组合好，不会在边缘「长出来」。
 */
fun visibleGroupInstances(
    world: InfiniteWorld,
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    worldXDp: Float,
    worldYDp: Float,
    overscanDp: Float = 0f,
): List<InfiniteGroupInstance> {
    if (world.columns.isEmpty()) return emptyList()

    val metrics = world.metrics
    val left = worldXDp - overscanDp
    val right = worldXDp + viewportWidthDp + overscanDp
    val top = worldYDp - overscanDp
    val bottom = worldYDp + viewportHeightDp + overscanDp

    // 列在横向会循环，所以候选范围要跨若干个世界周期。
    // 多取一圈（±1）是为了兜住「照片跨周期可见」的边角
    val firstCycle = floor(left / metrics.worldWidthDp).toInt() - 1
    val lastCycle = floor(right / metrics.worldWidthDp).toInt() + 1

    // 粗筛用的包络：横向抖动 + 斜向坡的最大位移。
    // 它只用来「整列完全不可能可见」的跳过，不能用来决定单个单元——
    // 因为两者是各自独立的抖动，取最坏叠加会把一圈内的列全部放进来（实测多算一倍）
    val envelope = CELL_DRIFT_DP + SLOPE_AMPLITUDE_DP
    val instances = ArrayList<InfiniteGroupInstance>(24)

    for (cycleX in firstCycle..lastCycle) {
        val cycleOriginX = cycleX * metrics.worldWidthDp
        for (column in world.columns) {
            val columnX = cycleOriginX + column.xDp
            if (columnX + metrics.cardWidthDp + envelope < left ||
                columnX - envelope > right
            ) {
                continue
            }

            val cycleHeight = column.cycleHeightDp
            if (cycleHeight <= 0f) continue

            // 该列的循环副本范围
            val firstCycleY = floor((top - column.phaseOffsetDp) / cycleHeight).toInt() - 1
            val lastCycleY = floor((bottom - column.phaseOffsetDp) / cycleHeight).toInt() + 1

            for (cycleY in firstCycleY..lastCycleY) {
                val columnOriginY = cycleY * cycleHeight + column.phaseOffsetDp
                val localTop = top - columnOriginY
                val localBottom = bottom - columnOriginY
                if (localBottom < 0f || localTop > cycleHeight) continue

                val fromRow = groupIndexAt(
                    topOffsets = column.topOffsetsDp,
                    y = localTop.coerceAtLeast(0f),
                    count = column.groups.size,
                )
                val toRow = groupIndexAt(
                    topOffsets = column.topOffsetsDp,
                    y = localBottom.coerceIn(0f, cycleHeight - 0.001f),
                    count = column.groups.size,
                )

                for (row in fromRow..toRow) {
                    if (instances.size >= MAX_VISIBLE_INSTANCES) return instances

                    val group = column.groups[row]
                    val instanceY = columnOriginY + column.topOffsetsDp[row]
                    val height = group.collage.heightDp
                    // 横向抖动与斜向坡都在建世界时预存了，这里只做加法
                    val instanceX = columnX + group.driftDp + group.slopeDp

                    // 精确判定必须两个方向都做。
                    // 二分只能给出「localTop 落在哪个单元」——若它落在单元之间的间隙里，
                    // 返回的仍是上一个单元，而那个单元的底边已经越过 top 了。
                    // 只靠二分会让视口边缘多算进一整排实际不可见的单元。
                    // 包围盒宽恒等于 cardWidthDp（反解保证），所以这个边界是准的
                    if (instanceY + height < top || instanceY > bottom) continue
                    if (instanceX + metrics.cardWidthDp < left || instanceX > right) continue

                    instances += InfiniteGroupInstance(
                        group = group,
                        xDp = instanceX,
                        yDp = instanceY,
                        instanceKey = packInstanceKey(cycleX, cycleY, column.index, row),
                    )
                }
            }
        }
    }

    return instances
}

/**
 * 二分找出 `y` 落在第几个单元：返回最大的 i 使 `tops[i] <= y`，结果夹在 `[0, count-1]`。
 *
 * 线性扫也可以（16 个单元），但这是每帧、每条列、每个循环副本都要调一次的热路径，
 * 二分只是多写十行。
 */
private fun groupIndexAt(topOffsets: FloatArray, y: Float, count: Int): Int {
    if (count <= 0) return 0
    var low = 0
    var high = count - 1
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (topOffsets[mid] <= y) low = mid else high = mid - 1
    }
    return low
}
