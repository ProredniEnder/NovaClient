# Načrt arhitekture + MVP — Minecraft 26.2 client (Prestige-style)

> Delovni dokument. Cilj: Fabric mod za Minecraft 26.2, ki po UX in funkcionalnosti sledi
> Prestige Clientu (ghost client) in tehničnim vzorcem, ki smo jih videli pri Kuro+.
> Vsa koda in asseti bodo originalni — Prestige je proprietary, Kuro+ uporabljamo samo kot učni vir.

---

## 1. Cilji in obseg

**Vizija:** moderen, hiter in lep PvP client za Minecraft 26.2 z:
- glass/dark ClickGUI z sidebar kategorijami, iskanjem, list/grid pogledom in razširljivimi nastavitvami
- modul sistemom (Combat, Movement, Render, Misc, HUD, Client) z nastavitvami, keybindi in configi
- HUD editorjem in temami
- kasneje: cloud configi, script engine, licenčni loader, po potrebi injectable build

**Obseg MVP (faza 0–3):**
- Fabric mod samo za **26.2** (ni multi-version abstrakcije na začetku)
- delujoč core framework + ClickGUI + HUD + ~15 modulov (glej §7)
- testiranje na lastnem/testnem strežniku (ne ciljamo na obhod anti-cheata v MVP)

**Izven obsega MVP:** Auto Crystal/Anchor/Totem suite, Mace/Spear/Donut moduli, cloud configi,
script engine, injektor, streamproof, self-destruct, licenciranje, multi-version.

---

## 2. Izhodišča (kaj smo se naučili)

### Prestige Client (prestigeclient.vip + UI videa)
| Tema | Ugotovitev |
|---|---|
| Produkt | Ghost client: Fabric mod (€4/mes, €10.99 lifetime) + Injectable (€13/mes, €30 lifetime) |
| Verzije | 1.21–26.1.2 oglašeno; changelog: 26.2/26.3 Vulkan API, Lunar 1.21.11–26.3 (dec. 2026) |
| Mod UI | Sidebar: Combat 39, Mace 13, Misc 26, Movement 11, Spear 4, Visual 24; zatem Settings, Theme, Configs, Socials, Keybinds. Menu bind Right Shift. |
| Injection UI | Legit / Semi-Rage / Visuals / Misc / Configs / Scripts / Socials / Themes / Settings; menu bind Shift; Legit/Cheat tagi + blatantness meter |
| Module settings | Bool, slider (min–max, randomized delay), enum, keybind, color picker (hex), chance, TPS sync, reaction time + jitter |
| UX | List/grid toggle, iskanje, gamemode filtri, 25 glass tem, public/personal configi s tagi in števci prenosov, HUD editor, notifikacije |
| Injection tehnika | Rust injector, manual map, JVMTI retransform, early hook, self-erase/self-destruct, streamproof, crash dump off |

### Kuro+ (javni 26.2 JAR — tehnični referenčni vir)
- Manifest: **Fabric Loom 1.20.2, Gradle 9.9.4, Java 25, Fabric Loader 0.19.1, MC 26.2, mapping namespace `official`**.
- `fabric.mod.json`: `fabricloader >=0.19.1`, `fabric-api >=0.161.1+26.2`, `minecraft 26.2`, `java >=25`.
- Bootstrap loader + 8,6 MB jedro; LWJGL **NanoVG + HarfBuzz 3.4.1** za vektorski UI, **Rhino 1.7.15** za scripte; 34 client mixinov; access widener za chunk cache.
- 90 modulov v 7 kategorijah + Configs/Scripts/Keybinds; HUD editor na Left Alt.

**Zaključek:** MVP najprej naredi majhen, a pravi Fabric 26.2 mod z lastnim event/module/setting/config/UI slojem.
NanoVG in injektor prideta kasneje; pomembno je, da že od začetka ločimo sloje, da se kasneje da zamenjati renderer ali dodati loader.

---

## 3. Tehnični stack

