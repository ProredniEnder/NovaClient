# Nova Client vs. Prestige Client — module comparison

Prestige source list: OpenPrestige (open-source deobfuscated Prestige for MC 1.21.11, 121 modules; categories Combat 41, Visual 24, Misc 27, Movement 11, Mace 14, Spear 4). Prestige liberated (MC 1.21.1) has 119 modules with the same core. Nova Client (MC 26.2) currently has **33 modules** (3 of them BETA and inactive: Sus Chunks, Chunk Loader and Trajectories).

## Summary
- **New in Nova (13):** Storage ESP, Block ESP (Nova's addition to the Prestige idea), Item ESP, Player ESP (covers ESP / Two DESP / Health Indicators / Name Tags), Trajectories [BETA - inactive] (covers Trajectories + Pearl Trajectory), Auto Totem, Auto Armor, Fast Place, Fast EXP, Auto Tool, our own **Netherite Finder** (marks Nether chunk sections with hidden ancient debris via an anti-XRay palette leak), **Nova Sounds** (original menu music + UI SFX) and **Nova Pause** (custom Esc menu with Spotify/performance/clock cards and server info).
- **Already covered before:** Aim Assist, Auto Clicker, Trigger Bot, Crystal Aura (Auto Crystal / Auto Obby Crystal / Auto Hit Crystal), Anchor Aura (Anchor Macro / Exploder / Placer / Auto Anchor / Double Anchor), Sprint, Free Look, HUD Editor, partial Render Optimizer (FPS Boost + Fullbright), Visuals (Ambience/Weather).
- **Intentionally omitted:** blatant modules (Kill Aura, Reach, Velocity, Backtrack, Silent Aim, Hitboxes, Criticals, Fake Lag, Fast Bridge, No Jump Delay, No Miss Delay) because of high ban risk, plus XRay and Ore Simulation (seed-dependent, do not work on DonutSMP).
- **Nova-only (not in Prestige open source):** BaseHunter, Sus Chunks [BETA], Chunk Loader [BETA], Block ESP, Netherite Finder, Nova Sounds, Nova Pause, FPS Boost, Zoom, Slow Hand, Staff Detector, Bypass, DonutSMP Mode, Fullbright.

## Full Prestige module list (121)
| # | Category | Prestige module | Status in Nova | Nova solution / note |
|---|---|---|---|---|
| 1 | Combat | Aim Assist | Covered | Nova Aim Assist |
| 2 | Visual | Ambience | Covered | Nova Visuals (skybox, fog, weather) + weather themes |
| 3 | Combat | Anchor Exploder | Covered | Nova Anchor Aura |
| 4 | Combat | Anchor Macro | Covered | Nova Anchor Aura |
| 5 | Combat | Anchor Pearl Catch | Not added | Not implemented (not a priority / not security-relevant) |
| 6 | Combat | Anchor Placer | Covered | Nova Anchor Aura |
| 7 | Visual | Animations | Not added | Not implemented (not a priority / not security-relevant) |
| 8 | Combat | Anti Action | Not added | Not implemented (not a priority / not security-relevant) |
| 9 | Combat | Anti Bot | Not added | Not implemented (not a priority / not security-relevant) |
| 10 | Visual | Anti Resource Pack | Not added | Not implemented (not a priority / not security-relevant) |
| 11 | Misc | AntiTrap | Not added | Not implemented (not a priority / not security-relevant) |
| 12 | Combat | Anti Web | Not added | Not implemented (not a priority / not security-relevant) |
| 13 | Combat | Auto Anchor | Covered | Nova Anchor Aura |
| 14 | Misc | Auto Armor | NEW | Nova Auto Armor |
| 15 | Combat | Auto Cart | Not added | Not implemented (not a priority / not security-relevant) |
| 16 | Misc | Auto Clicker | Covered | Nova Auto Clicker |
| 17 | Combat | Auto Crystal | Covered | Nova Crystal Aura |
| 18 | Combat | Auto Drain | Not added | Not implemented (not a priority / not security-relevant) |
| 19 | Combat | Auto Elytra | Not added | Not implemented (not a priority / not security-relevant) |
| 20 | Combat | Auto Hit Crystal | Partial | Crystal Aura (without d-tap sync) |
| 21 | Movement | Auto Jump Reset | Not added | Not implemented (not a priority / not security-relevant) |
| 22 | Misc | Auto Loot | Not added | Not implemented (not a priority / not security-relevant) |
| 23 | Mace | Auto Mace | Not added | Not implemented (not a priority / not security-relevant) |
| 24 | Combat | Auto Obby Crystal | Partial | Crystal Aura (without advanced damage prediction) |
| 25 | Mace | Auto Pearl Catch | Not added | Not implemented (not a priority / not security-relevant) |
| 26 | Misc | Auto Pickaxe | Not added | Not implemented (not a priority / not security-relevant) |
| 27 | Misc | Auto Pot | Not added | Not implemented (not a priority / not security-relevant) |
| 28 | Mace | Auto Re Mace | Not added | Not implemented (not a priority / not security-relevant) |
| 29 | Combat | Auto Safe Cart | Not added | Not implemented (not a priority / not security-relevant) |
| 30 | Combat | Auto Shield | Not added | Not implemented (not a priority / not security-relevant) |
| 31 | Combat | Auto Shield Breaker | Not added | Not implemented (not a priority / not security-relevant) |
| 32 | Movement | Auto Short Pearl | Not added | Not implemented (not a priority / not security-relevant) |
| 33 | Misc | Auto Text | Not added | Not implemented (not a priority / not security-relevant) |
| 34 | Misc | Auto Tool | NEW | Nova Auto Tool |
| 35 | Combat | Auto Totem | NEW | Nova Auto Totem |
| 36 | Combat | Backtrack | Not added | Blatant packet exploit – high ban risk |
| 37 | Mace | Breach Swap | Not added | Not implemented (not a priority / not security-relevant) |
| 38 | Combat | Cart Aura | Not added | Not implemented (not a priority / not security-relevant) |
| 39 | Combat | Cart Pearl Catch | Not added | Not implemented (not a priority / not security-relevant) |
| 40 | Misc | Cart Refill | Not added | Not implemented (not a priority / not security-relevant) |
| 41 | Misc | Cart Stealer | Not added | Not implemented (not a priority / not security-relevant) |
| 42 | Misc | Chest Stealer | Not added | Not implemented (not a priority / not security-relevant) |
| 43 | Combat | Cobweb Placer | Not added | Not implemented (not a priority / not security-relevant) |
| 44 | Misc | Criticals | Not added | Blatant – high ban risk |
| 45 | Misc | Crystal Optimizer | Partial | Crystal Aura waits for server confirmation |
| 46 | Mace | Diagonal Pearl Catch | Not added | Not implemented (not a priority / not security-relevant) |
| 47 | Combat | Double Anchor | Partial | Anchor Aura places and activates the anchor |
| 48 | Visual | ESP | NEW | Nova Player ESP + Storage/Block/Item ESP |
| 49 | Mace | Elytra Wind Charge | Not added | Not implemented (not a priority / not security-relevant) |
| 50 | Misc | Enemy Faker | Not added | Not implemented (not a priority / not security-relevant) |
| 51 | Spear | Extended Reach | Not added | Not implemented (not a priority / not security-relevant) |
| 52 | Movement | Fake Lag | Not added | Blatant – high ban risk |
| 53 | Movement | Fast Bridge | Not added | Blatant movement – high ban risk |
| 54 | Misc | Fast EXP | NEW | Nova Fast EXP |
| 55 | Mace | Fast Pearl Catch | Not added | Not implemented (not a priority / not security-relevant) |
| 56 | Misc | Fast Place | NEW | Nova Fast Place |
| 57 | Visual | Free Look | Covered | Nova Free Look |
| 58 | Movement | Freecam | Not added | Not implemented (not a priority / not security-relevant) |
| 59 | Misc | Friends | Not added | Not implemented (not a priority / not security-relevant) |
| 60 | Combat | Ghost Place | Not added | Not implemented (not a priority / not security-relevant) |
| 61 | Visual | Health Indicators | NEW | Nova Player ESP (HP in the label) |
| 62 | Visual | Hit Effect | Not added | Not implemented (not a priority / not security-relevant) |
| 63 | Combat | Hit Fix | Not added | Not implemented (not a priority / not security-relevant) |
| 64 | Combat | Hit Flick | Not added | Not implemented (not a priority / not security-relevant) |
| 65 | Combat | Hitboxes | Not added | Blatant – high ban risk |
| 66 | Visual | Hud Editor | Covered | Nova HUD Editor (Left Alt) |
| 67 | Combat | Instant Crossbow | Not added | Not implemented (not a priority / not security-relevant) |
| 68 | Spear | Instant Lunge | Not added | Not implemented (not a priority / not security-relevant) |
| 69 | Combat | Instant Shield | Not added | Not implemented (not a priority / not security-relevant) |
| 70 | Visual | Item ESP | NEW | Nova Item ESP |
| 71 | Visual | Jump Circles | Not added | Not implemented (not a priority / not security-relevant) |
| 72 | Combat | Keep Sprint | Partial | Nova Sprint keeps sprinting, does not re-press after attack |
| 73 | Misc | Key Pearl | Not added | Not implemented (not a priority / not security-relevant) |
| 74 | Mace | Key Wind Charge | Not added | Not implemented (not a priority / not security-relevant) |
| 75 | Combat | Kill Aura | Not added | Blatant cheat – high ban risk; alternatives Trigger Bot + Aim Assist |
| 76 | Mace | Mace Pot | Not added | Not implemented (not a priority / not security-relevant) |
| 77 | Mace | Mace Prediction | Not added | Not implemented (not a priority / not security-relevant) |
| 78 | Misc | Middle Click Friend | Not added | Not implemented (not a priority / not security-relevant) |
| 79 | Misc | Name Hider | Not added | Not implemented (not a priority / not security-relevant) |
| 80 | Visual | Name Tags | NEW | Nova Player ESP (name + HP + distance) |
| 81 | Visual | No Bounce | Not added | Not implemented (not a priority / not security-relevant) |
| 82 | Movement | No Jump Delay | Not added | Blatant movement – high ban risk |
| 83 | Combat | No Miss Delay | Not added | Blatant – high ban risk |
| 84 | Visual | Ore Simulation | Not added | Seed-dependent – DonutSMP hides/shifts the seed; replaced by Block ESP + Storage ESP |
| 85 | Movement | Parkour | Not added | Not implemented (not a priority / not security-relevant) |
| 86 | Combat | Pearl Follow | Not added | Not implemented (not a priority / not security-relevant) |
| 87 | Visual | Pearl Trajectory | NEW (BETA) | Nova Trajectories [BETA - inactive, pearl throw removed] |
| 88 | Mace | Pearl Wind Charge | Not added | Not implemented (not a priority / not security-relevant) |
| 89 | Misc | Potion Refill | Not added | Not implemented (not a priority / not security-relevant) |
| 90 | Combat | Predict Double Hand | Not added | Not implemented (not a priority / not security-relevant) |
| 91 | Misc | Reach | Not added | Blatant cheat – high ban risk |
| 92 | Misc | Refill | Not added | Not implemented (not a priority / not security-relevant) |
| 93 | Visual | Render Optimizer | Partial | FPS Boost + Fullbright (does not remove hurt cam/fire overlay) |
| 94 | Misc | Right Clicker | Not added | Not implemented (not a priority / not security-relevant) |
| 95 | Combat | Safe Anchor | Partial | Anchor Aura Self Safe Distance |
| 96 | Misc | Self Destruct | Not added | Screenshare protection – not a priority |
| 97 | Mace | Shield Drain | Not added | Not implemented (not a priority / not security-relevant) |
| 98 | Visual | Shield Renderer | Not added | Not implemented (not a priority / not security-relevant) |
| 99 | Movement | Short Pearl | Not added | Not implemented (not a priority / not security-relevant) |
| 100 | Mace | Short Wind Charge | Not added | Not implemented (not a priority / not security-relevant) |
| 101 | Combat | Silent Aim | Not added | Blatant cheat – high ban risk |
| 102 | Spear | Spear Damage Indicator | Not added | Not implemented (not a priority / not security-relevant) |
| 103 | Spear | Spear Mace Double Tap | Not added | Not implemented (not a priority / not security-relevant) |
| 104 | Movement | Sprint | Covered | Nova Sprint |
| 105 | Visual | Storage ESP | NEW | Nova Storage ESP |
| 106 | Misc | Streamer Mode | Not added | Not implemented (not a priority / not security-relevant) |
| 107 | Combat | Swap Hit | Not added | Not implemented (not a priority / not security-relevant) |
| 108 | Visual | Target Renderer | Partial | Player ESP box + Crystal/Anchor target |
| 109 | Misc | Teams | Not added | Not implemented (not a priority / not security-relevant) |
| 110 | Visual | Totem Animation | Not added | Not implemented (not a priority / not security-relevant) |
| 111 | Combat | Totem Hit | Not added | Not implemented (not a priority / not security-relevant) |
| 112 | Visual | Trails | Not added | Not implemented (not a priority / not security-relevant) |
| 113 | Visual | Trajectories | NEW (BETA) | Nova Trajectories [BETA - inactive] |
| 114 | Combat | Triggerbot | Covered | Nova Trigger Bot (legit/sloppy) |
| 115 | Visual | Two DESP | NEW | Nova Player ESP |
| 116 | Movement | Velocity | Not added | Blatant/antiknockback – high ban risk |
| 117 | Movement | W Tap | Not added | Not implemented (not a priority / not security-relevant) |
| 118 | Visual | Weather | Covered | Nova Visuals weather (rain, lightning, snow in themes) |
| 119 | Mace | Wind Charge Aura | Not added | Not implemented (not a priority / not security-relevant) |
| 120 | Visual | XRay | Not added | Anti-XRay/anti-ESP on DonutSMP hides blocks; replaced by Block ESP + Storage ESP |
| 121 | Combat | Xbow Cart | Not added | Not implemented (not a priority / not security-relevant) |

## New Nova modules — details
- **Storage ESP** (Base Finding): glowing 3D boxes around storage (chest, trapped chest, ender chest, barrel, shulker box, hopper, dispenser, dropper, furnace/blast furnace/smoker, brewing stand) with type colors, name labels and distance, optional tracers. Range 128 m, max 120 boxes.
- **Block ESP** (Base Finding): spawners/trial spawners/vaults, amethyst, portals, ancient debris, utility blocks, optional valuable ores; Min/Max Y, range 96 m, max 100 boxes, labels/tracers. Does not detect obsidian or crying obsidian.
- **Item ESP** (Base Finding): boxes and labels for dropped items through walls, rarity colors, Only Valuable, range 64 m, max 48.
- **Player ESP** (Render): boxes around players through walls, health colors, name + HP + distance label, tracers, Ignore Invisible.
- **Trajectories [BETA - inactive]** (Render): pearl throw removed; the module is BETA and cannot be enabled (no path/landing prediction).
- **Auto Totem** (Combat): offhand totem; hotbar = 1 SWAP click, main inventory = 3 PICKUP clicks with delays; Trigger Health (20 = always).
- **Auto Armor** (Misc): best armor from the inventory (armor + 0.5×toughness + enchant/durability bonus), 3-click swap, Keep Elytra.
- **Fast Place** (Misc): shortens right-click cooldown (0–4 ticks, random), Blocks Only; MinecraftUseDelayMixin.
- **Fast EXP** (Misc): Manual faster XP bottle throwing; Automatic mending of damaged Mending gear from the hotbar + slot restore.
- **Auto Tool** (Misc): while mining selects the best tool in the hotbar (correct tool before mining speed).
- **Netherite Finder** (Base Finding, Nether only): reads section palettes from raw chunk packets; if the palette contains ancient debris but it is used 0 times, that is a hidden anti-XRay trace — marks the section gold (`Ancient Debris?`), confirmed sections (used > 0) green (`Ancient Debris`). Range, Max Render, Labels, Tracers, Show Hidden, Show Confirmed.
- **Nova Sounds** (Misc): original 57 s menu music "Nova Horizon" (loops on the main menu, stops when joining a world) + UI SFX (open/close/click/toggle on-off/notify/found), all synthesized for Nova (OGG Vorbis). Menu Music, Music Volume, UI Sounds, SFX Volume.
- **Nova Pause** (Misc): replaces the vanilla Esc menu with a custom dashboard — Spotify card (Windows SMTC bridge to the Spotify desktop app: now playing, album art, play/pause/next/prev/seek), Scene check, FPS/RAM, clock/weather, user card, 3D player model, server info, Back to Game, Options, Advancements, Statistics, Mods, More, Disconnect. Cards can be disabled in module settings. Also includes Spotify world lyrics with the Nova Lyrics Studio (Right Alt): the synced lyric line floats 3D-projected in the world 8 blocks ahead with Chroma/Gradient/Album/Solid colour modes, glow, chromatic split, sparkles, next-line preview, a floating now-playing board, Straight ahead / In the clouds / Deep 3D styles, battle word bursts and presets (toggleable).
