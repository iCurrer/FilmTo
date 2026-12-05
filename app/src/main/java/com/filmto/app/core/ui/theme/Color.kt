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
 * 取 #F7F7F7 而不是纯白 #FFFFFF：页面底色是 CanvasWhite `#FAFAFA`，纯白 Dock 在它上面
 * 会"融进去"，只能靠投影区分；而比页面**略深**一档时，Dock 自己就形成一块明确的悬浮面。
 *
 * 取 #F7F7F7 而不是更深的 #F0F0F0：再深一档就接近 `surfaceVariant` `#F2F2F2`，
 * 选中胶囊（白色）会显得"从灰底里抠出来"，方向反了——我们要的是「浅面 + 更亮的高光」。
 */
val DockFrostBase = Color(0xFFF7F7F7)

/**
 * 雾面顶部的受光渐变起点：纯白。
 *
 * 这一层是"阴阳"里的**阳**。它只占上半部（见 `FilmtoDock` 的渐变停点），
 * 下半部不给任何高光——上下不对称读起来才是"被上方光源照到"，
 * 上下对称的渐变会变成一根发光条。
 */
val DockFrostHighlight = Color(0xFFFFFFFF)

/**
 * 内阴影（**阴**）：贴在 Dock 内侧上下各一条极窄的暗边。
 *
 * 与 `shadow` 的区别（这是"阴阳"能成立的关键）：
 * - `shadow` 画在 Dock **外面** → 说明它浮在页面之上；
 * - 内阴影画在 Dock **里面** → 说明它自身是块有边缘的实体，而不是一张贴纸。
 *
 * **它不是边框**：边框是一条 1dp 的实线，看得见"线"；内阴影是渐变的，
 * 用户只感觉到"边缘略暗"，看不到任何一条线。这正是主人要的"不加边框也要浮起来"。
 * 12% 黑是上限——再深一点就开始像描边了。
 */
val DockFrostInnerShade = Color(0x1F000000)

/**
 * 雾面 Dock 的**外投影**：比卡片阴影更重。
 *
 * 卡片阴影是 8dp（ambient 8% + spot 12%），而 Dock 是常驻浮层、且要压在照片上，
 * 所以这里给 16dp 且单独一档色值——**不能直接放大 `CardShadowSpot`**：
 * 它的 12% 在 16dp 半径上会摊成一层灰雾，Dock 边缘反而变糊。
 */
val DockFloatShadow = Color(0x1F000000)

/** 外投影的环境光分量：6%，范围大、几乎看不出边界，只负责"有东西在上面"。 */
val DockFloatShadowAmbient = Color(0x0F000000)
