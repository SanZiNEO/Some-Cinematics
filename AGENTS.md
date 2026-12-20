# AGENTS.md

本文件面向在 **Some Cinematics（SC）** 仓库中工作的 AI 编码代理与协作者，提供项目定位、架构约束、常用命令和协作约定。目录地图、分层数据流与术语表见 [`docs/PROJECT_MAP.md`](docs/PROJECT_MAP.md)；面向玩家的说明见 [`README_CN.md`](README_CN.md) / [`README.md`](README.md)。

## 先读什么

1. 本文档与 [`docs/PROJECT_MAP.md`](docs/PROJECT_MAP.md)。
2. 与任务相关的现行源码。**代码是行为事实的最终依据**；文档滞后或与代码冲突时以代码为准，并在改动中同步修正文档。
3. [`targets.json`](targets.json)（目标矩阵）、根 [`gradle.properties`](gradle.properties)（版本号、模组元信息与 IC 版本门槛）和 [`gradle/target.gradle`](gradle/target.gradle)（target 如何挂接共享源码）。

## 项目概览

- **Some Cinematics（SC）** 是依赖 **ImmersiveCinematics（IC）** 的 Minecraft 模组：在新建世界、初次抵达维度、安全闲置、死亡与重生、传送等时刻，根据玩家周围的地形、建筑、注册结构、实体与生物群系自动取景、编排并播放过场动画；也提供手动拍摄、作品库回放/复刻/换种子、收藏与导出。
- SC 负责**找景、选景、运镜编排、回放与收藏**，IC 负责脚本执行、相机渲染、音频与后期。SC 把候选机位编排成 IC 的 JSON 脚本（`IcScriptWriter`），再通过 IC 的公开 API 与少量 mixin 接入播放和相机校正。
- 仓库采用单主干 `main` 的多加载器结构：`api/` 与 `core/` 是零 MC 依赖的纯 Java 层；`runtimes/<runtime>/` 是按 MC 代际隔离的共享适配层；`targets/<loader>-<mc>/` 是各自独立的 Gradle 目标工程。当前启用哪些目标以 `targets.json` 为准，新增版本或加载器时新增 runtime/target，不按 MC 版本开长期分支。
- 维护者负责架构、交互与行为契约；编码代理与贡献者在既有契约内实现、验证并同步文档。

## 架构约束（不可破坏）

- **依赖方向**：`api/` → `core/` → `runtimes/<runtime>/` → `targets/<loader>-<mc>/`；上层不得反向依赖。
- **纯 Java 层**：
  - `api/` 与 `core/` 保持零 Minecraft/加载器依赖：禁止引入 Minecraft、Forge、Fabric、NeoForge、Mixin、LWJGL、JOML 等依赖。
  - `core/` 只依赖 `:api` 与 Gson；`api/` 只放纯 Java 契约与枚举（如 `CaptureMode`）。
  - 对 MC、加载器与 IC 的耦合只放在 runtime 的适配代码（如 `client/`、`world/`、`server/`、`camera/`、`integration/ic/`、`mixin/`）和 target 之中。
- **Target 挂接共享源码**：
  - 每个 target 是独立 Gradle 工程，通过 `gradle/target.gradle` 的 `sourceSets` 直接挂接 `api/src/main/java`、`core/src/main/java`、`runtimes/<target.runtime>/src/main/java` 与 `runtimes/<target.runtime>/src/main/resources`；不要使用 `includeBuild`，不要把共享源码复制进 target。
  - `gradle/target.gradle` 以 `targets.json` 中键名等于 target 目录名的条目解析 loader、mc、jdk、runtime；为 target 配置 `archivesName`、Java toolchain、资源占位符替换与依赖仓库。各 target 的 `gradle.properties` 只放该 target 专属属性（加载器/依赖版本与 `ic_release`）。
- **单一事实源**：
  - 目标矩阵在 `targets.json`；新增、启用或停用目标只改这里。
  - 版本号与模组共享元信息（`version`、`group`、`mod_id`、`mod_name`、`mod_display_name`、`mod_author`、`license`、`description`、`ic_version`）在根 `gradle.properties`。
  - target 的 `META-INF/mods.toml`、`fabric.mod.json`、`pack.mcmeta` 中的版本与元信息由 `gradle/target.gradle` 的 `processResources` 注入，不要在资源里硬编码。
  - `ic_version` 是生成到模组依赖声明中的 IC 最低版本；各 target 的 `ic_release` 是该 target 编译/链接所用的 Modrinth IC 发行标识，两者需要一起维护。
