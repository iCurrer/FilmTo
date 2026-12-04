package com.filmto.app.core.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 无界世界几何的验证（D28 建立，D32 改为单张散布）。
 *
 * 这里刻意不去测「好不好看」——那只有真机能判断。
 * 测的是五条一旦破了就会出线上事故的性质：
 * 定位不越界、循环不断层、照片分布均衡、纵向不重叠、横向压边不失控。
 */
class InfiniteCollageGeometryTest {

    private fun photos(count: Int, aspect: Float = 0.75f): List<CollagePhoto> =
        List(count) { CollagePhoto(photoId = (it + 1).toLong(), rawAspectRatio = aspect) }

    /** 混合画幅：真实的胶卷档案里横竖都有，只用单一比例测会漏掉纵向间距的问题。 */
    private fun mixedPhotos(count: Int): List<CollagePhoto> =
        List(count) { i ->
            val aspect = when (i % 3) {
                0 -> 1.5f
                1 -> 1f
                else -> 0.75f
            }
            CollagePhoto(photoId = (i + 1).toLong(), rawAspectRatio = aspect)
        }

    // ------------------------------------------------------------------
    // 尺寸
    // ------------------------------------------------------------------

    @Test
    fun `卡宽跟随视口且被夹在合理区间`() {
        val phone = computeInfiniteMetrics(viewportWidthDp = 369f)
        // 369 × 0.46 = 169.74
        assertEquals(169.74f, phone.cardWidthDp, 0.01f)

        // 极窄屏不该算出比 130 还小的卡宽：再小照片就看不清了
        val tiny = computeInfiniteMetrics(viewportWidthDp = 200f)
        assertEquals(130f, tiny.cardWidthDp, 0.01f)

        // 平板不该变成一张海报
        val tablet = computeInfiniteMetrics(viewportWidthDp = 800f)
        assertEquals(205f, tablet.cardWidthDp, 0.01f)
    }

    @Test
    fun `列距大于卡宽，多出来的部分是压边与抖动预算`() {
        for (viewport in listOf(320f, 369f, 411f, 600f, 800f)) {
            val metrics = computeInfiniteMetrics(viewport)
            val slack = metrics.columnStrideDp - metrics.cardWidthDp
            assertTrue(
                "视口 $viewport 的列距余量只有 $slack，容不下抖动",
                slack > 0f,
            )
        }
    }

    @Test
    fun `世界宽度等于列数乘列距，横向循环才有统一周期`() {
        val metrics = computeInfiniteMetrics(369f)
        assertEquals(metrics.columnStrideDp * metrics.columnCount, metrics.worldWidthDp, 0.01f)
    }

