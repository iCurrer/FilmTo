package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.FilmRollDraft
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollCreationError
import com.filmto.app.domain.model.RollAdvanceResult
import com.filmto.app.domain.model.RollCreationResult
import com.filmto.app.domain.model.RollLimits
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.repository.FilmRollRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 建卷的校验与归一化（D40）。
 *
 * 这里只测**规则**，不测落库——`CreateFilmRollUseCase` 的价值就是
 * 「什么该拦、什么该 trim、怎么写进 RollCreation」，这些都能用假仓库纯逻辑验证。
 *
 * 之所以值得测：这些字段里有两个会被直接写进 `(brand, model)` 唯一索引，
 * 一个决定要 insert 多少行帧（`nominalFrames`）。校验漏一条的后果不是"提示不好看"，
 * 而是一卷 0 帧或型号库被空白字符串污染。
 *
 * 时间被固定：`zone` 与 `now` 都是构造参数，测试里注入东八区 + 固定时刻，
 * 否则在跨时区的 CI 上「今天」这条会随机失败。
 */
class CreateFilmRollUseCaseTest {

    private val shanghai = ZoneId.of("Asia/Shanghai")

    /** 固定"现在"为东八区 2025-05-20 12:00。 */
    private val nowMillis = LocalDate.of(2025, 5, 20)
        .atTime(12, 0)
        .atZone(shanghai)
        .toInstant()
        .toEpochMilli()

    private fun localDate(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(shanghai).toInstant().toEpochMilli()

    private fun useCase(
        repo: FakeFilmRollRepository = FakeFilmRollRepository(),
    ): Pair<CreateFilmRollUseCase, FakeFilmRollRepository> {
        val usecase = CreateFilmRollUseCase(rolls = repo, zone = shanghai, now = { nowMillis })
        return usecase to repo
    }

    /** 一份合法草稿，各测试在此基础上改一个字段。 */
    private fun validDraft() = FilmRollDraft(
        brand = "Kodak",
        model = "Portra 400",
        iso = "400",
        format = "135",
        nominalFrames = "36",
        loadedAt = localDate(2025, 5, 1),
        note = "上海 阴天",
    )

    @Test
    fun `合法草稿被归一化后落库`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft())

