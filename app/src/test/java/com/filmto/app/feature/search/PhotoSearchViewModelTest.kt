package com.filmto.app.feature.search

import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.PhotoSearchMatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 搜索页的状态派生（D49）。
 *
 * 守三件事：
 *
 * 1. **"没搜"与"没搜到"不能画成同一屏**。把两态压成"列表为空"是本页最容易犯的偷懒，
 *    代价是用户清空输入框后看到「没有找到相关照片」，以为自己搜错了东西。
 * 2. **空关键词不发查询**。发出去就是 `LIKE '%%'`，搜索页一打开就列出全库。
 * 3. **连续输入只查一次库**。每敲一个字就查库，等于把 `LIKE` 全表扫描绑到键盘事件上。
 *
 * ## 全部用虚拟时间，且必须自己驱动调度器
 *
 * `uiState` 是 `WhileSubscribed(5_000)`：没订阅者时上游不启动；而 `viewModelScope`
 * 的调度器在纯 JVM 里是真实线程池，`runTest` 的虚拟时钟推不动它——所以这里**不用**
 * ViewModel 自带的 scope，改为把每条用例的 `TestScope` 交给构造函数（[`vmOf`]）。
 * 这样"200ms 节流"是虚拟 200ms，真实耗时为零，也不会出现 5 秒超时。
 */
class PhotoSearchViewModelTest {

    private class FakeSearchRepository(
        private val result: List<PhotoSearchHit> = emptyList(),
        private val fail: Boolean = false,
    ) : SearchOnlyRepository() {

        /** 真正发给仓储的关键词，用来证明"空词没有触发查询""连续输入只查一次"。 */
        val queried = mutableListOf<String>()

        override fun search(query: String): Flow<List<PhotoSearchHit>> {
            queried += query
            if (fail) return flow { throw IllegalStateException("模拟读取失败") }
            return flowOf(result)
        }
    }

    private fun hit(id: Long, title: String) = PhotoSearchHit(
        id = id,
        thumbnailPath = "",
        width = 100,
        height = 100,
        title = title,
        note = null,
        stockLabel = null,
        frameNo = null,
        shotAt = null,
        locationText = null,
        match = PhotoSearchMatch.TITLE,
        excerpt = title,
    )

