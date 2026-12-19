# Nova Client vs. Prestige Client – primerjava modulov

Vir Prestige seznama: OpenPrestige (odprtokodni deobfusciran Prestige za MC 1.21.11, 121 modulov; kategorije Combat 41, Visual 24, Misc 27, Movement 11, Mace 14, Spear 4). Prestige liberated (MC 1.21.1) ima 119 modulov, jedro je isto. Nova Client (MC 26.2) ima po tej posodobitvi **30 modulov**. 

## Povzetek
- **Novo v Novi (13):** Storage ESP, Block ESP (dodatek Nove k Prestige ideji), Item ESP, Player ESP (pokriva ESP / Two DESP / Health Indicators / Name Tags), Trajectories (pokriva Trajectories + Pearl Trajectory), Auto Totem, Auto Armor, Fast Place, Fast EXP, Auto Tool, lasten **Netherite Finder** (označi Nether chunk sekcije s skritim ancient debris prek anti-XRay palette leaka), **Nova Sounds** (originalna menu glasba + UI SFX) in **Nova Pause** (custom Esc meni s Spotify/performance/clock karticami in server info).
- **Pokrito že prej:** Aim Assist, Auto Clicker, Trigger Bot, Crystal Aura (Auto Crystal / Auto Obby Crystal / Auto Hit Crystal), Anchor Aura (Anchor Macro / Exploder / Placer / Auto Anchor / Double Anchor), Sprint, Free Look, HUD Editor, delno Render Optimizer (FPS Boost + Fullbright), Visuals (Ambience/Weather).
- **Namenoma izpuščeno:** blatant moduli (Kill Aura, Reach, Velocity, Backtrack, Silent Aim, Hitboxes, Criticals, Fake Lag, Fast Bridge, No Jump Delay, No Miss Delay) zaradi visokega tveganja bana, ter XRay in Ore Simulation (seed-dependent, na DonutSMP ne delujeta).
- **Samo v Novi (ni v Prestige open source):** BaseHunter, Sus Chunks, Chunk Loader, Block ESP, Netherite Finder, Nova Sounds, Nova Pause, FPS Boost, Zoom, Slow Hand, Staff Detector, Bypass, DonutSMP Mode, Fullbright.