| Sestavni del | Izbor | Opomba |
|---|---|---|
| Minecraft | 26.2 | edina ciljna verzija v MVP |
| Java | 25 (toolchain) | obvezno za 26.x |
| Fabric Loader | 0.19.1+ | |
| Fabric API | 0.161.1+26.2 | še preveri aktualno verzijo ob postavitvi |
| Gradle / Loom | 9.x / Loom 1.20.2 | referenca iz Kuro+ manifesta; preveri uradni Fabric template |
| Mapping | `official` (Mojang, unobfuscated) | Kuro+ uporablja `official`; preveri, da Loom to podpira za 26.2 |
| JSON | Gson (bundled v MC) | configi, metadata |
| UI render | **Faza 2:** vanilla `GuiGraphics` + lastni rounded-rect/shadow helperji → **kasneje** NanoVG + HarfBuzz (kot Kuro+) | hitrejši MVP, manj odvisnosti |
| Mixini | Mixin + MixinExtras; čim več prek Fabric API eventov | manj konfliktov s Sodium/Iris/Lunar |
| Font | Inter (OFL) + vanilla fallback | enak vibe kot Prestige/Kuro+ |
| Test | `runClient` (singleplayer/LAN), kasneje localserver | OpenGL renderer (ne Vulkan) za prvi test |

> Vse verzije iz tabele so iz Kuro+ `fabric.mod.json` / `MANIFEST.MF` (26.2 build) — ob Phase 0 jih potrdimo z aktualnim Fabric template.

---

## 4. Arhitektura

### 4.1 Plastovit pogled

```
┌─────────────────────────────────────────────────────────────┐
│                        ClickGUI / HUD                       │  ui/, hud/
├─────────────────────────────────────────────────────────────┤
│   Modules (Combat, Movement, Render, Misc, HUD, Client)     │  module/
├───────────────┬──────────────────┬──────────────────────────┤
│  Settings     │  Config/Profiles │  Themes / Keybinds       │  setting/, config/, ui/theme/
├───────────────┴──────────────────┴──────────────────────────┤
│  Combat toolkit: RotationManager, TargetManager, Packets    │  rotation/, target/, util/
├─────────────────────────────────────────────────────────────┤
│  EventBus + Mixins + Fabric API events + Renderer (2D/3D)   │  core/, mixin/, render/
├─────────────────────────────────────────────────────────────┤
│                 Minecraft 26.2 / Fabric API                 │
└─────────────────────────────────────────────────────────────┘
```

### 4.2 Struktura projekta

```
<client>/
├─ build.gradle.kts / settings.gradle.kts / gradle.properties
├─ gradle/wrapper/
├─ docs/PLAN.md
├─ src/main/java/dev/<client>/
│  ├─ ClientMod.java                 # ModInitializer entrypoint
│  ├─ core/
│  │  ├─ Client.java                 # singleton + init vrstni red managerjev
│  │  ├─ EventBus.java
│  │  ├─ event/                      # TickEvent, PacketEvent, MoveEvent, Render2DEvent, Render3DEvent, KeyEvent ...
│  │  ├─ ModuleManager.java
│  │  └─ KeybindManager.java
│  ├─ module/
│  │  ├─ Module.java
│  │  ├─ Category.java               # COMBAT, MOVEMENT, RENDER, MISC, HUD, CLIENT
│  │  ├─ ModuleMeta.java             # gamemodes, tags (legit/cheat), blatantness
│  │  └─ impl/
│  │     ├─ combat/
│  │     ├─ movement/
│  │     ├─ render/
│  │     ├─ hud/
│  │     └─ client/
│  ├─ setting/
│  │  ├─ Setting.java  BoolSetting  NumberSetting  EnumSetting
│  │  ├─ KeybindSetting.java  ColorSetting.java  StringSetting.java
│  │  └─ Settings.java               # registracija + serialize/deserialize
│  ├─ config/
│  │  ├─ ConfigManager.java          # profile load/save, debounce, autosave
│  │  └─ Profile.java
│  ├─ rotation/
│  │  ├─ RotationManager.java        # pending rotacije, priority, tick apply
│  │  ├─ Rotation.java
│  │  └─ RotationUtil.java           # yaw/pitch math, GCD, easing, jitter
│  ├─ target/
│  │  ├─ TargetManager.java          # izbira tarče, scoring, FOV/range filtri
│  │  └─ FriendManager.java
│  ├─ render/
│  │  ├─ Render2D.java               # rounded rect, gradient, shadow, scissor, text, icons
│  │  ├─ Render3D.java               # world→screen, box, line, tracer
│  │  ├─ Fonts.java
│  │  └─ animation/ Anim.java, Easing.java, ColorUtil.java
│  ├─ ui/
│  │  ├─ ClickGuiScreen.java
│  │  ├─ theme/ Theme.java, ThemeManager.java, BuiltinThemes.java
│  │  ├─ widget/ ModuleCard, Toggle, Slider, KeybindWidget, ColorPicker, Dropdown, ScrollPanel, Sidebar, SearchBar
│  │  └─ hud/ HudEditorScreen.java
│  ├─ hud/ HudManager.java, HudElement.java
│  ├─ mixin/                         # minimalen set za MVP (glej §5.1)
│  ├─ util/ Timer, MathUtil, RaycastUtil, PacketUtil, ChatUtil, InventoryUtil, WorldUtil
│  └─ command/ ClientCommand.java    # /client toggle <module>, /client config ...
├─ src/main/resources/
│  ├─ fabric.mod.json
│  ├─ <client>.mixins.json
│  ├─ <client>.accesswidener         # samo če je nujno
│  └─ assets/<client>/ (fonts/, icons/)
└─ src/test/ (opcijsko: unit testi za settings/config/rotation math)
```

