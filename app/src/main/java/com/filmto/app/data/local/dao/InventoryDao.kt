package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.filmto.app.data.local.entity.InventoryBatchEntity
import com.filmto.app.data.local.entity.StockMovementEntity
import com.filmto.app.data.local.model.InventoryStockRow
import kotlinx.coroutines.flow.Flow

/**
 * 最简库存的数据访问（D55）。
 *
 * 一个型号在应用层只取一条库存行；旧表名保留 `inventory_batches`，但不向用户暴露批次。
 * 数量的每次修改都与一条 `stock_movements` 在同一事务里写入，事务边界由仓储负责。
 */
@Dao
interface InventoryDao {

    @Query(
        """
        SELECT s.id AS stockId,
               s.brand AS brand,
               s.model AS model,
               s.format AS format,
               s.iso AS iso,
               s.filmType AS filmType,
               s.coverKey AS coverKey,
               b.quantity AS remaining,
               (SELECT COUNT(*) FROM film_rolls r WHERE r.filmStockId = s.id) AS usedRollCount
        FROM film_stocks s
        LEFT JOIN inventory_batches b ON b.id = (
            SELECT MIN(b2.id) FROM inventory_batches b2 WHERE b2.filmStockId = s.id
        )
        ORDER BY s.brand COLLATE NOCASE, s.model COLLATE NOCASE
        """,
    )
    fun observeStocks(): Flow<List<InventoryStockRow>>

    @Query("SELECT * FROM inventory_batches WHERE filmStockId = :stockId ORDER BY id LIMIT 1")
    suspend fun findBatch(stockId: Long): InventoryBatchEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBatch(batch: InventoryBatchEntity): Long

    @Query("UPDATE inventory_batches SET quantity = :quantity, updatedAt = :now WHERE id = :batchId")
    suspend fun updateQuantity(batchId: Long, quantity: Int, now: Long): Int

    /**
     * 建卷自动扣一。`quantity > 0` 是数量不为负的数据库保证；
     * 返回 0 表示已经用完，调用方不写一条没有实际变化的 CONSUME 流水。
     */
    @Query(
        """
        UPDATE inventory_batches
        SET quantity = quantity - 1, updatedAt = :now
        WHERE id = :batchId AND quantity > 0
        """,
    )
    suspend fun consumeOne(batchId: Long, now: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovement(movement: StockMovementEntity): Long
}
