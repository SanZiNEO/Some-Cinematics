<h1 align="center">Some Cinematics</h1>

<p align="center">
  <strong>English</strong> · <a href="README_CN.md">简体中文</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.20.1-49764c.svg" alt="Minecraft 1.20.1" />
  <img src="https://img.shields.io/badge/loader-Forge%20%7C%20Fabric-596680.svg" alt="Forge or Fabric" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-397365.svg" alt="MIT license" /></a>
</p>

**What if Minecraft had cinematics?**

In a lot of games, the first time you enter a city, the camera sweeps over the walls to show you the streets, the rooftops, and the towers in the distance.

In Minecraft, the first time you came here, **there was no city.**

You put a crafting table by the river. The stone bridge, the lanterns along the street, the row of houses on the hill? You built those later, one block at a time.

**Some Cinematics gives that world its own cutscenes.** Built on ImmersiveCinematics, it frames shots around the terrain, buildings, and creatures nearby when you enter a new dimension, go AFK, die, or respawn.

No scripts to write or cameras to set up. Just play Minecraft as you always have.

[Install and try it](#install-and-try-it) · [Automatic scenes](#automatic-scenes) · [Film a scene](#film-a-scene) · [Replays and favorites](#replays-and-favorites) · [Settings and troubleshooting](#settings-and-troubleshooting) · [Feedback and contributions](#feedback-and-contributions)

## Automatic scenes

### The opening shot

That first tree can wait.

When you create a single-player world and spawn somewhere safe, leave the controls alone for a moment. The camera might rise above the treetops to reveal a river valley on the other side of the hill. By the time you're back in control, you might already know where you want to build.

<p align="center">
  <img src="docs/media/scenes/new-world.gif" width="480" alt="World creation and accelerated loading, followed by the opening shot above a birch forest" />
</p>

### While you're away

You leave a stack of iron smelting and go get a glass of water. When you come back, there's the bridge you cross every day. Only now you're seeing it from water level.

After 45 seconds of inactivity in a safe spot, the camera starts exploring and tries to avoid places you've just seen. Type `/sc afk` to start right away. Move, turn, or type `/sc stop` to get back to playing.

<p align="center">
  <img src="docs/media/scenes/afk-view.gif" width="480" alt="The idle player's view switches to a camera tour of a desert village" />
</p>

### Through the portal

Your first glimpse of the Nether might be a wall of netherrack. From a little farther out, you can see the whole ledge stretching into a sea of lava.

Each dimension gets an intro on your first visit if you arrive safely and haven't started moving. Return trips use a brief transition by default. For a longer look around, enable **Long travel** under **Settings → Auto**.

<p align="center">
  <img src="docs/media/scenes/nether-intro.gif" width="480" alt="Starting the Nether dimension intro from the Film menu above a lava lake" />
</p>

### Death and respawn

Before the familiar death screen appears, the camera slowly pulls back from where you fell, giving this adventure a closing shot. It lasts three seconds by default. Press `Esc` to open the menu early.

You decide when to come back. Choose **Respawn** and the camera dives toward your spawn point in a series of quick cuts, bringing you back to your own perspective. Hardcore and immediate respawn keep their vanilla behavior.

<p align="center">
  <img src="docs/media/scenes/death-respawn.gif" width="480" alt="The camera pulls back to the death screen, then dives to the respawn point in a birch forest" />
</p>

## Film a scene

**Remember that crafting table by the river?**

Once the city is built, stand where you placed it. Press `K`, choose **Film → More → Save intro**, and select **Start filming**. Give your city the opening scene it couldn't have on day one.

Or try a different subject:

- **Follow the river.** Stand on the bank, choose **Film → Sites & water → River**, and set **Duration (s)** to `15`. Listen to how the sound of flowing water shifts as the camera moves.
- **Follow your pet.** Point your crosshair at your cat and press `J`. Let the cat take the lead for a change.
- **Step into the frame.** Stand in front of a build you just finished and press `V` to put yourself in the shot.

You can also open **Film** with `/sc shot`. Choose any whole number of seconds from 5 to 120 without changing the timing of automatic scenes. Your screenshot key (`F2` by default) and `Print Screen` won't interrupt the shot.

<details>
<summary>Browse all 24 filming modes</summary>

| Category | Modes |
| --- | --- |
| People | Film yourself, Film subject, Portrait, Group, Rival reveal, Ride-along |
| Scenery | Scenic tour, Biome tour, Biome border, Mountain, Valley, Cave flight |
| Sites & water | Registered structure, Building, Waterscape, River, Shore, Open water |
| More | Light study, Still views, Save intro, Dimension intro, Travel, AFK preview |

**Ride-along** is for passengers only. **AFK preview** plays one take. For continuous viewing, choose **Settings → Auto → Start AFK now**.

</details>

<p align="center">
  <img src="docs/media/scenes/iron-golem.gif" width="480" alt="An over-the-shoulder shot cuts to a close-up of the village iron golem" />
  <br />
  <em>People → Rival reveal</em>
</p>

## Replays and favorites

**A replay saves the camera moves, not a video.** Before you start building, film the river and press `F2` when you like the view. Once the bridge is finished, play the take from the same spot and grab another screenshot. Same camera move, but now there's a bridge in the frame.

Press `K` or type `/sc` to see takes from your current world. Select **Star** to keep a take when older entries are cleared. Switch to **All takes** and you can even try the same camera move on a different river in another world.

| What you want to do | Choose |
| --- | --- |
| Replay the original camera path and timing from here | **Play** |
| Scout this location again with the original camera seed and duration | **More → Retake here** |
| Keep the mode and duration but try a different seed | **More → New take** |

<details>
<summary>Where are takes stored? How do I export them for editing?</summary>

SC stores takes in `some_cinematics/history/v2/` in your game directory. Each world keeps up to 48 unstarred takes or 12 MiB, whichever limit comes first. Starred takes don't count toward either limit.

Choose **More → JSON** to save the original IC script to `some_cinematics/exports/` for editing in [ImmersiveCinematics Editor](https://github.com/SanZiNEO/ImmersiveCinematicsEditor). **Session** exports all remaining takes from the session along with `manifest.json`. Check coordinates, titles, and subject UUIDs before sharing.

</details>

## Install and try it

Some Cinematics (SC) `0.1.0` runs on Minecraft `1.20.1` with Java `17`. Use Forge `47.x` or Fabric Loader `0.16.10` or later.

1. Put **ImmersiveCinematics** (IC `0.4.0` or later) and **Some Cinematics** in your `mods/` folder. Choose both JARs for the same loader. On Fabric, add **Fabric API** too.
2. Enter a world. If an intro is playing, let it finish or turn to skip it. Stand still in a safe spot and tap `V`. The camera frames you and your surroundings. Move or turn to stop filming.
3. Press `K` to open **Replays**, then select **Play** next to your new take to see the shot again.

**Multiplayer:** Install IC on the server and clients. Only players who want cutscenes need SC. Installing SC on the server as well lets the camera scout distant biomes and structures. Single-player worlds already support this.

## Settings and troubleshooting

Press `K` and choose **Settings**. Under **Auto**, toggle idle viewing, death, and respawn separately, or turn off **Automatic scenes** to film only when you choose.

- Sensitive to camera movement? Enable **Preferences → Reduced motion**.
- Want a longer wait before the camera takes over? Set **Idle seconds** under **Preferences → Camera and timing**.
- Prefer shorter intros or a quicker respawn? Adjust each duration under **Preferences → Scene timing**.

| Problem | Likely cause | What to try |
| --- | --- | --- |
| `K` doesn't open Replays | A conflicting or custom key binding | Type `/sc` or find **Some Cinematics** under **Controls → Key Binds**. |
| No idle scene after 45 seconds | The game is paused, a control is held, or you're in danger | Check **Idle viewing**, close any menus, and release the controls in a safe spot. |
| SC can't find a river or building | Nothing nearby fits the selected mode | Move closer to the subject or try **Scenic tour**. |
| Part of a distant view is missing at first | The chunks are still loading | Give the game a moment to load the terrain around the camera. |

<details>
<summary>Configuration file and defaults</summary>

SC saves your preferences in `config/some_cinematics.json` in your game directory. All durations are in seconds.

| Fields | Defaults | Purpose |
| --- | --- | --- |
| `auto`, `idle`, `idleSeconds` | `true`, `true`, `45` | Automatic scenes, idle viewing, and idle delay (5–3600) |
| `worldIntro`, `dimensionIntro`, `title` | All `true` | New world intro, first dimension visit, and title display |
| `travel`, `movieTravel` | `true`, `false` | Travel transitions and the longer travel sequence |
| `death`, `respawn`, `dream` | `true`, `true`, `false` | Death, respawn, and a bedside wake-up instead of the respawn dive |
| `sleep`, `rival` | Both `false` | Sleep transition when the night skips and a rival intro triggered by a compatible map |
| `reducedMotion`, `letterbox` | Both `false` | Reduced camera motion and cinematic bars |
| `radius` | `48` | Nearby search radius (24–96 blocks), not a limit on distant views |
| `preference` | `BALANCED` | Balanced framing, or favor people (`PORTRAIT`) or scenery (`SCENERY`) |
| `lockedSeed` | Unset | Fix the camera seed to a signed 64-bit integer. Clear it to randomize. |
| `introSeconds`, `travelSeconds`, `tourSeconds` | `90`, `18`, `45` | Intro (60–120), long travel (8–40), and scenic tour (20–90) |
| `deathSeconds`, `respawnSeconds` | `3`, `2.6` | Death (1–15) and respawn (1–8, one decimal place) |
| `afkSegmentSeconds`, `sceneSeconds` | `30`, `15` | Each AFK take (15–60) and other scenes (8–30) |

</details>

## Feedback and contributions

Report a problem on [GitHub Issues](https://github.com/SanZiNEO/Some-Cinematics/issues). Include your game, loader, IC, and SC versions, the steps to reproduce it, and what you expected to see compared with what happened.

<details>
<summary>Build from source and contribute</summary>

Use JDK `17` and Node.js `20` or later. Run these commands from the repository root. The first build needs internet access for Gradle and dependencies. If you have multiple JDKs, set `JAVA_HOME_17` to your JDK 17 directory.

```text
node scripts/build-target.mjs --list
node scripts/build-target.mjs all
```

The first command lists the [build targets](targets.json). The second builds all enabled targets. Install only the SC JAR for your loader from `dist/`:

- Forge: `SomeCinematics-forge-1.20.1-0.1.0.jar`
- Fabric: `SomeCinematics-fabric-1.20.1-0.1.0.jar`

Open an issue before making a large change. Fork the repository and work on a separate branch. Before opening a pull request, build both targets and try filming and replaying a take in game. Describe the change, the loader you tested, and how to verify the result.

</details>

Maintained by [ShanZhi](https://github.com/SanZiNEO). Built on [ImmersiveCinematics](https://github.com/SanZiNEO/ImmersiveCinematics). Licensed under the [MIT License](LICENSE).
