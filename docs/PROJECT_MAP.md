# Some Cinematics 项目地图

本文件是 Some Cinematics（SC）仓库的目录地图、分层数据流、术语表与扩展指引，面向 AI 编码代理与新贡献者。
协作规则与验证命令见 [`AGENTS.md`](../AGENTS.md)；面向玩家的安装与玩法说明见 [`README_CN.md`](../README_CN.md) / [`README.md`](../README.md)；当前目标矩阵以 [`targets.json`](../targets.json) 为准；版本、模组元信息与 IC 版本门槛以根 [`gradle.properties`](../gradle.properties) 为准。

## 目录地图

| 路径 | 层级 / 职责 |
|---|---|
| `api/` | 第 1 层：零 MC 依赖的纯 Java 契约，当前为 `api/.../api/CaptureMode.java`（所有拍摄/演出模式的枚举） |
| `core/` | 第 2 层：零 MC 依赖的纯 Java 核心，只依赖 `:api` 与 Gson |
| `core/src/main/java/.../analysis/` | 局部世界分析模型：`Terrain`（列高/体积/结构/光照/远景/封闭状态快照）、`Buildings`、`Relief`、`Waterways`、`BiomeEdges`、`RiverAxis`、`LightClusters`、`Tunnels`、`Location`（服务端勘景结果模型） |
| `core/src/main/java/.../generation/` | 镜头生成：`Director`（总编排）、`Brain` / `PointPool`（候选池与切镜序列）、`CameraMemory`（跨镜头记忆与新鲜度）、`CameraLanguage`（运镜技法）、`CameraRails` / `GlideRail`（轨道路径）、`SpatialCuts`（死亡拉远与重生俯冲）、`LandmarkCameras`（地标/水域候选机位）、`Visibility` / `VisibilityProfile`（主体遮挡与可见性）、`Framing`（取景距离/覆盖率）、`IcScriptWriter`（IC JSON 脚本）、`CaptureIntent` / `CaptureRequest` / `DurationProfile` / `CameraFrame` / `Shot` / `Take`（请求、时长、镜头与成片模型） |
| `core/src/main/java/.../history/` | `TakeStore`：作品库记录（v2）读写、清理与导出 |
| `runtimes/mc-1.20-1.21/` | 第 3 层：当前启用的共享适配 runtime；`src/main/java` 与 `src/main/resources` 由 target 挂接 |
| `.../SomeCinematics.java` | 模组常量 `MOD_ID` 与日志器 `LOGGER` |
| `runtimes/.../client/` | 客户端编排与界面：`SomeCinematicsClient`（入口、按键/命令、tick、会话与录制）、`SceneEvents`（世界/维度/重生/旅行/睡眠事件与淡入淡出）、`DeathSequence`（延迟死亡菜单）、`Subjects`（拍摄主体解析）、`SurveyClient`（服务端勘景客户端）、`CaptureSettings`（`config/some_cinematics.json`）、`CaptureScreen` / `SettingsScreen` / `HistoryScreen` / `HistoryRow` / `SettingsLabels` / `FrostedScreen`（菜单与界面） |
| `runtimes/.../world/` | 客户端世界采样：`SceneSampler`（把区块快照采样成 `Terrain`）、`LocationCatalog`（附近已加载结构与标签）、`HorizonSurvey`（远景地平线扫描）、`CaveBounds`（洞穴高度边界）、`CameraMaterial`（可穿透/植被方块判定） |
| `runtimes/.../server/` | 服务端勘景：`DimensionSurvey`（按维度搜索群系/结构并排序回复）、`CaveSurvey`（洞穴空气通道扫描） |
| `runtimes/.../network/` | `SurveyPackets`：通道 `some_cinematics:survey_v1` 的 `Request` / `Reply` 编解码与 `Kind` 枚举 |
| `runtimes/.../camera/` | 实时相机安全：`LiveCamera`（基于弹簧的碰撞/遮挡躲避与速度限制）、`CameraSweep`（`LiveCamera.Space` 的方块碰撞与遮挡探测）、`RailPreview`（按本地时间采样 IC 路径与主体） |
| `runtimes/.../integration/ic/` | IC 接入：`IcPlaybackBridge`（播放与观察者、进度/收尾/跳过被挡镜头）、`IcCameraModifier`（注册到 IC 的相机修正器）、`IcLocalPlayback`（scriptId/instanceId 归属登记与远端相机跟随标记）、`IcCurves`（IC 路径解析与采样）、`GameInput`（输入路由，区分玩家活动与相机控制） |
| `runtimes/.../mixin/ic/` | 挂接 IC：`CameraCenterReporterMixin`、`CameraManagerMixin`、`PlaybackLedgerMixin`、`ServerPlaybackReceiptObserverMixin` |
| `runtimes/.../mixin/scene/` | 挂接原版客户端流程：`WorldLoadMixin`、`PositionMixin`、`RemoteViewMixin`、`RespawnMixin`、`DeathMenuMixin`、`DeathButtonsMixin` |
| `runtimes/.../mixin/input/` | 挂接输入：`KeyboardHandlerMixin`、`MouseHandlerMixin` |
| `runtimes/.../resources/` | `some_cinematics.mixins.json`（mixin 清单与 refmap 名）、`assets/some_cinematics/lang/en_us.json` 与 `zh_cn.json`、`assets/some_cinematics/shaders/post/frost.json`（界面模糊后处理） |
| `targets/forge-1.20.1/` | 第 4 层：Forge 独立 Gradle 工程；`SomeCinematicsForge`（网络通道、服务端 tick、停止清理）、`SomeCinematicsForgeClient`（客户端初始化、按键/命令/HUD/tick）、`META-INF/mods.toml`、`pack.mcmeta`、自带 Wrapper |
| `targets/fabric-1.20.1/` | 第 4 层：Fabric 独立 Gradle 工程；`SomeCinematicsFabric`（服务端收包、tick、生命周期清理）、`client/SomeCinematicsFabricClient`（客户端初始化、按键/命令/HUD/tick）、`fabric.mod.json`、自带 Wrapper |
| `gradle/target.gradle` | 共享 target 构建脚本：读取根 `gradle.properties` 与 `targets.json`，设置版本/归档名、Java toolchain、`sourceSets` 共享源码与资源、Modrinth Maven、资源占位符替换与 LICENSE 打包 |
| `scripts/build-target.mjs` | 目标矩阵构建调度器：`--list` / `core` / `<target>` / `all`，按目标 JDK 调 Gradle Wrapper，并把主 JAR 收集到 `dist/` |
| `settings.gradle`、`build.gradle`、`gradle.properties`、`gradlew`、`gradlew.bat`、`gradle/wrapper/` | 根 Gradle 构建（只 include `:api` 与 `:core`）、版本与模组元信息单一来源、根 Wrapper |
| `targets.json` | 目标矩阵唯一清单：每个目标的 `enabled`、`loader`、`mc`、`jdk`、`runtime`、`dir`、`task`；`enabled=true` 的目标才参与 `all` 构建 |
| `docs/` | 本文档与 `docs/media/scenes/`（README 引用的实机演示 GIF） |
| `README_CN.md`、`README.md` | 玩家向说明：安装、自动演出、拍一段、回放与收藏、设置与配置字段、常见问题、源码构建 |
| `LICENSE`、`.gitignore`、`.gitattributes` | MIT 许可证与仓库规则 |

