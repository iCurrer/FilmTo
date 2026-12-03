# Filmto

面向胶卷摄影爱好者的素材图库管理应用（Android）。

当前阶段：**M1 开工前**。工程骨架、构建脚本、分层规则已建立；需求已沉淀为 `docs/PRD.md`，数据模型与决策清单同步产出；首页视觉稿已归档并提炼为规格。**M1 无阻塞决策**，可直接开始按 `docs/DATA_MODEL.md` 建 Room 实体与导入链路。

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
│   └── src/main/java/com/filmto/app/
│       ├── FilmtoApplication.kt      # 入口，仅装配依赖容器
│       ├── MainActivity.kt           # 唯一 Activity
│       ├── FilmtoApp.kt              # 根 Composable / 路由表所在地
│       ├── core/                     # 跨 feature 的公共基础设施
│       │   ├── di/                   # 手动依赖容器
│       │   └── ui/theme/             # 颜色、字体、主题
│       ├── data/                     # 数据层（待业务接入后填充）
│       ├── domain/                   # 领域层（待业务接入后填充）
│       └── feature/                  # 按功能垂直切分
│           └── gallery/              # 图库页：UiState / Event / ViewModel / Screen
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
| [docs/DESIGN_BASELINE.md](docs/DESIGN_BASELINE.md) | 配色、排版、间距、首页结构、卡片规格 | 改界面时 |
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
| 首页正交双列 + 绘制层旋转 | 拿到倾斜档案观感，不付自绘布局代价 | 斜向滚动 Spike 通过后（D11） |
| 锁定依赖版本 | 保证可复现构建；不追最新 | 见 ARCHITECTURE.md §7 升级流程 |
