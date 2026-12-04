package com.filmto.app.data.media

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 媒体路径拼接（D46）。
 *
 * 这条规则曾经漏在胶卷详情页（帧网格把相对路径直接给 `File`，于是永远加载不出图）。
 * 用例不多，但这几条正是那次事故的反面：
 * - 相对路径必须落在 `mediaRoot` 下面，而不是进程工作目录；
 * - 空串不许拼成目录（否则加载器会去读一个目录）；
 * - 多级路径（`yyyy/MM/xxx.jpg`）要整段保留，不能被压平成文件名。
 */
class MediaPathsTest {

    private val root = File("/data/user/0/com.filmto.app/files/media")

    @Test
    fun `相对路径拼在媒体根目录下`() {
        assertEquals(
            File(root, "2026/12/ab12cd34_thumb.jpg").absolutePath,
            absoluteMediaPath(root, "2026/12/ab12cd34_thumb.jpg"),
        )
    }

    @Test
    fun `空串保持为空而不是目录`() {
        assertEquals("", absoluteMediaPath(root, ""))
    }

    @Test
    fun `纯空格也当作缺失`() {
        assertEquals("", absoluteMediaPath(root, "   "))
    }

    @Test
    fun `结果以媒体根目录为前缀`() {
        val resolved = absoluteMediaPath(root, "2026/01/x.jpg")
        assertEquals(root.absolutePath, File(resolved).parentFile.parentFile.parentFile.absolutePath)
    }
}
