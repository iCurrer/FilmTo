# AGENTS.md

给 AI 编程 Agent（WorkBuddy / Claude Code / Codex 等）在本仓库施工时的约束。

## 开工前必读

1. `README.md` — 环境与命令
2. `docs/ARCHITECTURE.md` — 分层与硬性规则 R1–R7（**最重要**）
3. `docs/CODING_STYLE.md` — 代码规范与提交前自检
4. `docs/DESIGN_BASELINE.md` — 改界面前必读
5. `docs/GIT_WORKFLOW.md` — 提交信息格式

## 当前项目状态

- 阶段：**M1 进行中**。
- **已实现**：`data/local`（13 表 + 5 DAO）· `data/media/PhotoImporter`（副本复制、SHA-256 摘要、EXIF 方向校正的缩略图）· `data/repository` 三个实现 · `domain`（模型/接口/三个 UseCase）· `feature/home` 首页六区块（标题区、统计条、**斜向摄影拼贴照片墙**、FAB、三入口 Dock、空/错/载入三态）· `feature/detail` 照片详情（四态 + 拍摄/胶卷/文件分组 + 横竖屏两套版式）· Photo Picker 导入链路 · `FilmtoApp.kt` 单槽路由（D21）。
- **照片墙是 D27：二维可拖动画布，不是列表、不是网格、也不是整体旋转。** 自定义 `Layout` + `pointerInput` 双向拖动，组按 2 列铺在约 2 屏宽的画布上，只组合视口 ±300dp 内的组。几何全在 `core/ui/layout/CollageCanvas.kt`（纯函数 + 14 条单测），组内落位在 `CollageGeometry.kt`（10 条单测）。三条铁律：① **尺寸必须先定旋转后包围盒宽，再反解卡片宽高**——反过来必然在某屏宽下压图；② **倾角只依赖 photoId、画幅取原图比例，组级参数才依赖组序号**——把组序号混进倾角，数据一变照片就开始「自己转」；③ **画布不循环复用照片**——档案场景里同一张出现两次会被当成重复导入，边界就该回弹。`LazyVerticalStaggeredGrid` 做不出斜向构图、`LazyColumn` 做不出任意方向，都不要改回去。
- **照片不裁切是 D26：别再引入比例吸附或 `ContentScale.Crop`。** 卡片比例由原图反解，图片用 `Fit`。要把画幅"凑整齐"就得裁掉画面，等于把胶片档案的原始信息当噪音。真觉得长条打断节奏，只能收 `MAX_RAW_ASPECT`（有留白代价），不能改 `Crop`。
- **EXIF 不作为拍摄时间（D23）**：Filmto 处理扫描件，扫描仪 EXIF 时间是扫描日期，写进 `shotAt` 会把老照片排到最前面。拍摄时间只能来自胶卷+帧或用户手填。
- **未实现**（不要假装存在）：胶卷页、更多页、导入进度与取消、详情页的编辑入口、删除、Dock 模糊的真机帧率验证。
- 首页视觉以 `DESIGN_BASELINE §5 / §10` 为准；`docs/reference/design/home-v1-preview.jpg` 是**参考图，不是规格**（图上标题「胶片档案」已作废，卡片出界已作废）。
- 新增页面的接入方式：feature 四件套 → 用例进 `AppContainer` → 在 `FilmtoApp.kt` 挂载。禁止在页面内部自行导航。

## 硬性约束

| 禁止 | 说明 |
| --- | --- |
| 修改 `gradle/libs.versions.toml` 的版本号 | 当前组合已验证（Debug/Release/Lint 全绿），升级须走 `ARCHITECTURE.md §7` 流程并获得用户同意 |
| 升级 `compileSdk` / `targetSdk` / `minSdk` | 同上，属架构决策 |
| 引入新依赖 | 必须先在回复中说明「解决什么问题、有无替代方案」，得到确认后才写入 toml |
| 新建 Activity | 默认单 Activity；确有必要须说明理由 |
| 在 Screen 内直接访问 MediaStore / Room / DataStore | 违反 R5 |
| 硬编码中文文案、颜色值、随意尺寸 | 违反 `CODING_STYLE.md §4` |
| 使用 `!!`、`GlobalScope`、`runBlocking` | 违反 `CODING_STYLE.md §3` |
| 提交 `local.properties`、`build/`、签名文件 | 已在 `.gitignore` 排除，不要强行 `git add -f` |
| 执行 `git push`、打 tag、改远端 | 未经用户明确要求不做 |
| 安装/卸载本机软件、改系统或 IDE 配置 | 未经用户明确许可不做 |

## 新增一个 feature 的标准步骤

以 `feature:roll`（胶卷卷次）为例：

1. `domain/model/Roll.kt` — 不可变数据类，无 Android 注解。
2. `domain/repository/RollRepository.kt` — 只有接口，定义返回 `Flow` / `suspend`。
3. `data/repository/OfflineRollRepository.kt` — 实现接口，IO 在 `Dispatchers.IO`，异常转日志 + 降级。
4. `core/di/AppContainer.kt` — `val rollRepository: RollRepository by lazy { ... }`。
5. `feature/roll/RollUiState.kt` / `RollEvent.kt` / `RollViewModel.kt` / `RollScreen.kt` — 四件套，命名不得变化。
6. `FilmtoApp.kt` — 在这里接入页面，不在页面内部导航。
7. `app/src/test/` — 为新增 UseCase 补单测。
8. 校验：`./gradlew assembleDebug lintDebug testDebugUnitTest`。
9. 提交：`feat(roll): 胶卷卷次列表`。

## 交付前自检

- [ ] `assembleDebug` 通过且无新增 warning
- [ ] `lintDebug` 无新增 error / warning
- [ ] 新代码符合 R1–R7
- [ ] 未引入未经确认的依赖、权限、Activity
- [ ] 文档与实际代码一致（改了架构相关的东西要同步 `docs/`）
- [ ] 提交信息符合 `type(scope): 描述`

## 环境备忘（本机）

| 项 | 值 |
| --- | --- |
| SDK 路径 | `D:\software\Android\Sdk`（写入 `local.properties`，勿提交） |
| JDK | Android Studio 内置 JBR 21：`D:\software\Android\Android Studio\jbr` |
| 未设置 `JAVA_HOME` 时 | `export JAVA_HOME="D:\software\Android\Android Studio\jbr"` |
| 构建产物 | `app/build/outputs/apk/debug/app-debug.apk` |
| Gradle 镜像 | 腾讯云（wrapper 已配置），依赖优先走阿里云 |
