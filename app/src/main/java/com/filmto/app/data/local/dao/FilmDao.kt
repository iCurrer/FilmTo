package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.model.FilmRollDetailRow
import com.filmto.app.data.local.model.FilmRollRow
import kotlinx.coroutines.flow.Flow

/** 型号库与胶卷的数据访问。 */

@Dao
interface FilmStockDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(stock: FilmStockEntity): Long

    @Query("SELECT * FROM film_stocks ORDER BY brand, model")
    fun observeAll(): Flow<List<FilmStockEntity>>

    @Query("SELECT * FROM film_stocks WHERE id = :id")
    suspend fun findById(id: Long): FilmStockEntity?

    /**
     * 建卷时查找可复用的型号（D40）。
     *
     * 两个条件必须同时匹配：`(brand, model)` 上有唯一索引，只按 model 查会撞到
     * 不同品牌的同名型号（"400" 既可能是 Kodak 的也可能是 Fujifilm 的）。
     */
    @Query("SELECT * FROM film_stocks WHERE brand = :brand AND model = :model LIMIT 1")
    suspend fun findByBrandAndModel(brand: String, model: String): FilmStockEntity?

    /**
     * 给已存在的型号补上「展示属性」（D42）。
     *
     * 场景：用户在 D41 及之前手打进了一条 `Kodak Gold 200`（`coverKey` 为 null、
     * `filmType` 为 `UNKNOWN`），现在从预置库里选中同一型号。不补的话这卷的详情页
     * 就永远没有封面。
     *
     * **只补空值**：`COALESCE` 与 `CASE` 都带"原值非空则不动"的条件。
     * 覆盖已有值会连带改掉所有引用该型号的旧卷的显示内容——那正是 D40 明令禁止的
     * 「以表单为准改型号行」。
     */
    @Query(
        """
        UPDATE film_stocks
        SET coverKey = COALESCE(coverKey, :coverKey),
            filmType = CASE WHEN filmType = 'UNKNOWN' THEN :filmType ELSE filmType END,
            updatedAt = :now
        WHERE id = :id
        """,
    )
    suspend fun fillPresentation(id: Long, coverKey: String?, filmType: String, now: Long)
}

