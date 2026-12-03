# UI 审查记录

> **审查对象**：M1 首页（`feature/home` + `core/ui/theme`）
> **审查时间**：2026-12-03
> **审查方式**：逐个文件读代码 + 对比 `DESIGN_BASELINE.md` 规范 + 手工计算对比度
> **未覆盖**：真机运行、滚动帧率、视觉观感——本机无设备无模拟器，这类结论一律标注「待真机验证」
>
> ⚠️ **本文档是 2026-12-03 那一轮的存档，部分前提已被 D20 推翻**：当时首页是「每张卡各自 ±2° 旋转」，所以 P2-5 关于「列间距要补偿角部外扩」的算法**已作废**（改为整体旋转后不再需要补偿）。对比度、命中区、三态占位、宽高比夹取等结论仍然有效。当前规格以 `DESIGN_BASELINE.md §5` 为准。

结论：**优化前不能算「优化好」**。有 4 项会直接损坏照片或让文字不可读的问题（P0），5 项布局缺陷（P1），其余为一致性/规范偏差（P2）。P0 与 P1 已在本轮修复，P2 修了 3 项、其余登记为待办。

---

## P0 — 已修复

| # | 问题 | 证据（修复前） | 影响 | 修法 |
| --- | --- | --- | --- | --- |
| P0-1 | **没有文字时仍然绘制 72% 黑渐变** | `PhotoCardItem.kt` 无条件 `Brush.verticalGradient(0.45f→0.72 黑)`；而导入链路未读 EXIF（`PhotoImporter` 未写 `shotAt`）、照片也未关联胶卷，`filmStockLabel`/`dateText`/`locationText` 全为 null | 目前**每一张导入的照片**下半部都被压暗 72%，却一个字都没有。等于无理由毁掉照片影调，也让「照片是主角」这条原则失效 | 先算 `hasText`，仅在 `hasText` 为真时画渐变与文字（`PhotoCardItem.kt:85,122`） |
| P0-2 | **宽高比未夹取** | `PhotoCard.aspectRatio` 直接 `width/height`，只处理了 0/负数 | 全景图（6:1）→ 卡片高 29dp，型号+日期两行共 44dp 必然溢出；超长竖幅 → 单卡撑满一屏，瀑布流节奏被打断 | `coerceIn(0.6f, 1.6f)`（`PhotoCard.kt`）。只改卡片高度，不改裁切比例 |
| P0-3 | **Dock 未选中文字对比度 1.95:1** | `FilmtoDock.kt`：`onSurfaceVariant.copy(alpha = 0.55f)` | `#6E6E6E` 在 55% 合成后是 `#AFAFAF`，白底上 **1.95:1**。12sp 导航文字低于 4.5:1 属不可读级别，「胶卷」「更多」两个入口在强光下基本看不见 | 去掉 alpha，取 `onSurfaceVariant` 全值 **5.10:1** |
| P0-4 | **无模糊时用 92% 半透明 Dock** | `FilmtoDock.kt`：`surface.copy(alpha = 0.92f)` | 没有模糊把内容打散，照片会从 Dock 底下透出来 8%，观感不是「玻璃」而是渲染串了 | 改 100% 实心 `surface` + `Hairline` 描边。半透明只在有模糊时才成立 |

## P1 — 已修复

| # | 问题 | 证据（修复前） | 影响 | 修法 |
| --- | --- | --- | --- | --- |
| P1-1 | Snackbar 与 FAB 抢同一位置 | `HomeScreen.kt`：两者都 `padding(bottom = dockOccupiedHeight + 16.dp)` | 导入完成后提示条正好盖住 FAB，用户看不到"还能继续导入"的入口 | Snackbar 下移到 `dockOccupiedHeight + 56 + 12`，并加 16dp 左右边距（`HomeScreen.kt:202-203`） |
| P1-2 | 空/错/载入三态没给 Dock 让位 | 三态的 `weight(1f)` 容器无 bottom padding，只有瀑布流加了 `contentBottomPadding` | 小屏或大字体设备上，空态的「导入照片」按钮、失败态的「重试」会被悬浮 Dock 压住一半 | 三态统一加 `padding(bottom = dockOccupiedHeight)` |
| P1-3 | 空库时同屏两个同义 CTA | 空态按钮「导入照片」+ 右下 FAB「+」 | 用户不知道点哪个；两个入口走同一个 Picker，视觉噪音 | `showImportFab` 在空库时关闭（`HomeScreen.kt:99,176`） |
| P1-4 | 统计条固定 72dp | `height(72.dp)` | `fontScale ≥ 1.5` 时数值（26dp 行）+ 标签（16dp 行）超出被裁 | `heightIn(min = 72.dp)` + 上下 8dp 内边距（`HomeStatsBar.kt:71`） |
| P1-5 | 固定 2 列 | `StaggeredGridCells.Fixed(2)` | 横屏/折叠屏展开时单卡宽 400dp，像「放大的海报墙」 | `Adaptive(minSize = 156.dp)`：竖屏仍 2 列，横屏 4–5 列（`HomeScreen.kt:220`） |

