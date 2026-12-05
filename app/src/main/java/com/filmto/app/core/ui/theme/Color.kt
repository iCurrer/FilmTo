package com.filmto.app.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Filmto 配色：摄影画廊式黑白极简（docs/DESIGN_BASELINE.md V2）。
 *
 * 原则：界面上唯一的彩色应来自用户照片本身，UI 不使用品牌色与装饰性色彩；
 * 强调靠黑色实心与字号层级，不靠颜色。
 *
 * 命名规则：语义优先（Canvas / Surface / Ink / Hairline），禁止 `color1` 之类无语义命名。
 * 所有色值只在此处定义，界面代码必须通过 MaterialTheme.colorScheme 取色。
 */

// ---- 管理页基底（浅色）----
/** 页面背景：近白，与纯白卡片区分层次 */
val CanvasWhite = Color(0xFFFAFAFA)

/** 卡片 / 弹层 / Dock 底 */
val SurfaceWhite = Color(0xFFFFFFFF)

/** 分组底、输入框、标签胶囊 */
val SurfaceSunken = Color(0xFFF2F2F2)

// ---- 墨色文字 ----
/** 主文字、主按钮底、选中态。不用纯黑，避免 OLED 硬边 */
val Ink = Color(0xFF111111)
val InkSecondary = Color(0xFF6E6E6E)
val InkTertiary = Color(0xFF9A9A9A)

// ---- 分隔与占位 ----
val Hairline = Color(0xFFE8E8E8)
val HairlineStrong = Color(0xFFDCDCDC)

/** 图片加载中的容器底，避免露出纯白/纯黑块 */
val Placeholder = Color(0xFFEFEFEF)

// ---- 语义色 ----
val Danger = Color(0xFFB3261E)
val DangerContainer = Color(0xFFFCE8E6)

// ---- 媒体层（压在用户照片之上的文字与遮罩）----
// 这一组**不进入 ColorScheme**，因为它们的基准是「照片」而不是「主题」：
// 浅色主题下 onSurface 是深墨，压到暗照片上直接消失。组件只能从这里取色，
// 禁止在界面代码里写 Color.White / Color.Black。

/** 照片上的主文字（胶片型号、帧号）。纯白是唯一在任意影调上都成立的选择。 */
val MediaInk = Color(0xFFFFFFFF)

/**
 * 照片上的次级文字（日期 · 地点）。
 * 0xB3 = 70% 不透明，已把透明度烘焙进色值——这样调用方不能再叠 alpha，
 * 否则实际不透明度会变成 0.49，比 §5.1 规定的 70% 更淡。
 */
val MediaInkDim = Color(0xB3FFFFFF)

/**
 * 卡片底部渐变终点：72% 黑。
 * 这个值是 §11 R1 的对比度下限，不是审美取值：白字压在最亮的照片（雪景/白墙）上
 * 仍然能到 6.2:1。要下调必须先在最亮样张上实测。
 */
val MediaScrimBottom = Color(0xB8000000)

/** 帧号角标底：35% 黑。深于这个值会盖住照片细节，浅于这个值白色数字会飘。 */
val MediaBadgeScrim = Color(0x59000000)

// ---- 实体照片的投影（D24）----
// 卡片在浅色底上要有"浮起"的重量，但 Compose 默认的纯黑 spot 阴影会压出一圈脏灰边。
// 拆成 ambient（大范围、极淡）+ spot（小范围、略深）两层参数，观感才接近纸片投影。

/** 环境光分量：8% 黑。范围大、几乎看不出边界，负责"有东西在上面"。 */
val CardShadowAmbient = Color(0x14000000)

/** 直射光分量：12% 黑。负责卡片边缘那一道极窄的暗边。 */
val CardShadowSpot = Color(0x1F000000)

// ---- 玻璃胶囊的边缘（D24）----
// 玻璃的"存在感"主要来自边缘，而不是填充色：一道顶亮底暗的 1dp 描边就够了。
// 这两个不进入 ColorScheme——它们描述的是光学现象，不是主题色。

/** 顶部高光：80% 白，模拟表面受光。 */
val GlassEdgeHighlight = Color(0xCCFFFFFF)

/** 底部收边：8% 白，弱到只剩一条轮廓，避免胶囊看起来"贴了一圈胶带"。 */
val GlassEdgeFade = Color(0x14FFFFFF)

// ---- 雾面 Dock（D52）----
// 主人要求「大胶囊不要 glass 效果，用雾面或别的设计，但不要加边框，靠阴阳让它看起来浮在页面上」。
// 这一组是**不透明的**雾面色 + 一组用来造「阴阳」的光影色。
// 与上面 Glass* 的区别：玻璃靠采样背景（Haze），雾面靠自身色阶 + 明暗——
// 所以它不需要 hazeSource，在任何页面（包括纯白空态）上都长得一样。

