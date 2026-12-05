package com.filmto.app.data.repository

import android.util.Log
import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.local.dao.FilmStockDao
import com.filmto.app.data.local.dao.InventoryDao
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.entity.InventoryBatchEntity
import com.filmto.app.data.local.entity.StockMovementEntity
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.InventoryQuantity
import com.filmto.app.domain.model.InventorySaveResult
import com.filmto.app.domain.model.InventoryStock
import com.filmto.app.domain.model.StockChangeReason
import com.filmto.app.domain.model.filmCoverOf
import com.filmto.app.domain.repository.InventoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** 最简库存实现（D55）：一个型号一条数量行，所有变化同时留流水。 */
class OfflineInventoryRepository(
    private val transactions: TransactionRunner,
    private val filmStockDao: FilmStockDao,
    private val inventoryDao: InventoryDao,
    private val now: () -> Long = System::currentTimeMillis,
) : InventoryRepository {

    override fun observeStocks(): Flow<List<InventoryStock>> = inventoryDao.observeStocks().map { rows ->
        rows.map { row ->
            InventoryStock(
                stockId = row.stockId,
                brand = row.brand,
                model = row.model,
                format = row.format,
                iso = row.iso,
                filmType = FilmType.entries.firstOrNull { it.name == row.filmType } ?: FilmType.UNKNOWN,
                cover = row.coverKey?.let(::filmCoverOf),
                remaining = row.remaining,
                usedRollCount = row.usedRollCount,
            )
        }
    }

    override suspend fun purchase(stock: FilmStockOption, quantity: Int): InventorySaveResult {
        if (quantity !in 1..InventoryQuantity.MAX) return InventorySaveResult.Invalid
        return withContext(Dispatchers.IO) {
            runInventoryWrite {
                transactions.inTransaction {
                    val timestamp = now()
                    val existing = filmStockDao.findByBrandAndModel(stock.brand, stock.model)
                    val stockId = existing?.id ?: filmStockDao.insert(stock.toEntity(timestamp))
                    val batch = inventoryDao.findBatch(stockId)

                    if (batch == null) {
                        val batchId = inventoryDao.insertBatch(
                            InventoryBatchEntity(
                                filmStockId = stockId,
                                quantity = quantity,
                                purchaseDate = timestamp,
                                createdAt = timestamp,
                                updatedAt = timestamp,
                            ),
                        )
                        insertMovement(stockId, batchId, quantity, StockChangeReason.PURCHASE, timestamp)
                    } else {
                        val updated = batch.quantity + quantity
                        if (updated > InventoryQuantity.MAX) return@inTransaction InventorySaveResult.Invalid
                        inventoryDao.updateQuantity(batch.id, updated, timestamp)
                        insertMovement(stockId, batch.id, quantity, StockChangeReason.PURCHASE, timestamp)
                    }
                    InventorySaveResult.Saved
                }
            }
        }
    }

    override suspend fun setRemaining(stockId: Long, quantity: Int): InventorySaveResult {
        if (quantity !in 0..InventoryQuantity.MAX) return InventorySaveResult.Invalid
        return withContext(Dispatchers.IO) {
            runInventoryWrite {
                transactions.inTransaction {
                    val batch = inventoryDao.findBatch(stockId) ?: return@inTransaction InventorySaveResult.NotFound
                    val change = quantity - batch.quantity
                    if (change == 0) return@inTransaction InventorySaveResult.Saved

                    val timestamp = now()
                    inventoryDao.updateQuantity(batch.id, quantity, timestamp)
                    insertMovement(stockId, batch.id, change, StockChangeReason.INVENTORY, timestamp)
                    InventorySaveResult.Saved
                }
            }
        }
    }

    private suspend fun insertMovement(
        stockId: Long,
        batchId: Long,
        change: Int,
        reason: StockChangeReason,
        timestamp: Long,
    ) {
        inventoryDao.insertMovement(
            StockMovementEntity(
                filmStockId = stockId,
                batchId = batchId,
                changeQty = change,
                reason = reason,
                createdAt = timestamp,
                updatedAt = timestamp,
            ),
        )
    }

    private suspend fun runInventoryWrite(block: suspend () -> InventorySaveResult): InventorySaveResult =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "库存写入失败", error)
            InventorySaveResult.Failed
        }

    private fun FilmStockOption.toEntity(timestamp: Long): FilmStockEntity = FilmStockEntity(
        brand = brand,
        model = model,
        filmType = filmType,
        format = format,
        iso = iso,
        nominalFrames = defaultFrameCount,
        coverKey = cover?.name,
        createdAt = timestamp,
        updatedAt = timestamp,
    )

    private companion object {
        const val TAG = "OfflineInventoryRepository"
    }
}
