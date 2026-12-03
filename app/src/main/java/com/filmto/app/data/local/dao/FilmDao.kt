package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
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
}