- **IC 集成契约**：
  - SC 产出的 IC 脚本必须符合 IC 的脚本格式；`IcScriptWriter.write` 是唯一生成入口。脚本顶层只写 `meta`、`timeline`，以及有路径时的 `paths`；`meta` 含 `id`、`name`、`listener: camera`、`play_mode: interruptible`、`interruptible: true`、`skippable: false`、`hold_at_end`（死亡演出为 `true`）、`block_keyboard`/`block_mouse`、`block_mob_ai`、`pause_when_game_paused` 与 `screen_layers`。`timeline.tracks` 包含 `CAMERA` 轨道（每镜头一个 clip，按 `Shot.Rig` 写 `position_mode`/`position_origin`/`look_at` 等对象与 `paths` 绑定）、可选的 `LETTERBOX`、可选的 `OVERLAY` 字幕，以及死亡演出的 `MOD_EVENT` 轨道（事件 `some_cinematics:show_death_screen`，clip id `sc_death_menu`）。
  - `IcCurves.bind` 通过 IC 的 `PathCollectionParser`/`PathEvaluator` 把 `Shot.Rig` 的 IC 路径几何/时序绑定成可采样曲线；不要另造一套与 IC 不兼容的路径表示。
  - 播放经 `IcPlaybackBridge`（`PlaybackApi.playJson`、`PlaybackObserver`）与 `IcLocalPlayback` 的 scriptId/instanceId 精确配对；`IcCameraModifier` 注册到 `ImmersiveCinematicsApi.registerCameraModifier`，只写 `CameraChannels.POSITION | YAW | PITCH`。改动这些入口、`mixin/ic/*`（挂接 IC 的 `CameraManager`、`PlaybackLedger`、`ServerPlaybackReceiptObserver`、`CameraCenterReporter`）、`mixin/scene/*`、`mixin/input/*` 或 `some_cinematics.mixins.json` 前，先核对该 IC 版本的实际 API 与 mixin 目标。
- **确定性**：自动取景由 `CaptureRequest` 的摄影种子（`CaptureIntent.seed`）与 `SplittableRandom` 驱动；同一请求、种子与地形应产生一致的镜头编排。不要引入未播种随机数，也不要随意改变 `Director` 的种子混入方式，否则作品库的“回放 / 在此复拍 / 换一版”会与已保存记录失配。
- **拍摄模式与设置**：
  - `api` 的 `CaptureMode` 是全部模式的唯一清单；`DurationProfile` 定义各类演出时长默认值与夹取范围；`CaptureSettings` 负责 `config/some_cinematics.json` 的字段默认值与归一化（含旧配置迁移）。不要在别处另写一套默认值或范围。
  - 增删模式或调整默认值/范围时，同步 `CaptureScreen` 分组、`SettingsLabels`、语言资源、`Director` 的分支与 `Director.targetSeconds`，以及 `README_CN.md`/`README.md` 的玩家说明。
- **作品库存储**：
  - `TakeStore` 读写 `some_cinematics/history/v2/`（`FORMAT = 2`），每个世界一个目录 `world-<UUID>`，记录文件名为 `created~favorite~session~segment.json`。普通记录受 `MAX_RECORDS`（48）与 `MAX_BYTES`（12 MiB）限制清理；收藏记录不计入限制。
  - 导出写到 `some_cinematics/exports/`：单段导出为 `.json` 脚本；整场导出为目录（各保留段脚本 + `manifest.json`，含 `formatVersion`、`session`、`seed`、`segments`、`missing`）。
  - 改动记录格式或路径时提升 `FORMAT` 并在新版本目录处理向后兼容，不得覆盖或破坏旧版本记录。
- **服务端勘景协议**：
  - 勘景只走 `SurveyPackets` 的通道 `some_cinematics:survey_v1`（`Request(token, kind)` 与 `Reply(token, dimension, sites)`，`Kind` 为 `DIMENSION`/`STRUCTURE`/`BIOME`/`CANCEL`，回复的 `sites` 最多 `MAX_SITES = 12` 个 `Location`）。
  - 服务端逻辑在 `server/DimensionSurvey` 与 `server/CaveSurvey`（每玩家同时一个任务、限流与超时清理），客户端在 `client/SurveyClient`；Forge 与 Fabric 的 target 代码只负责通道接线与生命周期，不要在 target 里复制业务逻辑。
  - 客户端必须容忍对端未安装 SC、不支持通道或回复为空：`SurveyClient` 无可用回复时回退本地采样，不得因此阻塞或报错中断拍摄。

## 工作方式

- 先读相关源码与文档再动手；结论基于代码或可复现证据，不猜测实现细节；需求、文档与代码冲突或信息不足时先向维护者确认。
- 目标与条件分开：只依据已确认的需求与查实的条件实现，不把未经确认的假设、额外限制当作必需条件。
- 只做被要求的事：不顺手重构无关代码，不扩大验证范围，不修改无关文件；只要求报告或调研时不要改代码。
- 复杂任务可以拆分并行，但需先对齐共享接口、契约与文件边界；每个子任务只改自己负责的范围，整合与终审由主控负责。
- 完整交付：不留桩代码、占位符、TODO、假回退或假成功；遇到阻塞或无法验证的事项要明确说明并请维护者决定。
- 产品原则：自动演出只在玩家不操作、环境安全且没有更高优先级界面时开始；输入、危险、死亡/界面与 IC 播放状态优先。拍摄不移动玩家本体，不延长旅行、死亡或重生流程，不要求玩家等完。玩家可见文案与配置保持中英双语（`assets/some_cinematics/lang/en_us.json`、`zh_cn.json`）。
- 文档写作：只保留最终有效设计与结论，不写变更原因；README 面向首次接触项目的玩家，先说明项目解决什么问题，命令完整可复制，内容与仓库现实一致；行为、默认值或玩家可见文案变化时同步更新 `README_CN.md`、`README.md` 与受影响文档。
- 沟通与命名：直接回答所问；字段、路径、配置项命名清晰准确；沿用仓库既有目录结构与术语。

