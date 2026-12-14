# Some Cinematics

Some Cinematics（SC）是 [ImmersiveCinematics](https://modrinth.com/mod/immersivecinematics)（IC）的摄影附属。你可以在自己的存档里按一下键拍摄，也可以在安全处停手，让镜头沿河岸、山脊或群系交界移动。喜欢的片段可以回放，或导出为能在 ICE 里继续编辑的 IC 脚本。

## 安装与试拍

SC `0.1.0` 适用于 Minecraft 1.20.1 和 Java 17，依赖 IC 0.4.0 或更高版本。单人存档自动启用远处勘景。联机时服务器和观看者都要安装 IC，服务器加装 SC 后可勘察远处的群系与结构，其他玩家无需安装 SC。

1. 在客户端的 `mods/` 中放入同一加载器的 IC 和 SC。Forge 选 `SomeCinematics-forge-…jar`，Fabric 选 `SomeCinematics-fabric-…jar` 并安装 Fabric API。无需 ICE、外部脚本或单独安装 `api`、`core` 包。
2. 进入存档，找个安全的位置，按 `V` 拍自己和周围。再按一次、转头或移动即可结束。`F2` 可以截图。
3. 按 `K` 或输入 `/sc` 打开菜单，进入 **作品库**。即使中途停止，也能取回已经开播的整段原稿。

默认按 `J` 拍准星所指的实体。镜头可以跟着实体移动，也可以固定机位看向它。已有存档可能沿用自己的键位，在 **控制 → Some Cinematics** 中查看或重绑。按键冲突时可直接用指令。

## 在原地试镜

```text
/sc preview dimension
/sc preview mountain 7382916405
```

第一条在当前维度预览抵达片头。镜头从附近切到选中的群系和结构，最后回到玩家视线。玩家留在原地，首次到访机会仍保留。第二条按指定摄影种子试拍附近的山体。找不到对应景物时会提示，可以换个地点再试。

在洞口、封闭洞厅或下界试试 `/sc preview cave`。相机会沿连通的空腔穿行，遇到弯道提前转向。下界及其他带顶维度按洞穴取景。水和岩浆可以连通路径，勘景优先选择视野清楚的空气区域，含水方块仍保留自身碰撞。没有服务端勘景时，维度片头使用附近的景物。

在火把、灯笼或小片岩浆附近输入 `/sc preview light`，可以试拍独立的发光方块。相连的大片光源会被跳过。沿河镜头使用河道骨架和河宽选择控制点，按 IC 原生曲线滑行。播放时，相机会提前避开障碍，人物镜头允许短暂的前景遮挡。

`/sc preview <类别> [摄影种子]` 支持 Tab 补全。省略类别默认播放 `dimension`，指定的种子只用于本次拍摄。

| 类别 | 画面 |
|---|---|
| `dimension`、`dimension_intro` | 同一段维度抵达片头，结尾还镜 |
| `world_intro`、`travel` | 存档片头、旅行抵达镜头 |
| `biome`、`edge` | 群系巡览、只沿群系交界掠过 |
| `structure`、`building` | 注册结构、按可见方块推断的建筑。按空间选取远、中、近景，中景使用固定机位 |
| `cave`、`still` | 沿洞道穿行、在选中的机位静观风景 |
| `light` | 注视附近的独立光源 |
| `mountain`、`valley` | 山峰环绕或山脊横移、沿谷底穿行 |
| `water`、`river`、`shore`、`lake` | 综合水景、河流、岸线、开阔水面 |
| `portrait`、`tour`、`afk` | 人物、周边风景巡览、单段挂机摄影 |

在 **拍摄** 页可以直接选择合影、强敌亮相、随行、存档片头和维度片头。对应指令为 `/sc group`、`/sc duel`、`/sc ride`、`/sc world_intro`、`/sc dimension_intro`。随行仅供乘客使用。`/sc shot` 拍准星目标，`/sc shot @s` 拍自己和附近，`/sc tour` 巡览风景，`/sc again` 再拍一版，`/sc stop` 结束拍摄。

## 自动演出与偏好

在 **自动演出** 页关闭总开关即可仅手动拍摄。**偏好 → 摄影与计时** 调整取景、闲置时间和种子，**偏好 → 演出时长** 可分别设置片头、旅行、巡览、死亡、重生、挂机单段和其他场景。原版暂停设置依然生效。切到后台时，仅鼠标经过游戏窗口不会结束 AFK。自动演出期间默认屏蔽生物 AI，受伤、被目标锁定、被推离或其他剧情接管时优先交还控制。

| 时机 | 默认行为 |
|---|---|
| 安全闲置 | 45 秒后自动观景，挂机段持续续播且尽量不复用地点。恢复操作后重新计时 |
| 新建本地存档、首次跨入维度 | 落点安全且还没开始操作时播放 90 秒片头，可在 60–120 秒之间配置。错过后可手动重拍，重连不补播 |
| 读档、进服 | 在原版加载提示周围加过渡效果，不延长加载 |
| 传送门 | 默认短转场，可开启电影旅行。Waystones 专用联动待实现 |
| 死亡与重生 | 第一人称死亡时拉远，默认不超过 12 秒，可在 5–15 秒之间配置。重生默认 6 秒，可在 3–8 秒之间配置 |
| 睡眠、地图战前演出 | 默认关闭。睡眠需实际跳夜；战前演出需地图适配明确通知，遇见强敌不会自行切镜 |

<details>
<summary>配置文件与默认值</summary>

游戏目录下的 `config/some_cinematics.json`：

| 设置 | 默认值 | 用途 |
|---|---|---|
| `auto`、`idle`、`idleSeconds` | `true`、`true`、`45` | 自动总开关、闲置观景、闲置秒数（5–3600） |
| `radius`、`preference` | `48`、`BALANCED` | 取景半径（24–96 格）、取景偏好（均衡、`PORTRAIT` 偏人物、`SCENERY` 偏风景） |
| `introSeconds`、`travelSeconds`、`tourSeconds` | `90`、`18`、`45` | 片头（60–120）、旅行（8–40）、巡览（20–90）秒数 |
| `deathSeconds`、`respawnSeconds` | `12`、`6` | 死亡（5–15）、重生（3–8）秒数 |
| `afkSegmentSeconds`、`sceneSeconds` | `30`、`15` | 挂机单段（15–60）、其他场景（8–30）秒数 |
| `lockedSeed` | 留空 | 摄影种子，支持有符号 64 位整数，清空恢复随机 |
| `worldIntro`、`dimensionIntro`、`loading`、`title` | 均为 `true` | 新存档片头、维度片头、加载转场、片名 |
| `travel`、`movieTravel` | `true`、`false` | 旅行转场、电影旅行 |
| `death`、`dream` | `true`、`false` | 死亡与重生、床边梦醒 |
| `sleep`、`rival` | 均为 `false` | 睡眠、地图战前演出 |
| `reducedMotion`、`letterbox` | 均为 `false` | 减少动态、电影黑边 |

</details>

## 作品库与导出

用 `/sc library` 按世界、收藏或种子找到作品。展开一场挂机拍摄，选中某一段，点 **更多** 查看坐标、游戏时间、种子和播放进度。

| 想要的结果 | 操作 |
|---|---|
| 保留当时的镜头和剪辑点 | **原稿重播**。轨道不变，天气、实体和临场避障取决于当前世界 |
| 用相同条件再拍一次 | **同种复拍**。沿用记录中的摄影种子和取景基准，重新勘景 |
| 换一套镜头 | **换一版**。沿用原拍摄请求，换种子重新编排 |
| 发给朋友或交给 ICE | **导出** 单段 JSON 或 **整场导出** 仍留存的各段和 `manifest.json`，不是视频 |

重播和复拍需回到同一存档、同一维度、原拍摄点 4 格以内。绑定实体的镜头还要找到原目标。浏览、收藏和导出不限地点。新作品保存在 `some_cinematics/history/v2/`，开发版旧记录保留在原目录，不会出现在新作品库。每个世界普通记录最多 48 段或 12 MiB，收藏不参与轮转。导出目录为 `some_cinematics/exports/`，分享前检查坐标、片名和主体 UUID。

## 从源码构建

使用 JDK 17 和 Node.js 20+。首次构建需要联网下载 Gradle 8.8 和依赖。多个 JDK 并存时可设置 `JAVA_HOME_17`。

```sh
node scripts/build-target.mjs --list
node scripts/build-target.mjs all
```

`all` 构建共享模块和已启用的平台包，产物在 `dist/`。可改为 `core`、`forge-1.20.1` 或 `fabric-1.20.1` 单独构建。遇到问题可[提交 Issue](https://github.com/SanZiNEO/Some-Cinematics/issues)，附上加载器、版本、复现操作和预期画面。

[构建目标](targets.json) · [MIT 许可证](LICENSE)