## Celoten seznam Prestige modulov (121)
| # | Kategorija | Prestige modul | Status v Novi | Nova rešitev / opomba |
|---|---|---|---|---|
| 1 | Combat | Aim Assist | Pokrito | Nova Aim Assist |
| 2 | Visual | Ambience | Pokrito | Nova Visuals (skybox, megla, vreme) + Weather teme |
| 3 | Combat | Anchor Exploder | Pokrito | Nova Anchor Aura |
| 4 | Combat | Anchor Macro | Pokrito | Nova Anchor Aura |
| 5 | Combat | Anchor Pearl Catch | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 6 | Combat | Anchor Placer | Pokrito | Nova Anchor Aura |
| 7 | Visual | Animations | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 8 | Combat | Anti Action | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 9 | Combat | Anti Bot | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 10 | Visual | Anti Resource Pack | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 11 | Misc | AntiTrap | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 12 | Combat | Anti Web | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 13 | Combat | Auto Anchor | Pokrito | Nova Anchor Aura |
| 14 | Misc | Auto Armor | NOVO | Nova Auto Armor |
| 15 | Combat | Auto Cart | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 16 | Misc | Auto Clicker | Pokrito | Nova Auto Clicker |
| 17 | Combat | Auto Crystal | Pokrito | Nova Crystal Aura |
| 18 | Combat | Auto Drain | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 19 | Combat | Auto Elytra | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 20 | Combat | Auto Hit Crystal | Delno | Crystal Aura (brez d-tap sinhronizacije) |
| 21 | Movement | Auto Jump Reset | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 22 | Misc | Auto Loot | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 23 | Mace | Auto Mace | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 24 | Combat | Auto Obby Crystal | Delno | Crystal Aura (brez naprednih damage predikcij) |
| 25 | Mace | Auto Pearl Catch | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 26 | Misc | Auto Pickaxe | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 27 | Misc | Auto Pot | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 28 | Mace | Auto Re Mace | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 29 | Combat | Auto Safe Cart | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 30 | Combat | Auto Shield | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 31 | Combat | Auto Shield Breaker | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 32 | Movement | Auto Short Pearl | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 33 | Misc | Auto Text | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 34 | Misc | Auto Tool | NOVO | Nova Auto Tool |
| 35 | Combat | Auto Totem | NOVO | Nova Auto Totem |
| 36 | Combat | Backtrack | Ni dodano | Blatant packet exploit – visoko tveganje bana |
| 37 | Mace | Breach Swap | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 38 | Combat | Cart Aura | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 39 | Combat | Cart Pearl Catch | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 40 | Misc | Cart Refill | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 41 | Misc | Cart Stealer | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 42 | Misc | Chest Stealer | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 43 | Combat | Cobweb Placer | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 44 | Misc | Criticals | Ni dodano | Blatant – visoko tveganje bana |
| 45 | Misc | Crystal Optimizer | Delno | Crystal Aura čaka potrditev strežnika |
| 46 | Mace | Diagonal Pearl Catch | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 47 | Combat | Double Anchor | Delno | Anchor Aura postavi in aktivira anchor |
| 48 | Visual | ESP | NOVO | Nova Player ESP + Storage/Block/Item ESP |
| 49 | Mace | Elytra Wind Charge | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 50 | Misc | Enemy Faker | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 51 | Spear | Extended Reach | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 52 | Movement | Fake Lag | Ni dodano | Blatant – visoko tveganje bana |
| 53 | Movement | Fast Bridge | Ni dodano | Blatant movement – visoko tveganje bana |
| 54 | Misc | Fast EXP | NOVO | Nova Fast EXP |
| 55 | Mace | Fast Pearl Catch | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 56 | Misc | Fast Place | NOVO | Nova Fast Place |
| 57 | Visual | Free Look | Pokrito | Nova Free Look |
| 58 | Movement | Freecam | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 59 | Misc | Friends | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 60 | Combat | Ghost Place | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 61 | Visual | Health Indicators | NOVO | Nova Player ESP (HP v oznaki) |
| 62 | Visual | Hit Effect | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 63 | Combat | Hit Fix | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 64 | Combat | Hit Flick | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 65 | Combat | Hitboxes | Ni dodano | Blatant – visoko tveganje bana |
| 66 | Visual | Hud Editor | Pokrito | Nova HUD Editor (levi Alt) |
| 67 | Combat | Instant Crossbow | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 68 | Spear | Instant Lunge | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 69 | Combat | Instant Shield | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 70 | Visual | Item ESP | NOVO | Nova Item ESP |
| 71 | Visual | Jump Circles | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 72 | Combat | Keep Sprint | Delno | Nova Sprint drži sprint, ne ponovno pritiska po napadu |
| 73 | Misc | Key Pearl | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 74 | Mace | Key Wind Charge | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 75 | Combat | Kill Aura | Ni dodano | Blatant cheat – visoko tveganje bana; alternativi Trigger Bot + Aim Assist |
| 76 | Mace | Mace Pot | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 77 | Mace | Mace Prediction | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 78 | Misc | Middle Click Friend | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 79 | Misc | Name Hider | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 80 | Visual | Name Tags | NOVO | Nova Player ESP (ime + HP + razdalja) |
| 81 | Visual | No Bounce | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 82 | Movement | No Jump Delay | Ni dodano | Blatant movement – visoko tveganje bana |
| 83 | Combat | No Miss Delay | Ni dodano | Blatant – visoko tveganje bana |
| 84 | Visual | Ore Simulation | Ni dodano | Seed-dependent – na DonutSMP seed skrit/premaknjen; nadomestita Block ESP + Storage ESP |
| 85 | Movement | Parkour | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 86 | Combat | Pearl Follow | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 87 | Visual | Pearl Trajectory | NOVO (BETA) | Nova Trajectories [BETA - inactive, pearl throw odstranjen] |
| 88 | Mace | Pearl Wind Charge | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 89 | Misc | Potion Refill | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 90 | Combat | Predict Double Hand | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 91 | Misc | Reach | Ni dodano | Blatant cheat – visoko tveganje bana |
| 92 | Misc | Refill | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 93 | Visual | Render Optimizer | Delno | FPS Boost + Fullbright (brez odstranitve hurt cama/fire overlay) |
| 94 | Misc | Right Clicker | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 95 | Combat | Safe Anchor | Delno | Anchor Aura Self Safe Distance |
| 96 | Misc | Self Destruct | Ni dodano | Screenshare zaščita – ni prednostna |
| 97 | Mace | Shield Drain | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 98 | Visual | Shield Renderer | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 99 | Movement | Short Pearl | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 100 | Mace | Short Wind Charge | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 101 | Combat | Silent Aim | Ni dodano | Blatant cheat – visoko tveganje bana |
| 102 | Spear | Spear Damage Indicator | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 103 | Spear | Spear Mace Double Tap | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 104 | Movement | Sprint | Pokrito | Nova Sprint |
| 105 | Visual | Storage ESP | NOVO | Nova Storage ESP |
| 106 | Misc | Streamer Mode | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 107 | Combat | Swap Hit | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 108 | Visual | Target Renderer | Delno | Player ESP box + Crystal/Anchor tarča |
| 109 | Misc | Teams | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 110 | Visual | Totem Animation | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 111 | Combat | Totem Hit | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 112 | Visual | Trails | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 113 | Visual | Trajectories | NOVO (BETA) | Nova Trajectories [BETA - inactive] |
| 114 | Combat | Triggerbot | Pokrito | Nova Trigger Bot (legit/sloppy) |
| 115 | Visual | Two DESP | NOVO | Nova Player ESP |
| 116 | Movement | Velocity | Ni dodano | Blatant/antiknockback – visoko tveganje bana |
| 117 | Movement | W Tap | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 118 | Visual | Weather | Pokrito | Nova Visuals vreme (dež, strele, sneg v temah) |
| 119 | Mace | Wind Charge Aura | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |
| 120 | Visual | XRay | Ni dodano | Anti-XRay/anti-ESP na DonutSMP skrije bloke; nadomestita Block ESP + Storage ESP |
| 121 | Combat | Xbow Cart | Ni dodano | Ni implementirano (ni prednostno / ni varnostno smiselno) |

