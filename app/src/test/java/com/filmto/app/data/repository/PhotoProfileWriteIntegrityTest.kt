package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.domain.model.PhotoProfile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 档案编辑的写入边界（D39/D40 补测，2026-12-05）。
 *
 * ## 这组用例守的只有一句话
 *
 * **编辑只应该改用户填的那几列。** 这听起来是废话，但它有一个具体的反例：
 * 用 `@Update(entity)` 整行写回时，读与写之间 `isPrimaryForFrame`、`frameId`、
 * `assetId` 都可能被导入关联或删除补位改掉，整行写回会把它们覆盖回旧值——
 * 等于用户改了个标题，顺手撤销了别人刚做的挂帧或补位。
 *
 * 所以生产实现是**单条 UPDATE 只写八列**。这组用例通过"假 DAO 记账"验证
 * 传下去的确实是那八列，且没有多余的写。
 *
 * ## 关联三列的同进同退
 *
 * `frameNo` 与 `frameId` 必须一起有或一起没有。只清 `frameId` 而留着 `frameNo`，
 * 详情页会显示"第 12 帧"，但取曝光参数时 `frame_records` 里查不到那一行——
 * 看着有信息，其实是空的。这条规则在 UseCase 里算，在这里验证落库形态。
 *
 * ## 它做不到什么
 *
 * 不验证 Room 的 SQL 文本（假 DAO 照方法语义实现）；也不验证 UseCase 的校验
 * （那是 `UpdatePhotoProfileUseCaseTest` 的范围，已有 12 条）。
 */
class PhotoProfileWriteIntegrityTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var media: File
    private lateinit var records: RecordingRecordDao

    private fun repository(): OfflinePhotoRepository {
        media = folder.newFolder()
        records = RecordingRecordDao()
        return OfflinePhotoRepository(
            transactions = FakeTransactions(),
            photoRecordDao = records,
            photoAssetDao = FakeAssetDao(),
            albumDao = FakeAlbumDao(FakeTransactions()),
            stager = StubStager(),
            mediaRoot = media,
        )
    }

    private fun profile(
        title: String? = "外滩",
        note: String? = null,
        shotAt: Long? = null,
        developedAt: Long? = null,
        locationText: String? = null,
        filmRollId: Long? = null,
        frameId: Long? = null,
        frameNo: Int? = null,
    ) = PhotoProfile(
        title = title,
        note = note,
        shotAt = shotAt,
        developedAt = developedAt,
        locationText = locationText,
        filmRollId = filmRollId,
        frameId = frameId,
        frameNo = frameNo,
    )

    @Test
    fun `编辑只写一遍且返回成功`() = runBlocking {
        val repository = repository()
        records.rows[1L] = 1

        val saved = repository.updateProfile(1L, profile(title = "改过的标题"))

        assertTrue(saved)
        assertEquals("一次编辑只能有一条 UPDATE", 1, records.updates.size)
        assertEquals("改过的标题", records.updates.single().title)
    }

    @Test
    fun `八列原样传给数据层`() = runBlocking {
        // 少传一列就等于用户填了却没保存，而界面会显示"已保存"
        val repository = repository()
        records.rows[1L] = 1

        repository.updateProfile(
            1L,
            profile(
                title = "标题",
                note = "备注",
                shotAt = 1_000L,
                developedAt = 2_000L,
                locationText = "上海",
                filmRollId = 7L,
                frameId = 100L,
                frameNo = 12,
            ),
        )

        val call = records.updates.single()
        assertEquals("标题", call.title)
        assertEquals("备注", call.note)
        assertEquals(1_000L, call.shotAt)
        assertEquals(2_000L, call.developedAt)
        assertEquals("上海", call.locationText)
        assertEquals(7L, call.filmRollId)
        assertEquals(100L, call.frameId)
        assertEquals(12, call.frameNo)
    }

    @Test
    fun `记录不存在时返回 false 而不是假装成功`() = runBlocking {
        // 照片可能在这期间被另一个入口删了。返回 true 会让界面说"已保存"然后退回详情页
        // 看见"照片已不存在"——用户会以为保存把它弄坏了
        val repository = repository()
        records.rows.clear()

        val saved = repository.updateProfile(1L, profile())

        assertFalse(saved)
    }

    @Test
    fun `只挂卷不挂帧时帧号与帧 ID 都是空`() = runBlocking {
        // D40 允许"记得是这卷拍的，但不记得第几张"。这时 frameId 与 frameNo 必须一起为 null，
        // 不能留旧值——否则详情页会显示一个永远点不开的帧号
        val repository = repository()
        records.rows[1L] = 1

        repository.updateProfile(1L, profile(filmRollId = 7L, frameId = null, frameNo = null))

        val call = records.updates.single()
        assertEquals(7L, call.filmRollId)
        assertNull(call.frameId)
        assertNull(call.frameNo)
    }

    @Test
    fun `仓储层不会自作主张替帧号补帧 ID`() = runBlocking {
        // 帧号 → frameId 的翻译是 UseCase 的活（它要顺带校验"这一帧属于这一卷"）。
        // 数据层如果也做这件事，两处规则就有两份实现；而如果它默默把 frameNo 写下去
        // 却不带 frameId，详情页会显示"第 12 帧"却取不到那一帧的曝光参数
        val repository = repository()
        records.rows[1L] = 1

        repository.updateProfile(1L, profile(filmRollId = 7L, frameId = null, frameNo = 12))

        val call = records.updates.single()
        assertNull("数据层不该替调用方填 frameId", call.frameId)
        assertEquals("传什么写什么，不做二次翻译", 12, call.frameNo)
    }

    @Test
    fun `取消胶卷关联时三列一起清空`() = runBlocking {
        val repository = repository()
        records.rows[1L] = 1

        repository.updateProfile(1L, profile(filmRollId = null, frameId = null, frameNo = null))

        val call = records.updates.single()
        assertNull(call.filmRollId)
        assertNull(call.frameId)
        assertNull(call.frameNo)
    }

    @Test
    fun `空串与空白的归一化交给 UseCase 这里只验证原样落库`() = runBlocking {
        // 本层不做 trim：归一化只有一处实现（UpdatePhotoProfileUseCase），
        // 两层各 trim 一次的话，将来加"保留内部换行"这类规则就会打架
        val repository = repository()
        records.rows[1L] = 1

        repository.updateProfile(1L, profile(title = null, note = null, locationText = null))

        val call = records.updates.single()
        assertNull(call.title)
        assertNull(call.note)
        assertNull(call.locationText)
    }

    @Test
    fun `编辑不触碰资产表也不删任何文件`() = runBlocking {
        // 编辑是纯记录层操作。动了资产或文件，就等于"改个标题把图弄丢了"
        val repository = repository()
        records.rows[1L] = 1
        val asset = PhotoAssetEntity(
            id = 1L,
            originalUri = "content://picked/1",
            localPath = "2026/11/a.jpg",
            thumbnailPath = "thumbs/a.jpg",
            mimeType = "image/jpeg",
            width = 100,
            height = 100,
            fileSize = 1L,
            checksum = "sum",
            importedAt = 0L,
            createdAt = 0L,
            updatedAt = 0L,
        )
        val file = File(media, asset.localPath)
        file.parentFile?.mkdirs()
        file.writeText("BYTES")

        repository.updateProfile(1L, profile(title = "新标题"))

        assertTrue("编辑不该删原图", file.exists())
    }
}