### 4.3 Init vrstni red (`Client.init()`)
1. `EventBus` registracija (Fabric API eventi + lastni eventi)
2. `Settings` / `ModuleManager.registerAll()` (moduli se instancirajo, settings se zgradijo)
3. `ThemeManager.load()`
4. `ConfigManager.load(activeProfile)` (aplikacija shranjenih vrednosti + keybindov)
5. `KeybindManager.init()`, `HudManager.init()`, `RotationManager.init()`, `TargetManager.init()`
6. `ClientCommand.register()`

Ob shutdownu: `ConfigManager.saveNow()`.

---

## 5. Ključni podsistemi

### 5.1 Event bus in mixini
- Lasten `EventBus`: `subscribe(Class<T>, Consumer<T>, priority)`, `post(event)`, cancellable eventi (`setCancelled`).
- Eventi (MVP):
  - `TickEvent.Pre/Post`, `PacketEvent.Send/Receive` (cancel + modify), `InputEvent`/`MoveEvent`, `KnockbackEvent`
  - `AttackEvent` (pred/po napadu), `UseItemEvent`
  - `Render2DEvent` (HUD/overlay), `Render3DEvent` (svet, prek `RenderLevelStageEvent` iz Fabric API)
  - `KeyEvent` (key press), `ScreenOpenEvent`
- Mixini (MVP minimum, cilj < 15):
  - `MinecraftMixin` (client tick hook, če Fabric API event ne zadošča)
  - `KeyboardMixin` / `MouseMixin` (keybind toggle, ClickGUI bind, auto clicker input)
  - `LocalPlayerMixin` (silent rotations spoof, sprint/WTap)
  - `ClientPacketListenerMixin` / `ConnectionMixin` (packet events, velocity, blink kasneje)
  - `MultiPlayerGameModeMixin` (attack/use hook, reach)
  - `GameRendererMixin` / `CameraMixin` (zoom, FOV, freecam kasneje)
  - `LevelRendererMixin` (3D render stage, če Fabric event ni dovolj)
  - `PlayerMixin` (interaction range za Reach)
- Pravila: `@WrapOperation`/`@ModifyExpressionValue` (MixinExtras) namesto `@Redirect`; `defaultRequire: 1`; nobenih coremod-ov.

### 5.2 Module + Settings (osnutek API)

```java
public final class AimAssist extends Module {
    private final NumberSetting range = add(new NumberSetting("Range", 4.5, 3.0, 6.0, 0.1));
    private final NumberSetting fov   = add(new NumberSetting("FOV", 90.0, 30.0, 180.0, 1.0));
    private final EnumSetting<Mode> mode = add(new EnumSetting<>("Mode", Mode.LEGIT, Mode.values()));
    private final BoolSetting vertical = add(new BoolSetting("Vertical", false));
    private final KeybindSetting bind  = add(new KeybindSetting("Keybind", GLFW_KEY_NONE));

    public AimAssist() { super("AimAssist", "Smoothly aims at targets", Category.COMBAT); }

    @Override public void onTick(TickEvent.Post e) { /* ... */ }
}
```