@Dao
interface FilmRollDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(roll: FilmRollEntity): Long

    /**
     * 首页「已拍摄卷」：已开始拍摄及之后状态的卷数。
     *
     * `'NOT_STARTED'` 是枚举名而非序号（DATA_MODEL §7），与 [FilmRollEntity.status] 的
     * 存储格式一致；枚举成员改名时必须同步改这里。
     */
    @Query("SELECT COUNT(*) FROM film_rolls WHERE status != 'NOT_STARTED'")
    fun observeShotRollCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM film_rolls")
    suspend fun count(): Int

    /**
     * 胶卷列表（D40）。
     *
     * `INNER JOIN film_stocks` 而不是 LEFT：`filmStockId` 是非空列，Repository 保证
     * 建卷时型号已经落库。用 LEFT 只会让"型号缺失"这种不可能的状态在列表里
     * 显示成空白型号名，掩盖真正的数据问题。
     *
     * `photoCount` 用子查询而不是第三个 JOIN：一帧可挂多张扫描版本，
     * 直接 JOIN `photo_records` 会让同一卷在外层变成多行。
     *
     * 排序用 `COALESCE(loadedAt, createdAt)`：没填装卷日期的卷按创建时间排，
     * 否则新建的卷会沉到列表最底部，用户以为没建成功。
     */
    @Query(
        """
        SELECT r.id AS id,
               r.status AS status,
               r.loadedAt AS loadedAt,
               r.sentAt AS sentAt,
               r.returnedAt AS returnedAt,
               r.nominalFrames AS nominalFrames,
               r.note AS note,
               s.brand AS brand,
               s.model AS model,
               s.format AS format,
               s.iso AS iso,
               s.filmType AS filmType,
               s.coverKey AS coverKey,
               (
                   SELECT COUNT(*) FROM photo_records p
                   WHERE p.filmRollId = r.id
                     AND (p.isPrimaryForFrame = 1 OR p.frameId IS NULL)
               ) AS photoCount
        FROM film_rolls r
        INNER JOIN film_stocks s ON s.id = r.filmStockId
        ORDER BY COALESCE(r.loadedAt, r.createdAt) DESC, r.id DESC
        """,
    )
    fun observeSummaries(): Flow<List<FilmRollRow>>

    @Query("SELECT * FROM film_rolls WHERE id = :id")
    suspend fun findById(id: Long): FilmRollEntity?

    /**
     * 状态流转写入（D47）：**单条 UPDATE + 乐观锁**。
     *
     * ## `AND status = :from` 是这条语句的重点
     *
     * 读当前状态与写入之间没有任何锁。界面上的「送洗」按钮是点击那一刻的快照，
     * 而同一个卷可能同时开在两个入口（详情页 + 将来的列表长按菜单），
     * 或者用户连点两下。少了这个条件，两次请求会各自把卷往前推一格：
     * 「已拍完」被推成「已归档」，中间那一步没人做过，日期也对不上。
     *
     * 条件不命中时受影响行数为 0，调用方据此报 `StatusChanged` 并**不重试**。
     *
     * ## 日期列用 `COALESCE(:值, 原值)`
     *
     * 流转只写日期、从不清空。传 null 表示「这一列不动」，这样
     * 「进入已归档时 `developedAt` 原本已有值」不会被覆盖成取回日（同 D42 的
     * `fillPresentation`）。**不要改成直接赋值**——那会把用户建的补录卷
     * 已有的冲洗日期改掉。
     *
     * @return 受影响行数。0 = 卷不存在，或状态已被别人改过。
     */
    @Query(
        """
        UPDATE film_rolls
        SET status = :to,
            sentAt = COALESCE(:sentAt, sentAt),
            developedAt = COALESCE(:developedAt, developedAt),
            returnedAt = COALESCE(:returnedAt, returnedAt),
            completedAt = COALESCE(:completedAt, completedAt),
            updatedAt = :now
        WHERE id = :id AND status = :from
        """,
    )
    suspend fun updateStatus(
        id: Long,
        from: String,
        to: String,
        sentAt: Long?,
        developedAt: Long?,
        returnedAt: Long?,
        completedAt: Long?,
        now: Long,
    ): Int

    /**
     * 单卷详情（D42）。
     *
     * 与 [observeSummaries] 同源但列更宽：详情页要胶片类型、封面标识、相机名、冲洗日期。
     * 同样用 `INNER JOIN film_stocks`：型号缺失在这个模型里不可能（建卷事务保证），
     * 用 LEFT 只会把数据问题藏成一行空白。
     *
     * 返回 `Flow<...?>`：卷被删掉时发 null，页面安静地切到「已不存在」，
     * 不需要 try/catch 也不需要"记录不存在"这种异常。
     */
    @Query(
        """
        SELECT r.id AS id,
               r.status AS status,
               r.nominalFrames AS nominalFrames,
               r.loadedAt AS loadedAt,
               r.developedAt AS developedAt,
               r.sentAt AS sentAt,
               r.returnedAt AS returnedAt,
               r.note AS note,
               s.brand AS brand,
               s.model AS model,
               s.format AS format,
               s.iso AS iso,
               s.filmType AS filmType,
               s.coverKey AS coverKey,
               c.displayName AS cameraName,
               (
                   SELECT COUNT(*) FROM photo_records p
                   WHERE p.filmRollId = r.id
                     AND (p.isPrimaryForFrame = 1 OR p.frameId IS NULL)
               ) AS photoCount
        FROM film_rolls r
        INNER JOIN film_stocks s ON s.id = r.filmStockId
        LEFT JOIN camera_devices c ON c.id = r.cameraId
        WHERE r.id = :id
        """,
    )
    fun observeDetail(id: Long): Flow<FilmRollDetailRow?>
}
