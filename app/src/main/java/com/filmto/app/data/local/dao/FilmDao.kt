package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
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
}