/** 记账版照片记录 DAO：只实现 `updateProfile`，每次调用记下完整参数。 */
internal class RecordingRecordDao : PhotoRecordDao {
    val rows = mutableMapOf<Long, Int>()
    val updates = mutableListOf<UpdateCall>()

    data class UpdateCall(
        val id: Long,
        val title: String?,
        val note: String?,
        val shotAt: Long?,
        val developedAt: Long?,
        val locationText: String?,
        val filmRollId: Long?,
        val frameId: Long?,
        val frameNo: Int?,
        val updatedAt: Long,
    )

    override suspend fun updateProfile(
        id: Long,
        title: String?,
        note: String?,
        shotAt: Long?,
        developedAt: Long?,
        locationText: String?,
        filmRollId: Long?,
        frameId: Long?,
        frameNo: Int?,
        updatedAt: Long,
    ): Int {
        updates += UpdateCall(id, title, note, shotAt, developedAt, locationText, filmRollId, frameId, frameNo, updatedAt)
        return if (rows.containsKey(id)) 1 else 0
    }

    override suspend fun insert(record: PhotoRecordEntity): Long = photoTestUnsupported("insert")

    override suspend fun findById(id: Long): PhotoRecordEntity? = photoTestUnsupported("findById")

    override suspend fun deleteById(id: Long) = photoTestUnsupported("deleteById")

    override suspend fun findEarliestSecondary(frameId: Long): PhotoRecordEntity? =
        photoTestUnsupported("findEarliestSecondary")

    override suspend fun markPrimary(id: Long, updatedAt: Long) = photoTestUnsupported("markPrimary")

    override fun observeVisibleCount(): kotlinx.coroutines.flow.Flow<Int> =
        photoTestUnsupported("observeVisibleCount")

    override fun observeCards(limit: Int): kotlinx.coroutines.flow.Flow<List<com.filmto.app.data.local.model.PhotoCardRow>> =
        photoTestUnsupported("observeCards")

    override fun searchCards(
        longestTerm: String,
        limit: Int,
    ): kotlinx.coroutines.flow.Flow<List<com.filmto.app.data.local.model.PhotoSearchRow>> =
        photoTestUnsupported("searchCards")

    override fun observeDetail(
        photoId: Long,
    ): kotlinx.coroutines.flow.Flow<com.filmto.app.data.local.model.PhotoDetailRow?> =
        photoTestUnsupported("observeDetail")

    override fun observeUnassigned(): kotlinx.coroutines.flow.Flow<List<com.filmto.app.data.local.model.PhotoChoiceRow>> =
        photoTestUnsupported("observeUnassigned")

    override suspend fun countByFrame(frameId: Long): Int = photoTestUnsupported("countByFrame")

    override suspend fun attachToFrame(
        id: Long,
        filmRollId: Long,
        frameId: Long,
        frameNo: Int,
        isPrimary: Boolean,
        updatedAt: Long,
    ): Int = photoTestUnsupported("attachToFrame")

    override suspend fun attachToFrameByNo(
        photoId: Long,
        filmRollId: Long,
        frameId: Long,
        frameNo: Int,
        updatedAt: Long,
    ): Int = photoTestUnsupported("attachToFrameByNo")
}