> 目录现状以仓库实际为准。`plan/`、`example/`、`minecraft_code/`、`build/`、`dist/`、`logs/`、`.gradle/` 与各 `targets/*/build|run|.gradle` 由 `.gitignore` 排除，属于本地资料或构建产物，不提交。`targets.json` 中未启用的条目只是预留，当前仓库只存在上表列出的 target 目录。

## 分层与数据流

```text
api/ (纯 Java 枚举/契约)
  → core/ (纯 Java：analysis 世界分析、generation 镜头生成、history 作品库存储)
    → runtimes/<runtime>/ (MC 适配：客户端编排与菜单、世界采样、服务端勘景、网络、相机安全、IC 接入、mixin)
      → targets/<loader>-<mc>/ (加载器入口、网络通道接线、平台元数据与 Gradle 打包)
```

运行时链路：

1. **入口与触发**：target 的加载器入口注册客户端/服务端回调；客户端由 `SomeCinematicsClient` 驱动 tick、按键（`V`/`K`/`J`/未绑定的作品库键）、命令（`/sc`、`/sc shot`、`/sc afk`、`/sc stop`）与 `afterFrame`。`SceneEvents` 根据世界加载、维度切换、到访记录（`some_cinematics/visits/`）、重生包/重生操作、传送门与传送等判定是否排队自动演出，并处理淡入淡出；`DeathSequence` 延迟死亡菜单，直到死亡演出播放完或玩家跳过；`CaptureScreen` / `SettingsScreen` / `HistoryScreen` 提供手动拍一段、偏好设置与作品库。
2. **请求构造**：`SomeCinematicsClient.start` 读取 `CaptureSettings`（默认或玩家配置）、解析 `Subjects`（玩家自己、准星实体、合影成员、载具、梦境床铺等）、生成或复用摄影种子，得到 `CaptureRequest`（模式、世界/维度、玩家位置与视角、画幅、偏好、时长配置、半径、主体等）；自动模式是 `AFK`、`WORLD_INTRO`、`DIMENSION_INTRO`、`TRAVEL`、`DEATH`、`RESPAWN`、`DREAM`、`SLEEP` 等，手动模式来自菜单/键位。
3. **维度勘景（可选）**：对 `DIMENSION_INTRO`、`WORLD_INTRO`、`TOUR`、`AFK`（按间隔刷新）、`STRUCTURE`、`BIOME` 等模式，`SurveyClient` 通过 `SurveyPackets` 发送 `Request(token, kind)`。单人游戏直接转到集成服务端执行；多人游戏经 Forge `SimpleChannel` 或 Fabric `ServerPlayNetworking` 发给服务端。服务端 `DimensionSurvey` 以生成器/群系源/结构放置规则在玩家周围搜索候选，返回最多 12 个排序后的 `Location`（洞穴维度由 `CaveSurvey` 计算可行通道）；无支持或无结果时客户端使用空列表继续。
4. **本地世界采样**：`SomeCinematicsClient.Session` 创建 `SceneSampler`，按半径从客户端已加载区块采样 `Terrain`（表面、洞穴/天花板、水/熔岩、植被、发光方块、已加载结构与地平线远景等），同时 `LocationCatalog` 收集附近结构与翻译标签，`HorizonSurvey` 做远景方位扫描；采样在时间预算内推进，并合并服务端返回的远景 `Location` 标签。
5. **生成成片**：`Director.generate(request, terrain, labels, sites, durations, IcCurves::bind, memory, atmosphere)` 按模式分流：
   - `ENTITY`/`RIDE`/`GROUP`/`DUEL` 走 `filmSubject`；`DEATH` 走 `SpatialCuts.depart` 拉远；`DREAM`/`RESPAWN` 走 `SpatialCuts.descend` 俯冲（包含可用的高处切镜）；`SLEEP` 返回玩家；
   - `BUILDING`/`STRUCTURE` 先 `scout` 再 `exteriorPreview`（宽/中/近景或深度镜头）；
   - 其余模式 `scout` 收集候选：`portrait`/`landscape`/`interior`、`Waterways`、`LandmarkCameras`（山脊/山谷、建筑、注册结构、群系交界、地平线）、`Location` 远景（`distantStructure`/`distantBiome` 或通道）、`Tunnels` 洞穴、`LightClusters` 光源等。`Brain`/`PointPool` 结合 `CameraMemory` 的新鲜度与重复惩罚、`VisibilityProfile` 的遮挡/植被/水面评估，排出镜头序列；`CameraRails`（及 `GlideRail`）生成轨道，`CameraLanguage` 在合适时机加入变焦/荷兰角等技法。
   - 输出 `Shot`（`CameraFrame` 采样、镜头族 `family`、`Rig` 与决策）组成的 `Take`；`Take.json()` 调 `IcScriptWriter.write` 生成 IC 脚本（`CAMERA` 轨道 + `paths` + 可选 `OVERLAY` 字幕 + 可选 `LETTERBOX` + 死亡时的 `MOD_EVENT` 事件轨道）。
