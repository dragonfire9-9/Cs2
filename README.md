# Cataclysm: Natural Disasters (Fabric 1.21.1)

Natural disasters for Minecraft that physically affect the world, plus the **Disaster Remote**, a handheld
emergency control unit with its own first-person animations.

* **Loader:** Fabric 0.16+ with Fabric API 0.116.18+1.21.1
* **Minecraft:** 1.21.1  •  **Java:** 21
* **Release jar:** `build/libs/natural-disasters-1.0.0.jar`

## Features

### Disaster Remote (Blockbench model, first-person rig)
* The source model is `blockbench/disaster_remote.bbmodel`. It opens in Blockbench (Bedrock model format) and contains
  the geometry, both textures and every animation clip, including the event timeline.
* The model is exported to `assets/natural_disasters/geo/disaster_remote.geo.json` and
  `animations/disaster_remote.animation.json`. The mod has its own animation engine that loads these files at
  runtime. It supports keyframes with linear, Catmull-Rom and step interpolation, crossfades between clips and fires
  timeline events.
* The first-person rig has independent bones: the **right arm**, the **left arm**, the **left index finger**, the
  **device**, a separately animated **red button**, the **screen** and the **LEDs**. Both arms use the player's own
  skin, including sleeve layers. Slim skins are supported.
* Clips: `equip` (reach into the pocket, pull the device out, lift it, settle with a slight overshoot), `unequip`,
  `idle` (a 4 s breathing loop), `press` (the off hand comes in, the index finger extends, presses the button and the
  button moves down), `release` (the button springs back with a small overshoot and the hand withdraws),
  `inspect` (turn the device to show its side and back; bound to the **I** key) and `activate`.
* Sounds are tied to animation events: pocket rustle, mechanical click, release, screen beep and arming tone.
* Camera movement adds spring-damped sway, so the device lags slightly behind the view.
* **Live screen:** status (NORMAL / WATCH / WARNING / EMERGENCY), weather, temperature, wind, pressure and humidity,
  the armed disaster and level, the T-minus countdown, a scrolling line for the nearest active disaster, and a
  risk warning.

### Designating and firing (inspired by Stink-O's [Orbital Laser](https://github.com/Stink-O/orbital-laser))
* **Tap** the button (right-click) to open the **disaster wheel**. **R** also opens it.
* **Hold** the button to fire. The off hand reaches in while a ring fills around the crosshair in the disaster's colour,
  with a themed phrase such as `LOADING THE FAULT`. When the finger bottoms out the button, the disaster is designated
  **exactly where you aim**, up to `remoteRange` (160 blocks by default). Otherwise you get `NO TARGET IN RANGE`. You
  can also aim at water.
* While you hold the remote, the target is marked on the ground: the loaded disaster's footprint at true scale (dashed
  ring for everything it touches, solid ring for the area it destroys, plus its core), a turning reticle, and a pillar
  of light that tightens as you charge.
* The **loaded disaster's mark** sits over the hotbar, showing its icon, name, level and whether terrain damage is on.

### Disaster wheel
* The five categories (ATMOSPHERIC, HYDROLOGICAL, GEOLOGICAL, CLIMATIC, COSMIC) appear one at a time as blades
  around a hub. To change category, use the side arrows, the scroll wheel, the ← and → keys, or right-click.
* The **hub** maps the disaster you're pointing at from above and to scale: what it touches, what it destroys, its
  core or crater, distance rings, and **YOU** at the distance you are aiming from. Its **intensity** row (1–5) sits
  underneath.
* The **plate** below shows the live animated preview, what the disaster does to you, AREA, RUNS, RANGE, how many
  times you have **FIRED** it, and what this intensity level means. Each blade is marked LOADED or UNFIRED.
* **TERRAIN DAMAGE** (top left) switches block destruction for the whole server; it needs operator clearance if
  configured. **STAND DOWN** ends every active disaster. **DETAILS** opens the full interface described below.

### Control interface (DETAILS)
The full interface opens from the wheel's DETAILS button. It shows:
* all 15 disasters, each with an icon, a local risk bar and a threat rating;
* an animated preview of the selected disaster that changes with the chosen intensity;
* threat level, difficulty, a description, the number of active events nearby and an intensity selector
  (1 Minor → 5 Catastrophic) with a note on what each level does;
