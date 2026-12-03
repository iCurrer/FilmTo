# 视觉基线

本文件锁定视觉决策，与 `core/ui/theme/` 代码一一对应。改颜色/字号必须同时改本文件与代码。

> **V2 · 2026-12-03**：按策划书 §3 重写。V1 的「暗房深色 + 琥珀色」方案已废弃（决策 D10），仅编辑器保留深色。

**基调**：摄影画廊 + 轻量档案感。界面是白墙，照片是作品——**UI 的克制程度决定照片的呈现质量**。

三条不可违反的原则：
1. 照片保留原始色彩，界面黑白**不代表**给照片套黑白滤镜。
2. 界面上唯一的"彩色"来自用户照片本身，UI 不使用品牌色、渐变、装饰性色彩。
3. 强调靠**黑色实心**与**字号层级**，不靠颜色。

---

## 1. 管理页配色（浅色）

代码位置：`core/ui/theme/Color.kt` + `Theme.kt` 的 `FilmtoLightColorScheme`

| Token | 色值 | 用途 |
| --- | --- | --- |
| `CanvasWhite` | `#FAFAFA` | 页面背景（近白，非纯白，避免与卡片混同） |
| `SurfaceWhite` | `#FFFFFF` | 卡片、弹层、Dock 底 |
| `SurfaceSunken` | `#F2F2F2` | 分组底、输入框、标签胶囊 |
| `Ink` | `#111111` | 主文字、主按钮底、选中态。**不用纯黑 `#000`**，纯黑在 OLED 上产生硬边 |
| `InkSecondary` | `#6E6E6E` | 次级信息、说明文字 |
| `InkTertiary` | `#9A9A9A` | 时间戳、禁用态、占位符 |
| `Hairline` | `#E8E8E8` | 分隔线、卡片描边 |
| `HairlineStrong` | `#DCDCDC` | 输入框聚焦前的边框 |
| `Placeholder` | `#EFEFEF` | 图片加载中的容器底 |
| `Danger` | `#B3261E` | 删除、错误 |
| `DangerContainer` | `#FCE8E6` | 错误提示底 |

**为什么不用米黄/纸张质感**：策划书 §3.1 明确排除。米黄会让照片的白平衡判断失准——用户在应用里看到的白，应该是真的白。

**为什么背景不用纯白**：纯白底 + 纯白卡片会失去层次，只能靠阴影区分，反而更重。用 `#FAFAFA` 打底、`#FFFFFF` 做卡片，层次靠明度差而非阴影。

### Material 3 映射

| M3 角色 | 取值 |
| --- | --- |
| `primary` / `onPrimary` | `Ink` / `SurfaceWhite` |
| `primaryContainer` / `onPrimaryContainer` | `SurfaceSunken` / `Ink` |
| `secondary` / `onSecondary` | `InkSecondary` / `SurfaceWhite` |
| `tertiary` | `InkTertiary`（无彩色角色，保持黑白体系） |
| `background` / `onBackground` | `CanvasWhite` / `Ink` |
| `surface` / `onSurface` | `SurfaceWhite` / `Ink` |
| `surfaceVariant` / `onSurfaceVariant` | `SurfaceSunken` / `InkSecondary` |
| `outline` / `outlineVariant` | `HairlineStrong` / `Hairline` |
| `error` / `errorContainer` | `Danger` / `DangerContainer` |

## 2. 编辑器配色（深色，M4 实现）

编辑器是全应用唯一的深色区域，理由是负片判读需要中性暗背景。**本次不实现**，M4 开工时新增 `FilmtoEditorTheme`。

| Token | 色值 | 用途 |
| --- | --- | --- |
| `EditorCanvas` | `#0A0A0A` | 画布 |
| `EditorPanel` | `#161616` | 工具栏、参数面板 |
| `EditorInk` | `#E8E6E1` | 文字（微暖白，非纯白） |
| `EditorInkDim` | `#8A8880` | 次级文字、刻度 |

编辑器内同样不使用彩色强调；直方图、波形用中性灰阶。

## 3. 排版

代码位置：`core/ui/theme/Type.kt`。系统无衬线字体，不引入字体文件。

