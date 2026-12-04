# Filmto

面向胶卷摄影爱好者的素材图库管理应用（Android）。

当前阶段：**M1 已闭合，M2 进行中**。首页六区块（**双模式照片墙**：普通模式两列瀑布流 / 无界模式四向无限画布）、13 张表的 Room 数据层、Photo Picker 导入链路（复制副本 + 缩略图 + SHA-256 去重）、照片详情页、**删除档案（默认保留原图）**、**档案编辑（标题 / 备注 / 拍摄日期 / 冲洗日期 / 拍摄地点 / 所属胶卷 / 帧号七个字段）**、**胶卷列表与新建胶卷（建卷时一次生成整卷的帧）**、**设置页（布局模式）**、**Dock 双层玻璃 + 顶栏渐变玻璃** 已跑通，构建、Lint 与 82 条单测全绿，视觉观感经真机手动确认。尚未实现：胶卷详情页、记帧与曝光参数、设备库、库存、影集、批量删除、更多页、导入进度与取消、量化帧率基准（观感已验证，无帧率数据）。

---

## 1. 环境要求

| 项 | 版本 | 说明 |
| --- | --- | --- |
| JDK | 21 | 直接用 Android Studio 内置 JBR，无需单独安装 |
| Android Studio | 2026.1.2 或更高 | 需支持 AGP 9.x |
| Android SDK Platform | API 37（已装 `android-37.0`） | `compileSdk` 强制要求 |
| Android SDK Build-Tools | 36.0.0 及以上 | |
| Gradle | 9.5.0 | 由 wrapper 自动管理，镜像为腾讯云 |
| 最低运行版本 | Android 8.0（API 26） | |

> `local.properties` 中的 `sdk.dir` 与本机绑定，已被 .gitignore 排除。新机器克隆后由 Android Studio 自动生成，或手动填写 SDK 路径。

## 2. 构建与运行

```bash
# 编译 Debug APK
./gradlew assembleDebug

# 安装到已连接设备
./gradlew installDebug

# 编译 Release（R8 混淆 + 资源压缩，当前使用 debug 签名）
./gradlew assembleRelease

# 静态检查与单元测试
./gradlew lintDebug testDebugUnitTest
```

Windows + Git Bash 环境下若提示找不到 `java`，先指定内置 JDK：

```bash
export JAVA_HOME="D:\software\Android\Android Studio\jbr"
```

编译产物：`app/build/outputs/apk/debug/app-debug.apk`

## 3. 目录结构

```
Filmto/
├── app/
│   ├── schemas/                      # Room 导出的表结构，迁移校验用（勿删、勿覆盖历史版本）
│   └── src/main/java/com/filmto/app/
│       ├── FilmtoApplication.kt      # 入口，仅装配依赖容器
│       ├── MainActivity.kt           # 唯一 Activity
│       ├── FilmtoApp.kt              # 根 Composable：取容器、消费副作用、路由表所在地
│       ├── core/
│       │   ├── di/                   # 手动依赖容器（唯一装配点）
│       │   ├── time/                 # 日历日期时区换算（纯函数 + 单测）
│       │   └── ui/
│       │       ├── component/        # 通用状态组件与顶栏（跨 feature 复用）
│       │       ├── glass/            # Dock / 顶栏的 Haze 玻璃样式
│       │       ├── layout/           # 照片墙几何（纯函数 + 单测）
│       │       └── theme/            # 颜色、字体、主题
│       ├── data/
│       │   ├── local/                # Room：entity / dao / 查询投影 / 数据库
│       │   ├── media/                # PhotoImporter：副本复制、摘要、缩略图
│       │   └── repository/           # domain 接口的实现
│       ├── domain/
│       │   ├── model/                # 不可变领域模型与枚举（无 Android 依赖）
│       │   ├── repository/           # 只有接口
│       │   └── usecase/              # ObserveHomeFeed / ImportPhotos / ObservePhotoDetail / DeletePhoto / UpdatePhotoProfile / CreateFilmRoll / ObserveFilmRolls
│       ├── feature/home/             # 首页四件套 + component/（卡片、统计条、Dock）
│       ├── feature/detail/           # 照片详情：四态 + 拍摄/胶卷/文件分组 + 删除
│       ├── feature/edit/             # 档案编辑：七个字段 + 日期/胶卷/帧号选择 + 脏值确认
│       └── feature/film/             # 胶卷列表与新建胶卷
├── docs/                             # 架构、代码规范、Git 流程、视觉基线
│   └── reference/                    # 原始策划书与设计稿原件（不是规格）
├── gradle/libs.versions.toml          # 唯一的依赖版本来源
└── AGENTS.md                          # AI 协作施工约束
```