- Base `Module`: `name`, `description`, `category`, `meta` (gamemodes, tags, blatantness), `enabled`, `settings`, `onEnable/onDisable/onTick`.
- Moduli so singletoni v `ModuleManager`; vsak modul se registrira v konstruktorju.
- Filtri v UI: iskanje po imenu/opisu, gamemode čipi (Crystal, Sword, Mace, Cart, Spear, UHC, Nethpot, Visual), Legit/Cheat značka, blatantness bar (0–100).
- `Setting`: label, description, value, default, `visibleWhen(Supplier<Boolean>)`, `onChange`.
- Tipi: `Bool`, `Number` (min/max/step/unit), `Enum`/`Mode`, `Keybind`, `Color` (ARGB + hex), `String`, `StringList` (friends), `Button` (akcije).

### 5.3 Config system
- Lokacija: `config/<client>/profiles/<ime>.json` (Gson, pretty print).
- Shrani: vrednosti vseh settingov, enabled stanje modulov, keybinde, HUD pozicije/scale, temo, menu bind.
- `ConfigManager`: `load(profile)`, `save(profile)` (debounced 500 ms), `saveNow()`, `list()`, `delete()`, `duplicate()`.
- Ob zagonu: naloži `active.txt` → profil; ob spremembi nastavitve avtomatski save.
- Kasneje (faza 5): cloud (REST, auth, tagi, števci prenosov, signature verification).

### 5.4 Combat toolkit (temelj za vse combat module)
- **RotationManager**: prioritetna vrsta zahtev (`RotationRequest` z priority, smoothing, ticks); na ticku izračuna yaw/pitch (GCD, jitter, human easing); podpira `LEGIT` (viden camera premik) in `SILENT` (spoof v packetu / `LocalPlayer` getterju).
- **TargetManager**: filtri (range, FOV, players-only, friends, invisibles, bots kasneje), scoring (kot od crosshairja, razdalja, health), `getTarget()` / `getTargets()`; `FriendManager` (ime + UUID).
- **PacketUtil**: pošlji/prestani/queue; kasneje `Blink`, `FakeLag`, `Backtrack`.
- **Timing**: `Timer` (ms), randomized delay `MathUtil.rand(min, max)`, `chance(p)`, TPS sync prek `ClientLevel` tickov (attack strength `player.getAttackStrengthScale(0.5f)`).
- **RaycastUtil**: eye→AABB (za reach/trigger), block raycast za anchor/crystal faze.

### 5.5 Render 2D/3D
- **2D (MVP)**: `GuiGraphics` + helperji: rounded rect (SDF shader ali 9-slice), gradient, drop shadow, blur/glass (opcijsko: `GameRendererBlur` mixin kot Kuro+), scissor, text z Inter fontom, ikone (SVG→PNG atlas).
- **3D**: `worldToScreen` (kamera + projekcija), linije/boxi/tracerji z depth test off (`RenderSystem.disableDepthTest()`), health bar, nametag; vse v `RenderLevelStageEvent.AFTER_TRANSLUCENT_BLOCKS` ali ustreznem stage-u.
- **Kasneje**: NanoVG + HarfBuzz (vektorski UI, lepši font shaping), custom shaderji (glow/outline/chams), Motion Blur, Visual Profiler (merjenje ms/frame po modulu).

### 5.6 HUD in tema
- `HudElement`: id, default pos (anchor + offset), scale, visible, render(ctx); `HudManager` riše vse v `Render2DEvent`.
- `HudEditorScreen` (bind Left Alt): drag, snapping na robove in druge elemente, resize corner, shrani pozicije.
- MVP HUD elementi: Watermark, ArrayList, Coordinates/Stats (FPS, ping, XYZ, speed, time).
- **Tema**: `Theme` = paleta (bg, panel, panelAlt, accent, text, textMuted, border, success, danger) + glass toggle; MVP: 4 teme (Vault, Ember kot Prestige, Ocean, Light), kasneje 20–25 tem.
- Design tokeni (privzeto, po Prestige): bg `#0B0E1A`, panel `#111528`, accent `#6350F3`, text `#FFFFFF`, muted `#8A90A6`, border `rgba(255,255,255,0.06)`, radius 14 px, font Inter.

