# Architecture + MVP plan — Minecraft 26.2 client (Prestige-style)

> Working document. Goal: a Fabric mod for Minecraft 26.2 that follows Prestige Client (ghost client) in UX and
> functionality and the technical patterns we saw in Kuro+.
> All code and assets will be original — Prestige is proprietary, Kuro+ is used only as a learning reference.

---

## 1. Goals and scope

**Vision:** a modern, fast and beautiful PvP client for Minecraft 26.2 with:
- a glass/dark ClickGUI with sidebar categories, search, list/grid view and expandable settings
- a module system (Combat, Movement, Render, Misc, HUD, Client) with settings, keybinds and configs
- a HUD editor and themes
- later: cloud configs, script engine, license loader, injectable build if needed

**MVP scope (phases 0–3):**
- a Fabric mod for **26.2 only** (no multi-version abstraction at the start)
- working core framework + ClickGUI + HUD + ~15 modules (see §7)
- testing on our own/test server (no anti-cheat bypass goals in the MVP)

**Out of MVP scope:** Auto Crystal/Anchor/Totem suite, Mace/Spear/Donut modules, cloud configs,
script engine, injector, streamproof, self-destruct, licensing, multi-version.

---

## 2. Starting points (what we learned)

### Prestige Client (prestigeclient.vip + UI videos)
| Topic | Finding |
|---|---|
| Product | Ghost client: Fabric mod (€4/mo, €10.99 lifetime) + Injectable (€13/mo, €30 lifetime) |
| Versions | 1.21–26.1.2 advertised; changelog: 26.2/26.3 Vulkan API, Lunar 1.21.11–26.3 (Dec 2026) |
| Mod UI | Sidebar: Combat 39, Mace 13, Misc 26, Movement 11, Spear 4, Visual 24; then Settings, Theme, Configs, Socials, Keybinds. Menu bind Right Shift. |
| Injection UI | Legit / Semi-Rage / Visuals / Misc / Configs / Scripts / Socials / Themes / Settings; menu bind Shift; Legit/Cheat tags + blatantness meter |
| Module settings | Bool, slider (min–max, randomized delay), enum, keybind, color picker (hex), chance, TPS sync, reaction time + jitter |
| UX | List/grid toggle, search, gamemode filters, 25 glass themes, public/personal configs with tags and download counters, HUD editor, notifications |
| Injection technique | Rust injector, manual map, JVMTI retransform, early hook, self-erase/self-destruct, streamproof, crash dump off |

### Kuro+ (public 26.2 JAR — technical reference)
- Manifest: **Fabric Loom 1.20.2, Gradle 9.9.4, Java 25, Fabric Loader 0.19.1, MC 26.2, mapping namespace `official`**.
- `fabric.mod.json`: `fabricloader >=0.19.1`, `fabric-api >=0.161.1+26.2`, `minecraft 26.2`, `java >=25`.
- Bootstrap loader + 8.6 MB core; LWJGL **NanoVG + HarfBuzz 3.4.1** for vector UI, **Rhino 1.7.15** for scripts; 34 client mixins; access widener for chunk cache.
- 90 modules in 7 categories + Configs/Scripts/Keybinds; HUD editor on Left Alt.

**Conclusion:** the MVP first builds a small but real Fabric 26.2 mod with its own event/module/setting/config/UI layer.
NanoVG and an injector come later; what matters is separating the layers from the start so the renderer can be swapped or a loader added later.

---

## 3. Technical stack

| Component | Choice | Note |
|---|---|---|
| Minecraft | 26.2 | only target version in the MVP |
| Java | 25 (toolchain) | required for 26.x |
| Fabric Loader | 0.19.1+ | |
| Fabric API | 0.161.1+26.2 | check the current version when setting up |
| Gradle / Loom | 9.x / Loom 1.20.2 | reference from the Kuro+ manifest; check the official Fabric template |
| Mapping | `official` (Mojang, unobfuscated) | Kuro+ uses `official`; verify Loom supports it for 26.2 |
| JSON | Gson (bundled with MC) | configs, metadata |
| UI render | **Phase 2:** vanilla `GuiGraphics` + custom rounded-rect/shadow helpers → **later** NanoVG + HarfBuzz (like Kuro+) | faster MVP, fewer dependencies |
| Mixins | Mixin + MixinExtras; prefer Fabric API events where possible | fewer conflicts with Sodium/Iris/Lunar |
| Font | Inter (OFL) + vanilla fallback | same vibe as Prestige/Kuro+ |
| Test | `runClient` (singleplayer/LAN), later local server | OpenGL renderer (not Vulkan) for the first test |