6. **播放与实时校正**：`IcPlaybackBridge.tryPlay` 将脚本交给 IC（`PlaybackApi.playJson(script, instanceId)`），并在 `IcLocalPlayback` 登记归属。mixin 让 SC 跟踪 IC 播放实例、相机中心与收包；`IcCameraModifier` 在每一帧根据 IC 相机状态与 `RailPreview` 采样（IC 路径几何/时序由 `IcCurves` 解析），用 `LiveCamera` + `CameraSweep` 对活动主体/玩家/世界锚点做位移与朝向修正，避让未加载区块、遮挡与植被并限制速度；失败时 `IcPlaybackBridge` 可跳过被挡镜头（`skipBlocked`，并把镜头记入 `CameraMemory.blocked`）或让 `SomeCinematicsClient` 中断。`IcPlaybackBridge.away` 判断当前镜头是否为远端相机跟随。
7. **连续挂机与录制**：一次 `AFK` 可连续播放多段；播放结束由 `IcPlaybackBridge.pollEnd` 回报，`SomeCinematicsClient` 记录进度并在玩家仍安全、无输入、无界面、无危险时用 `take.request().next(...)` 生成下一段（扫描与生成异步进行，被打断或会话结束时取消；非手动、非连续会话在准备超时后放弃）。每次新拍摄开始播放即写入作品库记录（回放不新增记录）。
8. **作品库与导出**：`TakeStore` 以 `history/v2/world-<UUID>/created~favorite~session~segment.json` 保存条目（含 `Take` 请求、镜头、世界名、游戏内时间与结果）；`put` 后按创建时间清理超过 48 条或 12 MiB 的普通记录，收藏不清理。`HistoryScreen` 支持按世界/收藏筛选、回放（原 `Take` 在当前定位重放，主体不在时回退为激活点相对）、在此复拍（沿用种子与时长）、换一版（新种子）、收藏/取消收藏、删除、单段导出为脚本 `.json` 或整场导出为目录（保留段脚本 + `manifest.json`）到 `some_cinematics/exports/`。

