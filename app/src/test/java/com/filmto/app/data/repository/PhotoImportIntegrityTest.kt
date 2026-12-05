package com.filmto.app.data.repository

import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.local.dao.AlbumDao
import com.filmto.app.data.local.dao.PhotoAssetDao
import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoSearchRow
import com.filmto.app.data.local.model.PhotoChoiceRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.media.CommittedPhoto
import com.filmto.app.data.media.ImportFileStore
import com.filmto.app.data.media.PhotoCommitter
import com.filmto.app.data.media.PhotoStager
import com.filmto.app.data.media.StagedPhoto
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 导入链路的数据完整性测试（D45 / Notion ⑨ §9.2）。
 *
 * ## 它能做到什么
 *
 * 用真实文件系统 + 假的 DAO + 假的事务执行器，跑**生产版的** `OfflinePhotoRepository`
 * 与 `PhotoCommitter`。唯一的伪造点是「从 URI 读字节」（[TestStager.stage]），
 * 因为那一步真的依赖 `ContentResolver` 与 `BitmapFactory`。
 *
 * 这条链路此前一行测试都没有：`FilmtoDatabase` 是 Room 子类，没有真机就构造不出来，
 * 于是「判重命中后删哪个路径」这个出过真实数据事故的判断，只能靠读代码保证。
 *
 * ## 它做不到什么
 *
 * 1. 不验证 Room 真实事务的回滚语义——[FakeTransactions] 只在进入前抛异常，
 *    没有「insert 成功但 commit 失败」这类场景；
 * 2. 不覆盖 `PhotoImporter.stage()` 的解码、EXIF 方向、缩略图质量；
 * 3. 不替代真机验收：真机上还要确认重新导入后照片真的能显示出来。
 */
class PhotoImportIntegrityTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var media: File
    private lateinit var store: ImportFileStore
    private lateinit var assets: FakeAssetDao
    private lateinit var transactions: FakeTransactions
    private var today: LocalDate = LocalDate.of(2026, 12, 4)

    private fun newRepository(decodeFails: Boolean = false): OfflinePhotoRepository {
        media = folder.newFolder()
        store = ImportFileStore(media)
        assets = FakeAssetDao()
        transactions = FakeTransactions()
        val committer = PhotoCommitter(store, today = { today })
        return OfflinePhotoRepository(
            transactions = transactions,
            photoRecordDao = StubRecordDao(),
            photoAssetDao = assets,
            albumDao = StubAlbumDao(),
            stager = TestStager(store, committer, decodeFails),
            mediaRoot = media,
        )
    }

    private fun sourceFile(name: String, content: String): String =
        folder.newFile(name).apply { writeText(content) }.absolutePath

    /** 正式目录下的文件（排除 `.tmp/` 里的暂存件）。 */
    private fun committedFiles(): List<File> {
        val tempRoot = store.tempDirectory.absolutePath
        return media.walkTopDown()
            .filter { it.isFile && !it.absolutePath.startsWith(tempRoot) }
            .toList()
    }

    private fun tempFiles(): List<File> =
        store.tempDirectory.listFiles()?.toList().orEmpty()

    /**
     * **全量不变量**：数据库里每条资产记录指向的文件都必须还在。
     *
     * 单点断言能被"改个名字就绕过"，这一条不能——它描述的是产品的核心承诺：
     * 记录还在，图就得在。
     */
    private fun assertEveryReferencedFileExists() {
        assertTrue("导入后没有任何资产记录，测试本身失效", assets.all().isNotEmpty())
        assets.all().forEach { asset ->
            assertTrue(
                "记录还在但原图不见了：${asset.localPath}",
                File(media, asset.localPath).exists(),
            )
            assertTrue(
                "记录还在但缩略图不见了：${asset.thumbnailPath}",
                File(media, asset.thumbnailPath).exists(),
            )
        }
    }

    @Test
    fun `同一张图同月重复导入不会删掉原图`() = runBlocking {
        val repository = newRepository()
        val path = sourceFile("a.jpg", "PHOTO-BYTES")

        assertEquals(1, repository.importPhotos(listOf(path)).importedCount)
        val asset = assets.all().single()
        val originalBytes = File(media, asset.localPath).readBytes()

        val second = repository.importPhotos(listOf(path))

        assertEquals(0, second.importedCount)
        assertEquals(1, second.duplicateCount)
        assertEquals(0, second.failedCount)
        assertTrue("重复导入把既有原图删掉了（§9.2）", File(media, asset.localPath).exists())
        assertArrayEquals(originalBytes, File(media, asset.localPath).readBytes())
        assertTrue("重复导入把既有缩略图删掉了", File(media, asset.thumbnailPath).exists())
        assertEveryReferencedFileExists()
    }

    @Test
    fun `重复导入不产生新的正式文件`() = runBlocking {
        val repository = newRepository()
        val path = sourceFile("a.jpg", "PHOTO-BYTES")
        repository.importPhotos(listOf(path))
        val before = committedFiles().size

        repository.importPhotos(listOf(path))

        assertEquals("重复导入不该在私有目录里留下第二份文件", before, committedFiles().size)
    }

    @Test
    fun `重复导入之后暂存目录是空的`() = runBlocking {
        val repository = newRepository()
        val path = sourceFile("a.jpg", "PHOTO-BYTES")
        repository.importPhotos(listOf(path))
        repository.importPhotos(listOf(path))

        assertTrue("暂存文件未清理：${tempFiles()}", tempFiles().isEmpty())
    }

    @Test
    fun `相同内容不同文件名同样按重复处理且不伤原图`() = runBlocking {
        val repository = newRepository()
        val first = sourceFile("first.jpg", "SAME-BYTES")
        val second = sourceFile("copy-of-first.jpg", "SAME-BYTES")

        assertEquals(1, repository.importPhotos(listOf(first)).importedCount)
        val asset = assets.all().single()

        val result = repository.importPhotos(listOf(second))

        assertEquals("判据是 checksum，不是文件名", 1, result.duplicateCount)
        assertEquals(1, assets.all().size)
        assertEveryReferencedFileExists()
        assertEquals(asset.localPath, assets.all().single().localPath)
    }

    @Test
    fun `跨月重复导入不动旧文件也不新增文件`() = runBlocking {
        val repository = newRepository()
        val path = sourceFile("a.jpg", "PHOTO-BYTES")
        repository.importPhotos(listOf(path))
        val asset = assets.all().single()
        val before = committedFiles().size

        today = LocalDate.of(2027, 3, 1)
        val result = repository.importPhotos(listOf(path))

        assertEquals(1, result.duplicateCount)
        assertEquals(before, committedFiles().size)
        assertTrue(File(media, asset.localPath).exists())
        assertEveryReferencedFileExists()
    }

    @Test
    fun `写库失败时清理本次文件且不影响既有档案`() = runBlocking {
        val repository = newRepository()
        repository.importPhotos(listOf(sourceFile("ok.jpg", "OK-BYTES")))
        val before = committedFiles().size

        transactions.failNext = true
        val result = repository.importPhotos(listOf(sourceFile("boom.jpg", "BOOM-BYTES")))

        assertEquals(1, result.failedCount)
        assertEquals("失败的那次不该留下孤儿文件", before, committedFiles().size)
        assertEquals("既有档案不该被牵连", 1, assets.all().size)
        assertTrue("失败后暂存目录也要干净：${tempFiles()}", tempFiles().isEmpty())
        assertEveryReferencedFileExists()
    }

    @Test
    fun `暂存判为非图片时计入失败且不留任何文件`() = runBlocking {
        val repository = newRepository(decodeFails = true)

        val result = repository.importPhotos(listOf(sourceFile("broken.jpg", "X")))

        assertEquals(1, result.failedCount)
        assertEquals(0, result.importedCount)
        assertTrue(committedFiles().isEmpty())
        assertTrue(tempFiles().isEmpty())
    }

    @Test
    fun `一批里既有成功也有重复时两类计数各自成立`() = runBlocking {
        val repository = newRepository()
        val a = sourceFile("a.jpg", "A-BYTES")
        val b = sourceFile("b.jpg", "B-BYTES")

        val first = repository.importPhotos(listOf(a, b))
        val second = repository.importPhotos(listOf(a, b))

        assertEquals(2, first.importedCount)
        assertEquals(2, second.duplicateCount)
        assertEquals(2, assets.all().size)
        assertEveryReferencedFileExists()
    }

    // ------------------------------------------------------------------
    // 测试替身
    // ------------------------------------------------------------------

    /**
     * 只伪造「从 URI 读字节」这一步；提交与丢弃全部走生产代码 [PhotoCommitter]。
     *
     * 这样 `discardStaged` 若被改回删正式路径，本文件的用例会立刻失败。
     */
    private class TestStager(
        private val store: ImportFileStore,
        private val committer: PhotoCommitter,
        private val decodeFails: Boolean,
    ) : PhotoStager {

        override suspend fun stage(uri: String): StagedPhoto? {
            if (decodeFails) return null
            val source = File(uri)
            if (!source.exists()) throw IOException("源文件不存在：$uri")

            val original = store.newTempFile("jpg")
            source.copyTo(original, overwrite = true)
            val checksum = MessageDigest.getInstance("SHA-256")
                .digest(source.readBytes())
                .joinToString(separator = "") { byte -> "%02x".format(byte) }
            val thumbnail = store.newTempFile("jpg").apply { writeText("thumb-of-$checksum") }

            return StagedPhoto(
                tempOriginal = original,
                tempThumbnail = thumbnail,
                mimeType = "image/jpeg",
                width = 1200,
                height = 1600,
                fileSize = source.length(),
                checksum = checksum,
            )
        }

        override suspend fun commit(staged: StagedPhoto): CommittedPhoto = committer.commit(staged)

        override suspend fun discardStaged(staged: StagedPhoto) = committer.discardStaged(staged)

        override suspend fun discardCommitted(committed: CommittedPhoto) =
            committer.discardCommitted(committed)
    }

    private class FakeTransactions : TransactionRunner {
        /** 下一次事务直接失败，用来模拟写库异常。 */
        var failNext: Boolean = false

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            if (failNext) {
                failNext = false
                throw IllegalStateException("模拟写库失败")
            }
            return block()
        }
    }

    private class FakeAssetDao : PhotoAssetDao {
        private val rows = linkedMapOf<Long, PhotoAssetEntity>()
        private var nextId = 1L

        override suspend fun insert(asset: PhotoAssetEntity): Long {
            val id = nextId++
            rows[id] = asset.copy(id = id)
            return id
        }

        override suspend fun findByChecksum(checksum: String): PhotoAssetEntity? =
            rows.values.firstOrNull { it.checksum == checksum }

        override suspend fun findById(id: Long): PhotoAssetEntity? = rows[id]

        override suspend fun deleteById(id: Long) {
            rows.remove(id)
        }

        override suspend fun count(): Int = rows.size

        fun all(): List<PhotoAssetEntity> = rows.values.toList()
    }

    /** 导入链路只用到 `insert`；其余方法一律显式失败，避免测试"顺手通过"。 */
    private class StubRecordDao : PhotoRecordDao {
        private var nextId = 1L

        override suspend fun insert(record: PhotoRecordEntity): Long = nextId++

        override suspend fun findById(id: Long): PhotoRecordEntity? = unsupported()

        override suspend fun deleteById(id: Long) = unsupported()

        override suspend fun findEarliestSecondary(frameId: Long): PhotoRecordEntity? = unsupported()

        override suspend fun markPrimary(id: Long, updatedAt: Long) = unsupported()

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
        ): Int = unsupported()

        override fun observeVisibleCount(): Flow<Int> = unsupported()

        override fun observeCards(limit: Int): Flow<List<PhotoCardRow>> = unsupported()

        override fun searchCards(longestTerm: String, limit: Int): Flow<List<PhotoSearchRow>> = unsupported()

        override fun observeDetail(photoId: Long): Flow<PhotoDetailRow?> = unsupported()

        override fun observeUnassigned(): Flow<List<PhotoChoiceRow>> = unsupported()

        override suspend fun countByFrame(frameId: Long): Int = unsupported()

        override suspend fun attachToFrame(
            id: Long,
            filmRollId: Long,
            frameId: Long,
            frameNo: Int,
            isPrimary: Boolean,
            updatedAt: Long,
        ): Int = unsupported()

        override suspend fun attachToFrameByNo(
            photoId: Long,
            filmRollId: Long,
            frameId: Long,
            frameNo: Int,
            updatedAt: Long,
        ): Int = unsupported()
    }

    private class StubAlbumDao : AlbumDao {
        override suspend fun removePhotoFromAllAlbums(photoId: Long) = unsupported()

        override suspend fun clearCoverReference(photoId: Long, updatedAt: Long) = unsupported()
    }

    private companion object {
        fun unsupported(): Nothing =
            throw UnsupportedOperationException("导入完整性测试不涉及该 DAO 方法")
    }
}