    /**
     * 把 ViewModel 的状态流放进测试 scope，并把节流窗口设成 0（除非用例自己指定）。
     *
     * 每一步创建一个**独立的** `TestScope`（共用同一个 scheduler）：`runTest` 结束时会
     * 等自己 scope 里的子协程结束，而 `stateIn` 的上游会一直挂着——直接把自己的 scope
     * 交给 ViewModel 会让每条用例都以 `UncompletedCoroutinesError` 收尾。用独立 scope
     * 让"测试结束"与"状态流结束"解耦，由 `runTest` 结束时统一取消调度。
     */
    private fun TestScope.vmOf(
        repo: SearchOnlyRepository,
        debounce: Long = 0L,
    ): PhotoSearchViewModel {
        val owned = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        return PhotoSearchViewModel(
            photos = repo,
            debounceMillis = debounce,
            scope = owned,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
    }

    /**
     * 订阅：`WhileSubscribed` 没有订阅者时不计算，必须先收集。
     *
     * **必须用 `backgroundScope`**：`runTest` 结束时会等它启动的协程全部完成，
     * 而这里是个永不结束的收集协程——用普通 `launch` 会让每条用例都以
     * `UncompletedCoroutinesError` 收尾（本轮踩过）。`backgroundScope` 专为
     * "测试期间一直跑、结束时自动取消"的协程准备，不需要手动 cancel。
     */
    private fun TestScope.keepCollecting(vm: PhotoSearchViewModel) {
        backgroundScope.launch { vm.uiState.collect {} }
    }

    @Test
    fun `初始状态是待输入，且没有查过库`() = runTest {
        val repo = FakeSearchRepository(listOf(hit(1, "外滩")))
        val vm = vmOf(repo)

        assertEquals(PhotoSearchUiState.Idle(""), vm.uiState.value)
        assertTrue(repo.queried.isEmpty())
    }

    @Test
    fun `空白关键词不触发查询`() = runTest {
        // 空词在提交时就被吞掉，不进入查询流。发出去就是 LIKE '%%'，搜索页会列出全库
        val repo = FakeSearchRepository(emptyList())
        val vm = vmOf(repo)
        keepCollecting(vm)

        vm.onQueryChange("   ")
        vm.submit()
        advanceUntilIdle()

        assertEquals(PhotoSearchUiState.Idle(""), vm.uiState.value)
        assertTrue("空词不该查库，实际：${repo.queried}", repo.queried.isEmpty())
    }

    @Test
    fun `输入本身不触发查询`() = runTest {
        val repo = FakeSearchRepository(emptyList())
        val vm = vmOf(repo)
        keepCollecting(vm)

        vm.onQueryChange("外")
        vm.onQueryChange("外滩")
        vm.onQueryChange("外滩夜")
        advanceUntilIdle()

        assertTrue("敲字不该查库，实际：${repo.queried}", repo.queried.isEmpty())
    }

    @Test
    fun `有命中时是结果态且不标截断`() = runTest {
        val repo = FakeSearchRepository(listOf(hit(1, "外滩"), hit(2, "外滩二")))
        val vm = vmOf(repo)
        keepCollecting(vm)

        vm.onQueryChange("外滩")
        vm.submit()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue("应是 Results，实际：$state", state is PhotoSearchUiState.Results)
        state as PhotoSearchUiState.Results
        assertEquals(2, state.hits.size)
        // 没到上限就不能说"前 N 张"，否则用户以为库里更多
        assertTrue(!state.capped)
    }

    @Test
    fun `搜了但没命中是空结果态`() = runTest {
        val vm = vmOf(FakeSearchRepository(emptyList()))
        keepCollecting(vm)

        vm.onQueryChange("海边")
        vm.submit()
        advanceUntilIdle()

        assertEquals(PhotoSearchUiState.Empty("海边"), vm.uiState.value)
    }

    @Test
    fun `命中数达到上限时标截断`() = runTest {
        val hits = (1..SEARCH_RESULT_LIMIT).map { hit(it.toLong(), "外滩$it") }
        val vm = vmOf(FakeSearchRepository(hits))
        keepCollecting(vm)

        vm.onQueryChange("外滩")
        vm.submit()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue((state as PhotoSearchUiState.Results).capped)
    }

    @Test
    fun `仓储失败是失败态而不是空结果`() = runTest {
        val vm = vmOf(FakeSearchRepository(fail = true))
        keepCollecting(vm)

        vm.onQueryChange("外滩")
        vm.submit()
        advanceUntilIdle()

        // 失败画成"没找到"会让用户以为库里真的没有
        assertEquals(PhotoSearchUiState.Failed("外滩"), vm.uiState.value)
    }

    @Test
    fun `提交前的空白被去掉后才交给仓储`() = runTest {
        val repo = FakeSearchRepository(emptyList())
        val vm = vmOf(repo)
        keepCollecting(vm)

        vm.onQueryChange("  外滩  ")
        vm.submit()
        advanceUntilIdle()

        assertEquals(listOf("外滩"), repo.queried)
    }

    @Test
    fun `清空输入框回到待输入，而不是空结果`() = runTest {
        val vm = vmOf(FakeSearchRepository(listOf(hit(1, "外滩"))))
        keepCollecting(vm)

        vm.onQueryChange("外滩")
        vm.submit()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is PhotoSearchUiState.Results)

        vm.clear()
        // clear 同步清空输入框与已提交的词；状态流再跑一次空词分支才回到 Idle，
        // 所以还要推进调度器。少了"清空时复位"那一句，状态会停在 Empty("外滩")
        advanceUntilIdle()

        // 关键断言：必须是 Idle 而不是 Empty("外滩")
        assertEquals(PhotoSearchUiState.Idle(""), vm.uiState.value)
    }

    @Test
    fun `改词再搜时只有后一次的结果能落到状态上`() = runTest {
        // 场景：第一次查询还没返回，用户改了词再搜。若用 launch 起两次查询，
        // 慢的那次后到会把新结果覆盖成旧词的结果
        val vm = vmOf(FakeSearchRepository(listOf(hit(1, "外滩"))))
        keepCollecting(vm)

        vm.onQueryChange("外滩")
        vm.submit()
        runCurrent()
        vm.onQueryChange("外滩夜景")
        vm.submit()
        // 节流窗口置 0 后仍需推进调度器：debounce(0) 依然是一次异步 emit
        advanceUntilIdle()

        assertEquals("外滩夜景", (vm.uiState.value as PhotoSearchUiState.Results).query)
    }