        assertTrue(result is RollCreationResult.Created)
        val created = repo.lastCreation!!
        assertEquals("Kodak", created.brand)
        assertEquals("Portra 400", created.model)
        assertEquals(400, created.iso)
        assertEquals("135", created.format)
        assertEquals(36, created.nominalFrames)
        assertEquals("上海 阴天", created.note)
    }

    @Test
    fun `品牌与型号的空白被 trim`() = runBlocking {
        val (usecase, repo) = useCase()

        usecase(validDraft().copy(brand = "  Kodak  ", model = "\n Portra 400 "))

        assertEquals("Kodak", repo.lastCreation?.brand)
        assertEquals("Portra 400", repo.lastCreation?.model)
    }

    @Test
    fun `备注留空时落成 null 而不是空串`() = runBlocking {
        val (usecase, repo) = useCase()

        usecase(validDraft().copy(note = "   "))

        assertNull("空串会在界面上占一行空白，null 让整行不画", repo.lastCreation?.note)
    }

    @Test
    fun `品牌为空被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(brand = "   "))

        assertEquals(RollCreationResult.Invalid(RollCreationError.BRAND_BLANK), result)
        assertEquals("校验失败不应触达仓库", 0, repo.createCalls)
    }

    @Test
    fun `型号为空被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(model = ""))

        assertEquals(RollCreationResult.Invalid(RollCreationError.MODEL_BLANK), result)
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `画幅为空被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(format = "  "))

        assertEquals(RollCreationResult.Invalid(RollCreationError.FORMAT_BLANK), result)
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `超长文本被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(
            validDraft().copy(brand = "K".repeat(RollLimits.MAX_BRAND_LENGTH + 1)),
        )

        assertEquals(RollCreationResult.Invalid(RollCreationError.TEXT_TOO_LONG), result)
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `ISO 不是数字时报 ISO_INVALID`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(iso = "abc"))

        assertEquals(RollCreationResult.Invalid(RollCreationError.ISO_INVALID), result)
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `ISO 超范围时报 ISO_OUT_OF_RANGE`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(iso = "99999"))

        assertEquals(
            "解析得出但不是合理值——用户要做的事与'打错字'不同",
            RollCreationResult.Invalid(RollCreationError.ISO_OUT_OF_RANGE),
            result,
        )
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `ISO 为 0 被拦下`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(validDraft().copy(iso = "0"))

        assertEquals(RollCreationResult.Invalid(RollCreationError.ISO_OUT_OF_RANGE), result)
    }

    @Test
    fun `张数不是数字时报 FRAMES_INVALID`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(nominalFrames = "三十六"))

        assertEquals(RollCreationResult.Invalid(RollCreationError.FRAMES_INVALID), result)
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `张数为 0 被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(nominalFrames = "0"))

        assertEquals(
            "0 帧的卷没有任何意义，还会让'已拍 / 总共'显示成 12 / 0",
            RollCreationResult.Invalid(RollCreationError.FRAMES_OUT_OF_RANGE),
            result,
        )
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `张数超上限被拦下`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(
            validDraft().copy(nominalFrames = (RollLimits.FRAMES_RANGE.last + 1).toString()),
        )

        assertEquals(RollCreationResult.Invalid(RollCreationError.FRAMES_OUT_OF_RANGE), result)
    }

    @Test
    fun `张数为 1 是合法的`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(validDraft().copy(nominalFrames = "1"))

        assertTrue("下限是闭区间：只拍一张的分装卷真实存在", result is RollCreationResult.Created)
    }

    @Test
    fun `装卷日期在未来被拦下`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(loadedAt = localDate(2025, 5, 21)))

        assertEquals(RollCreationResult.Invalid(RollCreationError.LOADED_AT_IN_FUTURE), result)
        assertEquals(0, repo.createCalls)
    }

    @Test
    fun `装卷日期就是今天可以建`() = runBlocking {
        val (usecase, _) = useCase()

        val result = usecase(validDraft().copy(loadedAt = localDate(2025, 5, 20)))

        assertTrue(
            "上界必须是当天零点而不是此刻，否则今天装的卷会被拦",
            result is RollCreationResult.Created,
        )
    }

    @Test
    fun `不填装卷日期是合法的`() = runBlocking {
        val (usecase, repo) = useCase()

        val result = usecase(validDraft().copy(loadedAt = null))

        assertTrue("用户可能只记得月份，不填就是 null，不该逼他编一个日期", result is RollCreationResult.Created)
        assertNull(repo.lastCreation?.loadedAt)
    }

    @Test
    fun `型号冲突时带出库里现值且不落库`() = runBlocking {
        val repo = FakeFilmRollRepository(
            result = RollPersistResult.StockConflict(existingIso = 400, existingFormat = "120"),
        )
        val (usecase, _) = useCase(repo)

        val result = usecase(validDraft().copy(format = "135"))

        assertEquals(
            RollCreationResult.StockConflict(existingIso = 400, existingFormat = "120"),
            result,
        )
    }

    @Test
    fun `仓库抛异常时收成 Failed 而不是崩溃`() = runBlocking {
        val repo = FakeFilmRollRepository(throwOnCreate = true)
        val (usecase, _) = useCase(repo)

        val result = usecase(validDraft())

        assertEquals(
            "建卷是用户主动点的按钮，抛出去会变成崩溃页",
            RollCreationResult.Failed,
            result,
        )
    }

    @Test
    fun `复用型号时结果里标出 reusedStock`() = runBlocking {
        val repo = FakeFilmRollRepository(
            result = RollPersistResult.Created(rollId = 7L, frameCount = 36, reusedStock = true),
        )
        val (usecase, _) = useCase(repo)

        val result = usecase(validDraft())

        assertEquals(
            RollCreationResult.Created(rollId = 7L, frameCount = 36, reusedStock = true),
            result,
        )
    }

    private class FakeFilmRollRepository(
        private val result: RollPersistResult =
            RollPersistResult.Created(rollId = 1L, frameCount = 36, reusedStock = false),
        private val throwOnCreate: Boolean = false,
    ) : FilmRollRepository {

        var lastCreation: RollCreation? = null
        var createCalls = 0

        override fun observeShotRollCount(): Flow<Int> = flowOf(0)

        override fun observeRolls(): Flow<List<FilmRollSummary>> = flowOf(emptyList())

        override fun observeStockOptions(): Flow<List<FilmStockOption>> = flowOf(emptyList())

        override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> = flowOf(null)

        override fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>> =
            flowOf(emptyList())

        override suspend fun createRoll(creation: RollCreation): RollPersistResult {
            createCalls++
            lastCreation = creation
            if (throwOnCreate) throw IllegalStateException("磁盘已满")
            return result
        }

        override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption? = null

        override suspend fun findEmptyFrameNos(rollId: Long): List<Int> =
            throw UnsupportedOperationException("本用例不涉及批量归卷")

        /** 状态流转（D47）不在这几个用例的范围内；被调到就说明测试假设变了。 */
        override suspend fun advanceStatus(rollId: Long, date: Long?): RollAdvanceResult =
            throw UnsupportedOperationException("本用例不涉及状态流转")
    }
}
