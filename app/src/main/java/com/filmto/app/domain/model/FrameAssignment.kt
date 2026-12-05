package com.filmto.app.domain.model

/**
 * 批量归卷的落点规划（D56）。
 *
 * ## 规则：第 i 张照片 → 升序空位中的第 i 格
 *
 * ```
 * 空位 [1,2,3,4, 6,7,8] × 照片 6 张 → [1,2,3,4,6,7]
 * ```
 *
 * 也就是 `emptyFrameNos.sorted().take(count)`。中间有空档就**跨过去继续**，
 * 不是停在断点。
 *
 * ## 为什么不是「从第 1 帧起只填连续空位、遇断点即止」
 *
 * 断点说明那一帧已经有照片了。典型场景：用户先把扫描图第 5 张手动挂到第 5 帧，
 * 剩下 35 张来批量归卷。此时空位是 `1-4, 6-36`，待归照片是扫描序 1-4、6-36——
 * 两边的“缺口”是同一个位置。跨过断点继续填，第 6 张扫描图正好落到第 6 帧，
 * 全卷对齐；而「遇断点即止」只挂得进前 4 张，剩下 31 张留给用户逐帧手点，
 * 恰恰是批量归卷要消灭的工作量。
 *
 * 唯一会错位的前提是「照片列表本身缺了中间某几张」（挑了 30 张非连续的图
 * 去填 36 个空位），但那种情况下无论怎么填都对不齐——没有帧号元数据，
 * 任何算法都猜不到第 11 张该去第几帧。规则按最常见的「整批扫描图」对齐。
 *
 * ## 调用方的顺序契约
 *
 * [photoIds][com.filmto.app.domain.usecase.AttachPhotosToRollUseCase] **必须按扫描顺序
 * （帧号升序）传入**。导入链路天然满足：Photo Picker 的勾选顺序就是导入顺序，
 * 也就是扫描仪的出图顺序。若调用方传的是「拍摄时间倒序」的列表，
 * 最新一张会被挂到第 1 帧——这不是本函数能纠正的，它只保证位置一一对应。
 *
 * @param emptyFrameNos 本卷的空帧号，任意顺序（会内部排序）。
 * @param count 要落的照片张数。
 * @return 与照片列表一一对应的帧号，长度 `min(count, 空位数)`；不足表示这卷装不下全部。
 */
fun planFrameAssignment(emptyFrameNos: List<Int>, count: Int): List<Int> {
    if (count <= 0 || emptyFrameNos.isEmpty()) return emptyList()
    return emptyFrameNos.sorted().take(count)
}
