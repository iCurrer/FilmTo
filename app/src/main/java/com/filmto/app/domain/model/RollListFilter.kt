package com.filmto.app.domain.model

/**
 * 胶卷列表顶部的状态筛选（D43）。
 *
 * 三个桶而不是五个：`RollStatus` 的五态描述的是**一卷走到哪一步**，
 * 而用户在列表页只问两件事——「还没洗的」和「洗回来的」。
 * 把「未开始 / 拍摄中 / 已拍完」分成三个 tab，用户得点三次才能看完同一批卷。
 *
 * ## 桶的归属
 *
 * | 桶 | 含哪些状态 | 含义 |
 * | --- | --- | --- |
 * | [ALL] | 全部 | — |
 * | [SHOOTING] | `NOT_STARTED` / `SHOOTING` / `SHOT` | **还在手上**：没装卷、正在拍、拍完还没送洗 |
 * | [DEVELOPED] | `RETURNED` | 冲洗完成、已回到手边 |
 *
 * **`DEVELOPING`（冲洗中）不属于任何一个桶**，只出现在 [ALL] 里。这不是漏了：
 * 「在冲洗店」既不是拍摄中也不是已冲洗，硬塞进任一边都是错的。当前版本没有任何
 * 写链路能产出这个状态（`FilmRollDetailScreen` 不挂送洗按钮，见 DESIGN_BASELINE §13.5），
 * 所以用户不可能遇到它落进"两栏都找不到"的处境。真做状态流转时，
 * 这里要加第四个桶「冲洗中」——`RollListFilterTest` 已经把这个缺口钉在注释里。
 *
 * 筛选是纯函数（[filmRollsMatching] / [countFilmRolls]），单测直接覆盖，
 * 不经过 Room、不经过 Compose。
 */
enum class RollListFilter {
    ALL,
    SHOOTING,
    DEVELOPED,
}

/**
 * 三个桶各自的卷数，用来画「全部 12 / 拍摄中 3 / 已冲洗 9」。
 *
 * 一次算完三个数而不是每次筛选各算一遍：筛选条要同时显示三个数字，
 * 而它们在同一个数据流上，分开算就是三次全表遍历。
 */
data class RollCounts(
    val all: Int,
    val shooting: Int,
    val developed: Int,
)

/** 一卷是否属于某个桶。 */
fun FilmRollSummary.belongsTo(filter: RollListFilter): Boolean = when (filter) {
    RollListFilter.ALL -> true
    RollListFilter.SHOOTING -> status in notDevelopedStatuses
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

/** 三个桶的卷数。`shooting + developed` 未必等于 `all`，理由见 [RollListFilter]。 */
fun countFilmRolls(rolls: List<FilmRollSummary>): RollCounts = RollCounts(
    all = rolls.size,
    shooting = rolls.count { it.belongsTo(RollListFilter.SHOOTING) },
    developed = rolls.count { it.belongsTo(RollListFilter.DEVELOPED) },
)

/** 「还在手上」的三种状态。取 `Set` 而不是写三次 `||`：新增状态时只需在这里判断归属。 */
private val notDevelopedStatuses: Set<RollStatus> = setOf(
    RollStatus.NOT_STARTED,
    RollStatus.SHOOTING,
    RollStatus.SHOT,
)