/**
 * 雾面 Dock 的主体色。
 *
 * ## 为什么是 `#F0F0F0`（对比度倒推，不是审美取值）
 *
 * 页面底色是 `CanvasWhite` `#FAFAFA`。Dock 必须**比页面明显深一档**才谈得上"浮起来"：
 *
 * | 取值 | 与页面 `#FAFAFA` 对比 | 未选中文字 `#6E6E6E` 对比 | 结论 |
 * | --- | --- | --- | --- |
 * | `#F7F7F7`（D52 第一版） | 1.031:1 | 4.67:1 | **太接近，和背景融为一体** ← 主人报的问题 |
 * | `#F5F5F5` | 1.045:1 | 4.56:1 | 仍太近 |
 * | **`#F0F0F0`** | **1.092:1** | **4.47:1** | 最深仍达标的一档 ✓ |
 * | `#ECECEC` | 1.132:1 | 4.32:1 | 文字掉到 4.5:1 以下 ✗ |
 *
 * 12sp 的 `bodySmall` 按 WCAG AA 小字必须 ≥ 4.5:1，所以 `#F0F0F0` 是**上限**——
 * 再深一档，未选中的标签就读不清了。这条边界决定了 Dock 与页面的分离只能靠
 * **外圈光晕**补齐，不能靠继续压暗。
 */
val DockFrostBase = Color(0xFFF0F0F0)

/**
 * 雾面顶部的受光：**只到 `#F7F7F7`，不到纯白**。
 *
 * 第一版顶部给的是纯白 `#FFFFFF`，结果那条白高光比 Dock 底色还亮 1.04:1，
 * 在纯白页面上看起来像"顶部有一道更亮的光边"，与下面 12dp 的暗边**直接打架**——
 * 主人报的「大胶囊上方区域还是有一条黑色阴影」有一半来自这里：
 * 高光把暗边衬得更黑，暗边又把高光衬得更白。
 *
 * `#F7F7F7` 与底色只差 1.03:1：读起来是"有一点光"，不会跳成一条亮线。
 */
val DockFrostHighlight = Color(0xFFF7F7F7)

/**
 * 底部内阴影（**阴·内**）。
 *
 * 8% 黑，只画底部 14dp。**顶边不再画任何内阴影**——那是"上方一条黑边"的直接来源，
 * 而顶部本来就该受光，没有理由在那里压暗。
 */
val DockFrostInnerShade = Color(0x14000000)

/**
 * 外圈环境光晕（**阴阳的"阴"**）。
 *
 * 它不是投影：`shadow` 有方向性（往下）、边缘硬；而这一层是**四周均匀**的极淡扩散，
 * 作用是把 Dock 从同样接近白色的页面里"抠"出来。
 *
 * 8% 黑对应边缘色 `#E6E6E6`，与页面 `#FAFAFA` 相差 1.196:1——刚好能读出边界、
 * 又不会被看成"一圈描边"。**这正是主人说的"不要加边框"的解法**：
 * 用一圈柔和的暗把边界衬出来，而不是画一条线。
 */
val DockHalo = Color(0x14000000)

/**
 * 雾面 Dock 的**外投影**：往下偏一点，制造"悬空"的方向感。
 *
 * 与 [DockHalo] 分工：halo 负责"有边界"，投影负责"离地有高度"。
 * 两者都去掉的话，Dock 就是一块贴在页面上的浅灰矩形。
 */
val DockFloatShadow = Color(0x24000000)

/** 外投影的环境光分量：6%，范围大、几乎看不出边界，只负责"有东西在上面"。 */
val DockFloatShadowAmbient = Color(0x0F000000)

/**
 * 已归档卡片的底色（D51 真机修复）。
 *
 * ## 为什么不能直接用 `surfaceVariant` `#F2F2F2`
 *
 * 真机验收时发现：已归档的设备卡在 `#FAFAFA` 的页面上看起来像**根本没画出来**——
 * 卡片边界完全消失。实测对比度：
 *
 * | 底色 | vs 页面 `#FAFAFA` | vs 在用白卡 `#FFFFFF` | 结论 |
 * | --- | --- | --- | --- |
 * | `#F2F2F2`（`surfaceVariant`）| 1.073:1 | 1.119:1 | 边界看不见 ✗ |
 * | **`#EDEDED`** | **1.122:1** | **1.171:1** | 能看出是一张卡 ✓ |
 *
 * `#EDEDED` 仍能让上面的 `onSurfaceVariant` `#6E6E6E` 保持 4.36:1，
 * 也就是说"看起来更淡"没有以牺牲可读性为代价。
 *
 * **不进入 ColorScheme**：它描述的是"归档"这一个语义状态，不是主题分层色。
 */
val ArchivedSurface = Color(0xFFEDEDED)

/**
 * 选中胶囊的降级底色（无采样源时的实心等价色）。
 *
 * 等于"白 55% 叠在 `#F0F0F0` 上"的合成结果 `#F8F8F8`——玻璃与实心在这个场景下
 * **必须看起来是同一块东西**，否则 @Preview 与真机是两套设计。
 *
 * 它与本体只差 luma 8，这就是为什么 `DockRenderTest` 的那条层次断言量的是
 * **描边**而不是填充：填充永远只差几级，撑不起"选中"。
 */
val SelectionFallback = Color(0xFFF8F8F8)

/**
 * 选中胶囊的描边色（与玻璃的 rim highlight 同值）。
 *
 * 纯白对 Dock 本体 `#F0F0F0` 是 **1.140:1**（luma 255 vs 240，差 15）——
 * 这条线是"选中"唯一可靠的视觉信号：玻璃填充与本体只差 luma 4，单靠色差看不出来。
 */
val SelectionEdgeOutline = Color.White
