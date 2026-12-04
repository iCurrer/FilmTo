package com.filmto.app.domain.model

/**
 * 胶卷状态机的一次流转（D47）。
 *
 * ## 为什么是「下一步」而不是「设置成某状态」
 *
 * 数据模型（`DATA_MODEL §5`）要求**单向、不跳级、不可回退**。如果对外暴露
 * `setStatus(任意状态)`，这三条就只能靠调用方自觉：
 *
 * - 界面可能拿到一个过期的状态快照（另一台设备、另一个页面刚改过）；
 * - 将来接统计 / 批量操作时，一个 `for` 循环就能把「未开始」直接写成「已归档」；
 * - 写错之后无法从数据上判断它是跳级来的还是正常走到的——`status` 只有一个值。
 *
 * 所以这里把「下一步是什么」做成枚举，调用方只能请求**当前状态的下一格**，
 * 目标状态由本文件算，不由调用方给。跳过与回退在类型上就不存在。
 *
 * ## `needsDate` 的含义
 *
 * `DATA_MODEL §5` 的「时间字段联动」：进入 `DEVELOPING` 要求 `sentAt` 非空，
 * 进入 `RETURNED` 要求 `returnedAt` 与 `completedAt` 非空。所以这两步必须带日期，
 * 而前两步不许带——`NOT_STARTED → SHOOTING` 是「开始拍」，`SHOOTING → SHOT`
 * 是「拍完了」，两者都没有对应的日期列，硬塞一个只会写进别人的字段里。
 *
 * **不替用户补 `loadedAt`**：用户点「开始拍摄」时卷可能已经装了半个月。
 * 拿今天当装卷日期是编一个没发生过的记录，比留空更糟（同 D23 对 EXIF 的判断）。
 */
enum class RollTransition(
    val from: RollStatus,
    val to: RollStatus,
    val needsDate: Boolean,
) {
    /** 未开始 → 拍摄中。没有日期列可写，纯状态变化。 */
    START_SHOOTING(RollStatus.NOT_STARTED, RollStatus.SHOOTING, needsDate = false),

    /** 拍摄中 → 已拍完。同上。 */
    FINISH_SHOOTING(RollStatus.SHOOTING, RollStatus.SHOT, needsDate = false),

    /** 已拍完 → 冲洗中。日期写进 `sentAt`。 */
    SEND_TO_LAB(RollStatus.SHOT, RollStatus.DEVELOPING, needsDate = true),

    /** 冲洗中 → 已归档。日期写进 `returnedAt` / `completedAt` / `developedAt`。 */
    MARK_RETURNED(RollStatus.DEVELOPING, RollStatus.RETURNED, needsDate = true),
}

/**
 * 某一状态的下一步；`RETURNED` 是终态，返回 null。
 *
 * 用 `when` 穷尽而不是查表：新增状态时编译器会立刻报缺分支，
 * 而 `mapOf` 漏一个键只会在运行时返回 null，表现为「这一卷永远停在这一步」。
 */
fun RollStatus.nextTransition(): RollTransition? = when (this) {
    RollStatus.NOT_STARTED -> RollTransition.START_SHOOTING
    RollStatus.SHOOTING -> RollTransition.FINISH_SHOOTING
    RollStatus.SHOT -> RollTransition.SEND_TO_LAB
    RollStatus.DEVELOPING -> RollTransition.MARK_RETURNED
    RollStatus.RETURNED -> null
}

/** 流转被拒绝的原因。文案在 `strings.xml`，domain 不持有中文（R1）。 */
enum class RollAdvanceRejection {

    /** 已经是终态。页面正常情况下不会给出这个动作，出现即说明界面与库不同步。 */
    ALREADY_RETURNED,

    /** 这一步需要日期，但调用方没给。 */
    DATE_REQUIRED,

    /** 日期晚于今天。洗不出来的卷不会有未来的送洗日，取不回来的卷也不会有未来的取回日。 */
    DATE_IN_FUTURE,

    /** 日期早于装卷日期。用户在日期栏打错年份时最先命中的就是这条。 */
    DATE_BEFORE_LOADED,

    /** 取回日期早于送洗日期（只在 `sentAt` 已有值时校验）。 */
    DATE_BEFORE_SENT,
}

/**
 * 一次流转的**写入计划**，由纯函数 [planRollAdvance] 算出。
 *
 * ## 为什么把要写的列算在这里，而不是让数据层自己决定
 *
 * 「进入 `RETURNED` 要同时补三个日期」这类规则属于业务，不属于 SQL。
 * 算在数据层的话，同一条规则会有 `createRoll`（建卷补录）与流转两处实现，
 * 而它们一旦不一致，坏的是同一张表的数据。
 *
 * ## 日期列用「null = 不改」
 *
 * 流转只会**写**日期，永远不会清空日期。所以 [sentAt] 等为 null 时，
 * 数据层的 UPDATE 用 `COALESCE(:值, 原值)` 跳过该列——这与 D42 补全型号展示属性
 * 是同一手法。这样「进入 `RETURNED` 时 `developedAt` 原本已有值」不会被覆盖成取回日。
 */
sealed interface RollAdvancePlan {

