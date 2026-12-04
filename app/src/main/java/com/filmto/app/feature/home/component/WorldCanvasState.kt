package com.filmto.app.feature.home.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import kotlin.random.Random

/**
 * 无界画布的「我在哪、世界长什么样」（D28 / D33）。
 *
 * 拆成独立状态对象是为了让它能**跨页面存活**：点开大图时首页离开组合，
 * 返回后必须回到原处。状态如果留在 `InfinitePhotoCanvas` 内部，
 * 它会随首页一起被销毁，用户就被弹回原点（这正是 D33 之前的表现）。
 *
 * ## 种子为什么放在这里、为什么是随机的
 *
 * 用户要求「每次启动都是随机分布」。所以种子在**冷启动时随机一次**，
 * 之后整个会话不再变：`rememberSaveable` 会在配置变更、页面往返、
 * 系统回收进程后的状态恢复中保住它，于是「同一场使用里布局是稳定的」，
 * 只有真正重新打开应用才会换一套排布。
 *
 * 这和档案类应用要的「空间记忆」并不冲突——记忆只需要在一次使用内成立。
 * 反过来说，如果每次回到首页都重排，用户刚记住的那张照片下一屏就找不到。
 *
 * ## 偏移为什么用 [MutableFloatState]
 *
 * 渲染层要在 **measure 域**读它（见 `CanvasLayer` 的注释）。用 `Float` 装箱值
 * 每次读都要分配，而这段代码每帧执行几十次。所以这里存的是 state 对象本身，
 * 不是数值。
 */
@Stable
class WorldCanvasState(
    /** 世界种子。同一次使用内固定，冷启动时随机。 */
    val seed: Int,
    /** 视口左上角在世界坐标里的 x。 */
    val offsetX: MutableFloatState,
    /** 视口左上角在世界坐标里的 y。 */
    val offsetY: MutableFloatState,
)

/**
 * [MutableFloatState] 的存档器。
 *
 * Compose 只为 `MutableState` 内置了 Saver，`MutableFloatState` 没有。
 * 不自己写一个的话，就只能退回 `mutableStateOf(0f)`——那样每次读值都要
 * 把一个 Float 装箱成对象，在每帧几十次的 measure 域里是实打实的分配压力。
 */
private val FloatStateSaver: Saver<MutableFloatState, Float> = Saver(
    save = { it.floatValue },
    restore = { mutableFloatStateOf(it) },
)

/**
 * 创建（或恢复）无界画布的状态。
 *
 * **必须由首页这一层调用，不能放进 `InfinitePhotoCanvas` 内部**：
 * 画布在「无界 / 普通」两个模式的 `if` 分支里，切一次模式就离开组合一次，
 * 内部状态会被一起丢弃。提到首页后，来回切模式时位置和世界都还在。
 */
@Composable
fun rememberWorldCanvasState(): WorldCanvasState {
    // 冷启动随机、会话内稳定：没有存档时才会执行这个 lambda
    val seed = rememberSaveable { Random.nextInt() }
    val offsetX = rememberSaveable(saver = FloatStateSaver) { mutableFloatStateOf(0f) }
    val offsetY = rememberSaveable(saver = FloatStateSaver) { mutableFloatStateOf(0f) }

    return remember(seed, offsetX, offsetY) {
        WorldCanvasState(seed = seed, offsetX = offsetX, offsetY = offsetY)
    }
}
