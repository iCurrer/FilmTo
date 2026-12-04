package com.filmto.app.domain.model

/**
 * 胶卷列表顶部的状态筛选（D43，D47 增至四个桶）。
 *
 * 四个桶而不是五个：`RollStatus` 的五态描述的是**一卷走到哪一步**，
 * 而用户在列表页只问三件事——「还没洗的」「在冲洗店的」「洗回来的」。
 * 把「未开始 / 拍摄中 / 已拍完」分成三个 tab，用户得点三次才能看完同一批卷。
 *
 * ## 桶的归属
 *
 * | 桶 | 含哪些状态 | 含义 |
 * | --- | --- | --- |
 * | [ALL] | 全部 | — |
 * | [SHOOTING] | `NOT_STARTED` / `SHOOTING` / `SHOT` | **还在手上**：没装卷、正在拍、拍完还没送洗 |
 * | [DEVELOPING] | `DEVELOPING` | **不在手上**：已经交给冲印店，等取回 |
 * | [DEVELOPED] | `RETURNED` | 冲洗完成、已回到手边并归档 |
 *
 * **`DEVELOPING` 必须有独立的桶**（D47）：它既不是「还在手上」也不是「已冲洗」，
 * 塞进任一边都会让用户算错「我手上还有几卷」。D43 时它无处可去，是因为当时
 * 没有任何写链路能产出这个状态；现在详情页能送洗了，不补这一桶就会造出
 * 「点进「拍摄中」找不到、点进「已冲洗」也找不到」的卷——那看起来就是丢卷。
 *
 * 筛选是纯函数（[filmRollsMatching] / [countFilmRolls]），单测直接覆盖，
 * 不经过 Room、不经过 Compose。
 */
enum class RollListFilter {
    ALL,
    SHOOTING,
    DEVELOPING,
    DEVELOPED,
}

/**
 * 四个桶各自的卷数，用来画「全部 12 / 拍摄中 3 / 冲洗中 1 / 已冲洗 8」。
 *
 * 一次算完所有桶而不是每次筛选各算一遍：筛选条要同时显示几个数字，
 * 而它们在同一个数据流上，分开算就是多次全表遍历。
 */
data class RollCounts(
    val all: Int,
    val shooting: Int,
    val developing: Int,
    val developed: Int,
)

/** 一卷是否属于某个桶。 */
fun FilmRollSummary.belongsTo(filter: RollListFilter): Boolean = when (filter) {
    RollListFilter.ALL -> true
    RollListFilter.SHOOTING -> status in notDevelopedStatuses
    RollListFilter.DEVELOPING -> status == RollStatus.DEVELOPING
    RollListFilter.DEVELOPED -> status == RollStatus.RETURNED
}

/**
 * 按桶筛选，**保持原顺序**。
 *
 * 不在这里排序：排序是数据层的职责（`ORDER BY COALESCE(loadedAt, createdAt) DESC`）。
 * 在 UI 侧再排一次会让"刚建的卷"和"列表里的位置"对不上，而这种错位极难复现。
 */
fun filmRollsMatching(
    rolls: List<FilmRollSummary>,
    filter: RollListFilter,
): List<FilmRollSummary> = if (filter == RollListFilter.ALL) rolls else rolls.filter { it.belongsTo(filter) }

/**
 * 四个桶的卷数。
 *
 * 不动点：`shooting + developing + developed == all`。这条现在是**恒等式**
 * （五态被四个桶完整覆盖），可以直接当断言用；D43 时代它不成立，
 * 因为 `DEVELOPING` 不属于任何桶。
 */
fun countFilmRolls(rolls: List<FilmRollSummary>): RollCounts = RollCounts(
    all = rolls.size,
    shooting = rolls.count { it.belongsTo(RollListFilter.SHOOTING) },
    developing = rolls.count { it.belongsTo(RollListFilter.DEVELOPING) },
    developed = rolls.count { it.belongsTo(RollListFilter.DEVELOPED) },
)

/**
 * 「还在手上」的三种状态。取 `Set` 而不是写三次 `||`：新增状态时只需在这里判断归属。
 *
 * `DEVELOPING` **不在这里**：卷已交给冲印店，用户手上没有它。
 * 把它算进「拍摄中」会让「还剩几卷能拍」这个数字虚高。
 */
private val notDevelopedStatuses: Set<RollStatus> = setOf(
    RollStatus.NOT_STARTED,
    RollStatus.SHOOTING,
    RollStatus.SHOT,
)
