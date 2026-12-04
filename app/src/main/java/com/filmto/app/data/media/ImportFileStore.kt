package com.filmto.app.data.media

import java.io.File
import java.io.IOException

/**
 * 私有媒体目录下的**文件生命周期原语**（D45）。
 *
 * ## 为什么单独抽出来
 *
 * 这里只做四件事：造临时文件、把临时文件提升到正式路径、删文件、拼绝对路径。
 * **不含任何 Android 依赖**（不碰 `Context`、`ContentResolver`、`Bitmap`），
 * 所以整条「暂存 → 提升 → 丢弃」的生命周期可以在纯 JVM 单测里用真实文件系统跑。
 *
 * 抽出来的直接原因是一次真实事故：`stage()` 先把文件搬到按「日期 + 摘要前缀」
 * 算出的正式路径，判重却发生在**之后**，重复分支又把那个路径删掉——而那个路径
 * 正是既有 `PhotoAsset.localPath` 指向的文件。档案记录还在，原图没了。
 *
 * ## 两条不能破的保证
 *
 * 1. **`promote` 永不覆盖已存在的文件**。目标被占用时改用带序号的名字（`-1`、`-2`），
 *    与 `photo_assets.localPath` 的唯一索引同口径。这样「这份文件是不是我建的」
 *    永远有确定答案，`discardCommitted` 才敢直接删。
 * 2. **临时文件与正式文件同盘**（临时目录在 `mediaRoot` 下），`renameTo` 才是原子的。
 *    早期实现有「临时目录创建失败就回退 cacheDir」的分支，那会让改名变成跨盘复制，
 *    既不是原子操作，也没人清理中途失败的半截文件——该分支已删除。
 *
 * 已知竞态：`promote` 里「判断不存在 → 改名」之间没有锁。当前导入是**串行**的
 * （`importPhotos` 逐张处理），单进程内不会撞上；若将来做并发导入，需要在这里
 * 补互斥，不能只靠文件系统。
 */
class ImportFileStore(
    /** `filesDir/media/`。数据库里存的相对路径都以它为根。 */
    private val mediaRoot: File,
) {

    /** 暂存目录。放在 `mediaRoot` 下保证与正式文件同盘，改名是原子的。 */
    val tempDirectory: File = File(mediaRoot, TEMP_DIR_NAME)

    /**
     * 新建一个空的临时文件。
     *
     * @param extension 不带点，例如 `jpg`。扩展名在暂存阶段就定下来，
     *   是为了让 `BitmapFactory` / `ExifInterface` 能按正确格式解码。
     */
    fun newTempFile(extension: String): File {
        if (!tempDirectory.isDirectory && !tempDirectory.mkdirs() && !tempDirectory.isDirectory) {
            throw IOException("临时目录创建失败：$tempDirectory")
        }
        return File.createTempFile(TEMP_PREFIX, ".$extension", tempDirectory)
    }

    /** 相对路径 → 绝对文件。空路径返回 `mediaRoot` 自身，调用方必须先判空。 */
    fun resolve(relativePath: String): File = File(mediaRoot, relativePath)

    fun exists(relativePath: String): Boolean =
        relativePath.isNotBlank() && resolve(relativePath).exists()

    /**
     * 把临时文件提升为正式文件，返回**实际**使用的相对路径。
     *
     * 目标已存在时不会覆盖，而是依次尝试 `名字-1.ext`、`名字-2.ext`……
     * 调用方必须使用返回值，不能想当然地认为自己想要的那个路径就是落盘的那个。
     */
    fun promote(tempFile: File, desiredRelativePath: String): String {
        val target = uniqueTargetFor(desiredRelativePath)
        target.parentFile?.mkdirs()
        if (!tempFile.renameTo(target)) {
            // 改名失败只可能是跨盘或权限问题；复制后删源，语义与改名一致
            tempFile.copyTo(target, overwrite = false)
            tempFile.delete()
        }
        return target.relativeTo(mediaRoot).invariantSeparatorsPath
    }

    /** 删除指定文件，**不抛异常**。返回 true 也包含「本来就不在」。 */
    fun delete(file: File?): Boolean {
        if (file == null) return true
        return try {
            !file.exists() || file.delete()
        } catch (error: SecurityException) {
            false
        }
    }

    /** 按相对路径删除，**不抛异常**。返回 true 也包含「本来就不在」。 */
    fun delete(relativePath: String): Boolean {
        if (relativePath.isBlank()) return true
        return delete(resolve(relativePath))
    }

    /**
     * 取一个当前不存在的目标文件。
     *
     * 扩展名必须保留在末尾：去掉扩展名后 `BitmapFactory` 仍能解码，
     * 但系统分享、导出 ZIP 时会拿不到类型，属于自己给自己埋的坑。
     */
    private fun uniqueTargetFor(desiredRelativePath: String): File {
        val desired = resolve(desiredRelativePath)
        if (!desired.exists()) return desired

        val parent = desired.parentFile
        val base = desired.nameWithoutExtension
        val extension = desired.extension
        for (index in 1..MAX_COLLISION_SUFFIX) {
            val name = if (extension.isEmpty()) "$base-$index" else "$base-$index.$extension"
            val candidate = File(parent, name)
            if (!candidate.exists()) return candidate
        }
        throw IOException("同一路径冲突超过 $MAX_COLLISION_SUFFIX 次：$desired")
    }

    private companion object {
        /** 与 `PhotoImporter` 共用同一个约定；改名会让历史暂存文件全部失联。 */
        const val TEMP_DIR_NAME = ".tmp"
        const val TEMP_PREFIX = "import_"

        /**
         * 冲突序号上限。
         *
         * 正常情况第一次就命中（名字由 checksum 前缀决定），只有在哈希前缀相撞
         * 或历史残留时才会用到。给 999 是防御性的：真撞到这个数说明摘要算法
         * 或路径规则出了问题，宁可显式失败也不要无限循环。
         */
        const val MAX_COLLISION_SUFFIX = 999
    }
}