### 5.7 Keybinds, notifikacije, friends
- `KeybindManager`: globalni bind-i (menu Right Shift, HUD editor Left Alt, zoom), per-module bind, konflikt detection, "Clear".
- `NotificationManager`: slide-in toast (modul vklop/izklop, config loaded, itd.).
- `FriendManager`: `/client friend add <ime>`, shranjeno v config; TargetManager izključi frende.

---

## 6. UI/UX spec (ClickGUI)

```
┌─────────────────────────────────────────────────────────────────────┐
│ ┌────────────────┐  Combat Modules                 [🔍 Search...]   │
│ │ ♛ <CLIENT>     │  39 modules · 3 enabled           [☰] [▦]        │
│ │ ────────────── │  ┌──────────────────────────────────────────────┐ │
│ │ MODULES        │  │ Aim Assist                            ●──○   │ │
│ │ ⚔ Combat    39 │  │ Smoothly aims at targets                     │ │
│ │ 🔨 Mace      13 │  └──────────────────────────────────────────────┘ │
│ │ 🔧 Misc      26 │  ┌──────────────────────────────────────────────┐ │
│ │ 🏃 Movement  11 │  │ Auto Crystal                          ●──●   │ │
│ │ 🗡 Spear      4 │  │ Automatically places and explodes crystals   │ │
│ │ 👁 Visual    24 │  │  ├ Damage Tick                        ●──●   │ │
│ │ ────────────── │  │  ├ Pause On Kill                       ●──●   │ │
│ │ GENERAL        │  │  ├ Delay  [30.0 ───●───── 130.0] ms          │ │
│ │ ⚙ Settings     │  │  ├ Mode   [ Legit ▾ ]                        │ │
│ │ 🎨 Theme       │  │  └ Color  [■ #7B6CFF]                        │ │
│ │ 📁 Configs     │  └──────────────────────────────────────────────┘ │
│ │ 👥 Socials     │                                                    │
│ │ ⌨ Keybinds    │                                                    │
│ └────────────────┘                                                    │
└─────────────────────────────────────────────────────────────────────┘
```

- **Velikost/pozicija**: centriran panel ~960×620 (scalable glede na GUI scale), zaobljeni vogali 18 px, glass blur + 80 % dark overlay.
- **Sidebar** (levo, ~180 px): logo + verzija, "MODULES" (kategorije s števcem modulov), "GENERAL" (Settings, Theme, Configs, Socials, Keybinds).
- **Main**: naslov kategorije + "N modules · M enabled", search input, list/grid toggle, scroll lista.
- **Module kartica**: ime, 1-vrstični opis, toggle switch desno, chevron za expand; expanded prikaže settings widgete (switch, slider z vrednostjo in min/max, dropdown, keybind, color swatch + popover s HSV kvadratom, hue sliderjem in hex inputom, kot v Prestige).
- **Interakcije**: klik = toggle, desni klik = expand, srednji klik = bind; ESC/Right Shift zapre; tipkanje v search ne premika igralca; animacije 120–200 ms ease-out.
- **GENERAL zasloni**:
  - Settings: Main color, Menu bind, GUI scale, Blur on/off
  - Theme: grid kartic s preview paleto in "GLASS" značko
  - Configs: tabs Personal / Public (kasneje) / Create; kartice z imenom, opisom, tagi, datumom, gumbi Apply/Edit/Delete
  - Socials: Friends / Requests / All players (MVP: samo local friends lista)
  - Keybinds: tabela modul/bind/clear
- **HUD editor**: Left Alt; drag + snap; shrani takoj.

---

## 7. MVP

### 7.1 Definition of Done
- [ ] `gradlew runClient` na MC 26.2 (Java 25, Fabric Loader 0.19.1+, Fabric API ustrezen build) se zažene brez crasha.
- [ ] Right Shift odpre ClickGUI; sidebar števci pravilni; search filtrira; list/grid toggle dela.
- [ ] Toggle modula, sprememba sliderja/dropdowna/keybinda/barve se shrani v `config/<client>/profiles/default.json` in preživi restart.
- [ ] HUD editor (Left Alt) premakne Watermark/ArrayList/Stats in shrani pozicije.
- [ ] Vsi P0 moduli delujejo v testnem svetu; P1 moduli delujejo vsaj osnovno.
- [ ] 15 min sesija brez crasha/leaka; GUI odprt teče stabilno (~60 fps, brez per-frame alokacij v render loopu).
- [ ] Mixini čisti, brez konfliktov s Fabric API; `./gradlew build` da JAR, ki se naloži v `mods/` z Fabric API.

