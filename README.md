# Filmto

**面向胶卷摄影爱好者的本地优先数字档案应用。**

把散落的扫描照片、胶卷、相机、拍摄参数与冲洗记录，组织成「每张照片都能追溯到它所属那一卷」的可检索档案。

![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26-blue)
![Unit Tests](https://img.shields.io/badge/unit%20tests-358%20passing-success)
![Lint](https://img.shields.io/badge/lint-0%20error-success)
![Stage](https://img.shields.io/badge/stage-M1%20done%20%C2%B7%20M2%20in%20progress-orange)

<img src="docs/screenshots/home-2026-12-04.jpg" width="300" alt="Filmto 首页">

<sub>首页实机截图（2026-12-04）：标题区 · 三项统计 · 无界模式照片墙 · 导入 FAB · 三级玻璃 Dock</sub>

---

## 为什么是「本地优先」

胶片摄影的工作流天然离线：拍完、送洗、取回扫描件、归档。这条链路里没有一个环节需要账号，也没有一个环节需要上传。所以 Filmto 的四条隐私红线**不可协商**：

- 不强制登录，没有账号体系
- 不自动上传，没有云端
- 不后台定位
- **不读取整个相册**——只用 Android Photo Picker 主动选取

所有档案、缩略图、原始副本都留在应用私有目录（`filesDir/media/`），卸载即消失。这是刻意的取舍，不是功能缺失。

## 判断标准

一条功能该不该做，只问一句：**它是否让「照片 → 胶卷 → 设备 / 时间 / 参数」的追溯链更完整？**

不服务于这条链的功能不进 MVP。社交、社区、点赞、在线模板市场，都在明确不做的范围内。

---

## 功能状态

### 已交付

| 模块 | 说明 |
| --- | --- |
| **照片导入** | Photo Picker 多选，单次上限 30 张；流式复制同时算 SHA-256 去重；原始文件不动；720px 缩略图含 EXIF 方向校正 |
| **照片墙（双模式）** | 普通模式＝两列瀑布流，每张只出现一次；无界模式＝四向无限画布，8 列 × 16 单元循环、两轴惯性、冷启动随机分布、位置跨页面保留 |
| **照片详情** | 六表 LEFT JOIN 一次取全，拍摄 / 胶卷 / 文件分组；空字段与空分组整组省略，不出现 `--` 占位；底部同卷帧条，点按或左右滑翻同一卷（D61） |
| **档案编辑** | 7 个字段：标题 / 备注 / 拍摄日期 / 冲洗日期 / 拍摄地点 / 所属胶卷 / 帧号；脏值离开前确认 |
| **删除档案** | 两段确认；**默认保留原始图片副本**，显式勾选才删；同帧主版本删除后自动补位 |
| **胶卷列表** | 四桶状态筛选（全部 / 拍摄中 / 冲洗中 / 已冲洗）+ 封面卡片 |
| **新建胶卷** | 选型号驱动：型号选择器（预置 12 款 + 自定义）/ 相机选择 / 张数步进器 / 整卷帧记录一次生成 |
| **胶卷详情** | 3 列帧网格，头部跨列，整页只滚一次；空帧可挂照片、有图帧可进详情；支持五态状态流转（送洗 / 取回） |
| **搜索** | 关键词搜索；空关键词不发查询，多词在内存收紧（D49） |
| **设备库** | 设备列表与编辑；只能归档、不能物理删除（D51） |
| **更多 / 库存** | 设备、库存入口；最简库存与导入后批量归卷（D55/D56/D57） |
| **影集入口** | 一级 tab 与空态页，尚未接数据（D60） |
| **设置** | 布局模式切换（普通 / 无界），DataStore 持久化 |
| **视觉系统** | 浅色极简；Haze 双层玻璃 Dock（可拖动选中胶囊）；顶栏渐变玻璃浮层 |

### 待开发

| 优先级 | 模块 | 卡点 / 说明 |
| --- | --- | --- |
| P1 | 记帧与曝光参数 | 帧记录已生成，尚不能写入光圈 / 快门 / 补偿 |
| P1 | 导入进度与取消 | 做完才放开 30 张上限 |
| P2 | 影集 | 一级入口与空态已就位，建 / 读 / 改与多归属排序未做（D60） |
| P2 | 库存扣减规则 | 最简库存与流水已有；批次扣减策略仍按 D14 待定 |
| P2 | 相机与照片的关联入口 | `photo_records.cameraId` 有列，档案编辑页尚未开放 |
| P2 | 批量删除 | 当前只能逐张删 |
| P3 | 作品集导出 | PDF / JPG，2–3 套模板，后台任务带进度与重试 |
| P3 | 负片编辑工作台 | 非破坏编辑：负片反相、去色罩、调色、裁切、版本保存 |
| P3 | HDR 观片台 | 先做设备能力矩阵，不支持机型明确回退 SDR |
| P3 | 性能量化基准 | 首屏缩略图时间、滚动帧率，目前只有真机观感结论 |

---

## 技术栈

| 项 | 版本 / 选型 | 说明 |
| --- | --- | --- |
| 语言 | Kotlin 2.3.21 | |
| UI | Jetpack Compose | 单 Activity，无 Fragment |
| 构建 | AGP 9.2.0 / Gradle 9.5.0 / JDK 21 | 直接用 Android Studio 内置 JBR |
| SDK | `compileSdk 37` / `targetSdk 36` / `minSdk 26` | Compose BOM 2026.04 起强制 37 |
| 持久化 | Room（13 表 · schema 导出 · `version = 2`） | 禁破坏性迁移 |
| 偏好 | DataStore | 布局模式等轻量设置 |
| 玻璃 | Haze 2.2.0 + haze-glass | Dock 双层 glass、顶栏渐变模糊 |
| DI | 手动容器 `AppContainer` | 零注解处理器，依赖关系可审计 |
| 导航 | `rememberSaveable` 单槽 + shell 级 Dock | 未引入 navigation-compose，见下文取舍 |

## 架构

单模块三层，依赖方向单向向下，domain 层不依赖 Android。

```
┌──────────────────────────────────────────────┐
│ feature/   home · detail · edit · film · search · more · device · album │  Compose + ViewModel
│            core/ui · navigation                   │  UiState / Event / Effect
└───────────────────────┬──────────────────────┘
                        │ 只调 UseCase，不碰 DAO
┌───────────────────────▼──────────────────────┐
│ domain/    model · repository(接口) · usecase  │  纯 Kotlin，无 Android 依赖
└───────────────────────┬──────────────────────┘
                        │ 接口实现
┌───────────────────────▼──────────────────────┐
│ data/      repository · local(Room) · media    │  Offline* 实现 + PhotoImporter
└──────────────────────────────────────────────┘
```

**MVI 四件套命名固定**：`XxxUiState` / `XxxEvent` / `XxxViewModel` / `XxxScreen`。

```
Filmto/
├── app/
│   ├── schemas/                      # Room 导出的表结构，迁移校验用（勿删、勿覆盖历史版本）
│   └── src/main/java/com/filmto/app/
│       ├── core/
│       │   ├── di/                   # 手动依赖容器（唯一装配点）
│       │   ├── time/                 # 日历日期时区换算（纯函数 + 单测）
│       │   └── ui/{component,film,glass,layout,navigation,theme}
│       ├── data/{local,media,repository}
│       ├── domain/{model,repository,usecase}
│       └── feature/{home,detail,edit,film,search,more,device,album,settings}
├── docs/                             # 需求 / 数据模型 / 决策 / 视觉基线
│   ├── screenshots/                  # 真机截图
│   └── reference/                    # 原始策划书与设计稿原件（不是规格）
├── gradle/libs.versions.toml         # 唯一依赖版本来源
└── AGENTS.md                         # AI 协作的硬性施工约束
```

## 构建与运行

```bash
# 编译 Debug APK
./gradlew assembleDebug

# 安装到已连接设备
./gradlew installDebug

# Release（R8 混淆 + 资源压缩，当前使用 debug 签名）
./gradlew assembleRelease

# 静态检查 + 单元测试（358 条）
./gradlew lintDebug testDebugUnitTest
```

Windows + Git Bash 下若提示找不到 `java`：

```bash
export JAVA_HOME="D:\software\Android\Android Studio\jbr"
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

## 工程质量

| 项 | 现状 |
| --- | --- |
| 单元测试 | 358 条（纯 JVM 为主，D52 起含 Robolectric 绘制回归） |
| Lint | 0 error（warning 为依赖版本与未用资源提示） |
| 数据库 | `version = 2`，`Migration(1, 2)` 手写；`fallbackToDestructiveMigration()` 永久禁用 |
| 验证口径 | 编译 + 单测 + lint 全绿为基线；**视觉与帧率以真机为准**，未实测的一律标注「真机未验证」 |

## 文档导航

| 文档 | 内容 | 什么时候读 |
| --- | --- | --- |
| [docs/PRD.md](docs/PRD.md) | 需求基线：范围边界、信息架构、8 个功能模块的验收判据、MVP 边界 | 动手写任何业务代码前 |
| [docs/DATA_MODEL.md](docs/DATA_MODEL.md) | 实体关系、字段定义、索引约束、状态机、迁移约定 | 写 Room 实体 / DAO 前 |
| [docs/DECISIONS.md](docs/DECISIONS.md) | 决策登记与修订链（已定 / 待确认 / 已否决） | 每阶段开工前 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 分层职责、依赖方向、数据流、DI、测试分层 | 新增任何功能前 |
| [docs/DESIGN_BASELINE.md](docs/DESIGN_BASELINE.md) | 配色、排版、间距、首页结构、卡片规格、对比度实测 | 改界面时 |
| [docs/CODING_STYLE.md](docs/CODING_STYLE.md) | Kotlin / Compose / 命名 / 注释规范 | 提交代码前 |
| [docs/GIT_WORKFLOW.md](docs/GIT_WORKFLOW.md) | 分支模型、提交信息、版本号 | 每次提交前 |
| [docs/UI_REVIEW.md](docs/UI_REVIEW.md) | 首页 UI 审查记录：P0/P1/P2 问题单与对比度计算 | 改界面前先查已登记问题 |
| [AGENTS.md](AGENTS.md) | AI 编程 Agent 的硬性施工约束 | 使用 AI 辅助开发时 |

## 已知取舍

| 决策 | 取舍 | 复审触发条件 |
| --- | --- | --- |
| 单 Activity + Compose | 无 Fragment 生命周期负担，但返回栈必须集中在 composable 层管理 | 页面超过 5 个时引入 navigation-compose |
| 单模块 | 编译快、心智负担低；缺少模块级编译隔离 | 3 人以上并行开发，或构建时间超 2 分钟 |
| 手动依赖容器 | 零注解处理器、依赖可审计；样板代码随规模增长 | 依赖超过 40 个或出现多入口作用域 |
| 不用 Room 外键 | 级联删除在档案类应用里等于无声丢数据，参照完整性交给仓储事务 | 出现无法用事务表达的清理逻辑 |
| 不解析 EXIF 拍摄时间 | 扫描件的 EXIF 是**扫描日期**，落库会把老照片排到最前；拍摄时间只来自「胶卷 + 帧」或手填 | 需要「导入时按 EXIF 提示日期」时，只提示不落库 |
| 导入单次 30 张 | 尚无进度与取消，大批量会让人以为卡死 | 做进度与取消后放开 |
| 无界画布接受重复 | 照片不足时用多轮置换铺满世界，倾角掺槽位号避免同图同姿态；普通模式仍是「每张只出现一次」 | 照片量普遍超过 200 张时重新评估 |

## 里程碑

| 里程碑 | 目标 | 状态 |
| --- | --- | --- |
| M0 设计冻结 | 关键字段与交互无重大歧义 | ✅ |
| M1 档案基础 | 导入可浏览 · 元数据可编辑 · 重启数据仍在 | ✅ |
| M2 胶卷闭环 | 照片可追溯到胶卷 / 设备，库存变动可追溯 | 🚧 进行中 |
| M3 作品输出 | 生成的 PDF / JPG 可打开、顺序正确 | ⬜ |
| M4 编辑器 | 原图不变、可撤销重做、输出可复现 | ⬜ |
| M5 HDR | 支持机型真 HDR，不支持机型明确回退 | ⬜ |

---

<sub>个人独立开发，代码与文档同步演进。文档里每条结论都标注了是「实测」还是「推定」——没有真机数据的地方不会写成已验证。</sub>