| Token | 字号 / 行高 / 字重 | 用途 |
| --- | --- | --- |
| `displaySmall` | 34 / 42 / Medium | 卷次编号、统计数字 |
| `headlineMedium` | 26 / 34 / Medium | 页面主标题 |
| `headlineSmall` | 22 / 30 / Medium | 区块标题、空态标题 |
| `titleLarge` | 19 / 26 / Medium | 列表项主文字 |
| `titleMedium` | 16 / 22 / Medium | 卡片标题 |
| `bodyLarge` | 15 / 23 / Normal | 正文 |
| `bodyMedium` | 14 / 21 / Normal | 次要正文 |
| `bodySmall` | 12 / 18 / Normal | 元信息、时间戳 |
| `labelLarge` | 14 / 20 / Medium | 按钮文字 |
| `labelSmall` | 11 / 16 Mono | 曝光参数（f/2.8、1/125、ISO 400） |

浅色底上字重不得低于 Normal（Light 在 `#FAFAFA` 上会发虚）。等宽字体只用于曝光参数，保证多行对齐。

## 4. 间距、圆角、阴影

| 项 | 规定 |
| --- | --- |
| 基础单位 | `4.dp`，档位 `4 / 8 / 12 / 16 / 24 / 32`，禁止 `13.dp` 类随意值 |
| 页面边距 | `16.dp`；引导页/空态可放宽到 `32.dp` |
| 圆角 | 卡片 `16.dp`，缩略图 `12.dp`，输入框 `12.dp`，按钮胶囊 |
| 阴影 | 卡片用**双层弱阴影**：`0 1dp 2dp rgba(0,0,0,0.04)` + `0 4dp 12dp rgba(0,0,0,0.06)`。禁止厚投影与拟物 |
| 触控目标 | 最小 `48dp × 48dp` |

## 5. 照片卡片（D11 定稿：正交滚动）

| 项 | 规定 |
| --- | --- |
| 版式 | **双列瀑布流，正交滚动**；卡片保留轻微旋转（±1.5°）与错位，制造手工档案感 |
| 比例 | 竖版为主，3:4 或 4:5，按原图比例裁切填充 |
| 裁切 | `ContentScale.Crop` 居中裁切，不拉伸、不模糊填充 |
| 元数据 | 卡片上最多显示 2 项（胶卷型号 + 日期），其余留给详情页 |
| 旋转 | **不参与命中区域计算**：旋转仅作用于绘制层，点击区域保持正交矩形，避免误触 |
| 禁止 | 左右横向轮播；自动漂移（降为 Spike 课题，见 D11 / X07） |

> 旋转只做视觉，不做布局——`LazyVerticalStaggeredGrid` 仍然可用。这是 D11 的关键取舍：拿到风格，不付自绘布局的代价。

## 6. 悬浮 Dock

| 项 | 规定 |
| --- | --- |
| 形态 | 胶囊，悬浮于内容之上，距底部安全区 `12.dp`，左右 `16.dp` |
| 材质 | `SurfaceWhite` @ 72% 不透明 + 背景模糊 `24.dp`（API 31+ 用 `RenderEffect`） |
| 降级 | API < 31 无模糊：不透明度提到 88%，加 `Hairline` 描边，视觉上仍成立 |
| 边缘高光 | 1dp 内描边 `#FFFFFF` @ 60% |
| 选中态 | 图标实心 + 文字 `Ink`；未选中 `InkTertiary` 线性图标 |
| 行为 | 不随内容滚动；系统手势区必须让位，不得被遮挡 |
| 可访问性 | 每个入口有 `contentDescription`；开"减少动态效果"时去掉位移过渡 |

模糊是性能敏感项：Dock 常驻可见，必须实测滚动帧率。若掉帧，降级方案是去掉模糊、改为 92% 不透明实心。

## 7. 图标

- 统一线性图标，`1.5dp` 描边，24dp 网格。
- 选中态可切实心，但同一屏内不得混用两套线宽。
- 所有功能性图标必须有无障碍描述。
- 优先 `VectorDrawable`，禁止引入位图图标。

## 8. 动效

| 项 | 规定 |
| --- | --- |
| 时长 | `200–300ms`，缓动 `FastOutSlowInEasing` |
| 允许动画的属性 | 位置、透明度、缩放 |
| 禁止 | 大面积颜色渐变、自动循环运动（除非用户显式开启） |
| 系统偏好 | 开启"减少动态效果"时，所有非必要动画时长归零 |
| 首屏 | 不做逐项延迟入场——翻阅素材时拖慢节奏 |

## 9. 待补充

以下不影响 M1，M2/M3 前需定：

- 胶卷卷次卡片的字段构成与视觉权重
- 影集封面在列表中的排布规则
- 作品集模板的具体版式