## 术语表（Glossary）

| 术语 | 含义 |
|---|---|
| SC | Some Cinematics，本仓库；依赖 IC 的程序化过场/摄影模组 |
| IC | ImmersiveCinematics，SC 的宿主模组，负责 IC JSON 脚本的执行、相机渲染、音频、后期与相机 API |
| `CaptureMode` | `api` 中的模式枚举，区分自动演出（`AFK`、`WORLD_INTRO`、`DIMENSION_INTRO`、`TRAVEL`、`DEATH`、`RESPAWN`、`DREAM`、`SLEEP`）与手动拍法（`MANUAL`、`ENTITY`、`PORTRAIT`、`GROUP`、`DUEL`、`RIDE`、`TOUR`、`BIOME`、`EDGE`、`MOUNTAIN`、`VALLEY`、`CAVE`、`STRUCTURE`、`BUILDING`、`WATER`、`RIVER`、`SHORE`、`LAKE`、`LIGHT`、`STILL`） |
| `CaptureIntent` | `(mode, seed)`：摄影意图与种子；`segment` 递增区分连续挂机/整场拍摄的后续段 |
| `CaptureRequest` | 一次生成的完整输入：意图、世界/维度、玩家坐标与视角、眼高、画幅、偏好（`BALANCED`/`PORTRAIT`/`SCENERY`）、减少动态/黑边、镜头半径、主体、标题、入场运动与常规 FOV；`next(...)` 生成下一段请求 |
| `Subject` / `Member` | 拍摄主体快照（实体或玩家的 UUID、原点/中心、尺寸、朝向；合影时含成员盒），以及梦境床铺或合影成员数据 |
| `Terrain` | 客户端或 transition 采样得到的局部世界快照：列（`Column`：`floor`/`ceiling`/`surface`/`water`/`canopy`/`sky`）、`solids`/`foliage`、结构、光源、远景 `Vista`、是否封闭 `enclosed`，提供占用/可达性查询 |
| `Location` | 服务端或客户端标注的候选地点（结构或群系）：`id`、`structure`、中心/尺寸/角度/评分与可选 `route` 路径点（最多 32 点） |
| `Candidate` | `Director` 内的候选机位：`family`、`place`、`category`、`label`、`score`、路径采样函数 `path`、可选取景框 `box` |
| `Brain` / `PointPool` | 镜头编排：把候选机位分类为 `Card`/`Offer`，按点数预算与记忆选择路径片段，安排多镜头序列 |
| `CameraMemory` | 跨镜头/跨段/跨场景记忆：记录已拍场景/候选/区域/轨迹/视野，计算新鲜度、重复惩罚、冷却与时间氛围（`Atmosphere`） |
| `VisibilityProfile` / `Visibility` | 机位可见性评估：路径是否被方块/植被/水面遮挡，返回 `intent` 与评分；`Visibility.cast` 给出主体视线采样的成员盒 |
| `CameraLanguage` | 在生成后的镜头上加入摄影技法（`dolly_zoom`、`dutch`、`scale_progression`），并保留 `Decision.technique` |
| `CameraRails` / `GlideRail` | 把引导视角转换成 IC 路径几何/时序与 `CameraFrame` 采样：决定 `Rig` 的 `origin`/`focus`、轨道控制点、主体跟随与镜头节拍；`GlideRail` 用于沿路径/河道的滑行轨迹 |
| `Shot` | 一个镜头：`id`、`duration`、`CameraFrame` 列表、字幕 `caption`、镜头族 `family`、`Rig`（`origin`/`focus` 的类型与几何/时序）与 `Decision` |
| `CameraFrame` | 一个时间采样：`time`、相机 `x/y/z/yaw/pitch/roll/fov` 与注视点 `targetX/Y/Z` |
| `Shot.Source` | 镜头原点/焦点的锚定方式：`WORLD`（世界坐标）、`ACTIVATION`（拍摄激活点相对）、`PLAYER`、`ENTITY`（主体实体）、`TANGENT`/`REVERSE`（切向/反向）、`MANUAL`（手动角度）；决定 `IcScriptWriter` 写绝对还是相对位置、`look_at` 对象及实体选择器 |
| `Take` | 一次拍摄的成片：`request`、`scriptId`（`sc_...`）与 `shots`；`json()` 生成 IC 脚本，`atPlaybackPoint` 把 `WORLD` 与不可用实体来源改写为相对激活点（`ACTIVATION`），`needsCameraCenter` 判断是否需要远端相机中心 |
| `IcScriptWriter` | SC 唯一的 IC 脚本写出器：严格校验 id/时长/帧，生成 `CAMERA` 轨道、`paths` 集合、`OVERLAY` 字幕、`LETTERBOX` 与死亡 `MOD_EVENT` 轨道 |
| `DurationProfile` | 各类演出时长与夹取范围：`introSeconds`、`travelSeconds`、`tourSeconds`、`deathSeconds`、`respawnSeconds`、`afkSegmentSeconds`、`sceneSeconds`，以及手动拍摄时长 `takeSeconds`（`MIN_TAKE`–`MAX_TAKE`） |
| `CaptureSettings` | 玩家设置对象，持久化到 `config/some_cinematics.json`；字段默认值、范围归一化、旧配置迁移与 `DurationProfile` 转换都在此 |
| `TakeStore` | 作品库存储：`history/v2/` 的条目读写、清理、收藏标记、单段/整场导出；`Entry` 含会话、创建时间、进度、收藏、`Take`、世界名、游戏内时间与结果（`playing`/`complete`/`interrupted`） |
| `SceneSampler` | 客户端世界采样器：按半径读取已加载区块，填充 `Terrain.Builder`（结构、洞穴/空气/水/熔岩、植被、光源、地平线）或生成快速 `transition(...)` 地形 |
| `HorizonSurvey` / `LocationCatalog` | 客户端辅助采样：前者扫描视距内地平线远景 `Vista`；后者收集附近已加载结构与翻译标签（群系、结构、建筑种类） |
| `SceneEvents` / `DeathSequence` | 客户端自动触发逻辑：前者判定世界创建/维度首次到访/重生/旅行/睡眠淡出并排队；后者接管死亡界面延迟显示与提前跳过 |
| `SurveyClient` / `DimensionSurvey` / `CaveSurvey` | 跨端维度勘景：客户端发请求并接收回复；服务端在生成器与结构放置规则中搜索候选地点（结构、群系、洞穴通道），限流、超时并清理任务 |
| `SurveyPackets` | 勘景网络协议：通道 `some_cinematics:survey_v1`，`Request(token, kind)` 与 `Reply(token, dimension, sites)`，`Kind` 为 `DIMENSION`/`STRUCTURE`/`BIOME`/`CANCEL`，`MAX_SITES = 12` |
| `IcPlaybackBridge` | IC 播放桥：实现 `PlaybackObserver`，管理当前 `Take`、`PlaybackInstance`、进度、自然结束/中断、远端相机 `away`、跳过被挡镜头与死亡菜单事件绑定 |
| `IcCameraModifier` | 注册到 IC 的相机修正器：按当前 clip/时刻用 `RailPreview` 取得 IC 路径位置与目标，考虑玩家/主体/激活点位移，生成相机偏移与视角修正；失败时记录 `failed` |
| `LiveCamera` / `CameraSweep` / `RailPreview` | 实时安全校正：`LiveCamera` 用弹簧与预测步进约束相机偏移并计算避障；`CameraSweep` 提供碰撞净空/已加载/遮挡/植被查询；`RailPreview` 按秒采样 IC 路径位置与目标 |
| `IcLocalPlayback` | SC 对已播放脚本与 IC 实例的归属登记（`claim`/`release`/`owns`/`followsCamera`），保证只修正/接管自己播放的脚本 |
| `IcCurves` | 将 `Shot.Rig` 中的 IC 路径几何/时序（JSON）解析为 `DoubleFunction<Director.Point>` 采样函数的适配器 |
| `refmap` / `some_cinematics.mixins.json` | Forge（及 Fabric loom）mixin 重映射配置与 mixin 清单；`client` 列表列出加载到客户端的所有 mixin，`injectors.defaultRequire = 1` |
| `targets.json` | 目标矩阵：每个条目的 `enabled` 决定是否参与 `all` 构建，`jdk` 决定构建该目标使用的 Java 主版本，`runtime` 决定挂接哪个 `runtimes/<runtime>` |
| `ic_version` / `ic_release` | 根 `gradle.properties` 的 `ic_version` 写入模组元数据作为 IC 最低依赖版本；各 target 的 `gradle.properties` 的 `ic_release` 用在 `gradle/target.gradle` 解析 Modrinth IC 依赖 |
| `FrostedScreen` | SC 菜单的毛玻璃界面基类（配合 `shaders/post/frost.json`、自定义控件样式、键盘/滚动处理） |
| `dist/` | 统一构建产物收集目录，存放由构建脚本复制的 API/core 与各 target 主 JAR |