### 7.2 MVP moduli

| prioriteta | modul | kategorija | ključne nastavitve | implementacijska nit |
|---|---|---|---|---|
| P0 | **ClickGUI** (+ Settings/Theme/Configs/Keybinds/Socials) | client | menu bind (Right Shift), theme, scale | Screen + widgeti, §6 |
| P0 | **AimAssist** | combat | range, FOV, speed, smoothing, random, vertical, legit/silent | RotationManager + TargetManager |
| P0 | **TriggerBot** | combat | min/max delay, reaction jitter, CPS cap, weapon only, crits, players only, ignore friends | crosshair raycast → attack na cooldownu |
| P0 | **AutoClicker** | combat | min/max CPS, jitter, only weapon, only on hold | Mouse/KeyMapping mixin |
| P0 | **ESP** | render | players/mobs/items, 2D box, tracer, health, nametag, range, barve | Render3D + worldToScreen |
| P0 | **Fullbright** | render | brightness 0–100 % | gamma / lightmap mixin |
| P0 | **Watermark** | hud | text/logo, fps, ping, time, barva | HudElement |
| P0 | **ArrayList** | hud | sort by width, accent, background, animation | HudElement |
| P0 | **Stats/Coordinates** | hud | XYZ, FPS, ping, speed, time | HudElement |
| P0 | **Notifications** | client | position, duration | toast queue v Render2DEvent |
| P1 | **Reach** | combat | range 3.0–6.0, chance, players only | Player interaction-range mixin |
| P1 | **Velocity** | combat | horizontal %, vertical %, chance, only while targeting | Knockback/packet mixin |
| P1 | **W-Tap** | combat | chance, delay, hold ticks | sprint reset na attack |
| P1 | **Sprint / KeepSprint** | movement | keep sprint on attack, all directions | Input/LocalPlayer hook |
| P1 | **NoFall** | movement | mode (packet), min fall distance | onGround spoof / packet |
| P1 | **JumpReset** | movement | chance, delay | jump ob poškodbi |
| P1 | **Zoom** | render | keybind, factor, smooth, scroll | Camera/FOV mixin |
| P2 | **SilentAim** | combat | FOV, range, weapon only, player only, priority | RotationManager SILENT + packet rotacija |
| P2 | **TargetHUD** | hud | avatar, health, distance, barva | HudElement + TargetManager |

**Friends** in **Keybind Manager** sta managerja (ne modula) in sta del P0 core-a.

### 7.3 Kaj namenoma NI v MVP
- Auto Crystal / Hit Crystal / Anchor / Totem / AutoPot / Cart / Mace / Spear moduli
- Cloud configs, Scripts, Socials online, 25 tem (samo 4)
- NanoVG, custom shaderji, Motion Blur, chams/glow ESP
- Injentor, streamproof, self-destruct, auth/licence, updater
- Multi-version podpora

---

## 8. Faze razvoja

| faza | vsebina | deliverable | ocena |
|---|---|---|---|
| **0. Skelet** | Gradle + Fabric Loom projekt za 26.2, Java 25 toolchain, `fabric.mod.json`, `runClient`, prvi mixin + event, potrditev verzij/mappinga | Zažene se prazen mod; `/client` command | 0,5–1 dan |
| **1. Core** | EventBus, Module/Category/Settings API, ModuleManager, ConfigManager (JSON profiles), KeybindManager, NotificationManager | 3 testni moduli (Sprint, Fullbright, Watermark) + config save/load | 2–3 dni |
| **2. UI** | Render2D helperji, ClickGuiScreen (sidebar, search, list/grid, module karte, widgeti, color picker), ThemeManager + 4 teme, HUDManager + HUD editor, Settings/Configs/Keybinds/Socials zasloni | Celoten ClickGUI iz §6 + HUD editor | 3–5 dni |
| **3. MVP moduli** | AimAssist, TriggerBot, AutoClicker, Reach, Velocity, W-Tap, Sprint, NoFall, JumpReset, ESP, Fullbright, Zoom, Watermark, ArrayList, Stats, TargetHUD | MVP po §7.1 (DoD) | 4–6 dni |
| **4. Combat toolkit+** | Polni RotationManager (silent, GCD, human easing), PacketQueue (Blink/FakeLag), Auto Totem, Auto Crystal, Auto Hit/Obsidian Crystal, Anchor suite, AutoPot, Cart, Mace/Spear moduli, chams/glow/outline, Visual Profiler | Prestige-like modul set | 2–4 tedna |
| **5. Produktizacija** | Cloud configs (backend + auth), Scripts (Rhino sandbox), 25 tem, auto-updater, licenčni loader, opcijsko injektor (Rust + JVMTI) in streamproof | izdaja | odvisno od obsega |

