package com.filmto.app.feature.inventory

import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.InventorySaveResult
import com.filmto.app.domain.model.InventoryStock
import com.filmto.app.domain.model.PresetFilmStocks
import com.filmto.app.domain.repository.InventoryRepository
import com.filmto.app.domain.usecase.ObserveFilmStocksUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 库存页的列表装配（D55/D56）。
 *
 * 守一条会静默死亡的规则：**预置型号与库存行按 `stockIdentityKey` 对齐**。
 * 键拼法一旦两边不一致，表现是"入库了但列表上还是未登记"——
 * 与"没入上"在界面上一模一样，用户只会再点一次，账就越记越乱。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `库存行按品牌型号对齐到预置型号`() = runTest {
        val vm = viewModel(
            stocks = listOf(
                stock(id = 5, brand = "Kodak", model = "Gold 200", remaining = 4, used = 2),
            ),
        )

        val rows = vm.rows.first()
        val gold = rows.first { it.displayName.contains("Gold 200") }

        // 预置条目的 key 是常量 slug，库里没有它；两边唯一的共同标识是品牌+型号
        assertEquals(5L, gold.stockId)
        assertEquals(4, gold.remaining)
        assertEquals(2, gold.usedRollCount)
    }

    @Test
    fun `未登记的型号排在已登记之后`() = runTest {
        val vm = viewModel(
            stocks = listOf(
                stock(id = 5, brand = "Ilford", model = "HP5 Plus", remaining = 1, used = 0),
            ),
        )

        val rows = vm.rows.first()
        val firstUnregistered = rows.indexOfFirst { it.remaining == null }
        val lastRegistered = rows.indexOfLast { it.remaining != null }

        assertTrue("已登记的必须整体排在前面", lastRegistered < firstUnregistered)
    }

    @Test
    fun `数量非法时不写库直接报错`() = runTest {
        val repo = FakeInventoryRepository()
        val vm = viewModel(repo = repo)

        vm.purchase(PresetFilmStocks.all.first(), quantityText = "abc")

        assertEquals(0, repo.purchaseCalls)
    }

    @Test
    fun `入库走仓储并把结果翻成效果`() = runTest {
        val repo = FakeInventoryRepository()
        val vm = viewModel(repo = repo)

        vm.purchase(PresetFilmStocks.all.first(), quantityText = "3")

        assertEquals(1, repo.purchaseCalls)
        assertEquals(3, repo.lastPurchaseQuantity)
    }

    @Test
    fun `未登记的行没有 stockId，校正无从谈起`() = runTest {
        val vm = viewModel()
        val unregistered = vm.rows.first().first { it.remaining == null }
        assertNull(unregistered.stockId)
    }

    // ---- 装配 ----

    private fun viewModel(
        stocks: List<InventoryStock> = emptyList(),
        repo: InventoryRepository = FakeInventoryRepository(stocks),
        customs: List<FilmStockOption> = emptyList(),
    ): InventoryViewModel = InventoryViewModel(
        inventory = repo,
        observeStocks = ObserveFilmStocksUseCase(FakeFilmRollRepository(customs)),
    )

    private fun stock(
        id: Long,
        brand: String,
        model: String,
        remaining: Int,
        used: Int,
    ) = InventoryStock(
        stockId = id,
        brand = brand,
        model = model,
        format = "135",
        iso = 400,
        filmType = FilmType.COLOR_NEGATIVE,
        cover = null,
        remaining = remaining,
        usedRollCount = used,
    )

    private class FakeInventoryRepository(
        private val stocks: List<InventoryStock> = emptyList(),
    ) : InventoryRepository {
        var purchaseCalls = 0
        var lastPurchaseQuantity: Int? = null

        override fun observeStocks(): Flow<List<InventoryStock>> = flowOf(stocks)

        override suspend fun purchase(
            stock: FilmStockOption,
            quantity: Int,
        ): InventorySaveResult {
            purchaseCalls++
            lastPurchaseQuantity = quantity
            return InventorySaveResult.Saved
        }

        override suspend fun setRemaining(stockId: Long, quantity: Int): InventorySaveResult =
            InventorySaveResult.Saved
    }

    private class FakeFilmRollRepository(
        private val customs: List<FilmStockOption>,
    ) : com.filmto.app.domain.repository.FilmRollRepository {
        override fun observeShotRollCount(): Flow<Int> = flowOf(0)
        override fun observeRolls(): Flow<List<com.filmto.app.domain.model.FilmRollSummary>> =
            flowOf(emptyList())

        override fun observeStockOptions(): Flow<List<FilmStockOption>> = flowOf(customs)
        override fun observeDetail(rollId: Long): Flow<com.filmto.app.domain.model.FilmRollDetail?> =
            flowOf(null)

        override fun observeFrameOptions(rollId: Long): Flow<List<com.filmto.app.domain.model.FrameOption>> =
            flowOf(emptyList())

        override suspend fun createRoll(
            creation: com.filmto.app.domain.model.RollCreation,
        ): com.filmto.app.domain.model.RollPersistResult = throw UnsupportedOperationException()

        override suspend fun findFrame(rollId: Long, frameNo: Int): com.filmto.app.domain.model.FrameOption? = null
        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> = emptyList()
        override suspend fun advanceStatus(
            rollId: Long,
            date: Long?,
        ): com.filmto.app.domain.model.RollAdvanceResult = throw UnsupportedOperationException()
    }
}