> All versions in the table come from the Kuro+ `fabric.mod.json` / `MANIFEST.MF` (26.2 build) — confirm them against the current Fabric template in Phase 0.

---

## 4. Architecture

### 4.1 Layered view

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

### 4.2 Project structure

```
<client>/
├─ build.gradle.kts / settings.gradle.kts / gradle.properties
├─ gradle/wrapper/
├─ docs/PLAN.md
├─ src/main/java/dev/<client>/
│  ├─ ClientMod.java                 # ModInitializer entrypoint
│  ├─ core/
│  │  ├─ Client.java                 # singleton + init order of managers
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
│  │  └─ Settings.java               # registration + serialize/deserialize
│  ├─ config/
│  │  ├─ ConfigManager.java          # profile load/save, debounce, autosave
│  │  └─ Profile.java
│  ├─ rotation/
│  │  ├─ RotationManager.java        # pending rotations, priority, tick apply
│  │  ├─ Rotation.java
│  │  └─ RotationUtil.java           # yaw/pitch math, GCD, easing, jitter
│  ├─ target/
│  │  ├─ TargetManager.java          # target selection, scoring, FOV/range filters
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
│  ├─ mixin/                         # minimal set for the MVP (see §5.1)
│  ├─ util/ Timer, MathUtil, RaycastUtil, PacketUtil, ChatUtil, InventoryUtil, WorldUtil
│  └─ command/ ClientCommand.java    # /client toggle <module>, /client config ...
├─ src/main/resources/
│  ├─ fabric.mod.json
│  ├─ <client>.mixins.json
│  ├─ <client>.accesswidener         # only if strictly needed
│  └─ assets/<client>/ (fonts/, icons/)
└─ src/test/ (optional: unit tests for settings/config/rotation math)
```

### 4.3 Init order (`Client.init()`)
1. `EventBus` registration (Fabric API events + custom events)
2. `Settings` / `ModuleManager.registerAll()` (modules are instantiated, settings are built)
3. `ThemeManager.load()`
4. `ConfigManager.load(activeProfile)` (apply saved values + keybinds)
5. `KeybindManager.init()`, `HudManager.init()`, `RotationManager.init()`, `TargetManager.init()`
6. `ClientCommand.register()`

On shutdown: `ConfigManager.saveNow()`.

---

## 5. Key subsystems

### 5.1 Event bus and mixins
- Custom `EventBus`: `subscribe(Class<T>, Consumer<T>, priority)`, `post(event)`, cancellable events (`setCancelled`).
- Events (MVP):
  - `TickEvent.Pre/Post`, `PacketEvent.Send/Receive` (cancel + modify), `InputEvent`/`MoveEvent`, `KnockbackEvent`
  - `AttackEvent` (before/after attack), `UseItemEvent`
  - `Render2DEvent` (HUD/overlay), `Render3DEvent` (world, via `RenderLevelStageEvent` from Fabric API)
  - `KeyEvent` (key press), `ScreenOpenEvent`
- Mixins (MVP minimum, target < 15):
  - `MinecraftMixin` (client tick hook, if the Fabric API event is not enough)
  - `KeyboardMixin` / `MouseMixin` (keybind toggle, ClickGUI bind, auto clicker input)
  - `LocalPlayerMixin` (silent rotations spoof, sprint/WTap)
  - `ClientPacketListenerMixin` / `ConnectionMixin` (packet events, velocity, blink later)
  - `MultiPlayerGameModeMixin` (attack/use hook, reach)
  - `GameRendererMixin` / `CameraMixin` (zoom, FOV, freecam later)
  - `LevelRendererMixin` (3D render stage, if the Fabric event is not enough)
  - `PlayerMixin` (interaction range for Reach)
- Rules: `@WrapOperation`/`@ModifyExpressionValue` (MixinExtras) instead of `@Redirect`; `defaultRequire: 1`; no coremods.

### 5.2 Module + Settings (API sketch)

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
- Modules are singletons in `ModuleManager`; each module registers itself in its constructor.
- UI filters: search by name/description, gamemode chips (Crystal, Sword, Mace, Cart, Spear, UHC, Nethpot, Visual), Legit/Cheat tag, blatantness bar (0–100).
- `Setting`: label, description, value, default, `visibleWhen(Supplier<Boolean>)`, `onChange`.
- Types: `Bool`, `Number` (min/max/step/unit), `Enum`/`Mode`, `Keybind`, `Color` (ARGB + hex), `String`, `StringList` (friends), `Button` (actions).

