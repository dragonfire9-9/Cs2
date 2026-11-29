# Brick Client (beta) - Fabric 1.21.11

**Install:** drop `dist/brick-client-0.1.0-beta.jar` (repo root) into `.minecraft/mods/` next to
[Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11, and launch with Fabric Loader 0.18+ (Java 21).

Right Shift opens the menu in a world. Left-click a module to toggle it, right-click it for its options
(first row is its keybind: click it, press a key; Esc/Backspace or right-click clears).

![GUI](docs/gui.png)

## Opening animation
The first time you open the menu after launching the game, it builds itself:

1. **Bricks rise out of the floor** in front of you (only where you can actually see the ground), with brick-crumble particles and dust.
2. **They rumble**: each brick shakes harder and harder while dust drifts off them and the screen trembles.
3. **They launch and build a wall** row by row, tumbling through the air. Each one clacks into place with a spark burst.
4. **The wall fuses and gets painted black.** A molten-orange paint front sweeps across it, throwing sparks and sizzling.
5. **An orange outline is traced** around it from the top centre, with two glowing tracer heads, and the glow blooms in.
6. **It flies at the camera**: a wind-up, a tilt, then it binds to your screen with a flash, a shockwave ring, a burst of embers and a light sweep.

After that the panel floats after your cursor on an under-damped spring, like a puppy following you, with a gentle idle bob.
Click or press any key to skip. Turn it off, or replay it, in **Settings → Opening Animation / Replay Opening Animation**.

| Build | Paint & outline | Bind |
|---|---|---|
| ![](docs/intro-1.jpg) | ![](docs/intro-2.jpg) | ![](docs/intro-3.jpg) |

All sounds are vanilla sound events (brick, decorated pot, breeze, brush, fire, amethyst, beacon), layered and pitched, so no extra
audio files ship with the mod.

## GUI design
- Black glass panel (opacity follows *Menu Opacity*) with an orange gradient rim, a breathing soft orange bloom, an inner rim glow and a top sheen.
- Every shape is drawn by `gui/render/Mesh`: batched vector geometry with a one-physical-pixel alpha feather, so corners are
  smooth at any GUI scale. Glows use an additive blend pipeline.
- Smooth, time-based hover states on tabs, cards, buttons, sliders, mode pickers and search. The selected-tab pill slides between tabs.
  Cards lift and warm up on hover, and enabled modules glow.
- The panel is laid out at 720x410 and scaled to fit, so it looks the same at every GUI scale.
- Spring-in when opening, fade-out when closing, and ambient embers drifting up behind the panel.
- Default accent is **Brick Ember** (orange). The other accents in the Theme tab still work.
- The title screen got the same treatment.

| Options popup | Settings | Title screen |
|---|---|---|
| ![](docs/gui-popup.png) | ![](docs/gui-settings.png) | ![](docs/title.png) |

Tabs - Modules: Combat, Movement, DonutSMP, Visuals, Util, Misc, Bots. General: Settings, Configs, Theme, Socials.

## Build
Java 21 is required. The Gradle wrapper is included:

```
./gradlew build      # jar -> build/libs/brick-client-0.1.0-beta.jar
./gradlew runClient  # dev client
```

`settings.gradle`/`build.gradle` also list Google's Maven Central mirror, because some networks get 404s from `repo.maven.apache.org`.

`DevAutoTest.java` is a screenshot driver used to check the animation. It does nothing unless the `BRICK_AUTOTEST`
environment variable is set: `BRICK_AUTOTEST=1 ./gradlew runClient` creates a world, plays the intro and saves frames to `run/screenshots/`.

## Status
- Compiles against 1.21.11 (Mojang mappings, Loom 1.14, Fabric API 0.141.6). The menu, intro and title screen were run in a dev client and checked
  from screenshots. Sound playback was not heard: the test machine had no audio device.
- Build fixes vs. the original source: `ParticleStatus` moved to `net.minecraft.server.level`, `ChunkAccess#getBlockEntities` → `LevelChunk`,
  and a forward-reference error in `SchematicBuilderBot`.
- The bundled Fira Sans font files were missing from the source bundle and have been restored (Fira Sans Medium + ExtraBold, OFL, license in `ofl-firasans.txt`).
- The intro is drawn in the GUI pass: bricks are projected from world positions with the live camera, and their spawn spots are ray-checked so they are
  never drawn over walls. Real block, dust and ash particles are spawned in the world alongside.
- ESP modules draw outlines (glow) for entities and particles for blocks; there is no world-render hook, so no boxes.
- DonutSMP modules (Auto Tpa, Auction Sniper, Auto Spawner Sell, Auto Sell) are written from general knowledge of server
  chat/menu text and are untested against the live server.
- Bots tab: Mace PvP Bot, Sword PvP Bot, Schematic Builder Bot (.schem/.litematic/.nbt). Basic movement, no pathfinding.
- Not implemented: Fake Lag, Freecam, Fake Elytra, Fake Stats, Media Spoof, Animations, Container Preview, Villager Roller,
  Auto Combo, in-world skybox image.
- Quick Macro reads `macros` from config/brickclient.json (`{"key":"F6","command":"/home"}`). Friends are in the same file.