## P2 — 已修复

| # | 问题 | 修法 |
| --- | --- | --- |
| P2-1 | 卡片里裸写 `Color.White` / `Color.Black` | 抽 `MediaInk` / `MediaInkDim` / `MediaScrimBottom` / `MediaBadgeScrim` 到 `Color.kt`，并注明「不进 ColorScheme，因为基准是照片不是主题」 |
| P2-2 | 统计数字用 `Monospace` 19sp | 改 `fontFeatureSettings = "tnum"`：只固定数字宽度，中文仍走 SansSerif。等宽字体在中文界面里字距过松，像终端输出 |
| P2-3 | 白卡在 `#FAFAFA` 上仅靠 1dp 阴影分层 | 加 `BorderStroke(1.dp, outlineVariant)`。`#FFFFFF` vs `#FAFAFA` 只有 1.04:1，纯阴影在真机上常常看不见边界 |
| P2-4 | 顶栏用 `Icons.Filled.Search/Settings`（实心），与 Dock 1.5dp 线性图标混用 | 改 `Icons.Outlined.*`（`material-icons-core` 已含，零新增依赖），尺寸 22dp → 24dp 网格 |
| P2-5 | 列间距 8dp 在旋转后实际只剩 0.4dp | 提到 12dp（旋转让 4:5 卡片两侧各外扩 3.8dp，8 − 7.6 = 0.4dp，相邻卡片视觉相触） |
| P2-6 | 卡片读屏会分三次念（型号 / 日期 / 角标） | 父节点 `mergeDescendants + contentDescription` 拼成一句；角标内的 Canvas 不再自带描述（否则「第 12 帧」念两遍） |

## 未修复 — 登记待办

| # | 问题 | 为什么没动 | 建议 |
| --- | --- | --- | --- |
| 1 | 卡片投影 `4.dp` 是单层，规范 §4 要求双层弱阴影（4%/6%） | `Modifier.shadow` 只支持单层；要双层得自绘 `drawBehind` | 真机看观感，偏重降到 2dp；要精确实现就得写自定义 shadow |
| 2 | ±2° 旋转、12dp 间距、卡片圆角 16dp 全是从预览图推定的 | **无真机无法校准** | 用 `HomeScreenContentPreview` 先看版式，真机后回写 §5 |
| 3 | `Loading` 态没有统计条，数据到达时页面会整体下移 96dp | 短暂状态，加骨架反而更闪 | 若真机察觉到跳动，用同尺寸占位块替代 spinner |
| 4 | 顶栏「搜索 / 设置 / Dock 两个 tab / 卡片点击」目前只弹「该功能将在后续版本接入」 | 目标页未实现，这是诚实提示而非假按钮 | 目标页接入后自然消失；若首屏观感被削弱，改 `enabled = false` |
| 5 | 横屏时未加 `displayCutout` 内边距 | 竖屏为主场景 | 横屏功能验收时补 `safeDrawing` |
| 6 | 卡片上的「帧号」目前从不显示（没有胶卷关联） | 数据未接入，不是 UI 缺陷 | M2 胶卷关联后自然出现 |

## 对比度计算留档

基准：白色背景，WCAG 2.1 相对亮度公式。

| 前景 | 计算值 | 判定 |
| --- | --- | --- |
| `Ink` #111111 | 18.90 : 1 | 通过 |
| `InkSecondary` #6E6E6E | 5.10 : 1 | 通过 |
| `InkTertiary` #9A9A9A | 2.81 : 1 | 文字不通过（仅限非文字） |
| `InkSecondary` @ 55% α → #AFAFAF | 1.95 : 1 | 严重不通过（本次修复项） |
| `MediaInk` 白，压在 72% 黑 + 纯白照片上 | 9.33 : 1 | 通过 |
| `MediaInkDim` 70% 白，同上 | 6.20 : 1 | 通过 |
| `SurfaceWhite` vs `CanvasWhite` | 1.04 : 1 | 边界需描边辅助（装饰性分组，不适用 3:1） |
| `Hairline` #E8E8E8 vs `SurfaceWhite` | 1.22 : 1 | 同上 |

## 无法在此环境下判定的事

- 真机上首页长什么样、倾斜角度是否「过头」；
- 导入 20 张的耗时、缩略图内存峰值；
- 双列瀑布流 + 卡片旋转的滚动帧率（一加 13 属旗舰，推测无压力，但**这是推断不是实测**）；
- 大字体、深色系统模式下系统栏图标的实际表现。