### 5.3 Config system
- Location: `config/<client>/profiles/<name>.json` (Gson, pretty print).
- Stores: values of all settings, module enabled states, keybinds, HUD positions/scale, theme, menu bind.
- `ConfigManager`: `load(profile)`, `save(profile)` (debounced 500 ms), `saveNow()`, `list()`, `delete()`, `duplicate()`.
- On startup: load `active.txt` → profile; auto-save on setting changes.
- Later (phase 5): cloud (REST, auth, tags, download counters, signature verification).

### 5.4 Combat toolkit (foundation for all combat modules)
- **RotationManager**: priority queue of requests (`RotationRequest` with priority, smoothing, ticks); computes yaw/pitch per tick (GCD, jitter, human easing); supports `LEGIT` (visible camera movement) and `SILENT` (spoof in packets / `LocalPlayer` getters).
- **TargetManager**: filters (range, FOV, players-only, friends, invisibles, bots later), scoring (angle from crosshair, distance, health), `getTarget()` / `getTargets()`; `FriendManager` (name + UUID).
- **PacketUtil**: send/receive/queue; later `Blink`, `FakeLag`, `Backtrack`.
- **Timing**: `Timer` (ms), randomized delay `MathUtil.rand(min, max)`, `chance(p)`, TPS sync via `ClientLevel` ticks (attack strength `player.getAttackStrengthScale(0.5f)`).
- **RaycastUtil**: eye→AABB (for reach/trigger), block raycast for anchor/crystal phases.

### 5.5 Render 2D/3D
- **2D (MVP)**: `GuiGraphics` + helpers: rounded rect (SDF shader or 9-slice), gradient, drop shadow, blur/glass (optional: `GameRendererBlur` mixin like Kuro+), scissor, text with the Inter font, icons (SVG→PNG atlas).
- **3D**: `worldToScreen` (camera + projection), lines/boxes/tracers with depth test off (`RenderSystem.disableDepthTest()`), health bar, nametag; all in `RenderLevelStageEvent.AFTER_TRANSLUCENT_BLOCKS` or the appropriate stage.
- **Later**: NanoVG + HarfBuzz (vector UI, better font shaping), custom shaders (glow/outline/chams), Motion Blur, Visual Profiler (ms/frame per module).

### 5.6 HUD and theme
- `HudElement`: id, default pos (anchor + offset), scale, visible, render(ctx); `HudManager` draws everything in `Render2DEvent`.
- `HudEditorScreen` (bind Left Alt): drag, snapping to screen edges and other elements, resize corner, saves positions.
- MVP HUD elements: Watermark, ArrayList, Coordinates/Stats (FPS, ping, XYZ, speed, time).
- **Theme**: `Theme` = palette (bg, panel, panelAlt, accent, text, textMuted, border, success, danger) + glass toggle; MVP: 4 themes (Vault, Ember like Prestige, Ocean, Light), later 20–25 themes.
- Design tokens (default, following Prestige): bg `#0B0E1A`, panel `#111528`, accent `#6350F3`, text `#FFFFFF`, muted `#8A90A6`, border `rgba(255,255,255,0.06)`, radius 14 px, font Inter.

### 5.7 Keybinds, notifications, friends
- `KeybindManager`: global binds (menu Right Shift, HUD editor Left Alt, zoom), per-module bind, conflict detection, "Clear".
- `NotificationManager`: slide-in toasts (module enable/disable, config loaded, etc.).
- `FriendManager`: `/client friend add <name>`, saved to config; TargetManager excludes friends.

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

- **Size/position**: centered panel ~960×620 (scalable with GUI scale), 18 px rounded corners, glass blur + 80 % dark overlay.
- **Sidebar** (left, ~180 px): logo + version, "MODULES" (categories with module count), "GENERAL" (Settings, Theme, Configs, Socials, Keybinds).
- **Main**: category title + "N modules · M enabled", search input, list/grid toggle, scrolling list.
- **Module card**: name, 1-line description, toggle switch on the right, chevron to expand; expanded shows setting widgets (switch, slider with value and min/max, dropdown, keybind, color swatch + popover with HSV square, hue slider and hex input, like Prestige).
- **Interactions**: click = toggle, right-click = expand, middle-click = bind; ESC/Right Shift closes; typing in search does not move the player; animations 120–200 ms ease-out.
- **GENERAL screens**:
  - Settings: Main color, Menu bind, GUI scale, Blur on/off
  - Theme: grid of cards with a palette preview and "GLASS" badge
  - Configs: tabs Personal / Public (later) / Create; cards with name, description, tags, date, Apply/Edit/Delete buttons
  - Socials: Friends / Requests / All players (MVP: local friends list only)
  - Keybinds: module/bind/clear table