## 构建、运行与验证

环境要求以 `targets.json` 各目标的 `jdk` 与根 `gradle.properties` 为准；构建调度器需要 Node.js（`README_CN.md` 要求 20 或更高版本）。以下命令在仓库根目录执行：

- `node scripts/build-target.mjs --list` — 列出目标矩阵、是否启用、JDK 与 runtime。
- `node scripts/build-target.mjs core` — 只构建纯 Java 的 `:api` 与 `:core`（脚本固定用 JDK 17，产物复制到 `dist/`）。
- `node scripts/build-target.mjs <target>` — 构建单个已启用的 target（名称来自 `--list`），主 JAR 复制到 `dist/`。
- `node scripts/build-target.mjs all` — 先构建 `core`，再依次构建全部 `enabled` 目标，主 JAR 复制到 `dist/`；没有启用目标时报错。

构建脚本通过 `JAVA_HOME_<jdk>`、`JAVA_HOME`、常见 JDK 安装目录或 PATH 中带 `javac` 的 Java 查找目标 JDK，找不到对应主版本会失败。输出的 JAR 命名为 `<mod_name>-<target>-<version>.jar`，其中 `<mod_name>` 与 `<version>` 来自根 `gradle.properties`。

开发运行：进入 target 目录使用其自带 Wrapper，各 target 均配置了 `client` 与 `server` 运行任务，例如：

```text
cd targets/<target>
./gradlew runClient
```

Windows 使用 `gradlew.bat runClient`。首次构建需要联网下载 Gradle 与依赖（Maven Central、Modrinth Maven，以及各加载器插件/Gradle Plugin Portal 仓库）。

游戏内入口与持久化位置：

- 命令：`/sc`（打开作品库）、`/sc shot`（打开拍一段）、`/sc afk`（立即开始闲置观景）、`/sc stop`（结束当前拍摄或播放）。
- 默认键位：`V` 拍一段（对玩家自己或附近主体）、`K` 打开作品库（界面内可进入设置与拍一段）、`J` 拍准星所指实体；作品库键位（`LIBRARY`）默认未绑定，可在控制中配置。
- 玩家设置：`config/some_cinematics.json`；作品库：`some_cinematics/history/v2/`；导出：`some_cinematics/exports/`；维度到访标记：`some_cinematics/visits/`。

验证要求：

- 仓库当前没有自动化测试工程、lint/format 配置或 CI；至少保证相关 target 构建通过。
- 行为改动按对应真实链路验证（游戏内自动演出触发、`/sc shot` 手动拍摄、回放/收藏/导出、死亡与重生流程、多人游戏下服务端勘景回退等）；编译通过不能代替行为验证。
- 无法运行或验证的环境项要如实说明；不要用猜测代替验证，也不要为无关改动扩大验证范围。

## 文档与计划

- [`docs/PROJECT_MAP.md`](docs/PROJECT_MAP.md)：目录地图、分层数据流、术语表、文档索引与扩展指引。
- [`README_CN.md`](README_CN.md) / [`README.md`](README.md)：玩家安装、自动演出、拍一段、回放与收藏、设置与配置字段、从源码构建。
- `docs/media/scenes/`：README 引用的实机演示 GIF；`docs/` 下目前仅此媒体目录与本文档地图，新增规范文档时同步更新此处与 `docs/PROJECT_MAP.md` 的索引。
- 设计草稿、调研与参考资料不要写进 `docs/` 或提交入库；`plan/`、`example/`、`minecraft_code/`、`build/`、`dist/`、`logs/` 等由 `.gitignore` 忽略，仅作本地资料或产物。
- 改动影响玩家可见行为、默认值/范围、存储格式、勘景协议或 IC 兼容性时，同步更新对应文档。文档与代码不一致时以代码为准并修正文档。

## Git、PR 与发布

- 从 `main` 拉分支；PR 写清改动范围、影响与验证方式（构建了哪些 target、游戏内操作步骤与实际观察）。大型架构、存储格式或 IC 集成改动先开 issue 对齐契约。
- 只提交本任务相关的代码、资源与文档；清理临时文件、构建产物和旧残留；提交说明清晰简洁（仓库现有历史以中文摘要为主）。
- 除非明确要求，否则不要自动 `commit` / `push`、改写历史、删除分支或操作远端仓库；不要触碰凭据与 token。是否发布由维护者决定，不能把“计划/实现”当成发布授权。
