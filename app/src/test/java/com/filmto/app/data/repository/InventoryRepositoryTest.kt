package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.InventoryDao
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.entity.InventoryBatchEntity
import com.filmto.app.data.local.entity.StockMovementEntity
import com.filmto.app.data.local.model.InventoryStockRow
import com.filmto.app.domain.model.FilmCover
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.InventorySaveResult
import com.filmto.app.domain.model.StockChangeReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 最简库存的账务完整性（D55）。 */
class InventoryRepositoryTest {

    private val now = 1_767_000_000_000L

    private fun fixture(): Triple<OfflineInventoryRepository, FakeStockDao, FakeInventoryDao> {
        val transactions = FakeTransactions()
        val stocks = FakeStockDao()
        val inventory = FakeInventoryDao()
        stocks.depthProbe = { transactions.depth }
        inventory.depthProbe = { transactions.depth }
        val repository = OfflineInventoryRepository(
            transactions = transactions,
            filmStockDao = stocks,
            inventoryDao = inventory,
            now = { now },
        )
        return Triple(repository, stocks, inventory)
    }

    @Test
    fun `预置型号第一次入库才落库并同时写购入流水`() = runBlocking {
        val (repository, stocks, inventory) = fixture()

        val result = repository.purchase(stockOption(), 3)

        assertEquals(InventorySaveResult.Saved, result)
        val stock = stocks.inserted.single()
        val batch = inventory.batches.values.single()
        assertEquals(3, batch.quantity)
        assertEquals(stock.brand, "Kodak")
        val movement = inventory.movements.single()
        assertEquals(3, movement.changeQty)
        assertEquals(StockChangeReason.PURCHASE, movement.reason)
        assertEquals(batch.id, movement.batchId)
        assertTrue("数量与流水必须同事务", inventory.writesInsideTransaction.all { it })
    }

    @Test
    fun `再次入库累加现有数量而不是新建第二个批次`() = runBlocking {
        val (repository, stocks, inventory) = fixture()
        stocks.seed(stockEntity())
        inventory.seed(InventoryBatchEntity(id = 9, filmStockId = 5, quantity = 2, createdAt = now, updatedAt = now))

        val result = repository.purchase(stockOption(), 4)

        assertEquals(InventorySaveResult.Saved, result)
        assertEquals(1, inventory.batches.size)
        assertEquals(6, inventory.batches.getValue(9).quantity)
        assertEquals(4, inventory.movements.single().changeQty)
    }

    @Test
    fun `盘点增加与减少都按差额写流水`() = runBlocking {
        val (repository, stocks, inventory) = fixture()
        stocks.seed(stockEntity())
        inventory.seed(InventoryBatchEntity(id = 9, filmStockId = 5, quantity = 5, createdAt = now, updatedAt = now))

        assertEquals(InventorySaveResult.Saved, repository.setRemaining(5, 2))
        assertEquals(InventorySaveResult.Saved, repository.setRemaining(5, 4))

        assertEquals(listOf(-3, 2), inventory.movements.map { it.changeQty })
        assertTrue(inventory.movements.all { it.reason == StockChangeReason.INVENTORY })
        assertEquals(4, inventory.batches.getValue(9).quantity)
    }

    @Test
    fun `盘点到原值不写一条零变化流水`() = runBlocking {
        val (repository, stocks, inventory) = fixture()
        stocks.seed(stockEntity())
        inventory.seed(InventoryBatchEntity(id = 9, filmStockId = 5, quantity = 5, createdAt = now, updatedAt = now))

        assertEquals(InventorySaveResult.Saved, repository.setRemaining(5, 5))

        assertTrue(inventory.movements.isEmpty())
    }

    @Test
    fun `未登记库存的型号不能直接盘点`() = runBlocking {
        val (repository, _, _) = fixture()

        assertEquals(InventorySaveResult.NotFound, repository.setRemaining(99, 2))
    }

    @Test
    fun `非法数量不会碰数据库`() = runBlocking {
        val (repository, stocks, inventory) = fixture()

        assertEquals(InventorySaveResult.Invalid, repository.purchase(stockOption(), 0))
        assertEquals(InventorySaveResult.Invalid, repository.setRemaining(5, -1))

        assertTrue(stocks.inserted.isEmpty())
        assertTrue(inventory.batches.isEmpty())
        assertTrue(inventory.movements.isEmpty())
    }

    private fun stockOption() = FilmStockOption(
        key = "kodak-gold-200",
        brand = "Kodak",
        model = "Gold 200",
        iso = 200,
        filmType = FilmType.COLOR_NEGATIVE,
        format = "135",
        defaultFrameCount = 36,
        cover = FilmCover.GOLD_200,
        isPreset = true,
    )

    private fun stockEntity() = FilmStockEntity(
        id = 5,
        brand = "Kodak",
        model = "Gold 200",
        filmType = FilmType.COLOR_NEGATIVE,
        format = "135",
        iso = 200,
        nominalFrames = 36,
        coverKey = FilmCover.GOLD_200.name,
        createdAt = now,
        updatedAt = now,
    )
}

/** 内存库存 DAO。数量与流水都记录事务深度，防止将来把其中一步挪到事务外。 */
internal class FakeInventoryDao : InventoryDao {
    val batches = linkedMapOf<Long, InventoryBatchEntity>()
    val movements = mutableListOf<StockMovementEntity>()
    val writesInsideTransaction = mutableListOf<Boolean>()
    var depthProbe: () -> Int = { 0 }
    private var nextBatchId = 100L

    fun seed(batch: InventoryBatchEntity) {
        batches[batch.id] = batch
    }

    override fun observeStocks(): Flow<List<InventoryStockRow>> = flowOf(emptyList())

    override suspend fun findBatch(stockId: Long): InventoryBatchEntity? =
        batches.values.firstOrNull { it.filmStockId == stockId }

    override suspend fun insertBatch(batch: InventoryBatchEntity): Long {
        val id = if (batch.id > 0) batch.id else nextBatchId++
        batches[id] = batch.copy(id = id)
        writesInsideTransaction += depthProbe() > 0
        return id
    }

    override suspend fun updateQuantity(batchId: Long, quantity: Int, now: Long): Int {
        val batch = batches[batchId] ?: return 0
        batches[batchId] = batch.copy(quantity = quantity, updatedAt = now)
        writesInsideTransaction += depthProbe() > 0
        return 1
    }

    override suspend fun consumeOne(batchId: Long, now: Long): Int {
        val batch = batches[batchId] ?: return 0
        if (batch.quantity <= 0) return 0
        batches[batchId] = batch.copy(quantity = batch.quantity - 1, updatedAt = now)
        writesInsideTransaction += depthProbe() > 0
        return 1
    }

    override suspend fun insertMovement(movement: StockMovementEntity): Long {
        movements += movement
        writesInsideTransaction += depthProbe() > 0
        return movements.size.toLong()
    }
}