## Novi moduli Nove – podrobnosti
- **Storage ESP** (Base Finding): glowing 3D okviri shramb (chest, trapped chest, ender chest, barrel, shulker box, hopper, dispenser, dropper, furnace/blast furnace/smoker, brewing stand) z barvo po tipu, oznako in razdaljo, opcijski tracers. Range 128 m, max 120 boxov.
- **Block ESP** (Base Finding): spawnerji/trial spawnerji/vault, ametist, portali, ancient debris, utility bloki, opcijsko valuable ores; Min/Max Y, range 96 m, max 100 boxov, labels/tracers. Obsidiana in crying obsidiana ne zaznava.
- **Item ESP** (Base Finding): boxi in oznake padlih itemov skozi stene, barva po rarity, Only Valuable, range 64 m, max 48.
- **Player ESP** (Render): boxi okoli igralcev skozi stene, barva po health, oznaka ime + HP + razdalja, tracers, Ignore Invisible.
- **Trajectories [BETA - inactive]** (Render): pearl throw odstranjen; modul je BETA in se ne more vklopiti (brez napovedi leta/pristanka).
- **Auto Totem** (Combat): offhand totem; hotbar = 1 SWAP klik, main inventory = 3 PICKUP kliki z zamiki; Trigger Health (20 = vedno).
- **Auto Armor** (Misc): najboljši armor iz inventarja (armor + 0.5×toughness + enchant/durability bonus), 3-klik menjava, Keep Elytra.
- **Fast Place** (Misc): skrajša right-click cooldown (0–4 ticke, random), Blocks Only; mixin MinecraftUseDelayMixin.
- **Fast EXP** (Misc): Manual hitrejše metanje XP stekleničk; Automatic mendanje poškodovane Mending opreme iz hotbara + vrnitev slota.
- **Auto Tool** (Misc): med kopanjem izbere najboljše orodje v hotbaru (correct tool pred mining speed).
- **Netherite Finder** (Base Finding, Nether only): iz surovih chunk paketov prebere palette sekcij; če paleta vsebuje ancient debris, uporabljen pa je 0-krat, je to skrita sled anti-XRaya — sekcijo označi zlato (`Ancient Debris?`), potrjeno (uporabljen > 0) pa zeleno (`Ancient Debris`). Range, Max Render, Labels, Tracers, Show Hidden, Show Confirmed.
- **Nova Sounds** (Misc): originalna 57 s menu glasba „Nova Horizon“ (loop na glavnem meniju, ustavi se ob vstopu v svet) + UI SFX (open/close/click/toggle on-off/notify/found), vse sintetizirano za Novo (OGG Vorbis). Menu Music, Music Volume, UI Sounds, SFX Volume.
- **Nova Pause** (Misc): zamenja vanilla Esc meni s custom dashboardom — Spotify kartica (Windows SMTC bridge do Spotify desktop appa: now playing, album art, play/pause/next/prev/seek), Scene check, FPS/RAM, ura/vreme, user kartica, 3D player model, server info, Back to Game, Options, Advancements, Statistics, Mods, More, Disconnect. Kartice se lahko izklopijo v nastavitvah modula.
