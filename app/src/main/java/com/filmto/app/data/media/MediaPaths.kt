package com.filmto.app.data.media

import java.io.File

/**
 * 媒体相对路径 → 绝对路径（D46）。
 *
 * ## 为什么必须只有这一份实现
 *
 * 数据库（`photo_assets.localPath` / `thumbnailPath`）**只存相对 `mediaRoot` 的路径**，
 * 这是 D12 的决定：换机、换存储目录、备份还原时数据不用改。代价是**每一个**把路径
 * 交给图片加载器的地方都必须先拼成绝对路径，漏一处就是「那一处永远加载不出图」。
 *
 * 这个漏法已经发生过一次：胶卷详情页的帧网格把库里的相对路径（`2026/12/ab12_thumb.jpg`）
 * 直接丢给 `File`，而相对路径在 Android 上相对的是进程工作目录 `/`，
 * 于是每一格都加载失败、画成空白——页面上分不清「照片丢了」还是「路径没拼」。
 * 因为契约是「同一个规则只能有一份实现」（ARCHITECTURE §2），这里收成函数，
 * 由 `OfflinePhotoRepository` 与 `OfflineFilmRollRepository` 共用。
 *
 * ## 空串为什么返回空串
 *
 * `File(root, "")` 等于 `root` 自身，加载器会去读一个目录。空串在领域模型里
 * 表示「缩略图缺失」（见 `PhotoCard.thumbnailPath`），原样透传比拼出一个目录安全。
 */
fun absoluteMediaPath(mediaRoot: File, relativePath: String): String =
    if (relativePath.isBlank()) "" else File(mediaRoot, relativePath).absolutePath