* a panel with current environmental readings;
* **ACTIVATE** → confirmation screen → device animation → server countdown → disaster forms.
  **STAND DOWN AREA** and **ALL CLEAR** stop disasters.
* Keyboard: ↑/↓ to choose a disaster, 1–5 to set intensity, Enter to activate, Esc to close.

### Disasters
Each one is a server-side simulation that persists with the world and syncs to clients.

| Disaster | Simulation |
|---|---|
| Tornado | Rankine vortex with tangential, inflow and updraft forces. Blocks break or lift according to how resistant they are, and lifted blocks orbit as debris. The tornado follows a meandering track and thins out as it dies. |
| Supercell | Lightning, gust front, hail core and tornadogenesis (it spawns real tornadoes). |
| Hurricane | Calm eye, eyewall wind profile, rain bands with lightning, roof and tree damage, coastal storm surge (drained afterwards). |
| Flash Flood | Finds the floor of a basin and fills it with water up to a rising level, including inside buildings. Currents push entities. The water recedes and the added blocks are removed. |
| Tsunami | Finds the ocean side and sends in a moving band of real water columns. The crest destroys weaker structures and leaves flooding behind, which drains when the wave ends. |
| Earthquake | Foreshock, main shock and aftershocks. Masonry cracks, glass shatters, unsupported blocks collapse and fissures open. It can trigger landslides and tsunamis. |
| Volcano | A cone rises out of the terrain, then erupts with lava fountains, volcanic bombs, lava flows and ash. At level 5 there is a pyroclastic flow. Lava cools to basalt and obsidian. |
| Wildfire | Wind-driven fire front, crown fire, ember spotting and scorched ground. |
| Blizzard | Snow builds up in layers, water freezes, fires go out and exposed creatures freeze (leather armour protects). |
| Sandstorm | Wall of sand driven by wind. It erodes plants, fills hollows with sand, and blinds or slows exposed players. |
| Meteor Shower | Meteors fall from one direction in the sky. Some burn up; the rest explode on impact and leave scorched craters with ore. Level 5 adds one large impactor. |
| Extreme Windstorm | Gusty straight-line winds that strip foliage, rip roofs and uproot whole trees. |
| Landslide | Finds the steepest nearby slope and slides its surface layers downhill as falling blocks. |
| Drought | Ponds evaporate, grass and crops die, players dehydrate, and wildfires can start. |
| Hailstorm | Hailstones whose size depends on intensity. They hurt entities and break glass, crops and leaves. |

Each intensity level changes the radius, force, duration, which block-resistance tiers can be destroyed, spawn
rates and side effects.

### Natural formation
A per-dimension environment model tracks a wandering wind field, barometric pressure, soil saturation from
accumulated rainfall, a drought index and seasons (spring, summer, autumn, winter; length is configurable).
Conditions such as temperature, humidity and convective instability are read at each player's position from the
biome, altitude, time of day, season and weather.
Every 10 s the risk for each disaster is calculated and rolled against a base rate. Global and per-type cooldowns
apply. Some examples: tornadoes form from supercells, floods follow heavy rain, wildfires need dry and hot
conditions, blizzards form in cold winter weather, and earthquakes and volcanoes are geological, so weather does not
affect them. The same risk values appear in the menu and on the device.

### Visuals and audio
* Layered funnel meshes with debris clouds and rotating wall clouds, supercell mesocyclones, the hurricane's spiral
  cloud shield and eyewall, volcanic ash columns with umbrella clouds, wildfire smoke plumes and a curling tsunami
  crest.
* Atmosphere: fog density and colour that change with each disaster (whiteout, dust wall, ash, rain), darker sky and
  clouds, lightning flashes, colour grading and a vignette.
* Camera shake for earthquakes, eruptions and nearby tornadoes.
* Particles limited by a budget: wind-slanted rain streaks, blowing snow and sand, ash fall, embers, funnel dust,
  debris, leaves, spray and shockwave rings.
* 27 synthesized sounds with distance mixing and looping, plus HUD emergency alerts with a siren.

### Performance and safety
* There is a global limit on block changes per tick (`maxBlockChangesPerTick`), and work above the limit is
  queued. There is also a debris entity cap.
* Disasters never force chunks to load. They only act in loaded chunks and dissipate if they move into unloaded
  terrain.
