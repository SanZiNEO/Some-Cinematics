<h1 align="center">Some Cinematics</h1>

<p align="center">
  <a href="README.md">English</a> · <strong>简体中文</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.20.1-49764c.svg" alt="Minecraft 1.20.1" />
  <img src="https://img.shields.io/badge/loader-Forge%20%7C%20Fabric-596680.svg" alt="Forge 或 Fabric" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-397365.svg" alt="MIT 许可证" /></a>
</p>

**如果 Minecraft 也有过场动画，会是什么样子？**

在许多游戏里，当你第一次走进一座城，镜头会越过城墙，带你看一眼街道、屋顶和远处的高塔。

可在 Minecraft 里，你第一次来到这里的时候，**这座城还不存在。**

那天，你只是在河边放下了一张工作台。跨过河面的石桥、沿街亮起的灯，还有山坡上那一排屋顶，都是你后来一块一块搭起来的。

**Some Cinematics 让这样的世界也有了自己的过场动画。** 它基于 ImmersiveCinematics，在你初到新维度、挂机、死亡和重生时，根据身边的地形、建筑和生物，自动取景、编排镜头。

不用写脚本，也不用提前摆好摄影机。你只管像往常一样玩 Minecraft。

[安装与试拍](#安装与试拍) · [自动演出](#自动演出) · [拍一段](#拍一段) · [回放与收藏](#回放与收藏) · [设置与常见问题](#设置与常见问题) · [反馈与贡献](#反馈与贡献)

## 自动演出

### 新世界的第一幕

先别急着砍第一棵树。

新建单人世界时，如果出生点安全，松开键鼠，让片头先带你看看周围。镜头也许会越过树梢，露出山背后的一片河谷。等视角回到你身上，说不定你已经选好了安家的地方。

<p align="center">
  <img src="docs/media/scenes/new-world.gif" width="480" alt="创建新存档并加速展示加载过程，进入世界后镜头升至白桦林上空" />
</p>

### 当你暂时停下脚步

趁着熔炉还在烧铁，你起身去倒了杯水。回来时，屏幕上也许正是你每天走过的那座桥。只是这一次，你从水面上看到了它。

默认在安全处闲置 45 秒后，镜头会开始连续观景，尽量避开刚刚拍过的地方。想现在就看，输入 `/sc afk`。移动、转头或输入 `/sc stop`，就能接着玩。

<p align="center">
  <img src="docs/media/scenes/afk-view.gif" width="480" alt="玩家停下操作后，第一人称视角自动切换为沙漠村庄巡览" />
</p>

### 传送门的另一边

第一次踏入下界，迎面可能就是一堵下界岩。可换个角度，你才发现，脚下这片岩架一直延伸到了熔岩海中央。

首次进入一个维度时，如果落点安全、你还没开始操作，就能看到这里的片头。再回来时，默认只有短暂转场。想在抵达后多看一会儿风景，可以在 **设置 → 自动演出** 里开启 **电影旅行**。

<p align="center">
  <img src="docs/media/scenes/nether-intro.gif" width="480" alt="从拍摄菜单启动下界维度片头，镜头掠过熔岩湖" />
</p>

### 死亡与重生

这一次，熟悉的死亡菜单会晚一点出现。镜头从你倒下的地方缓缓拉远，给这趟冒险留一个收尾。默认时长是 3 秒，按 `Esc` 可以提前打开菜单。

什么时候重新出发，还是由你决定。点击 **重生**，镜头从重生点上空分段俯冲，几次快速切镜后，视角回到你身上。极限模式和立即重生规则仍按原版处理。

<p align="center">
  <img src="docs/media/scenes/death-respawn.gif" width="480" alt="镜头拉远后出现死亡菜单，点击重生后俯冲至白桦林中的重生点" />
</p>

## 拍一段

**还记得河边那张工作台吗？**

等你把城建好，回到当初放下工作台的地方。按 `K`，选 **拍一段 → 更多 → 存档片头**，再点 **开始拍摄**。这一次，给这座城一个它在第一天还没有的开场。

想换个主角，也可以试试这些拍法：

- **沿河而行。** 站在河岸边，打开 **拍一段 → 地标与水域 → 河流**，把 **本次时长（秒）** 设为 `15`。听听镜头经过水边时，水声是从哪个方向传来的。
- **跟着你的宠物。** 把准星对准家里的猫，按 `J`。这回换它当主角，你可以看看它平时都往哪儿跑。
- **给自己留个镜头。** 站在刚刚竣工的建筑前，按 `V`，让自己也出现在画面里。

输入 `/sc shot` 也能打开 **拍一段**。每次可以自选 5 到 120 秒的整数时长，不会改变自动演出的设置。用游戏截图键（默认 `F2`）或 `Print Screen` 截图不会打断镜头。

<details>
<summary>查看全部 24 种拍法</summary>

| 分类 | 拍法 |
| --- | --- |
| 人物 | 拍摄自己、拍摄目标、人物、合影、强敌亮相、随行观景 |
| 风景 | 风景巡览、群系巡览、群系交界、山景、山谷、洞穴穿行 |
| 地标与水域 | 注册结构、建筑、水景、河流、岸线、开阔水面 |
| 更多 | 光源特写、静观、存档片头、维度片头、旅途、挂机试拍 |

**随行观景**仅供乘客使用。**挂机试拍**只拍一段；想连续观看，选 **设置 → 自动演出 → 立即连续观景**。

</details>

<p align="center">
  <img src="docs/media/scenes/iron-golem.gif" width="480" alt="镜头越过玩家肩头，切到村庄里铁傀儡的特写" />
  <br />
  <em>人物 → 强敌亮相</em>
</p>

## 回放与收藏

**回放保存的是运镜，不是视频。** 你可以在动工前沿河拍一段，挑个喜欢的角度按 `F2` 截图。等桥修好了，站回原处回放，再截一张。相同的运镜里，河上多了你建的桥。

按 `K` 或输入 `/sc` 查看当前世界的记录。喜欢的片段可以点 **收藏**，避免旧记录自动清理时被移除。换了存档也没关系，切到 **全部作品**，就能把这段运镜用在另一条河上。

| 想做什么 | 选择 |
| --- | --- |
| 从当前位置重播原来的镜头路径和节奏 | **回放** |
| 沿用原来的摄影种子和时长，在这里重新取景 | **更多 → 在此复拍** |
| 保留拍法和时长，换个种子重新编排 | **更多 → 换一版** |

<details>
<summary>记录保存在哪里？如何导出给编辑器？</summary>

记录保存在游戏目录的 `some_cinematics/history/v2/`。每个世界最多保留 48 段或 12 MiB 的普通记录，收藏不计入限额。

在 **更多** 里选 **导出**，可以把原始 IC 脚本保存到 `some_cinematics/exports/`，再用 [ImmersiveCinematics Editor](https://github.com/SanZiNEO/ImmersiveCinematicsEditor) 编辑。**整场导出** 会保存这场拍摄中仍保留的各段脚本和 `manifest.json`。分享前检查坐标、片名和主体 UUID。

</details>

## 安装与试拍

Some Cinematics（SC）`0.1.0` 适用于 Minecraft `1.20.1` 和 Java `17`。加载器选 Forge `47.x` 或 Fabric Loader `0.16.10` 及以上版本。

1. 把同一加载器的 **ImmersiveCinematics**（IC `0.4.0` 或更高版本）和 **Some Cinematics** 放进游戏的 `mods/` 目录。Fabric 还需要 **Fabric API**。
2. 进入世界。如果正在播放片头，先看完或转头结束。找个安全的地方站定，轻按 `V`，镜头就会拍下你和周围的景色。移动或转头即可结束。
3. 按 `K` 打开回放列表，在刚才的记录旁点 **回放**，再看一次这段运镜。

**多人游戏：** 服务器和客户端都需要 IC。想看过场动画的玩家再装 SC，其他玩家不必装。服务器也装上 SC 后，镜头还能参考远处的群系和结构来选景。单人游戏无需额外设置。

## 设置与常见问题

按 `K` 进入 **设置**。在 **自动演出** 里可以单独关闭闲置观景、死亡或重生，也可以关掉总开关，只保留手动拍摄。

- 容易晕镜头？开启 **偏好 → 减少动态**。
- 想晚一点开始挂机？在 **偏好 → 摄影与计时** 里调整闲置秒数。
- 想缩短片头或重生动画？打开 **偏好 → 演出时长**，分别设置各类动画的时长。

| 问题 | 常见原因 | 怎么办 |
| --- | --- | --- |
| 按 `K` 没反应 | 键位冲突或沿用了旧绑定 | 输入 `/sc`，或在游戏的 **控制 → 按键绑定** 里查找 **Some Cinematics**。 |
| 等了 45 秒还没开始观景 | 游戏暂停、角色仍在操作或附近有威胁 | 确认已开启 **闲置观景**，关掉菜单，在安全处松开键鼠。 |
| 找不到适合拍摄的河流或建筑 | 附近没有符合这次拍法的景物 | 靠近目标再试，或改用 **风景巡览**。 |
| 远景刚切过去时地形不完整 | 远处区块还在加载 | 稍等片刻，让游戏加载镜头周围的地形。 |

<details>
<summary>配置文件与默认值</summary>

游戏目录下的 `config/some_cinematics.json` 保存你的偏好。表中时长单位为秒。

| 字段 | 默认值 | 用途 |
| --- | --- | --- |
| `auto`、`idle`、`idleSeconds` | `true`、`true`、`45` | 自动演出总开关、闲置观景、等待时间（5–3600） |
| `worldIntro`、`dimensionIntro`、`title` | 均为 `true` | 新存档片头、初到维度、显示片名 |
| `travel`、`movieTravel` | `true`、`false` | 旅行转场、使用较长的电影旅行 |
| `death`、`respawn`、`dream` | `true`、`true`、`false` | 死亡、重生、用床边梦醒替代重生俯冲 |
| `sleep`、`rival` | 均为 `false` | 睡眠转场（实际跳夜时）、地图战前演出（需地图适配） |
| `reducedMotion`、`letterbox` | 均为 `false` | 减少动态、电影黑边 |
| `radius` | `48` | 近景取景半径（24–96 格），不限制远景 |
| `preference` | `BALANCED` | 均衡，也可选 `PORTRAIT`（偏人物）或 `SCENERY`（偏风景） |
| `lockedSeed` | 留空 | 固定摄影种子，使用有符号 64 位整数；清空恢复随机 |
| `introSeconds`、`travelSeconds`、`tourSeconds` | `90`、`18`、`45` | 片头（60–120）、电影旅行（8–40）、风景巡览（20–90） |
| `deathSeconds`、`respawnSeconds` | `3`、`2.6` | 死亡（1–15）、重生（1–8，可保留一位小数） |
| `afkSegmentSeconds`、`sceneSeconds` | `30`、`15` | 挂机单段（15–60）、其他场景（8–30） |

</details>

## 反馈与贡献

遇到问题时，在 [GitHub Issues](https://github.com/SanZiNEO/Some-Cinematics/issues) 说明游戏版本、加载器、IC 和 SC 版本、复现步骤，以及你期望和实际看到的画面。

<details>
<summary>从源码构建和提交改动</summary>

使用 JDK `17` 和 Node.js `20` 或更高版本。在仓库根目录运行以下命令。首次构建需要联网下载 Gradle 和依赖；如果装有多个 JDK，可用 `JAVA_HOME_17` 指定 JDK 17 的安装目录。

```text
node scripts/build-target.mjs --list
node scripts/build-target.mjs all
```

第一条命令列出[构建目标](targets.json)。第二条构建所有已启用的目标。游戏只需要 `dist/` 里与你的加载器匹配的一个 SC 包：

- Forge：`SomeCinematics-forge-1.20.1-0.1.0.jar`
- Fabric：`SomeCinematics-fabric-1.20.1-0.1.0.jar`

较大的改动先开 Issue 讨论。Fork 仓库后，在独立分支上修改。提交拉取请求前运行双端构建，在游戏里试拍并回放一段，说明改动前后的表现、实测的加载器和验证步骤。

</details>

由 [ShanZhi](https://github.com/SanZiNEO) 维护，基于 [ImmersiveCinematics](https://github.com/SanZiNEO/ImmersiveCinematics)，采用 [MIT 许可证](LICENSE)。
