# Nova Client

Lightweight PvP & DonutSMP client for **Minecraft 26.2 (Fabric)**, inspired by Kuro / Prestige Client.
All code and icons in this project are original; the bundled fonts are SIL OFL (see below).

> Working name **Nova** (`dev.nova.client`, mod id `nova`) — you can rename it at any time.

---

## Download (Nova Client Setup) and GitHub

- **Website:** **[proredniender.github.io/NovaClient](https://proredniender.github.io/NovaClient/)** — feature tour, screenshots and downloads.
- **Showcase video (1080p60):** **[NovaClient-Launcher-Showcase-1080p60.mp4](https://github.com/ProredniEnder/NovaClient/releases/download/v0.1.0-alpha/NovaClient-Launcher-Showcase-1080p60.mp4)**.
- **Windows installer (recommended):** download `NovaClient-Setup-0.1.0-alpha.exe` from the **[Releases](https://github.com/ProredniEnder/NovaClient/releases)** page, run it, pick an install folder and finish. The installer creates Desktop and Start Menu shortcuts ("Nova Client" and "Run Setup Wizard") and can launch Nova Launcher right away.
- **Portable package (no install, no Java/Gradle/Fabric installer required):** download `NovaClient-Friend.zip` from **[Releases](https://github.com/ProredniEnder/NovaClient/releases)**, extract it anywhere and run `Start Nova.bat`. The zip contains `NovaLauncher.jar`, the Nova mod, Fabric API, performance mods, a bundled Java 25 runtime and `Start Nova.bat`; the first launch opens the Setup Wizard.
- **Full source code:** this repository — the mod (`src/`), the launcher (`launcher/src/`, `launcher/resources/`), the installer script (`installer/`), Gradle configuration and scripts (`make-friend.ps1`, `make-installer.bat`, `launcher/build.bat`, ...).
- **Build from source:** requires **JDK 25** (e.g. Temurin 25) and `JAVA_HOME` set (or set `org.gradle.java.home` in `gradle.properties`). Then:
  - `gradlew build` — builds `build/libs/nova-client-0.1.0-alpha.jar`
  - `launcher\build.bat` — builds `launcher\NovaLauncher.jar`
  - `make-friend.bat` — builds the portable package `dist\NovaClient\` and `dist\NovaClient-Friend.zip`
  - `make-installer.bat` — builds `dist\NovaClient-Setup-0.1.0-alpha.exe` (requires [Inno Setup 7](https://jrsoftware.org/isinfo.php), i.e. `ISCC.exe` on PATH or in the default install folder)
- **Website source:** `docs/` (static HTML/CSS/JS, served via GitHub Pages).

---

## What's inside

### UI (Kuro / Prestige style)
- **Fonts:** **Nunito** (SemiBold/ExtraBold) for the whole UI + **Crimson Text Italic / Bold Italic** for slanted serif page titles ("Base Finding Modules", "Themes", ...). All fonts are pre-rendered anti-aliased bitmap atlases (`assets/nova/fonts/*.json`, PNGs in `textures/gui/`), tinted with the active theme color.
- **Anti-aliased rounded corners** (9-slice textures `round_xs/sm/lg`), **soft shadows** (`shadow.png`) and **vector line icons** (`icons.png`, 26 icons in the reference style: eye, crossed swords, chevrons, person, house, wrench, sliders, palette, folder, keyboard, crown, list/grid, chevron ...).
- **ClickGUI** (Right **Shift**, also works on the title screen):
  - dark glass panel with a sidebar with its own bordered panel, crown and the label `Nova / RELEASE 0.1.0`;
  - **MODULES** sections: All, Render, Combat, Movement, Player, Base Finding, Misc; **GENERAL**: Settings, Themes, Configs, Keybinds, Mods (with module counters);
  - search bar (smooth custom rendering + blinking cursor), filters **All / Enabled**, **list / grid** view toggle;
  - module cards: name (Nunito ExtraBold), description, toggle switch and chevron for settings; clicking a card in grid view opens it in list view;
  - smooth animations (opening, hover, toggle, expansion, smooth scroll, slide-in pages, sliding sidebar highlight pill, 280 ms theme color cross-fade);
  - **sub-pixel text rendering** (each glyph is positioned individually so letters do not jump up/down) and fixed artifacts (white squares on logo highlight and HUD editor grid).
- **UI Scale:** in **Settings → Interface → UI Scale**, the `-` / `+` buttons (70 %–150 %, step 5 %; clicking the percentage resets to 100 %) change the size of the **entire UI**: ClickGUI, HUD elements, toasts and the SusChunks overlay. Saved in `config/nova/config.json` (`uiScale`).
- **10 themes**: Vault, Cobalt, Mauve, Sage, Sand, Ink, Wine, Plum, Ember, Ocean.
- **HUD Editor** (Left **Alt**) and **HUD** (smooth font, soft shadows): Watermark, ArrayList, Info (FPS/PING/COORDS), **Donut Region** (9×9 region map), **Base Radar**, **Sus Chunks** (list of suspicious chunks), **Staff Online** (staff detected by Staff Detector).
- **Toast notifications**: compact, slide-in, with line icons.

### Visual themes — skybox, Home and Loading screen
- **8 visual themes** (separate from the 10 UI color palettes): **Nebula Night**, **Aurora Veil**, **Moonlit Peaks**, **Void Storm** (night) and **Zenith Day**, **Golden Hour**, **Alpine Morning**, **Sakura Dawn** (day). Each has **two skyboxes (day + night)** — procedurally generated equirectangular textures (`assets/nova/textures/environment/sky/<id>_day.png` and `_night.png`, 1536×768) and its own Home/Loading background (`assets/nova/textures/gui/visuals/bg_<id>.png`, 1344×768).
- **Skybox animations:**
  - the sky slowly rotates (clouds/constellations drift; speed depends on the theme) and gently pulses;
  - **shooting stars**: on the night side a comet with a tail occasionally streaks across (procedural `shooting_star.png` texture) — in all themes except the storm;
  - **the sun and moon are part of the skybox**: vanilla sun/moon/stars and the sunrise fan are hidden when the custom skybox is active; every day texture has its own sun and every night texture its own moon (full or crescent, e.g. Nebula Night, Void Storm, Sakura Dawn);
  - **Void Storm**: a dark storm skybox with **real rain in the world** (a mixin into `WeatherEffectRenderer` adds rain columns around the player — nothing is glued to the screen; it works even when the server has no rain) and **lightning** (2 procedural flashes on 128×512 `lightning_bolt*.png` textures, a double pulse every ~4.6 s, lighting up the sky and fog).
- **Custom Skybox**: in the Overworld it replaces the vanilla sky disc and star field with a dome (56×16 segments, radius 100) via the vanilla `END_SKY` pipeline — no custom shaders. The day and night textures cross-fade smoothly at sunrise/sunset (alpha crossfade via ColorModulator) and `FogRenderer` tints the fog with the theme horizon color. Overworld only (Nether/End stay vanilla); toggle with *Custom Skybox*.
- **Sky Time**: `AUTO` (follows world time), `DAY` or `NIGHT` (forced preview).
- **Nova Home**: when *Custom Home* is enabled, replaces the vanilla TitleScreen with a custom main menu — selected theme background with a slow pan and animated sparkles (stars for night themes), big *Nova Client* title (Crimson Text Italic), buttons **Singleplayer / Multiplayer / Nova Client / Options / Quit Game** (Enter = Singleplayer) and a **VISUALS 01 / 08** card with a preview, description and ◀ ▶ buttons for instant theme switching (plus *Customize* → ClickGUI Visuals). It also returns after closing the ClickGUI (Esc).
- **Nova Loading Screen**: while connecting to a server (`ConnectScreen`) and loading a world/terrain (`LevelLoadingScreen`) a full-screen screen in the selected theme is shown: soft fog/background, floating **Nova emblem** (nova star with an orbit), thin ellipse, spaced-out **NOVA** text, a progress bar and `LOADING — xx%` (real percentage for world loading, an animated approximation for server connecting).
- **ClickGUI → Visuals** (a separate sidebar page): hero banner with the current theme artwork and `VISUALS 01 / 08` label, a grid of 8 cards (preview, name, NIGHT/DAY, description) and toggle/cycle options: *Custom Skybox*, *Sky Time*, *Custom Home*, *Custom Loading Screen*. Saved in `config/nova/config.json` (`visualTheme`, `customSky`, `skyTime`, `customHome`, `customLoading`).
- **Nova icon and branding**: a new original icon (nova star with an orbit on a purple space background, a ring around the star — no white seam) — `icon.png` / `icon.ico` in the mod and the launcher; desktop shortcuts and the project use `launcher/resources/assets/nova-client.ico`. The emblem (white nova star) is also used in the launcher title bar, the ClickGUI sidebar (instead of the old crown), the HUD watermark and the Home/Loading screen. If Windows still shows an old icon on the desktop, click the desktop and press F5 (refresh icon cache).
- **Mipmapped fonts**: every font has 7 pre-baked atlases (em 88, 64, 44, 32, 22, 16, 11 px; `font_*_NN.png`); `NovaFont` picks the best atlas for the physical pixel density (GUI scale × UI scale × pose), so text is neither blurry nor blocky at any window size. The launcher renders its UI in physical pixels (HiDPI 1.25×/1.5×), so fonts and shapes are crisp there too.

### Modules
| Category | Modules |
|---|---|
| Combat | Auto Clicker, Trigger Bot, Aim Assist, **Crystal Aura**, **Anchor Aura**, **Auto Totem** |
| Movement | Sprint |
| Render | Fullbright (lightmap mixin — does not touch `options.txt`), Zoom, **Slow Hand**, **Player ESP**, **Trajectories [BETA - inactive]** |
| Misc | **FPS Boost**, **DonutSMP Mode**, **Bypass**, **Auto Armor**, **Fast Place**, **Fast EXP**, **Auto Tool**, **Nova Sounds** (music + SFX), **Nova Pause** (custom Esc menu) |
| Base Finding | **BaseHunter**, **Sus Chunks [BETA - inactive]**, **Chunk Loader [BETA - inactive]**, **Storage ESP**, **Block ESP**, **Item ESP**, **Netherite Finder**, **Spawner Finder**, **Portal Finder**, **Stash Finder** |
| Player | **Free Look**, **Staff Detector** |

### FPS Boost
One toggle lowers demanding vanilla settings and restores them when disabled: Particles → Minimal, Clouds → Off, View Bobbing → Off, Entity Shadows → Off, Smooth Lighting (AO) → Off, Vignette → Off, Entity Distance → 60 %, Clamp Render Distance → 8 chunks. Plus 9 curated performance mods (Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, MoreCulling + Cloth Config, Krypton, BadOptimizations), installable in the **Mods** tab or with `installPerfMods` / `installClient`. Sodium is pinned to **0.9.2** and MoreCulling to **1.8.2** so the set stays compatible with Iris Shaders 1.11.4 for Minecraft 26.2 (newer Sodium breaks Iris ≤1.11.4, while MoreCulling 1.8.3+ requires that newer Sodium).

**Optional Kangetsu Lyrics (Spotify lyrics).** The Setup Wizard and the Launcher **Mods** tab let you choose whether to install the third-party **Kangetsu Lyrics** mod by Kangetsu (`kangetsulyrics`, Minecraft 26.2 Fabric), off by default. It is **not bundled or reuploaded** with Nova — its license is All Rights Reserved and only permits downloading from its official pages. When selected, Nova Launcher downloads the official file from CurseForge (`https://www.curseforge.com/minecraft/mc-mods/kangetsu-lyrics`), verifies its SHA-1 hash and copies it into the Fabric profile; when unselected, the launcher removes it again. If a newer Kangetsu Lyrics jar is already installed (for example a 3.0 build), the launcher keeps it and never downgrades it to the official 1.3.0 file.

### Base Finding: BaseHunter + point finders (Sus Chunks, Chunk Loader and Trajectories are BETA)
- **Underground Only (BaseHunter, on by default) / Only Below Ground (Sus Chunks, OFF by default):** when enabled, the scanner counts only blocks **strictly below the natural ground surface** — for every chunk column (`GroundUtil.surfaceMap`) it finds the highest natural terrain block and counts only blocks below it. For Sus Chunks it is off by default so it evaluates **everything the server actually sends** (surface traces + unmasked underground blocks) — like working DonutSMP chunk finders (Kuro, Glazed, Wizzy, Krypton).
- **BETA modules (Sus Chunks, Chunk Loader, Trajectories):** they stay in the module list with a **BETA** badge (`isBeta()`), but they are **inactive** — clicking the toggle does not enable them (a *Beta — currently inactive* toast is shown). `SusChunksModule` does not scan or draw any overlay/HUD findings, `ChunkLoaderModule` does not rewrite movement packets, block chunk packets or detect teleports. **Trajectories (pearl throw):** pearl flight/landing prediction has been removed; the module is BETA and inactive, so it draws neither a path nor a landing marker. You can clear the old saved cache with `/nova sus clear`; `/nova sus` warns that the module is in beta. DonutSMP Mode no longer enables Sus Chunks.
- **Spawner Finder:** scans loaded chunks in a radius (default 8 ch) and finds **monster spawners, trial spawners and vaults**; stores markers in `config/nova/finders.json` (separately per server and dimension) and sends a chat/toast message with coordinates. Settings: Scan Radius, Only Below Ground (on by default), Chat Alert, Toast Alert.
- **Portal Finder:** finds **Nether portals** (`nether_portal`) and **End portal frame** blocks; records center coordinates and the Y range. Scans above ground too by default (Only Below Ground = OFF). Stored in `finders.json`.
- **Stash Finder:** counts containers in a chunk (chest, trapped chest, barrel, ender chest, hopper, dispenser, dropper, shulker box — a shulker box counts as 2) and flags the chunk when the total reaches *Min Containers* (default 4, range 2–20). Underground only by default. Stored in `finders.json`.
- **Commands for them:** `/nova finders` (or `/nova finders spawner|portal|stash`) lists the nearest markers on this server; `/nova finders clear` (or with a type) deletes them. BaseHunter also has a **Workstations** setting (crafting table, smithing table, grindstone, stonecutter, loom, cartography table, fletching table, lectern, composter) and recognizes crafters, trial spawners, vaults and decorated pots.
- **BaseHunter:** rates a chunk's *base potential* from storage, redstone, crafted beehives, farms and deep light sources (underground); when the score exceeds *Min Score* (default 16) it sends coordinates to chat + toast and saves the base in `config/nova/bases.json`. Commands `/nova bases` and `/nova bases clear`. Only bases within **512 m** are searched/shown; older far-away saved entries are hidden (and removed by `/nova bases clear`).
- **Sus Chunks (BETA, inactive):** the archived design searched for **suspicious chunks** and computed a **probability percentage (0–99 %)** that a chunk contains a base:
  - points by category: `machines` (hoppers, pistons, observers, furnaces, enchanting tables, redstone ... up to +85), `storage` (chests, shulkers, barrels, ender chests ... up to +70), `built blocks` (planks, stairs, slabs, glass, concrete, bricks, iron blocks ... up to +55), `light` (artificial light sources below Y 0, up to +25), `farms` (beehives, honey blocks, melons/pumpkins, up to +25);
  - percentage: `100·(1 − e^(−points/45))`, capped at 99 %; with no machines or storage (only built blocks, e.g. a village) the percentage is at most 34 %;
  - labels: **Very likely base** (≥85 %), **Likely base** (≥65 %), **Suspicious chunk** (≥45 %), **Possible activity** (≥25 %);
  - **3D overlay**: pink chunk outline in the world, a floating card (`Very likely base 95%`, direction+distance, progress and breakdown `+70 storage 24`, `+55 built blocks 321`, ...), a **Sus Chunks** HUD list and a `Base 95% / 25m N` pill above the hotbar;
  - **Look-at panel:** when you aim at a flagged chunk (the look ray hits the chunk column; tolerance up to `maxY + 40`), Sus Chunks shows a detailed panel with a ring and score breakdown; for **BaseHunter** only a **tiny compact chip** appears at the top of the screen (score, distance + direction, X / Y range / Z). The box of the chunk you are looking at is highlighted;
  - **Suspicious chunk HUD list**: dark glass card with an accent line, finding counter, rows with a colorful % badge, direction+distance and a thin progress bar colored by percentage; the pill above the hotbar has a colored border and accent;
  - settings: Scan Radius (10 ch), Min Percent (35 %), Only Below Ground (off by default), Show Boxes / Info Card / Pill.
  - **Permanent peak memory:** for every chunk (per server and dimension) the **highest percentage the chunk has ever reached** is stored permanently together with the point breakdown, Y range and timestamp — in `config/nova/sus_chunks.json`. Later weaker scans (re-mask, fog, another mode) **never lower or delete** the value; it survives chunk unloads, relogs and game restarts. Commands `/nova sus` and `/nova sus clear`.
  - **Extended surface traces:** besides the existing categories the scanner recognizes cobblestone / cobbled deepslate (mining traces), obsidian, ladders, scaffolding, chains, iron bars, signs, banners, beds, workstations (crafting table, smithing table, loom, stonecutter, grindstone, cartography table, fletching table, lectern, composter, cauldron, crafter) and crops/farms (farmland, wheat, carrots, potatoes, beetroots, sugar cane, nether wart, sweet berries, hay, melon/pumpkin stems, cocoa ...).
  - Natural structures that cause false positives (amethyst geodes, bamboo, kelp, sweet berries, sugar cane, magma, crying obsidian, copper/tuff trial chambers, deepslate bricks ancient cities, nether bricks, prismarine, purpur, mossy ...) are excluded from counting.
  - **Continuous refresh:** every chunk in range is re-analyzed every ~5 s (and immediately on movement/teleport/dimension change), so the scanner notices blocks the server sends later (e.g. when DonutSMP anti-ESP unmasks a chunk). Findings are kept as permanent peaks and are not deleted automatically.
  - **Visible BaseHunter markers (reduced UI):** BaseHunter bases are drawn as blue 3D chunk boxes with a **very small** card (`BASE 17`, direction+distance, X/Z), a **small** pill `BASE 17  8m S` above the hotbar, a small edge-of-screen arrow when the nearest finding is off-screen, and a compact chip at the top when looking at a base. The *Base Radar* HUD is reduced to a single line (`BASE 39  8m S`). When the module is enabled in the profile, the *Base Radar* and *Sus Chunks* HUD elements are enabled automatically on startup.
- **Chunk Loader (BETA, inactive):** the entire description below is archival; the module is currently disabled (it does not send a fake Y and does not block chunk packets). DonutSMP anti-ESP hides blocks under the player at packet level (replacing them with stone/deepslate/air) until the server thinks you are above ground; only when the server-side Y drops below ~0 do the chunks around you get unmasked and real blocks sent. Chunk Loader rewrote outgoing movement packets (`LocalPlayer.sendPosition` mixin) so the server received a gradually falling fake Y (step ≤ 9 blocks/tick; default down to **Y −51**) while the client stayed visually where you are. When the fake Y reached the target, the server unmasked the chunks under your real X/Z and BaseHunter/Sus Chunks restarted (Trigger Rescan). On disable, the fake Y smoothly climbed back to the real one; on server setback/teleport (`ClientPacketListener.handleMovePlayer` mixin) the descent resynced. It worked in pulses: after reaching Spoof Y it held `Hold Ticks` (default 80 ticks = 4 s), then climbed back, waited `Pause Ticks` (40 ticks) and repeated. `Abort on Damage` (on by default) cancelled the pulse on damage; `Keep Unmasked` (on by default) rejected later anti-ESP re-mask chunk packets (`ClientboundLevelChunkWithLightPacket` mixin) for chunks that already gave a real finding. **Setbacks and "Teleport ignored" kicks:** DonutSMP anti-cheat (Vulcan) responds to a fake Y with position corrections (setbacks). If the client ignores those teleports (old *Ignore Setbacks* option), DonutSMP **kicks** the player with "Teleport ignored". Therefore the default `Cancel Teleports` setting is **OFF**: teleports go through the vanilla handler (no kick) and every setback during spoofing ends the current pulse and immediately starts a new descent from the new real position (with `Fall Boost`). If the anti-cheat rejects 8 pulses in a row, spoofing **automatically stops** (chat message). `Gravity Fall` (on by default): descent uses vanilla falling physics (`v = (v + 0.08) · 0.98`, terminal speed ~3.92 b/t) instead of a constant 8 b/t. `Fall Boost` (default 1.6 b/t): initial falling speed at the start of a pulse. **Legit path:** while the module is enabled, `Keep Unmasked` and the scanner also work without spoofing — go below Y 0 (cave / dig down) and unmasked chunks stay after returning to the surface. Settings: Spoof Y, Step, Hold Ticks, Pause Ticks, Cancel Teleports, Gravity Fall, Only on DonutSMP, Trigger Rescan, Keep Unmasked, Abort on Damage, Chat Feedback. **Warning:** modifying the server-side Y without real movement is exactly what movement anti-cheats (Vulcan) check — the bypass is experimental and used at your own risk.
- **DonutSMP Mode:** with one click enables BaseHunter, FPS Boost, Sprint, and the Donut Region + Base Radar HUD elements (Sus Chunks is BETA and is not enabled; Trajectories is BETA and is not enabled).

### Prestige-inspired modules (original Nova code)
After comparing with Prestige Client (119 modules) we added 10 modules covering its base-hunting and useful PvP/utility features, plus our own **Netherite Finder** (ancient debris in the Nether), **Nova Sounds** (original music + sound effects), **Nova Pause** (custom Esc menu with scene, performance and clock cards) and **Spawner / Portal / Stash Finder** — **33 modules** in total (3 of them BETA and inactive: Sus Chunks, Chunk Loader and Trajectories):
- **Storage ESP** (Base Finding): draws glowing 3D boxes around storage the server actually sends — chests, trapped chests, ender chests, barrels, shulker boxes, hoppers, dispensers, droppers, furnaces and brewing stands. Colors by type, labels with name and distance, optional tracers; range 128 m, max 120 boxes. DonutSMP anti-ESP hides underground storage until you are below Y 0 or the chunk is unmasked.
- **Block ESP** (Base Finding): scans chunk sections for spawners / trial spawners / vaults, amethyst (budding + clusters), portals, ancient debris, utility blocks (enchanting table, beacon, lodestone, respawn anchor, conduit) and optionally valuable ores (only what the server actually sends). Obsidian and crying obsidian are intentionally **not** detected (too many hits). Toggle groups, Min/Max Y, range 96 m, max 100 boxes, labels/tracers.
- **Item ESP** (Base Finding): glowing boxes + floating labels (`64x Diamond`) for dropped items through walls, colors by rarity (common/uncommon/rare/epic), optional *Only Valuable*, range 64 m, max 48.
- **Netherite Finder** (Base Finding, Nether only): marks chunk sections (16×16×16) where **ancient debris is hidden**. For every received chunk packet it reads the raw section palettes (block states + biomes) and checks whether the palette contains `ancient_debris` while the data uses it **0 times** — a palette leak under anti-XRay. Such sections are marked **gold** (`Ancient Debris?  chunk X, Z  Y 16-31`); sections where ancient debris is really sent (used > 0) are marked **green** (`Ancient Debris`). Works only in the Nether (including custom Nether dimensions such as DonutSMP `smp_nether`). Settings: Range (256 m), Max Render (64), Labels, Tracers, Show Hidden, Show Confirmed. The module only reads newly received chunk packets — enable it, then move / relog (or F3+A) to capture already loaded chunks; findings last for the current session.
- **Player ESP** (Render): boxes around other players through walls, color by health, label `name 18.5 HP` + distance, optional tracers, *Ignore Invisible*.
- **Trajectories [BETA - inactive]** (Render): pearl throw has been removed; the module is listed with a BETA badge but cannot be enabled and draws no path or landing prediction.
- **Auto Totem** (Combat): keeps a Totem of Undying in the offhand - a totem from the hotbar is swapped with one SWAP click, from the main inventory with a PICKUP sequence (source -> offhand -> old offhand item back). Hotbar totems swap with one SWAP click; main-inventory totems use two quick PICKUP clicks on consecutive client ticks (~50 ms, with the old offhand item returned on the next tick if needed) and the retry delay defaults to 0 ms, so it reacts on the very next tick after a totem pops. *Trigger Health* (20 = always), *Hotbar First*, *Open Inventory* (default off: swaps silently with the inventory closed / container 0, so no inventory screen flashes; turn on to open the Minecraft inventory while swapping). Also works when you already have your inventory open.
- **Auto Armor** (Misc): compares inventory armor with worn armor (armor points + 0.5×toughness, enchant and durability bonus) and equips the best item for each slot (helmet/chest/legs/boots) via a 3-click sequence; *Keep Elytra* is on by default so it does not replace an elytra while flying.
- **Fast Place** (Misc): shortens the vanilla right-click cooldown (4 ticks) while holding right-click; *Min Speed* / *Max Speed* (0–4 ticks, random after each placement), *Blocks Only* (on by default). Mixin `MinecraftUseDelayMixin` on `Minecraft.handleKeybinds`.
- **Fast EXP** (Misc): *Manual* — faster XP bottle throwing while holding right-click; *Automatic* — when Mending gear is damaged, selects an XP bottle from the hotbar, throws it with a random delay and restores the previous slot after repair.
- **Auto Tool** (Misc): while mining a block, selects the best tool in the hotbar (first one that can harvest the block, then highest mining speed) with a random delay.
- **What we intentionally did NOT add:** *XRay* and *Ore Simulation* (Prestige uses the world seed; DonutSMP hides/shifts the seed and coordinates, so they do not work there — Block ESP / Storage ESP replace them), and blatant cheat modules (Kill Aura, Reach, Velocity, Backtrack, Silent Aim, Hitboxes, Criticals, Fast Bridge, Fake Lag ...) which would almost certainly get you banned on DonutSMP. We also do not have separate modules for things Nova already covers: *Free Look* = Free Look, *Sprint* = Sprint, *Auto Clicker* = Auto Clicker, *Aim Assist* = Aim Assist, *Triggerbot* = Trigger Bot, *Auto Crystal / Obby Crystal* = Crystal Aura, *Anchor Macro/Placer/Exploder/…* = Anchor Aura, *Render Optimizer / Full Bright* = FPS Boost + Fullbright, *Ambience / Weather* = Visuals skybox/weather themes.

### Nova Sounds (Misc) — original music and sound effects
All music and sound effects are **originally synthesized for Nova** (numpy synthesis → OGG Vorbis, no third-party copyrighted works) and live in `assets/nova/sounds/` with definitions in `assets/nova/sounds.json`; they are registered as `nova:menu_music`, `nova:ui_open`, `nova:ui_close`, `nova:ui_click`, `nova:toggle_on`, `nova:toggle_off`, `nova:notify`, `nova:found`.
- **Menu Music** (`menu_music.ogg`, 57 s loop, 84 BPM ambient/electronic track "Nova Horizon"): plays as looping music on the main menu (Nova Home / TitleScreen and other menus until a world is loaded), automatically mutes vanilla menu music, stops when joining a world/server and starts again when returning to a menu. Uses Minecraft *Music* volume slider × *Music Volume* module setting.
- **UI sound effects** (if *UI Sounds* is enabled): opening ClickGUI (`ui_open`), closing (`ui_close`), GUI clicks (`ui_click`), module toggle on/off (`toggle_on`/`toggle_off` — including via keybind), Staff Detector notification (`notify`) and base / hidden ancient debris found (`found`, with a 2.5 s cooldown).
- Module settings: **Menu Music** (on by default), **Music Volume** (55 %), **UI Sounds** (on by default), **SFX Volume** (70 %).
- `Nova Sounds` is already enabled in your profile; the module also runs on menus (NovaClient tick), so you hear the music immediately when the game starts.

### Nova Pause (Misc)
When the **Nova Pause** module is enabled, **Esc in game** (and every vanilla `Gui.setPauseScreen` call, e.g. focus loss) opens the custom **Nova Pause** screen instead of the vanilla menu (`GuiPauseScreenMixin`). The screen follows a sleek dashboard design (fits a 1280×720 virtual grid, scales automatically):
- **Left column of cards** (each can be disabled in module settings):
  - **Scene check** — dimension, biome and chunk/coordinates; click opens the Base Finding page in ClickGUI.
  - **Performance** — FPS, ms/frame and RAM % (real-time).
  - **Clock & Weather** — local time, date and a weather icon (sun/moon/rain depending on time and world weather).
  - **User card** — your skin head (2D face from the skin texture), name and "You"; click opens the Player page in ClickGUI.
- **Center:** your 3D player model (same render as in the inventory) and a name pill with name + "You". While Nova Pause is open the vanilla HUD (hotbar, hearts, chat) and the first-person hand are hidden (`HudPauseHideMixin`, `HandPauseHideMixin`) so the world behind the menu stays clean; they return automatically on close.
- **Right column:** MULTIPLAYER/SINGLEPLAYER label, server/world name, "N online • P ms", status (Not paused / Paused), a big **Back to Game** button, **Options** (vanilla options), **Advancements**, **Statistics**, **Mods** (Nova Mods + Modrinth browser), **More** (expands to: Nova ClickGUI, Social Interactions), and **Disconnect** / **Save & Quit to Title** (red button). Esc closes the menu and returns to the game.

- **Nova Pause** settings: Scene Card, Performance Card, Clock Card, User Card, Player Model (all on by default). The module is already enabled in your profile.

### Free Look (Player)
Hold the key (**default V**, changeable in module settings) and move the mouse — the camera turns while your body and movement direction stay unchanged. On release the view smoothly returns to the player's real view. Works through `EntityTurnMixin` (mouse movement is not passed to the player) and `CameraFreeLookMixin` (offset applied only to the camera); settings *Key* and *Sensitivity*.

### Crystal Aura & Anchor Aura (Combat)
- **Crystal Aura**: automatically places End Crystals on obsidian/bedrock near the target and immediately hits (explodes) them. Uses normal player interactions (`gameMode.useItemOn` / `gameMode.attack`) — no movement hacks. Settings: Target Range, Place Range, Break Range (up to hitbox edge), Place/Break Delay, Self Safe Distance, Rotate, Swap Back.
- **Anchor Aura**: places a Respawn Anchor near the target, charges it with glowstone (4 charges) and activates it to explode (Overworld/End only; stops in the Nether). Settings: Target/Place/Action Range, Place/Action Delay, Self Safe Distance, Auto Place, Rotate, Swap Back.
- Both modules pick a target once per action (no target hopping), check line of sight and reach, and with **Bypass** enabled they aim smoothly and only act when the crosshair is close enough.
- **Smart combo when both are enabled:** Crystal Aura and Anchor Aura share an arbiter so they do not fight over aims and hotbar swaps. An anchor that is already placed is always finished first (charged and detonated); otherwise Crystal Aura gets priority whenever it has a real action (a crystal to break or an obsidian/bedrock base + End Crystal), and Anchor Aura places a new anchor only when Crystal Aura has nothing to do that tick (for example target on regular blocks without obsidian/bedrock, or no crystals in the hotbar). Short action leases keep each cycle consistent instead of randomly mixing both.

### Staff Detector + Staff Online HUD (Player)
- **Staff Detector** finds which staff members are online on DonutSMP: it inspects the **tab list** (rank tags in display names and team prefix/suffix: `[MOD]`, `Admin`, `SrMod`, `Helper`, `Owner`, `Manager`, `Developer`, `Support`, `Builder`, `Trial`, `Watchdog` ...) and the **tab list header/footer** (e.g. `Staff Online: Alex, Steve` or `[MOD] Alex`). Color codes are stripped and matching is whole-word only (so regular names do not trigger false positives).
- When a staff member joins/leaves it triggers a toast + chat message (*Chat Alerts*). Works only on servers with `donutsmp` in the address (*Only on DonutSMP*, on by default).
- **Staff Online HUD** (enabled automatically with the module; move it in the HUD editor) shows a `STAFF ONLINE (n)` list with names; when the module is inactive or waiting for DonutSMP it shows the status.
- Command `/nova staff` prints the currently detected staff.

### Trigger Bot (legit / sloppy, reworked)
Trigger Bot was reworked so it no longer acts robotically and never exceeds vanilla reach:
- **Vanilla reach**: an attack is allowed only when the eye-to-hitbox distance is within `Max Reach` (default 2.85; hard-capped at vanilla `entityInteractionRange()` − 0.05 ≈ 2.95). The old version attacked up to 6 blocks → instant reach flag.
- **Fresh crosshair check on attack**: before every hit the current view is re-checked (`getViewVector` → `AABB.clip` on a slightly enlarged hitbox), not just `crosshairPickEntity` from the previous frame.
- **Human reaction time**: `Min Reaction` 160 ms / `Max Reaction` 340 ms with a heavy tail (some reactions noticeably slower) and rare hiccups (+120–570 ms).
- **Sloppiness** (default 65 %): chance of hesitation/missed click windows, a random attack charge threshold per hit (`Cooldown` 94 % ± `Cooldown Jitter` 8 %) and extra delays so hits do not always land on the same tick.
- Does not attack while using an item (eating, bow, shield) and respects Bypass Staff Guard.

### Slow Hand (Render)
When you hit or mine, the first-person arm/tool swings **slower** — a purely visual swing animation (mixin in `LivingEntity.updateSwingTime`, where the local player's `swingTime`/`attackAnim` advance at the configured speed). Attack speed, mining and packets stay unchanged. Setting **Speed** (5–100 %, default **20 %** = 5× slower; 100 % = vanilla).

### Bypass (combat module humanization)
The **Bypass** module (Misc) makes Combat modules look more human; it enables automatically when Crystal Aura / Anchor Aura is enabled (and also enables Staff Detector then):
- **Smooth Aim** (Aim Speed, Aim Tolerance): instead of an instant snap the view turns gradually (at most N °/tick), and the action runs only when the crosshair is within tolerance.
- **Humanize**: rotation steps are quantized to the mouse sensitivity grid (GCD) with variable speed and slight jitter; the rotation packet is sent once per tick (no duplicate packets).
- **Timing Jitter**: random variation of action/click delays + occasional micro pauses (Crystal/Anchor Aura, Trigger Bot, Auto Clicker).
- **Safe Reach**: placing up to 4.5 blocks from the eyes, crystal hits up to 3.6 blocks from the hitbox edge; visibility checks via `clip`.
- **Slot Delay**: hotbar slot is switched at least one tick before use and restored only after the action (no swap forth-and-back in the same tick).
- **Staff Guard** (Staff Radius): if staff is detected within the radius, automation pauses temporarily.
- The module can be disabled at any time and the other modules return to their basic (more obvious) behavior.

> No client setting can *guarantee* an anti-cheat bypass — humanization only reduces the most obvious packet patterns. Follow server rules and use at your own risk.

### Mod installer (Modrinth browser)
In ClickGUI → **Mods** there are two tabs:
- **Curated**: 9 curated FPS mods, buttons **Install / Remove / Install All / Refresh**, async download from Modrinth + SHA-1, status/errors.
- **Modrinth**: search all Fabric mods for Minecraft 26.2. Type a name and press **Enter** (or click **Search**); an empty query or the **Top Mods** button loads the most popular mods. Results (name, description, author, download count) load via the Modrinth search API with `project_type:mod` + `categories:fabric` + `versions:26.2` + client-side filters. **Install** downloads the selected mod and all `required` dependencies into the mods folder, picking the newest release for 26.2, verifying SHA-1 and reading `fabric.mod.json`; **Remove** deletes the jar. Installed mods are recognized by mod id, and the Modrinth project → mod id mapping is stored in `config/nova/modrinth_projects.json`. **Load more** loads the next 12 results.
- **Shaders** (toggle in the Modrinth tab): switches the browser to Modrinth `project_type:shader` + `versions:26.2`. **Install** downloads the shaderpack `.zip` (SHA-1 verified, valid zip checked) into `shaderpacks/` and automatically installs **Iris Shaders** plus its compatible pinned **Sodium 0.9.2** dependency (if Sodium 0.9.4 is installed it is replaced, because Sodium 0.9.4 declares Iris ≤1.11.4 broken). **Remove** deletes the shaderpack from `shaderpacks/`; the shader project → filename mapping is stored in `config/nova/modrinth_shaders.json`. Select the pack in-game under Options → Video Settings → Shader Packs (restart after Iris is first installed).
- **Pinned dependencies**: Modrinth version dependencies with an exact `version_id` (like Iris → Sodium 0.9.2) are installed at that exact version instead of always taking the newest file.
- **Render distance (optional)**: install **Render 512** (`render512`, Modrinth slug `uncam-render-distance`) from the Modrinth tab — it raises the vanilla and Sodium render-distance slider limit from 32 to 512 chunks so 100+ chunk render distance can be selected. Nova also lifts Minecraft's internal player-ticket tracker radius from 32 to 125 chunks (`DistanceManagerMixin`), because otherwise chunks beyond 32 were never loaded even with the higher slider, and lifts the integrated/LAN server view-distance clamp. Effective singleplayer/LAN render distance is up to ~120 chunks (the tracker uses a byte level map capped at 125). Simulation distance stays at Minecraft's engine limit (max 32, ~31 ticking chunks) because it only controls entity/block ticking, not which chunks are loaded or rendered; on multiplayer servers the server's own view distance still limits which chunks are sent. For **200+ chunk views at high FPS**, install **Distant Horizons** (Modrinth slug `distanthorizons`) and keep the full-detail render distance around 16 chunks — Distant Horizons renders lightweight LOD terrain out to 256+ chunks while the near world stays fast; find it and install it from the Modrinth tab.
- In the dev environment mods go to `run/mods` and shaderpacks to `run/shaderpacks`, in the real game to the mods/shaderpacks folders of the active Fabric 26.2 profile; restart the game after installing/removing mods.

---

## Launching

### 1) Dev launch (offline dev account)
```powershell
.\gradlew.bat runClient
# or double-click start.bat
```
- OpenGL backend (`--graphicsBackend opengl`) + G1GC; FPS mods are downloaded to `run/mods` on startup.
- **Multiplayer in the dev environment:** `runClient` uses an **offline dev account** without a Mojang session. Connecting to a server starts, but online-mode servers (DonutSMP, mcpvp ...) reject the login with `Failed to log in: Invalid session`. This is a dev environment limitation, not a client one — verified with `gradlew runClient -PnovaMpTest` (log: `MpTest: result screen=DisconnectedScreen`).

### 2) Multiplayer with your own account (official launcher)
1. Use the Fabric profile **`fabric-loader-26.2`** in the official launcher (Nova requires Fabric Loader `>=0.19.0`; the launcher automatically creates the profile with the latest stable loader, e.g. `0.20.1`, or keeps an existing `0.19.5`).
2. The profile folder (`.minecraft\installations\fabric-loader-26.2\mods`) and `.minecraft\mods` must contain: `nova-client-0.1.0-alpha.jar`, `fabric-api-0.161.2+26.2.jar` and the FPS mods. To refresh/reinstall:
   ```powershell
   .\gradlew.bat installClient
   # or double-click install.bat, or click Install / Update all in Nova Launcher
   ```
   The command automatically removes older `fabric-api-*.jar` files (to avoid conflicts) and copies everything needed. Nova Launcher installs mods directly from now on (no Gradle): Fabric profile + Fabric API + 9 performance mods + optional Kangetsu Lyrics with SHA-1 verification.
3. Start the Fabric 26.2 profile and sign in with your Microsoft account — DonutSMP and other online servers will work.

### 3) Portable package for a friend (fully automatic)
A friend does not need to install anything manually (no Java, no Gradle, no Fabric installer). Double-click **`make-friend.bat`** (or run `make-friend.ps1`), which builds the folder **`dist\NovaClient\`** and **`dist\NovaClient-Friend.zip`** (~50 MB):
- `Start Nova.bat` — starts the launcher with the bundled Java 25 runtime (`runtime\`, made with `jlink`), so it works even on a PC without Java;
- `NovaLauncher.jar` + `nova-client-0.1.0-alpha.jar` + `nova-client.ico`;
- `README.txt` with short instructions (English).

On first launch the launcher **automatically** (no need to click Install):
1. creates the Fabric profile `fabric-loader-26.2` (Fabric Meta → latest stable loader for MC 26.2, e.g. 0.20.1) and downloads the vanilla `26.2` metadata JSON if needed;
2. installs `nova-client-0.1.0-alpha.jar` into the profile and `.minecraft\mods`;
3. downloads Fabric API 0.161.2 and 9 curated performance mods from Modrinth (SHA-1 verification, cache `.minecraft\.nova-cache`), and — if selected in the Setup Wizard — the optional Kangetsu Lyrics (Spotify lyrics) mod directly from its official CurseForge page (SHA-1 verified, never bundled or reuploaded);
4. creates the initial performance preset (`config\nova\profiles\default.json`: FPS Boost, Sprint, Fullbright, Nova Sounds, Nova Pause) — existing configs are not overwritten;
5. the **Launch** button then opens the official Minecraft Launcher, selects `fabric-loader-26.2` and presses PLAY automatically. A friend only needs Windows 10/11 x64, the official Minecraft Launcher and a Microsoft account with Minecraft: Java Edition (one sign-in on first launch; the game and Java runtime are downloaded by the official launcher).
- **Auto-update for installed copies:** on start and before Launch, Nova Launcher checks the latest GitHub release, downloads the raw `nova-client-*.jar` asset and verifies its SHA-256 digest (from the GitHub Releases API). If your profile mods, `.minecraft\mods` or bundled jar are older, it updates them automatically (or opens the latest release directly during Launch/auto-setup); a newer `NovaLauncher.jar` asset is staged as `NovaLauncher.jar.new` and swapped + relaunched automatically on the next launcher start. If GitHub is unreachable, the launcher falls back to its bundled jar. Settings has an **Auto-update** toggle (default on) and About has a **Check for updates** button; existing installs need this launcher build once, then future client/launcher updates arrive automatically.
- Safety: the launcher refuses to install while a Minecraft process is running (so it never corrupts jars); existing third-party mods in `.minecraft\mods` are not deleted.

> Follow server rules. The **Bypass** module humanizes Combat modules (smooth aiming, human delays, safe distances), but does not guarantee that anti-cheat will not detect you — use at your own risk.

---

## Custom Multiplayer & Singleplayer UI
The vanilla server and world lists are replaced with custom Nova screens (same style as Nova Home / Pause, 1280×720 virtual canvas, smooth fonts, animated hover and scroll):
- **Multiplayer (`NovaMultiplayerScreen`)**: server cards with favicon, name, IP, version, **live ping (ms)**, player count and MOTD (color codes stripped); **Play / Edit / Delete** buttons on each card, **Direct Connect**, **+ Add Server**, search, `Up/Down` selection, `Enter` to join, `F5` to refresh ping, `Esc` back; custom modal dialogs for adding/editing/deleting/direct connect (validation, Enter = confirm, Esc = close).
- **Singleplayer (`NovaSingleplayerScreen`)**: world cards with the real world icon, name, folder ID, version, last played time and tags (Survival/Creative ..., Hardcore, Cheats, Experimental, Locked/Incompatible/Needs conversion); **Play / Edit / Delete** buttons, **+ Create New World**, **Refresh**, search, `Up/Down`, `Enter`, `F5`, `Esc`; delete confirmation in a custom modal, editing opens EditWorldScreen, creating opens CreateWorldScreen.
- **Automatic replacement (`JoinMultiplayerScreenMixin`, `SelectWorldScreenMixin`)**: every vanilla transition to JoinMultiplayerScreen or SelectWorldScreen (e.g. SafetyScreen, other mods, keyboard) is redirected to the Nova screens, keeping the parent screen for going back.

---

## Nova Launcher (desktop application)
A small launcher in the style of the Prestige/Kuro launcher (Java Swing, custom-drawn UI, no external libraries) — **`Nova Launcher.lnk`** (shortcut in the project folder and on the Desktop) or **`NovaLauncher.bat`**.

- **Setup Wizard (first launch):** shown automatically when `setupDone != true`, when started with `--setup` / `-Dnova.setup=true`, or from Settings → *Run Setup Wizard*. It lets you choose **Performance mode** — **Max Performance (PvP)** (9 performance mods + aggressive FPS Boost: Particles minimal, clouds/bobbing/entity shadows/AO/vignette off, entity distance 50%, 12-chunk clamp; applies minimal Minecraft graphics — render distance 12, simulation distance 5, mipmaps 0, biome blending 0, FOV/screen effects 0, no entity shadows/AO/clouds — and a lightweight Distant Horizons config if DH is installed: CHUNK resolution, LOW vertical/horizontal quality, transparency disabled, no SSAO/AA/block models/textured LODs/fog/fade, 4 threads at 50%, LOD radius 128), **Optimized** (9 performance mods + FPS Boost) or **Vanilla** (no performance mods/FPS Boost) — the **Game interface** per screen (Nova vs Vanilla for Main Menu, Multiplayer, Singleplayer) and the optional third-party **Kangetsu Lyrics** (Spotify lyrics) mod — off removes it, on downloads the official CurseForge file (SHA-1 verified, not bundled). The choices are saved in `launcher.properties` and `config/nova/ui_choices.json`; Launch / Install & Update all applies the selected preset to an existing profile. The in-game screens obey the UI choices.
- **Home:** hero with a preview of your ClickGUI, a **Launch** button (automatic setup: Fabric 26.2 profile + Nova jar + Fabric API + 9 performance mods directly via Modrinth/Fabric Meta, no Gradle — then it opens the official Minecraft Launcher, selects the Fabric 26.2 profile and **presses the green PLAY button automatically**; one click on **Launch** is enough. The click is sent via `PostMessage` to the launcher's Chromium render widget so it does not steal focus; the PLAY button is detected by color/shape from a `PrintWindow` capture and the profile via the dropdown. It prefers the classic/self-updating official launcher (`%LOCALAPPDATA%\Programs\Minecraft Launcher\MinecraftLauncher.exe`) and falls back to the Microsoft Store app. The **Official Launcher** button only opens the launcher without auto-play). Also a **MINECRAFT VERSION** picker (◀ ▶) with all profiles from `launcher_profiles.json` and installed versions from `.minecraft\versions`, a **Supported Versions** card with *Client / Performance* toggles, quick shortcuts (Mods folder, Screenshots, Config, Launcher/Project) and key hints. Dev/offline `runClient` is no longer the default launch mode.
- **Mods:** 9 curated mods + Nova Client + Fabric API with *Installed / Missing* status (reads `fabric.mod.json` from profile mods folders and `.minecraft\mods`), an optional **Kangetsu Lyrics** card with an *Install / Remove* button (official CurseForge download, SHA-1 verified, never bundled), an **Install / Update all** button (runs the direct auto-setup), quick access to the mods folder.
- **Settings:** toggles (automatic Fabric 26.2 + performance mod installation, **auto-update Nova Client from GitHub releases**, **Auto-press Play in the official launcher**, minimize on launch, show progress in status bar — saved in `launcher.properties` in the launcher folder), path overview with *Open* buttons and an About card with Fabric profile / Nova jar status and a **Check for updates** button. The helper script `launcher\resources\autoplay.ps1` (Win32 `PostMessage`/`PrintWindow`) is bundled inside `NovaLauncher.jar` and extracted to `%TEMP%\nova-launcher\autoplay.ps1` on launch.
- The status bar shows live progress (spinner + auto-setup output line) and the result. On first launch (missing profile or mod) auto-setup starts automatically as soon as the window opens.
- Rebuilding the launcher: `launcher\build.bat` (creates `launcher\NovaLauncher.jar`); portable friend package: `make-friend.bat`; Windows installer: `make-installer.bat`; diagnostic offscreen screenshots: `java -Dnova.shot.dir=... -jar launcher\NovaLauncher.jar`.

---

## Controls and commands
| What | Key / command |
|---|---|
| ClickGUI | Right **Shift** |
| HUD Editor | Left **Alt** |
| Free Look | hold **V** (configurable) |
| Zoom | hold **C** (configurable) |
| Pause menu | **Esc** (Nova Pause if enabled) |
| Visual themes (skybox, Home, loading) | ClickGUI → **Visuals** (cards + options); ◀ ▶ on the Home card |
| Nova Home → Singleplayer | **Enter** or the Singleplayer button |
| Expand / collapse module settings | click the card (if it has settings) |
| Enable / disable module | toggle on the card (or right-click the card) |
| Slider reset | right-click the slider |
| Enum previous/next | right-click / left-click the chip |
| Keybind | click the chip → press a key (Esc cancels, Delete/Backspace clears) |
| `/nova` | open ClickGUI |
| `/nova hud`, `/nova mods`, `/nova toggle <name>`, `/nova list`, `/nova donut` | other commands |
| `/nova bases`, `/nova bases clear` | BaseHunter list / clear |
| `/nova sus`, `/nova sus clear` | Sus Chunks saved findings (peak memory) / clear on this server |
| `/nova finders [spawner\|portal\|stash] [clear]` | finder markers list / clear |
| `/nova staff` | print currently detected staff (Staff Detector) |

---

## Gradle commands
| Command | Description |
|---|---|
| `gradlew runClient` | dev client (downloads FPS mods into `run/mods`) |
| `gradlew runClient -PnovaSelftest` | automated visual + functional test: screenshots of all pages (list/grid, themes, Visuals, Base Finding ...), HUD, toasts, HUD editor, **Nova Home**, **Loading overlay**, checks sounds (`sounds` + `sfx play`), captures the **Modrinth browser** (`nova_gui_mods_modrinth.png`), then in a world tests BaseHunter, verifies BETA inactivity (Sus Chunks, Chunk Loader, Trajectories / pearl throw), **Storage/Block/Item ESP**, **Auto Armor + Auto Totem**, **Modrinth install/remove**, **Nova Pause (Esc via `pauseGame`)**, **day/night skybox and storm** (logs `SelfTest finished`) |
| `gradlew runClient -PnovaMpTest` | connection test to `play.donutsmp.net` (in dev expected `Invalid session`; screenshots `nova_mp_*.png`) |
| `gradlew build` | builds `build\libs\nova-client-0.1.0-alpha.jar` |
| `gradlew downloadPerfMods` / `installPerfMods` | download / install FPS mods |
| `gradlew installClient` | installs Nova + Fabric API + FPS mods into `.minecraft/mods` + the Fabric 26.2 profile |
| `make-friend.bat` | builds the portable package `dist\NovaClient\` + `dist\NovaClient-Friend.zip` (with Java 25 runtime and automatic Fabric + mod installation) |
| `make-installer.bat` | builds `dist\NovaClient-Setup-0.1.0-alpha.exe` (Inno Setup 7 installer wrapping `dist\NovaClient\`; creates Desktop/Start Menu shortcuts) |

---

## Configuration
- `config/nova/config.json` — active profile, notifications, menu blur, UI scale, visual settings
- `config/nova/profiles/<name>.json` — theme, modules, HUD positions
- `config/nova/bases.json` — BaseHunter detected bases (only entries within 512 m are shown)
- `config/nova/finders.json` — Spawner / Portal / Stash Finder markers
- `config/nova/ui_choices.json` — Setup Wizard choices (performance mode + UI per screen)
- dev: `run/config/nova/`, real game: `.minecraft/config/nova/`.

## Fonts and licenses
- **Nunito** (SIL OFL 1.1) — `assets/nova/fonts/OFL-Nunito.txt`
- **Crimson Text** (SIL OFL 1.1) — `assets/nova/fonts/OFL-CrimsonText.txt`
- Fonts are used only as pre-baked bitmap atlases; source TTFs are not included in this repository.
- Icons, 9-slice shapes and shadows are original.

## Structure
```
src/main/java/dev/nova/client/
  NovaClient.java          entry point, keys, commands
  SelfTest.java            automated visual/functional test (-Dnova.selftest=true)
  MpTest.java              multiplayer connection test (-Dnova.mptest=true)
  config/ConfigManager     profiles and persistence
  hud/                     HUD manager + elements (Watermark, ArrayList, Info, Donut Region, Base Radar, Sus Chunks, Staff Online)
  mixin/                   Fullbright, Free Look, skybox, weather, TitleScreen (Nova Home), loading overlay, etc.
  mods/ModInstaller        Modrinth installer
  module/                  modules: combat, movement, render, misc, player, donut (BaseHunter, finders), DonutSMP Mode
  render/                  Render2D (AA 9-slice, shadow, gradient, textures, fonts), NovaSkyRenderer
  ui/                      ClickGuiScreen, NovaHomeScreen, NovaLoadingOverlay, HudEditorScreen, SusChunkOverlay,
                           NovaMultiplayerScreen, NovaSingleplayerScreen, Icons, Fonts, NovaFont, NotificationManager, theme/
  visual/                  VisualTheme, NovaVisuals (8 visual themes: day/night skybox, Home & loading backgrounds, fog)
  world/                   BaseStore, FinderStore, DonutRegions, SusChunk, SusChunkStore
src/main/resources/assets/nova/   curated_mods.json, icon.png, lang/, fonts/, textures/gui/, textures/environment/sky/
launcher/src/              Nova Launcher (Swing UI, Setup Wizard, auto setup, official launcher auto-Play)
launcher/resources/        autoplay.ps1, curated_mods.json, assets (hero, icons), fonts (SIL OFL TTFs)
installer/NovaClient.iss   Inno Setup script for NovaClient-Setup-<version>.exe
docs/PLAN.md               architecture / development plan
```