> Ocene so za solo delo ob pomoči AI; faze 0–3 so MVP (~2 tedna človeškega dela, hitreje ob skupnem kodiranju).

---

## 9. Tveganja in mitigacije

| tveganje | mitigacija |
|---|---|
| 26.2 API/mapping razlike | Phase 0 najprej preveri Fabric template in `official` namespace; Kuro+ 26.2 JAR je živa referenca (manifest: Loom 1.20.2, Gradle 9.9.4, Loader 0.19.1) |
| Vulkan/VulkanMod na 26.2 | MVP testiraj na OpenGL (Kuro+ FAQ priporoča OpenGL na 26.2+); Vulkan kompatibilnost kasneje |
| Konflikti mixinov (Sodium, Iris, Lunar, Dawn) | čim več Fabric API eventov; MixinExtras; ozki hooki; brez skritih globalnih state-ov |
| Render performance | cache dimenzij/fontov, brez alokacij v render loopu, Visual Profiler v fazi 4 |
| Anti-cheat | v MVP se ne ukvarjamo z obhodi; testiranje na lastnem strežniku; uporaba na tujih strežnikih je odgovornost uporabnika in krši njihova pravila |
| Pravna čistost | vsa koda/asseti originalni; Prestige proprietary; Kuro+ GPL/CC0 — samo branje idej, nič kopiranja; Inter font OFL |
| Scope creep | MVP zamrznjen po §7; vse ostalo v fazo 4/5 |

---

## 10. Kasnejše faze — opombe

- **Cloud configs**: REST API (npr. Cloudflare Workers/VPS + Postgres/KV), auth prek licence, javni configi s tagi, download števci, podpisani config payloadi.
- **Scripts**: Rhino 1.7.15 (kot Kuro+) z omejenim API-jem (`Client`, `Modules`, `Player`, `World`, `Render`), timeouti in prepovedjo odhodnih mrežnih klicev.
- **Auth/loader**: HWID hash, 1 PC/licenca, podpisani release payloadi, auto-update bootstrap (podoben Kuro+ modelu).
- **Injektor (ločena track)**: Rust launcher, JVMTI agent, self-erase, streamproof (Vulkan), crash off — visok rizik in effort; smiselno šele, ko je mod verzija stabilna in prodajna.

---

## 11. Odločitve za potrditev

1. **Ime clienta in Java package** (npr. ime „X“, `dev.x.client`) — vpliva na package, mod id, config mapo.
2. **UI renderer v MVP**: vanilla-first (priporočeno) ali NanoVG od začetka?
3. **Privzeta tema/barva**: Prestige vijolična `#6350F3` (Vault) ali lastna?
4. **Seznam MVP modulov**: potrdi §7.2 ali dodaj/odvzemi (npr. SilentAim takoj v P0?).
5. **Jezik kode**: angleški identifikatorji + slovenski komentarji (priporočeno).

---

## 12. Viri (shranjeno v `research/`)

- `research/prestige/prestige_home.html` + podstrani `crystal`, `sword`, `mace`, `updates`, `safety` (besedila v `*.txt`)
- `research/prestige/yt/frames/` — frame-i iz „Prestige Client UI 31/08/2026“ in „Prestige Injection UI 31/08/2026“
- `research/kuro/modules.json` — 90 modulov Kuro+; `research/kuro/Kuro-26.2-1.0.0.jar` + razpakiran `kuro_free/`
