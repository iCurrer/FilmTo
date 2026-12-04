package com.filmto.app.data.media

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * [ImportFileStore] 的边界测试（D45）。
 *
 * 这一层守的是「**提升永不覆盖**」——它是后面所有回滚逻辑敢直接删文件的前提。
 * 一旦这条被破掉，「删掉的是自己刚建的文件」这个假设就不再成立，
 * 9.2 那类事故会以另一种形式回来。
 */
class ImportFileStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var media: File
    private lateinit var store: ImportFileStore

    private fun newStore(): ImportFileStore {
        media = folder.newFolder()
        return ImportFileStore(media).also { store = it }
    }

    @Test
    fun `目标是空的时候提升到期望路径`() {
        newStore()
        val temp = store.newTempFile("jpg").apply { writeText("A") }

        val actual = store.promote(temp, "2026/12/abc.jpg")

        assertEquals("2026/12/abc.jpg", actual)
        assertEquals("A", File(media, actual).readText())
        assertFalse("提升后临时文件不应继续存在", temp.exists())
    }

    @Test
    fun `目标已存在时改用带序号的名字且不覆盖原文件`() {
        newStore()
        val occupied = File(media, "2026/12/abc.jpg").apply {
            parentFile?.mkdirs()
            writeText("ORIGINAL")
        }
        val temp = store.newTempFile("jpg").apply { writeText("NEW") }

        val actual = store.promote(temp, "2026/12/abc.jpg")

        assertNotEquals("撞名时必须换名字，不能就地覆盖", "2026/12/abc.jpg", actual)
        assertEquals("原文件内容被改写了", "ORIGINAL", occupied.readText())
        assertEquals("NEW", File(media, actual).readText())
    }

    @Test
    fun `连续两次同名提升得到递增序号`() {
        newStore()
        val first = store.promote(store.newTempFile("jpg").apply { writeText("1") }, "2026/12/x.jpg")
        val second = store.promote(store.newTempFile("jpg").apply { writeText("2") }, "2026/12/x.jpg")
        val third = store.promote(store.newTempFile("jpg").apply { writeText("3") }, "2026/12/x.jpg")

        assertEquals("2026/12/x.jpg", first)
        assertEquals("2026/12/x-1.jpg", second)
        assertEquals("2026/12/x-2.jpg", third)
    }

    @Test
    fun `换名字时扩展名必须留在末尾`() {
        newStore()
        store.promote(store.newTempFile("jpg").apply { writeText("1") }, "2026/12/x.jpg")
        val second = store.promote(store.newTempFile("jpg").apply { writeText("2") }, "2026/12/x.jpg")

        assertTrue("扩展名丢了会让分享与导出拿不到类型", second.endsWith(".jpg"))
    }

    @Test
    fun `返回的相对路径统一使用正斜杠`() {
        newStore()
        val actual = store.promote(store.newTempFile("jpg").apply { writeText("A") }, "2026/12/abc.jpg")

        assertFalse("数据库里的路径不能带平台分隔符", actual.contains("\\"))
    }

    @Test
    fun `删除不存在的文件视为已经达成目标`() {
        newStore()
        assertTrue(store.delete(File(media, "nope.jpg")))
        assertTrue(store.delete("nope/also-nope.jpg"))
    }

    @Test
    fun `空白路径不被视为存在`() {
        newStore()
        assertFalse(store.exists(""))
        assertFalse(store.exists("   "))
    }

    @Test
    fun `提升之后暂存目录是空的`() {
        newStore()
        store.promote(store.newTempFile("jpg").apply { writeText("A") }, "2026/12/a.jpg")
        store.promote(store.newTempFile("jpg").apply { writeText("B") }, "2026/12/b.jpg")

        val leftovers = store.tempDirectory.listFiles()?.toList().orEmpty()
        assertTrue("暂存目录残留：$leftovers", leftovers.isEmpty())
    }

    @Test
    fun `临时文件与正式文件同盘`() {
        newStore()
        val temp = store.newTempFile("jpg")

        assertEquals(
            "临时目录必须在 mediaRoot 下，跨盘改名不是原子操作",
            media.absolutePath,
            store.tempDirectory.parentFile?.absolutePath,
        )
        assertTrue(temp.absolutePath.startsWith(store.tempDirectory.absolutePath))
    }

    @Test
    fun `提升一个不存在的临时文件会失败而不是静默成功`() {
        newStore()
        val missing = File(store.tempDirectory, "import_missing.jpg")

        assertThrows(Exception::class.java) {
            store.promote(missing, "2026/12/ghost.jpg")
        }
        assertFalse("失败了就不该留下正式文件", File(media, "2026/12/ghost.jpg").exists())
    }
}