## 4. 文档索引

| 文档 | 内容 | 什么时候必须读 |
| --- | --- | --- |
| [docs/PRD.md](docs/PRD.md) | 需求基线：范围边界、信息架构、8 个功能模块的验收判据、MVP 边界 | 动手写任何业务代码前 |
| [docs/DATA_MODEL.md](docs/DATA_MODEL.md) | 实体关系、字段定义、索引约束、状态机、迁移约定 | 写 Room 实体 / DAO 前 |
| [docs/DECISIONS.md](docs/DECISIONS.md) | 决策登记（已定 / 待确认 / 已否决） | 每阶段开工前 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 分层职责、依赖方向、数据流、DI、测试分层 | 新增任何功能前 |
| [docs/CODING_STYLE.md](docs/CODING_STYLE.md) | Kotlin / Compose / 命名 / 注释规范 | 提交代码前 |
| [docs/GIT_WORKFLOW.md](docs/GIT_WORKFLOW.md) | 分支模型、提交信息、版本号 | 每次提交前 |
| [docs/DESIGN_BASELINE.md](docs/DESIGN_BASELINE.md) | 配色、排版、间距、首页结构、卡片规格、对比度实测 | 改界面时 |
| [docs/UI_REVIEW.md](docs/UI_REVIEW.md) | 首页 UI 审查记录：P0/P1/P2 问题单、修法与对比度计算 | 改界面前先看有没有已登记的问题 |
| [docs/reference/design/](docs/reference/design/) | 设计稿原件（首页 V1 预览） | 需要对照视觉时 |
| [AGENTS.md](AGENTS.md) | AI 编程 Agent 的硬性施工约束 | 使用 AI 辅助开发时 |

## 5. 已知取舍

| 决策 | 取舍 | 触发复审的条件 |
| --- | --- | --- |
| 单 Activity + Compose | 无 Fragment 生命周期负担，但必须集中在 composable 层管理返回栈 | 页面超过 5 个时引入 navigation-compose |
| 单模块 | 编译快、心智负担低；缺少模块级编译隔离 | 出现 3 人以上并行开发，或构建时间超过 2 分钟 |
| 手动依赖容器 | 零注解处理器、依赖关系可审计；大型项目样板代码会增多 | 依赖数量超过 40 个或出现多入口作用域 |
| 浅色极简主题 | 按 D10 重写后已实施：白墙 + 黑白 UI，照片是唯一彩色来源 | 产品要求跟随系统深浅色时 |
| 三入口底部导航 | D17 定：影集等低频入口收进「更多」，Dock 更干净 | 影集使用频率接近胶卷时 |
| 照片墙双模式（D29 / D32 / D33） | 普通模式 = 两列 `LazyVerticalStaggeredGrid`（不旋转、可穷尽）；无界模式 = 自定义 `Layout` + `pointerInput` 四向拖动，8 列横向循环 × 每列 16 单元竖向循环。**每单元只有 1 张照片**，横向抖 ±12dp、纵向间距抖 14–30dp、低频斜向坡 ±60dp，相邻允许压边 6–12dp。世界种子冷启动随机、位置跨页面保留（`rememberWorldCanvasState`）。斜向感不够只调 `SLOPE_AMPLITUDE_DP`；竖轨感回来先查 `CELL_DRIFT_DP`；**拖动卡先查实例 key 和量化分层**（D33），这两处是掉帧根因；再降 `OVERSCAN_DP` |
| Dock 玻璃（Haze，D19/D24/D34） | **两层 glass**：Dock 本体 `GlassStyle.regular` + 白霜 86%（对比度倒推），选中指示器 `GlassStyle.clear` + 白霜 62%。胶囊可拖动、按下 1.04 / 长按 1.08 / 拖动 1.10，松手吸附最近格。边缘高光交给 glass 的 rim，不再手绘描边 | 拖动卡：先看 §6.4 四级降级（关 specular 已默认生效）；玻璃看着假：先关折射 `refractionStrength(0f)`，别急着退回 blur |
| 导入单次上限 30 张 | 尚无进度条与取消，大批量会让人以为卡死 | 做进度与取消后放开 |
| 不解析 EXIF 拍摄时间（D23） | 扫描件的 EXIF 时间是**扫描日期**，落成拍摄时间会把老照片排到最前；拍摄时间只来自胶卷+帧或手填 | 需要"导入时按 EXIF 提示日期"时，只做提示不落库 |
| 锁定依赖版本 | 保证可复现构建；不追最新 | 见 ARCHITECTURE.md §7 升级流程 |