    /**
     * 允许写入。
     *
     * @param transition 本次流转，`from` 会作为 UPDATE 的乐观锁条件。
     */
    data class Advance(
        val transition: RollTransition,
        val sentAt: Long? = null,
        val developedAt: Long? = null,
        val returnedAt: Long? = null,
        val completedAt: Long? = null,
    ) : RollAdvancePlan

    /** 拒绝写入，库里一个字都不改。 */
    data class Reject(val reason: RollAdvanceRejection) : RollAdvancePlan
}

/**
 * 算出「当前状态能否走到下一步，以及要写哪几列」。**纯函数，无 IO、无时钟**。
 *
 * @param requestedDate 用户选的日期。不需要日期的两步忽略它。
 * @param developedAt 库里已有的冲洗日期。取回那一步用它判断要不要补——
 *   传进来的值非空时计划里给 null（不改），空时才补成取回日。
 *   **这一步不能留给 SQL 的 `COALESCE` 去做**：`COALESCE(:值, 原值)` 只在
 *   参数为 null 时保留原值，参数有值时照样覆盖，等于把用户补录的冲洗日期
 *   改成了取回日。要"只在空的时候写"，就必须在算计划时就知道它是不是空。
 * @param todayStart 今天零点（本地时区）。由调用方传入而不是在这里读时钟——
 *   否则「未来日期」这条规则没法用固定时刻测。
 */
fun planRollAdvance(
    status: RollStatus,
    loadedAt: Long?,
    sentAt: Long?,
    developedAt: Long?,
    requestedDate: Long?,
    todayStart: Long,
): RollAdvancePlan {
    val transition = status.nextTransition()
        ?: return RollAdvancePlan.Reject(RollAdvanceRejection.ALREADY_RETURNED)

    if (!transition.needsDate) {
        // 不需要日期的两步：即使调用方给了日期也丢掉，写进哪个字段都是错的
        return RollAdvancePlan.Advance(transition)
    }

    val date = requestedDate
        ?: return RollAdvancePlan.Reject(RollAdvanceRejection.DATE_REQUIRED)

    // 上界取「今天零点」而不是此刻：用户可能选今天，用此刻比较会把今天判成未来
    // （同 CreateFilmRollUseCase 的 LOADED_AT_IN_FUTURE）
    if (date > todayStart) {
        return RollAdvancePlan.Reject(RollAdvanceRejection.DATE_IN_FUTURE)
    }
    if (loadedAt != null && date < loadedAt) {
        return RollAdvancePlan.Reject(RollAdvanceRejection.DATE_BEFORE_LOADED)
    }

    return when (transition) {
        RollTransition.SEND_TO_LAB -> RollAdvancePlan.Advance(
            transition = transition,
            sentAt = date,
        )

        RollTransition.MARK_RETURNED -> {
            // 取回日期不可能早于送洗日期。只在 sentAt 有值时校验：
            // 用户可能在建卷时补录了冲洗日期却从没记过送洗日，那一栏就是空的
            if (sentAt != null && date < sentAt) {
                RollAdvancePlan.Reject(RollAdvanceRejection.DATE_BEFORE_SENT)
            } else {
                RollAdvancePlan.Advance(
                    transition = transition,
                    // 三个日期一起给：DATA_MODEL §5 要求 returnedAt 与 completedAt 非空；
                    // developedAt（冲洗完成）**只在库里还没有值时**补成取回日——
                    // 补录过的卷保留用户记的那个日期，那是他自己的档案
                    developedAt = if (developedAt == null) date else null,
                    returnedAt = date,
                    completedAt = date,
                )
            }
        }

        // needsDate = false 的两步已在上方返回，这里只是让 when 穷尽
        RollTransition.START_SHOOTING, RollTransition.FINISH_SHOOTING ->
            RollAdvancePlan.Advance(transition)
    }
}

/**
 * 流转结果（数据层）。
 *
 * 分五种而不是布尔：每种情况下用户的下一步不同——成功只要看到状态变了；
 * `StatusChanged` 说明有另一处先改了，得让他看现在的状态再决定；
 * `Rejected` 是输入问题；`Failed` 可以重试。
 */
sealed interface RollAdvanceResult {

    /** 已写入。[to] 用来在提示里说清「已更新为哪一步」。 */
    data class Advanced(val from: RollStatus, val to: RollStatus) : RollAdvanceResult

    /** 这一卷已经不存在（在别的页面被删掉）。 */
    data object RollMissing : RollAdvanceResult

    /**
     * 乐观锁没命中：写之前状态已经不是读到的那个。
     *
     * 典型场景是两个入口同时打开（详情页 + 未来的列表长按菜单），
     * 或者用户连点两下。**不重试**：重试等于替用户决定「既然你点了，
     * 那就再往前推一格」，而他可能只是想确认上一步有没有成功。
     */
    data object StatusChanged : RollAdvanceResult

    /** 规则层面不允许，库里没有任何改动。 */
    data class Rejected(val reason: RollAdvanceRejection) : RollAdvanceResult

    /** 写库失败（磁盘满、约束冲突）。可以重试。 */
    data object Failed : RollAdvanceResult
}
