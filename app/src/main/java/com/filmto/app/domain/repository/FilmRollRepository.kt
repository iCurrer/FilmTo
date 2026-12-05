package com.filmto.app.domain.repository

import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import kotlinx.coroutines.flow.Flow

/**
 * 胶卷的读取与写入契约。
 *
 * ## 为什么型号不单独开一个 Repository
 *
 * `film_stocks` 是"资料表"，目前唯一的使用方就是建卷（选型号或新建型号）。
 * 单独开一个 `FilmStockRepository` 只会让建卷变成"先查型号 → 再建卷"两步，
 * 而这两步之间没有任何事务保护。**型号与卷必须在同一个事务里落库**，
 * 所以入口放在这里，实现里用 `withTransaction` 包住。
 *
 * 等将来做独立的型号库页面（编辑 ISO、删除型号、看某型号买过几卷）时再拆出去——
 * 那时它才真的有独立生命周期的使用方。
 */
interface FilmRollRepository {

    /** 已开始拍摄的胶卷数（状态不为"未开始"）。 */
    fun observeShotRollCount(): Flow<Int>

    /** 胶卷列表，按装卷日期倒序（未填装卷日期的按创建时间）。 */
    fun observeRolls(): Flow<List<FilmRollSummary>>

    /**
     * 库里用户自己建过的型号（D42）。
     *
     * 只返回**落过库**的型号，不含预置常量。选择器的完整列表由调用方用
     * [com.filmto.app.domain.model.mergeFilmStocks] 合并预置库得到——
     * 预置库不在数据库里，SQL 层没法 UNION。
     */
    fun observeStockOptions(): Flow<List<FilmStockOption>>

    /**
     * 单卷详情：档案行 + 帧网格（D42）。
     *
     * 返回 `Flow<FilmRollDetail?>`，null 表示这一卷已不存在。两条数据在实现里
     * combine 成一个值，页面不会出现"标题已到、网格还是空的"那一帧。
     */
    fun observeDetail(rollId: Long): Flow<FilmRollDetail?>

    /**
     * 某一卷的帧选择项，按帧号升序。
     *
     * @param rollId 目标卷。编辑页换卷时要重新订阅。
     */
    fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>>

    /**
     * 建卷：查或建型号 → 建卷 → 批量生成整卷的帧，**三步在同一个事务里**。
     *
     * 三步必须原子：如果型号建好、卷也建好、但帧插入失败，这一卷就变成"有卷无帧"，
     * 而 `frame_records` 的唯一约束让补救只能靠"逐帧判断存在吗"重新补齐——
     * 那正是 D40 要避免的复杂度。
     *
     * @return [RollPersistResult.StockConflict] 表示型号已存在但属性不一致，
     *   这时**什么都没写**，卷与帧都不会被创建。
     */
    suspend fun createRoll(creation: RollCreation): RollPersistResult

    /**
     * 按「卷 + 帧号」定位一条帧。
     *
     * 保存照片档案时用它把用户选的帧号翻译成 `frameId`，并校验该帧确实属于这一卷。
     * 返回 null 表示这一卷没有这个帧号——说明选择器给了一个不属于该卷的值，
     * 属于非法状态，不能被静默接受。
     */
    suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption?

    /**
     * 这一卷还没挂照片的帧号，升序（D56）。
     *
     * 批量归卷用它做落点规划（`planFrameAssignment`）。只列出空位、不替调用方
     * 决定怎么排：分界规则是纯函数，要能被单测钉住，写进 SQL 就只能靠真机看结果。
     */
    suspend fun findEmptyFrameNos(rollId: Long): List<Int>

    /**
     * 把卷推进到状态机的下一格（D47）。
     *
     * **只接受「下一步」，不接受目标状态**：目标由当前状态算（`nextTransition`），
     * 所以跳级与回退在接口上就不存在。规则判定见纯函数 `planRollAdvance`，
     * 这里只负责「读当前行 → 判定 → 带乐观锁写入」这一串，且三步在同一个事务里。
     *
     * @param date 用户选的日期。`SEND_TO_LAB` / `MARK_RETURNED` 必填，
     *   前两步忽略。传 null 给需要日期的一步会得到
     *   [com.filmto.app.domain.model.RollAdvanceRejection.DATE_REQUIRED]。
     */
    suspend fun advanceStatus(rollId: Long, date: Long?): RollAdvanceResult
}
