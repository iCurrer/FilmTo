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
