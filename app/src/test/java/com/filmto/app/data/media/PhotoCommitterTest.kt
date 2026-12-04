package com.filmto.app.data.media

import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * [PhotoCommitter] 的路径策略测试（D45）。
 *
 * **这是 9.2 事故的回归测试所在**：`discardStaged` 一旦被改成删正式路径，
 * 「重复导入不删原图」那条用例会立刻失败。它跑的是生产代码本身，
 * 不是复刻一遍逻辑的影子实现。
 */
class PhotoCommitterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var media: File
    private lateinit var store: ImportFileStore
    private var today: LocalDate = LocalDate.of(2026, 12, 4)

    private fun newCommitter(): PhotoCommitter {
        media = folder.newFolder()
        store = ImportFileStore(media)
        return PhotoCommitter(store, today = { today })
    }

    /** 造一个「已经暂存好」的中间态：临时原图 + 临时缩略图。 */
    private fun stagedOf(content: String, checksum: String, withThumbnail: Boolean = true): StagedPhoto {
        val original = store.newTempFile("jpg").apply { writeText(content) }
        val thumbnail = if (withThumbnail) {
            store.newTempFile("jpg").apply { writeText("thumb-of-$content") }
        } else {
            null
        }
        return StagedPhoto(
            tempOriginal = original,
            tempThumbnail = thumbnail,
            mimeType = "image/jpeg",
            width = 1200,
            height = 1600,
            fileSize = content.length.toLong(),
            checksum = checksum,
        )
    }

    /** 在正式目录里预置一个「既有档案引用的文件」。 */
    private fun existingFile(relativePath: String, content: String): File =
        File(media, relativePath).apply {
            parentFile?.mkdirs()
            writeText(content)
        }

    @Test
    fun `discardStaged 只删临时文件，绝不碰正式路径`() {
        val committer = newCommitter()
        val checksum = "0123456789abcdef" + "0".repeat(48)
        // 既有档案：正式路径上已经有同名文件（旧实现在这里会被删掉）
        val existing = existingFile("2026/12/0123456789abcdef.jpg", "ORIGINAL")
        val existingThumb = existingFile("2026/12/0123456789abcdef_thumb.jpg", "ORIGINAL-THUMB")

        val staged = stagedOf("ORIGINAL", checksum)
        committer.discardStaged(staged)

        assertTrue("重复导入把原图删了——这正是 9.2 事故", existing.exists())
        assertEquals("ORIGINAL", existing.readText())
        assertTrue("重复导入把缩略图删了", existingThumb.exists())
        assertEquals("ORIGINAL-THUMB", existingThumb.readText())
        assertFalse("临时原图应当被清理", staged.tempOriginal.exists())
        assertFalse("临时缩略图应当被清理", staged.tempThumbnail!!.exists())
    }

    @Test
    fun `commit 落到按年月分的目录且文件名取摘要前十六位`() {
        val committer = newCommitter()
        val checksum = "abcdefabcdef1234" + "f".repeat(48)

        val committed = committer.commit(stagedOf("X", checksum))

        assertEquals("2026/12/abcdefabcdef1234.jpg", committed.relativePath)
        assertEquals("2026/12/abcdefabcdef1234_thumb.jpg", committed.thumbnailRelativePath)
        assertEquals("X", File(media, committed.relativePath).readText())
    }

    @Test
    fun `commit 遇到同名文件时不覆盖，返回实际路径`() {
        val committer = newCommitter()
        val checksum = "aaaaaaaaaaaaaaaa" + "0".repeat(48)
        val occupied = existingFile("2026/12/aaaaaaaaaaaaaaaa.jpg", "OLDER")

        val committed = committer.commit(stagedOf("NEWER", checksum))

        assertNotEquals("2026/12/aaaaaaaaaaaaaaaa.jpg", committed.relativePath)
        assertEquals("既有文件被覆盖了", "OLDER", occupied.readText())
        assertEquals("NEWER", File(media, committed.relativePath).readText())
    }

    @Test
    fun `缩略图缺失时回退到原图路径`() {
        val committer = newCommitter()

        val committed = committer.commit(stagedOf("X", "b".repeat(64), withThumbnail = false))

        assertEquals(
            "缩略图失败时卡片应回退原图，而不是留一个空路径",
            committed.relativePath,
            committed.thumbnailRelativePath,
        )
    }

    @Test
    fun `discardCommitted 删除本次提升的原图与缩略图`() {
        val committer = newCommitter()
        val committed = committer.commit(stagedOf("X", "c".repeat(64)))

        committer.discardCommitted(committed)

        assertFalse(File(media, committed.relativePath).exists())
        assertFalse(File(media, committed.thumbnailRelativePath).exists())
    }

    @Test
    fun `跨月导入落到不同目录`() {
        val committer = newCommitter()
        val december = committer.commit(stagedOf("A", "d".repeat(64)))
        today = LocalDate.of(2027, 1, 9)
        val january = committer.commit(stagedOf("B", "e".repeat(64)))

        assertTrue(december.relativePath.startsWith("2026/12/"))
        assertTrue(january.relativePath.startsWith("2027/01/"))
    }

    @Test
    fun `提交之后暂存目录不残留文件`() {
        val committer = newCommitter()
        committer.commit(stagedOf("A", "f".repeat(64)))

        val leftovers = store.tempDirectory.listFiles()?.toList().orEmpty()
        assertTrue("提交后仍有暂存残留：$leftovers", leftovers.isEmpty())
    }
}