## 文档索引

| 文档 / 位置 | 内容 |
|---|---|
| [`AGENTS.md`](../AGENTS.md) | 面向编码代理与协作者的规范：项目定位、架构约束、构建/运行/验证命令、协作与 Git 约定 |
| [`README_CN.md`](../README_CN.md) / [`README.md`](../README.md) | 玩家向说明：安装与试拍、自动演出、拍法与命令键位、回放与收藏、设置与配置字段、常见问题、从源码构建 |
| [`targets.json`](../targets.json) | 目标矩阵与启停状态 |
| [`gradle.properties`](../gradle.properties) | 版本、模组元信息与 `ic_version` 单一来源 |
| `docs/media/scenes/` | README 引用的五个实机演示 GIF（新世界、挂机、下界、死亡与重生、铁傀儡） |
| 源码入口 | `core/.../generation/Director.java`（编排总入口）、`core/.../generation/IcScriptWriter.java`（IC 脚本格式）、`runtimes/.../client/SomeCinematicsClient.java`（客户端主线）、`runtimes/.../integration/ic/IcPlaybackBridge.java`（播放桥）、`runtimes/.../server/DimensionSurvey.java` 与 `client/SurveyClient.java`（勘景协议两端） |

## 扩展指引

- **新增拍摄模式**：在 `api/.../api/CaptureMode.java` 添加枚举；在 `CaptureScreen` 的分组中加入入口，并在 `assets/some_cinematics/lang/en_us.json`、`zh_cn.json` 补上 `some_cinematics.mode.<name>` 与必要字符串；在 `Director.compose`、`targetSeconds`、`scout`（或 `exteriorPreview`/`filmSubject`）中处理该模式的生成逻辑；如需要服务端勘景，在 `SurveyClient` 映射到 `SurveyPackets.Kind`。若无可用候选，保持抛出 `Director.NoSubject`，由客户端给出提示。
- **调整设置字段或默认值/范围**：改 `CaptureSettings`（字段、默认值、`normalize`、旧配置迁移）与 `DurationProfile`（时长与夹取），同步 `SettingsScreen`/`SettingsLabels`、语言资源与 `README_CN.md`/`README.md` 的配置表和说明。不要在其他类硬编码默认值。
- **新增服务端勘景类型或字段**：扩展 `SurveyPackets.Kind`/`Request`/`Reply` 编解码（保持 `MAX_SITES` 与 `Location` 校验约束），在 `server/DimensionSurvey` 实现搜索与排序，在 `client/SurveyClient` 映射模式并处理回复/取消。Forge 与 Fabric 的通道处理器只负责转发，无需复制业务逻辑；协议变化要考虑版本不匹配时的降级。
- **调整 IC 兼容性**：同时更新根 `gradle.properties` 的 `ic_version` 与受影响 target 的 `gradle.properties` 的 `ic_release`；核对 `integration/ic/*`、`mixin/ic/*` 与 `IcScriptWriter` 对 IC API/脚本格式的使用，并在 `README_CN.md`/`README.md` 的依赖说明中同步更新（如适用）。
- **修改作品库格式或导出**：在 `TakeStore` 提升 `FORMAT` 并写入新版本目录（`history/vN/`），保留旧版本记录的只读/迁移路径；同步 `HistoryScreen`、README 中记录路径与限制说明，以及 `docs/PROJECT_MAP.md` 中相关描述。
- **新增加载器或 MC 版本 target**：在 `runtimes/` 准备所需 runtime（可复用现有 runtime）；在 `targets/` 新建独立 Gradle 工程并复制/配置自己的 Wrapper、`settings.gradle`、`build.gradle`（应用根 `gradle/target.gradle`）、`gradle.properties`（加载器专属属性与 `ic_release`）、平台元数据资源（`mods.toml`/`fabric.mod.json`/`pack.mcmeta` 使用 `gradle/target.gradle` 注入的占位符）与加载器入口类；在 `targets.json` 登记（`enabled`、`loader`、`mc`、`jdk`、`runtime`、`dir`、`task`）。共享 `api`/`core` 源码直接由 `gradle/target.gradle` 挂接，不复制共享源码；不要为单个版本改动共享层去迎合。完成后用 `node scripts/build-target.mjs --list` 与 `all` 或单 target 构建验证。
- **新增 MC 代际 runtime**：新建 `runtimes/<runtime>/src/main/java` 与 `resources`，把该代际的 MC 适配（客户端流程、世界采样、服务端勘景、相机、IC 接入、mixin 与资源配置）放进去，并让对应 target 的 `runtime` 指向它；`api`/`core` 保持零 MC 依赖，MC 类型变化隔离在 runtime 与 target 内。
- **改玩家可见界面或文档**：同步 `lang/en_us.json`、`lang/zh_cn.json`、`README_CN.md`、`README.md`；若新增规范说明文档，更新 `AGENTS.md` 的文档段与本文档的文档索引。
- **验证当前支持范围与产物**：运行 `node scripts/build-target.mjs --list` 查看矩阵；`node scripts/build-target.mjs all` 构建所有启用目标后从 `dist/` 取产物；详细开发运行与游戏内验证步骤见 `AGENTS.md`。
