# Git 工作流

## 1. 分支模型

单人开发阶段采用**短命分支 + 线性主干**（Trunk-based 轻量版）：

```
main ──●──●──────────●──●────────►   始终保持可编译、可运行
         \          /
          ●──●──●──●                  功能分支，生命周期 ≤ 3 天
```

| 分支 | 命名 | 规则 |
| --- | --- | --- |
| `main` | — | 唯一长期分支。**任何提交前必须通过 assembleDebug** |
| 功能 | `feat/<简短描述>` | 从 main 切出，完成后合并回 main，合并即删除 |
| 修复 | `fix/<简短描述>` | 同上 |
| 实验 | `spike/<描述>` | 允许不可编译，但**禁止合并**，结论以文档形式带回 main |

- 不用 `develop`、`release` 分支，单人项目没有并行发布需求。
- 允许在 main 上直接提交文档、注释、单行修复；涉及逻辑改动一律走分支。
- 合并方式：`git merge --no-ff`（保留功能边界）或 rebase 保持线性，二选一后**不得混用**。当前约定：**rebase**。

## 2. 提交信息规范

格式（Conventional Commits）：

```
<type>(<scope>): <简短描述，中文，不超过 50 字>

<可选正文：为什么这么做、取舍是什么>

<可选脚注：BREAKING CHANGE / 关联 issue>
```

| type | 用途 |
| --- | --- |
| `feat` | 新增功能 |
| `fix` | 缺陷修复 |
| `refactor` | 不改变行为的结构调整 |
| `perf` | 性能优化 |
| `build` | 构建脚本、依赖版本 |
| `docs` | 文档 |
| `test` | 测试 |
| `style` | 格式、空白（不影响逻辑） |
| `chore` | 杂项（配置、忽略文件） |

scope 取值：`gallery`、`roll`、`data`、`ui`、`di`、`theme`、`build`、`docs`。

示例：

```
feat(gallery): 支持按胶卷卷次分组浏览

以 135 卷为默认分组单位，分组结果缓存在 Room，
避免每次进页面重新扫描 MediaStore。

build: 锁定 AGP 9.2.0 + Kotlin 2.3.21 组合
fix(ui): 修复深色背景下空态文字对比度不足
```

禁止的提交信息：`update`、`修改`、`fix bug`、`提交`、`asdf`。

## 3. 提交粒度

- 一个提交只做一件事；「顺手改的格式」单独提 `style:` 提交。
- 禁止把 `build/` 产物、`local.properties`、签名文件提交入库。
- 提交前执行 `git status` 确认无无关文件；提交后执行 `git show --stat` 自查。

## 4. 版本号

采用语义化版本 `MAJOR.MINOR.PATCH`，`versionCode` 单调递增。

| 阶段 | 规则 |
| --- | --- |
| `0.x.y` | 未发布稳定版：功能增加提 `MINOR`，修复提 `PATCH`，允许破坏性变更 |
| `1.0.0` 起 | 对外发布后严格遵守 SemVer 破坏性变更规则 |

- `versionCode` 与 `versionName` 只改 `app/build.gradle.kts` 的 `defaultConfig`。
- 每个对外可见的里程碑打 tag：`git tag -a v0.1.0 -m "开发基线"`。

## 5. 打 tag 与发布前检查

```bash
./gradlew clean assembleDebug assembleRelease lintDebug testDebugUnitTest
git tag -a v0.1.0 -m "V0.1.0 开发基线：工程骨架与架构契约"
git push origin main --tags
```

发布前必须确认：`assembleRelease` 通过（含 R8）、Lint 无 error、版本号已递增、`docs/` 与实际代码一致。
