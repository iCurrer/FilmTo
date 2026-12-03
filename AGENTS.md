# AGENTS.md

给 AI 编程 Agent（WorkBuddy / Claude Code / Codex 等）在本仓库施工时的约束。

## 开工前必读

1. `README.md` — 环境与命令
2. `docs/ARCHITECTURE.md` — 分层与硬性规则 R1–R7（**最重要**）
3. `docs/CODING_STYLE.md` — 代码规范与提交前自检
4. `docs/DESIGN_BASELINE.md` — 改界面前必读
5. `docs/GIT_WORKFLOW.md` — 提交信息格式

## 当前项目状态

- 阶段：**V0.1.0 开发基线**，工程骨架可用，业务功能未接入。
- **需求已定稿**：`docs/PRD.md`（需求基线）+ `docs/DATA_MODEL.md`（实体与字段）+ `docs/DECISIONS.md`（决策登记）。
- `domain/`、`data/` 目录仍为空，等待 M1 开工。
- **开工前置**：`DECISIONS.md` 的 D09–D12 四项（产品名、视觉基线、瀑布流形态、图片存储）未确认前，不要写业务代码，也不要改主题配色。
- 视觉方向已由 PRD 确定：**管理页浅色极简 + 编辑器深色**。当前代码里的深色琥珀主题是基线期临时假设，`D10` 确认后会被重写，不要在此基础上继续堆 UI。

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