* Block entities (chests and so on) are protected by default, and destroyed blocks drop no items by default to
  avoid item lag.
* The client particle budget scales with the vanilla particle setting.

## Configuration
The config file is `config/natural_disasters.json`. It is created on first launch, and `/disaster reload` reloads
it. Options include natural frequency, cooldowns, maximum natural intensity, block destruction on or off, the
per-tick block budget, the debris cap, weather control, block-entity protection, whether the remote requires op,
countdown length, seasons, per-disaster on/off switches, and client settings for particle density, shake strength,
fog, colour grading, lightning flashes, meshes, sounds and HUD alerts.

## Commands (op level 2)
`/disaster start <type> [1-5] [pos]` • `/disaster stop` • `/disaster list` • `/disaster conditions` •
`/disaster natural on|off` • `/disaster reload`

## Crafting
```
 L      L = lightning rod
I G I   I = iron ingot, G = glass pane
I R I   R = block of redstone
```
The remote is also in the "Natural Disasters" creative tab.

## Building
Requirements: JDK 21. Gradle 8.14 is used through the installed `gradle` command.
```
gradle build                     # -> build/libs/natural-disasters-1.0.0.jar
gradle runClient                 # development client
gradle runAutotest -PndScript=remote|disasters|full   # scripted visual test, writes screenshots
```

### Regenerating assets
All art and audio is produced by the scripts in `tools/` (Python 3 with numpy, Pillow and scipy, plus ffmpeg with
libvorbis):
```
python3 tools/gen_assets.py      # model, animations, .bbmodel, textures, particles, sounds
```
`tools/rig.py` defines the device geometry and authors the animation clips by solving arm poses so the hand stays
on the device grip and the fingertip lands on the button. `textures.py` paints the textures procedurally and
`sounds.py` synthesizes the audio.

## Cinematic rendering

- **Post-processing** (`cinematicPostFx`: FULL / LITE / OFF): bloom with film halation, god rays from the sun, lightning and volcanic vents, depth-based aerial haze, heat shimmer, filmic tone curve, teal-orange split tone, per-disaster grade, vignette and film grain.
- **Soft volumetric particles** (`softParticles`): smoke, dust, flame, spray and funnel debris use a linearly filtered 512px sprite sheet. They are sorted back-to-front, never write depth, fade near the lens, and burn additively for fire. Eruption columns are underlit by the vent. While a disaster is active, vanilla large smoke is converted to the same soft style.

## Catastrophes (disaster fusion)

When two disasters' areas collide, they fuse into one hybrid catastrophe, such as a Firenado (tornado + wildfire), Megathrust (earthquake + tsunami), Magma Cyclone, Steam Cataclysm, Extinction Event or Glacial Eruption. There are 50 named pairings, and any other pairing becomes "<A>-<B> Catastrophe".

- **Behaviour:** the pair shares one centre and keeps simulating together, so the fire really burns where the tornado goes. A stationary disaster anchors the pair and captures a moving one. Both rise one intensity level (max 5) and get 45 extra seconds.
- **Near-misses:** moving disasters that pass close by are drawn into each other.
- **Parent and child:** a disaster never fuses with one it spawned, such as a supercell's tornado.
- **Effects:** a shockwave, flash, camera kick and merge stinger, then a "CATASTROPHE" title card. A double-helix vortex shows both elements, with pair-specific effects: flames climbing a firenado, white steam billows, lava fountains, waterspouts.
- **Config:** `disasterMerging` (server).

## Sound design and countdown

- **Accent sounds:** every disaster has its own synthesized accent sound, placed in 3D. Examples: tornado debris crashes, close thunder cracks, the tsunami's wave break, ground cracks, rockfalls, eruption blasts, exploding trees, meteor sonic booms, ice cracks, flood surges and splitting earth.
- **Arrival stinger:** a deep brass hit plays when each disaster forms, along with an establishing burst of effects.
- **Countdown** (`cinematicCountdown`):
  - Cinema bars and pulsing edge glow.
  - A giant numeral with a red/cyan split inside a draining targeting ring.
  - "T-MINUS", the disaster's name and level, "TARGET LOCKED" and pips for each second.
  - Rising metallic ticks over a riser.
  - At zero, a brass "braam" plays with a flash and a "DEPLOYED" title.