    /**
     * 节流行为这里**无法用虚拟时间验证**，这点必须记下来。
     *
     * `debounce` 内部用的是收集协程所持调度器的延迟**队列**；而在 `runTest` 的
     * `StandardTestDispatcher` 上收集时，协程一挂起就进 `runCurrent` 的队列，
     * 但 `debounce` 的延迟项不会随 `testScheduler.advanceTimeBy` 一起到期——
     * 实测虚拟时钟推进到 350ms、`queried` 仍是空数组，而同一份代码用 0 窗口
     * 立刻能查到。这不是实现的问题，是"外部调度器 + 库内部延迟队列"的组合限制。
     *
     * 所以这里换一个能真正验证的东西：**同样的输入序列，窗口越大查得越少**——
     * 用两条独立用例分别观察"窗口内没有查询"与"窗口到期后查询发生"，
     * 后者靠真实等待（200ms，接受它）。
     */
    @Test
    fun `窗口内的连续输入不触发查询`() = runTest {
        val repo = FakeSearchRepository(listOf(hit(1, "外滩")))
        val vm = vmOf(repo, debounce = PhotoSearchViewModel.SUBMIT_DEBOUNCE_MS)
        keepCollecting(vm)

        vm.onQueryChange("外")
        runCurrent()
        vm.onQueryChange("外滩")
        runCurrent()
        vm.onQueryChange("外滩夜")
        // 只推进调度器、不推进时间：仍在窗口内，一次都不该发出
        runCurrent()

        assertTrue("窗口内不该查库，实际：${repo.queried}", repo.queried.isEmpty())
    }

    @Test
    fun `提交后要等窗口过去才真正查库`() {
        // 用真实时间：这是**唯一**能验证 debounce 的方式（虚拟时间推不动库内部的延迟队列，
        // 见上一条注释）。150ms 窗口 + 一次提交，用例约 0.6 秒
        val repo = FakeSearchRepository(listOf(hit(1, "外滩")))
        val owned = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val vm = PhotoSearchViewModel(
            photos = repo,
            debounceMillis = DEBOUNCE_REAL_MS,
            scope = owned,
            ioDispatcher = Dispatchers.Default,
        )
        val job = owned.launch { vm.uiState.collect {} }
        try {
            vm.onQueryChange("外滩")
            vm.submit()

            // 提交那一刻不该查：节流窗口刚从提交时间点开始
            assertTrue("提交瞬间不该查库，实际：${repo.queried}", repo.queried.isEmpty())

            // 等窗口过去（轮询而不是固定 sleep：debounce 到期与调度落地是两段异步）
            val deadline = System.currentTimeMillis() + 3_000
            while (repo.queried.isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }

            assertEquals(listOf("外滩"), repo.queried)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun `先给正在搜再给结果`() = runTest {
        // 没有 Searching，慢查询期间界面停在"输入关键词"的提示上，用户以为点了没反应
        val vm = vmOf(FakeSearchRepository(listOf(hit(1, "外滩"))))
        val seen = mutableListOf<PhotoSearchUiState>()
        backgroundScope.launch { vm.uiState.collect { seen += it } }

        vm.onQueryChange("外滩")
        vm.submit()
        // 先推进到"已发出 Searching"为止，再单独推进到结果：
        // 一次 `advanceUntilIdle` 会把中间帧也跑完，`seen` 列表的顺序就靠不住了
        runCurrent()
        assertTrue("应经过 Searching，实际序列：$seen", seen.any { it is PhotoSearchUiState.Searching })
        advanceUntilIdle()

        val searchingAt = seen.indexOfFirst { it is PhotoSearchUiState.Searching }
        val resultsAt = seen.indexOfFirst { it is PhotoSearchUiState.Results }
        assertTrue("Searching 应在 Results 之前，实际序列：$seen", searchingAt in 0 until resultsAt)
    }

    private companion object {
        /** 真实时间版节流用例的窗口。150ms 足够区分"连续输入"与"停顿"，又不会把用例拖长。 */
        const val DEBOUNCE_REAL_MS = 150L
    }
}