- **HUD editor**: Left Alt; drag + snap; saves immediately.

---

## 7. MVP

### 7.1 Definition of Done
- [ ] `gradlew runClient` on MC 26.2 (Java 25, Fabric Loader 0.19.1+, matching Fabric API build) starts without a crash.
- [ ] Right Shift opens ClickGUI; sidebar counters are correct; search filters; list/grid toggle works.
- [ ] Toggling a module and changing a slider/dropdown/keybind/color is saved to `config/<client>/profiles/default.json` and survives a restart.
- [ ] HUD editor (Left Alt) moves Watermark/ArrayList/Stats and saves positions.
- [ ] All P0 modules work in a test world; P1 modules work at least basically.
- [ ] 15 min session without crash/leak; GUI open runs stable (~60 fps, no per-frame allocations in the render loop).
- [ ] Mixins are clean, no conflicts with Fabric API; `./gradlew build` produces a JAR that loads in `mods/` with Fabric API.

### 7.2 MVP modules

| priority | module | category | key settings | implementation thread |
|---|---|---|---|---|
| P0 | **ClickGUI** (+ Settings/Theme/Configs/Keybinds/Socials) | client | menu bind (Right Shift), theme, scale | Screen + widgets, §6 |
| P0 | **AimAssist** | combat | range, FOV, speed, smoothing, random, vertical, legit/silent | RotationManager + TargetManager |
| P0 | **TriggerBot** | combat | min/max delay, reaction jitter, CPS cap, weapon only, crits, players only, ignore friends | crosshair raycast → attack on cooldown |
| P0 | **AutoClicker** | combat | min/max CPS, jitter, only weapon, only on hold | Mouse/KeyMapping mixin |
| P0 | **ESP** | render | players/mobs/items, 2D box, tracer, health, nametag, range, colors | Render3D + worldToScreen |
| P0 | **Fullbright** | render | brightness 0–100 % | gamma / lightmap mixin |
| P0 | **Watermark** | hud | text/logo, fps, ping, time, color | HudElement |
| P0 | **ArrayList** | hud | sort by width, accent, background, animation | HudElement |
| P0 | **Stats/Coordinates** | hud | XYZ, FPS, ping, speed, time | HudElement |
| P0 | **Notifications** | client | position, duration | toast queue in Render2DEvent |
| P1 | **Reach** | combat | range 3.0–6.0, chance, players only | Player interaction-range mixin |
| P1 | **Velocity** | combat | horizontal %, vertical %, chance, only while targeting | Knockback/packet mixin |
| P1 | **W-Tap** | combat | chance, delay, hold ticks | sprint reset on attack |
| P1 | **Sprint / KeepSprint** | movement | keep sprint on attack, all directions | Input/LocalPlayer hook |
| P1 | **NoFall** | movement | mode (packet), min fall distance | onGround spoof / packet |
| P1 | **JumpReset** | movement | chance, delay | jump on damage |
| P1 | **Zoom** | render | keybind, factor, smooth, scroll | Camera/FOV mixin |
| P2 | **SilentAim** | combat | FOV, range, weapon only, player only, priority | RotationManager SILENT + packet rotation |
| P2 | **TargetHUD** | hud | avatar, health, distance, color | HudElement + TargetManager |

**Friends** and **Keybind Manager** are managers (not modules) and are part of the P0 core.

### 7.3 Intentionally NOT in the MVP
- Auto Crystal / Hit Crystal / Anchor / Totem / AutoPot / Cart / Mace / Spear modules
- Cloud configs, Scripts, Socials online, 25 themes (only 4)
- NanoVG, custom shaders, Motion Blur, chams/glow ESP
- Injector, streamproof, self-destruct, auth/license, updater
- Multi-version support

---

## 8. Development phases