    @Test
    fun `异常视口宽不会算出 NaN 或负数`() {
        for (bad in listOf(0f, -100f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val metrics = computeInfiniteMetrics(bad)
            assertTrue(metrics.cardWidthDp.isFinite() && metrics.cardWidthDp > 0f)
            assertTrue(metrics.worldWidthDp.isFinite() && metrics.worldWidthDp > 0f)
        }
    }

    // ------------------------------------------------------------------
    // 世界搭建
    // ------------------------------------------------------------------

    @Test
    fun `空照片返回空世界而不是抛异常`() {
        val world = buildInfiniteWorld(emptyList(), computeInfiniteMetrics(369f))
        assertTrue(world.isEmpty)
    }

    @Test
    fun `每条列都装满单元，且顶部偏移严格递增`() {
        val metrics = computeInfiniteMetrics(369f)
        val world = buildInfiniteWorld(mixedPhotos(30), metrics)

        assertEquals(metrics.columnCount, world.columns.size)
        world.columns.forEach { column ->
            assertTrue(column.groups.isNotEmpty())
            assertTrue("循环高度必须为正，否则定位会除零", column.cycleHeightDp > 0f)

            // 前缀和的末位必须等于循环高度：定位逻辑完全依赖这个不变量
            assertEquals(
                column.cycleHeightDp,
                column.topOffsetsDp[column.groups.size],
                0.01f,
            )
            for (row in 0 until column.groups.size - 1) {
                assertTrue(
                    "第 ${column.index} 列第 $row 单元的顶部偏移没有递增",
                    column.topOffsetsDp[row] < column.topOffsetsDp[row + 1],
                )
            }
        }
    }

    @Test
    fun `第零列不偏移，其余列相位彼此错开`() {
        val world = buildInfiniteWorld(photos(40), computeInfiniteMetrics(369f))
        assertEquals(0f, world.columns[0].phaseOffsetDp, 0.01f)

        // 相位若相同，同一世界高度上八列会是同一单元序号，横着看就是一条平齐的直线
        val phases = world.columns.map { it.phaseOffsetDp }
        assertEquals("各列相位必须互不相同", phases.size, phases.toSet().size)
    }

    @Test
    fun `每个单元只有一张照片`() {
        // D32 的核心：成对结构必须彻底消失。这里一旦变成 2，屏幕上的两条竖轨就回来了
        val world = buildInfiniteWorld(photos(12), computeInfiniteMetrics(369f))
        world.columns.forEach { column ->
            column.groups.forEach { group ->
                assertEquals(CARDS_PER_CELL, group.collage.slots.size)
            }
        }
    }

    @Test
    fun `同一列相邻单元的纵向间距不小于下限`() {
        // 间距为负意味着上下两张挤在一起；低于 14dp 则读成「糊成一条」
        val world = buildInfiniteWorld(mixedPhotos(30), computeInfiniteMetrics(369f))
        world.columns.forEach { column ->
            for (row in 0 until column.groups.size - 1) {
                val bottom = column.topOffsetsDp[row] + column.groups[row].collage.heightDp
                val gap = column.topOffsetsDp[row + 1] - bottom
                assertTrue(
                    "第 ${column.index} 列第 $row 与 ${row + 1} 单元的间距 $gap 小于下限",
                    gap >= 13.9f,
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // 有限照片铺满无界
    // ------------------------------------------------------------------

    @Test
    fun `槽位数量正好铺满世界`() {
        val world = buildInfiniteWorld(photos(20), computeInfiniteMetrics(369f))
        val expected = world.metrics.columnCount * world.columns[0].groups.size * CARDS_PER_CELL
        val actual = world.columns.sumOf { it.groups.sumOf { g -> g.collage.slots.size } }
        assertEquals(expected, actual)
    }

    @Test
    fun `照片出现次数均衡，不会有的铺满有的不见`() {
        val source = photos(20)
        val slots = buildSlotPhotos(source, totalSlots = 128, seed = 7)

        assertEquals(128, slots.size)
        val counts = slots.groupingBy { it.photoId }.eachCount()

        // 20 张铺 128 个槽位：前 6 轮各 20 张共 120，末轮取 8，
        // 因此每张应出现 6 或 7 次，极差不超过 1
        assertEquals("每张照片都要出现", 20, counts.size)
        val spread = counts.values.max() - counts.values.min()
        assertTrue("出现次数极差为 $spread，分布不均匀", spread <= 1)
    }

    @Test
    fun `相邻槽位不重复，照片不会并排撞脸`() {
        val slots = buildSlotPhotos(photos(20), totalSlots = 128, seed = 7)
        for (i in 1 until slots.size) {
            assertNotEquals(
                "槽位 ${i - 1} 与 $i 是同一张照片",
                slots[i - 1].photoId,
                slots[i].photoId,
            )
        }
    }

    @Test
    fun `只有一张照片时不崩溃，允许重复`() {
        val slots = buildSlotPhotos(photos(1), totalSlots = 16, seed = 3)
        assertEquals(16, slots.size)
        assertTrue(slots.all { it.photoId == 1L })
    }

    @Test
    fun `同一种子跨会话洗出同一顺序`() {
        val a = buildSlotPhotos(photos(20), totalSlots = 128, seed = 42)
        val b = buildSlotPhotos(photos(20), totalSlots = 128, seed = 42)
        assertEquals(a.map { it.photoId }, b.map { it.photoId })
    }

    @Test
    fun `换种子会换排布，否则随机是假的`() {
        val a = buildSlotPhotos(photos(20), totalSlots = 128, seed = 1)
        val b = buildSlotPhotos(photos(20), totalSlots = 128, seed = 2)
        assertNotEquals(a.map { it.photoId }, b.map { it.photoId })
    }

    /**
     * 换种子必须连**骨架**一起换。
     *
     * 只换照片分配的话，每次启动的间距、抖动、斜向坡是同一套——位置一模一样，
     * 只是内容不同。用户要求的是「随机分布」，那得是另一片世界，不是另一批照片。
     */
    @Test
    fun `换种子会换几何骨架，不只是换照片`() {
        val metrics = computeInfiniteMetrics(369f)
        val a = buildInfiniteWorld(photos(20), metrics, seed = 1)
        val b = buildInfiniteWorld(photos(20), metrics, seed = 2)

        val driftA = a.columns.flatMap { c -> c.groups.map { it.driftDp } }
        val driftB = b.columns.flatMap { c -> c.groups.map { it.driftDp } }
        assertNotEquals("两个种子的横向抖动完全一样，几何没跟着种子走", driftA, driftB)

        val topsA = a.columns.flatMap { c -> c.topOffsetsDp.toList() }
        val topsB = b.columns.flatMap { c -> c.topOffsetsDp.toList() }
        assertNotEquals("两个种子的纵向间隙完全一样，列内节奏没跟着种子走", topsA, topsB)
    }

    /**
     * 斜向坡预存之后仍然只依赖「本列内的纵向位置」（D33 的优化）。
     *
     * 若误按绝对世界 y 计算，同一单元的各个循环副本会拿到不同的坡偏移，
     * 拖动到循环接缝处横向会「错一下」。
     */
    @Test
    fun `同一单元的坡偏移在所有循环副本上一致`() {
        val world = buildInfiniteWorld(photos(20), computeInfiniteMetrics(369f))

        // 取同一条列里同一个单元，在不同的世界 y 下比较横向位置
        val column = world.columns[3]
        val group = column.groups[7]

        val a = visibleGroupInstances(
            world, 369f, 700f,
            worldXDp = column.xDp,
            worldYDp = 0f,
            overscanDp = 6000f,
        ).filter { it.group === group }

        val b = visibleGroupInstances(
            world, 369f, 700f,
            worldXDp = column.xDp,
            worldYDp = column.cycleHeightDp,
            overscanDp = 6000f,
        ).filter { it.group === group }

        assertTrue("两次取景都没找到该单元，测不出坡偏移的周期性", a.isNotEmpty() && b.isNotEmpty())

        val xsA = a.map { it.xDp }.toSet()
        val xsB = b.map { it.xDp }.toSet()
        assertEquals("同一单元在不同循环副本上的横向位置不一致，坡偏移混进了绝对世界 y", xsA, xsB)
    }

    @Test
    fun `同一张照片在不同槽位得到不同倾角`() {
        // 这是「复用照片还不显重复」的关键：姿态必须跟着位置变
        val world = buildInfiniteWorld(photos(8), computeInfiniteMetrics(369f))
        val tiltsByPhoto = mutableMapOf<Long, MutableSet<Float>>()

        world.columns.forEach { column ->
            column.groups.forEach { group ->
                group.collage.slots.forEach { slot ->
                    tiltsByPhoto.getOrPut(slot.photoId) { mutableSetOf() }
                        .add(slot.rotationDegrees)
                }
            }
        }

        // 8 张照片铺 128 个槽位，每张出现十几次；若倾角只依赖 id，这里每个集合都只有 1 个元素
        val photosWithSingleTilt = tiltsByPhoto.values.count { it.size <= 1 }
        assertTrue(
            "有 $photosWithSingleTilt 张照片在整个世界里只有一种倾角，重复感会一眼看穿",
            photosWithSingleTilt == 0,
        )
    }

    // ------------------------------------------------------------------
    // 可见范围
    // ------------------------------------------------------------------

    @Test
    fun `一屏内生成的单元数是可渲染的量级`() {
        val world = buildInfiniteWorld(mixedPhotos(40), computeInfiniteMetrics(369f))
        val visible = visibleGroupInstances(
            world = world,
            viewportWidthDp = 369f,
            viewportHeightDp = 700f,
            worldXDp = 0f,
            worldYDp = 0f,
            overscanDp = 160f,
        )

        assertTrue("一屏一个单元都没算出来", visible.isNotEmpty())
        // 一屏约 8 张，加上 160dp 预加载约 12–16 个。40 是防御上限
        assertTrue("一屏算了 ${visible.size} 个单元，已经不是惰性了", visible.size <= 40)
    }

    @Test
    fun `同一单元的多份副本不会在结果里撞成同一个坐标`() {
        val world = buildInfiniteWorld(photos(40), computeInfiniteMetrics(369f))
        val visible = visibleGroupInstances(
            world = world,
            viewportWidthDp = 369f,
            viewportHeightDp = 700f,
            worldXDp = 0f,
            worldYDp = 0f,
            overscanDp = 160f,
        )
        // 渲染层按顺序组合，顺序本身就是稳定标识；真正要保证的是落点不重合，
        // 否则会叠在一处只看得见一张
        val positions = visible.map { it.xDp to it.yDp }
        assertEquals(
            "同一位置出现了两份实例，说明循环副本没有被正确区分",
            positions.size,
            positions.toSet().size,
        )
    }

    @Test
    fun `世界偏移任意大仍能算出内容，这就是无界`() {
        val world = buildInfiniteWorld(photos(40), computeInfiniteMetrics(369f))

        // 正负各一个极端值：有限画布在这里会被 clamp 到边界，只剩一条橡皮筋
        for (offset in listOf(1_000_000f, -1_000_000f, world.metrics.worldWidthDp * 37f)) {
            val visible = visibleGroupInstances(
                world = world,
                viewportWidthDp = 369f,
                viewportHeightDp = 700f,
                worldXDp = offset,
                worldYDp = offset * 0.61f,
                overscanDp = 160f,
            )
            assertTrue("世界偏移 $offset 处算不出内容", visible.isNotEmpty())
        }
    }

    @Test
    fun `平移整数个世界宽度，画面内容完全一致`() {
        val world = buildInfiniteWorld(photos(40), computeInfiniteMetrics(369f))
        val cycle = world.metrics.worldWidthDp

        val a = visibleGroupInstances(world, 369f, 700f, 0f, 0f, 0f)
        val b = visibleGroupInstances(world, 369f, 700f, cycle, 0f, 0f)

        // 横向循环必须成立：否则右边拖到头会出现「断层」，用户滑动时会看到内容突然换掉
        assertEquals(a.size, b.size)
        assertEquals(a.map { it.group.slotBase }, b.map { it.group.slotBase })
    }

    @Test
    fun `同一单元跨循环副本的横向位置完全一致，斜向坡在接缝处无跳变`() {
        // 斜向坡用「本列循环高」当正弦周期，接缝处必须闭合。
        // 若改用固定周期，这里会出现几十 dp 的横向断裂，拖动到那里画面会「错一下」
        val world = buildInfiniteWorld(mixedPhotos(30), computeInfiniteMetrics(369f))
        val cycleHeight = world.columns[0].cycleHeightDp

        val a = visibleGroupInstances(world, 369f, 700f, 0f, 0f, 0f)
        val b = visibleGroupInstances(world, 369f, 700f, 0f, cycleHeight, 0f)

        val aByX = a.groupBy { it.group.slotBase }.mapValues { (_, v) -> v.map { it.xDp }.toSet() }
        val bByX = b.groupBy { it.group.slotBase }.mapValues { (_, v) -> v.map { it.xDp }.toSet() }

        val shared = aByX.keys.intersect(bByX.keys)
        assertTrue("两个循环副本没有共同的单元，测不出接缝", shared.isNotEmpty())
        shared.forEach { slot ->
            val xsA = aByX.getValue(slot).sorted()
            val xsB = bByX.getValue(slot).sorted()
            // 用容差而不是集合相等：y 相差一个循环高，`y % H` 的浮点误差会让
            // 同一个正弦值差到小数点后第六位（实测 3e-6），那不是跳变
            assertEquals("槽位 $slot 跨循环副本的副本数不一致", xsA.size, xsB.size)
            xsA.zip(xsB).forEach { (x, y) ->
                assertEquals(
                    "槽位 $slot 跨循环副本的横向位置不一致，斜向坡在接缝处跳变了",
                    x,
                    y,
                    0.01f,
                )
            }
        }
    }

    @Test
    fun `实例坐标与视口矩形真实相交`() {
        val world = buildInfiniteWorld(mixedPhotos(40), computeInfiniteMetrics(369f))
        val viewportWidth = 369f
        val viewportHeight = 700f
        val overscan = 160f
        val visible = visibleGroupInstances(
            world = world,
            viewportWidthDp = viewportWidth,
            viewportHeightDp = viewportHeight,
            worldXDp = 0f,
            worldYDp = 0f,
            overscanDp = overscan,
        )

        val left = -overscan
        val right = viewportWidth + overscan
        val top = -overscan
        val bottom = viewportHeight + overscan

        visible.forEach { instance ->
            val groupRight = instance.xDp + world.metrics.cardWidthDp
            val groupBottom = instance.yDp + instance.group.collage.heightDp
            assertTrue(
                "实例 (${instance.xDp}, ${instance.yDp}) 在视口之外被算了进来",
                groupRight > left && instance.xDp < right && groupBottom > top && instance.yDp < bottom,
            )
        }
    }

    @Test
    fun `纵向重叠的两张照片，横向压边不超过预算`() {
        // D32 明确允许压边（白边相纸压住一角读起来是「叠放」）。
        // 但压边必须有上限：一旦超过卡宽的三分之一，就会真的挡住照片内容。
        val world = buildInfiniteWorld(mixedPhotos(40), computeInfiniteMetrics(369f))
        val cardWidth = world.metrics.cardWidthDp
        val worldWidth = world.metrics.worldWidthDp
        val visible = visibleGroupInstances(world, 369f, 700f, 0f, 0f, 160f)

        var checked = 0
        for (i in visible.indices) {
            for (j in i + 1 until visible.size) {
                val a = visible[i]
                val b = visible[j]
                val overlapY = minOf(
                    a.yDp + a.group.collage.heightDp,
                    b.yDp + b.group.collage.heightDp,
                ) - maxOf(a.yDp, b.yDp)
                // 纵向只擦到边的不算相邻
                if (overlapY <= 40f) continue

                // 横向要按世界周期折回，否则相隔一整圈的副本会被算成极远
                var delta = b.xDp - a.xDp
                delta = ((delta + worldWidth / 2f) % worldWidth + worldWidth) % worldWidth - worldWidth / 2f
                val gap = kotlin.math.abs(delta) - cardWidth
                checked++
                assertTrue(
                    "两张纵向重叠的照片横向压边 ${-gap}dp，超过 36dp 预算",
                    gap >= -36f,
                )
            }
        }
        assertTrue("没有找到任何纵向相邻的照片，这个测试没测到东西", checked > 0)
    }

    @Test
    fun `空世界算可见范围返回空表而不是崩`() {
        val world = buildInfiniteWorld(emptyList(), computeInfiniteMetrics(369f))
        assertTrue(visibleGroupInstances(world, 369f, 700f, 0f, 0f, 0f).isEmpty())
    }

    /**
     * key 是渲染层的节点身份（D33）。撞 key 意味着 Compose 会把两个不同单元当成同一个，
     * 拖动时出现「照片凭空换位」——比卡顿更难查。
     */
    @Test
    fun `同一屏内的实例 key 互不相同`() {
        val photos = (1L..20L).map { CollagePhoto(it, 1.5f) }
        val world = buildInfiniteWorld(photos, computeInfiniteMetrics(369f))

        // 取一个偏移，让横向与纵向都跨若干循环副本
        val visible = visibleGroupInstances(
            world = world,
            viewportWidthDp = 369f,
            viewportHeightDp = 700f,
            worldXDp = world.metrics.worldWidthDp * 2.3f + 300f,
            worldYDp = 5200f,
            overscanDp = 160f,
        )

        assertTrue("没有算出任何实例，这个测试没测到东西", visible.isNotEmpty())
        val keys = visible.map { it.instanceKey }
        assertEquals("同屏出现了重复的实例 key", keys.size, keys.toSet().size)
    }

    /**
     * 同一个单元在不同偏移下必须拿到同一个 key：否则每帧都算「换了个节点」，
     * 加 key 反而变成每帧销毁重建。
     *
     * 这条能抓住一类具体的写错方式——把屏幕坐标（`xdP`/`yDp`）混进 key。
     * 那样偏移一变 key 就变，两次取景的 key 集合交集为空。
     */
    @Test
    fun `同一单元的 key 不随视口偏移改变`() {
        val photos = (1L..20L).map { CollagePhoto(it, 1.5f) }
        val world = buildInfiniteWorld(photos, computeInfiniteMetrics(369f))

        val a = visibleGroupInstances(world, 369f, 700f, 0f, 0f, overscanDp = 400f)
        val b = visibleGroupInstances(world, 369f, 700f, 0f, 60f, overscanDp = 400f)

        val groupByKeyA = a.associate { it.instanceKey to it.group }
        val groupByKeyB = b.associate { it.instanceKey to it.group }
        val shared = groupByKeyA.keys.intersect(groupByKeyB.keys)

        assertTrue("两次取景没有共同单元，测不出 key 的稳定性", shared.isNotEmpty())
        shared.forEach { key ->
            assertTrue(
                "同一个 key 在两次取景里指向了不同的单元，key 里混进了视口偏移",
                groupByKeyA.getValue(key) === groupByKeyB.getValue(key),
            )
        }
    }
}