| phase | content | deliverable | estimate |
|---|---|---|---|
| **0. Skeleton** | Gradle + Fabric Loom project for 26.2, Java 25 toolchain, `fabric.mod.json`, `runClient`, first mixin + event, verify versions/mapping | Empty mod starts; `/client` command | 0.5–1 day |
| **1. Core** | EventBus, Module/Category/Settings API, ModuleManager, ConfigManager (JSON profiles), KeybindManager, NotificationManager | 3 test modules (Sprint, Fullbright, Watermark) + config save/load | 2–3 days |
| **2. UI** | Render2D helpers, ClickGuiScreen (sidebar, search, list/grid, module cards, widgets, color picker), ThemeManager + 4 themes, HUDManager + HUD editor, Settings/Configs/Keybinds/Socials screens | Full ClickGUI from §6 + HUD editor | 3–5 days |
| **3. MVP modules** | AimAssist, TriggerBot, AutoClicker, Reach, Velocity, W-Tap, Sprint, NoFall, JumpReset, ESP, Fullbright, Zoom, Watermark, ArrayList, Stats, TargetHUD | MVP per §7.1 (DoD) | 4–6 days |
| **4. Combat toolkit+** | Full RotationManager (silent, GCD, human easing), PacketQueue (Blink/FakeLag), Auto Totem, Auto Crystal, Auto Hit/Obsidian Crystal, Anchor suite, AutoPot, Cart, Mace/Spear modules, chams/glow/outline, Visual Profiler | Prestige-like module set | 2–4 weeks |
| **5. Productization** | Cloud configs (backend + auth), Scripts (Rhino sandbox), 25 themes, auto-updater, license loader, optional injector (Rust + JVMTI) and streamproof | release | depends on scope |

> Estimates assume solo work with AI assistance; phases 0–3 are the MVP (~2 weeks of human work, faster with collaborative coding).

---

## 9. Risks and mitigations

| risk | mitigation |
|---|---|
| 26.2 API/mapping differences | Phase 0 first verifies the Fabric template and the `official` namespace; the Kuro+ 26.2 JAR is a living reference (manifest: Loom 1.20.2, Gradle 9.9.4, Loader 0.19.1) |
| Vulkan/VulkanMod on 26.2 | MVP tests on OpenGL (Kuro+ FAQ recommends OpenGL on 26.2+); Vulkan compatibility later |
| Mixin conflicts (Sodium, Iris, Lunar, Dawn) | use Fabric API events where possible; MixinExtras; narrow hooks; no hidden global state |
| Render performance | cache dimensions/fonts, avoid allocations in the render loop, Visual Profiler in phase 4 |
| Anti-cheat | no bypass work in the MVP; testing on our own server; use on third-party servers is the user's responsibility and violates their rules |
| Legal cleanliness | all code/assets original; Prestige is proprietary; Kuro+ GPL/CC0 — read ideas only, copy nothing; Inter font OFL |
| Scope creep | MVP frozen after §7; everything else goes to phase 4/5 |

---

## 10. Later phases — notes

- **Cloud configs**: REST API (e.g. Cloudflare Workers/VPS + Postgres/KV), license-based auth, public configs with tags, download counters, signed config payloads.
- **Scripts**: Rhino 1.7.15 (like Kuro+) with a restricted API (`Client`, `Modules`, `Player`, `World`, `Render`), timeouts and no outgoing network calls.
- **Auth/loader**: HWID hash, 1 PC/license, signed release payloads, auto-update bootstrap (similar to the Kuro+ model).
- **Injector (separate track)**: Rust launcher, JVMTI agent, self-erase, streamproof (Vulkan), crash off — high risk and effort; only makes sense once the mod version is stable and commercial.

---

## 11. Decisions to confirm

1. **Client name and Java package** (e.g. name "X", `dev.x.client`) — affects package, mod id, config folder.
2. **UI renderer in the MVP**: vanilla-first (recommended) or NanoVG from the start?
3. **Default theme/color**: Prestige purple `#6350F3` (Vault) or our own?
4. **MVP module list**: confirm §7.2 or add/remove (e.g. SilentAim in P0 right away?).
5. **Code language**: English identifiers + English comments (recommended).

---

## 12. Sources (stored in `research/`, not part of this repository)

- `research/prestige/prestige_home.html` + subpages `crystal`, `sword`, `mace`, `updates`, `safety` (texts in `*.txt`)
- `research/prestige/yt/frames/` — frames from "Prestige Client UI 31/08/2026" and "Prestige Injection UI 31/08/2026"
- `research/kuro/modules.json` — 90 Kuro+ modules; `research/kuro/Kuro-26.2-1.0.0.jar` + unpacked `kuro_free/`
