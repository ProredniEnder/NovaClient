package dev.nova.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nova.client.NovaClient;
import dev.nova.client.hud.HudManager;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.ui.theme.ThemeManager;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * JSON konfiguracija: config/nova/config.json (globalne nastavitve + aktivni profil)
 * in config/nova/profiles/&lt;ime&gt;.json (tema, moduli, HUD).
 */
public final class ConfigManager {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	public static boolean notificationsEnabled = true;
	public static boolean menuBlur = true;
	/** Spotify: show synced lyric words in the world 8 blocks ahead while a track plays. */
	public static boolean spotifyFlyingLyrics = true;
	// ---- Lyrics Studio (world lyrics) settings ----
	public static double lyricsDistance = 8.0;      // blocks in front of the player (4..16)
	public static double lyricsSize = 1.0;          // text size multiplier (0.6..1.8)
	public static double lyricsSpread = 1.0;        // horizontal spread multiplier (0.6..1.6)
	public static double lyricsHeight = 0.0;        // vertical offset in blocks (-1.5..1.5)
	public static String lyricsStyle = "STRAIGHT";  // STRAIGHT / CLOUDS / DEEP3D
	public static double lyricsRise = 1.0;          // upward float speed multiplier (0.3..2.0)
	public static double lyricsSway = 1.0;          // sway / drift intensity (0.0..2.0)
	public static boolean lyricsImpact = true;      // current word pulse / flash
	public static boolean lyricsBattleWords = true; // word burst when attacking
	public static boolean lyricsPerspective = true; // 3D perspective scaling
	public static boolean lyricsThroughWalls = true;
	public static String lyricsColorMode = "CHROMA"; // CHROMA / GRADIENT / ALBUM / SOLID
	public static int lyricsColor1 = 0x9B7DFF;
	public static int lyricsColor2 = 0xFF7A93;
	public static boolean lyricsGlow = true;
	public static boolean lyricsDynamicGlow = true;
	public static boolean lyricsChromatic = true;
	public static boolean lyricsSparkles = true;
	public static boolean lyricsShowNext = true;
	public static boolean lyricsWorldBoard = true;

	/** Restores the Lyrics Studio settings to their defaults (does not toggle spotifyFlyingLyrics). */
	public static void resetLyricsDefaults() {
		lyricsDistance = 8.0;
		lyricsSize = 1.0;
		lyricsSpread = 1.0;
		lyricsHeight = 0.0;
		lyricsStyle = "STRAIGHT";
		lyricsRise = 1.0;
		lyricsSway = 1.0;
		lyricsImpact = true;
		lyricsBattleWords = true;
		lyricsPerspective = true;
		lyricsThroughWalls = true;
		lyricsColorMode = "CHROMA";
		lyricsColor1 = 0x9B7DFF;
		lyricsColor2 = 0xFF7A93;
		lyricsGlow = true;
		lyricsDynamicGlow = true;
		lyricsChromatic = true;
		lyricsSparkles = true;
		lyricsShowNext = true;
		lyricsWorldBoard = true;
		markDirty();
	}

	private static double clampLyrics(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static String pick(String v, String fallback, String... allowed) {
		if (v != null) {
			for (String a : allowed) {
				if (a.equalsIgnoreCase(v.trim())) {
					return a;
				}
			}
		}
		return fallback;
	}
	/** Globalna velikost UI (ClickGUI, HUD, toasti, overlay) — 1.0 = privzeto. */
	public static float uiScale = 1.0f;
	public static final float UI_SCALE_MIN = 0.70f;
	public static final float UI_SCALE_MAX = 1.50f;
	public static final float UI_SCALE_STEP = 0.05f;
	/** Vizualna tema (skybox, home, loading) — id iz {@code NovaVisuals.THEMES}. */
	public static String visualTheme = "nebula";
	public static boolean customSky = true;
	public static boolean customHome = true;
	public static boolean customLoading = true;
	/** AUTO / DAY / NIGHT — kateri skybox (dnevni ali nočni) naj se prikaže. */
	public static String skyTime = "AUTO";

	public static void setUiScale(float value) {
		float q = Math.round(value / UI_SCALE_STEP) * UI_SCALE_STEP;
		q = Math.max(UI_SCALE_MIN, Math.min(UI_SCALE_MAX, q));
		if (Math.abs(q - uiScale) > 0.001f) {
			uiScale = q;
			markDirty();
		}
	}

	private static String activeProfile = "default";
	private static boolean loading = false;
	private static volatile boolean dirty = false;
	private static long lastSaveMs = 0L;
	private static Path baseDir;

	private ConfigManager() {
	}

	public static Path baseDir() {
		if (baseDir == null) {
			baseDir = FabricLoader.getInstance().getConfigDir().resolve("nova");
		}
		return baseDir;
	}

	public static Path profilesDir() {
		return baseDir().resolve("profiles");
	}

	public static Path rootFile() {
		return baseDir().resolve("config.json");
	}

	public static String sanitize(String name) {
		if (name == null) {
			return "";
		}
		return name.trim().replaceAll("[^a-zA-Z0-9 _-]", "").replaceAll("\\s+", " ").trim();
	}

	public static Path profileFile(String name) {
		return profilesDir().resolve(sanitize(name) + ".json");
	}

	public static String getActiveProfile() {
		return activeProfile;
	}

	public static boolean isLoading() {
		return loading;
	}

	public static void init() {
		try {
			Files.createDirectories(profilesDir());
			if (Files.exists(rootFile())) {
				JsonElement el = JsonParser.parseString(Files.readString(rootFile()));
				if (el.isJsonObject()) {
					JsonObject root = el.getAsJsonObject();
					if (root.has("activeProfile")) {
						String p = sanitize(root.get("activeProfile").getAsString());
						if (!p.isEmpty()) {
							activeProfile = p;
						}
					}
					if (root.has("notificationsEnabled")) {
						notificationsEnabled = root.get("notificationsEnabled").getAsBoolean();
					}
					if (root.has("menuBlur")) {
						menuBlur = root.get("menuBlur").getAsBoolean();
					}
					if (root.has("spotifyFlyingLyrics")) {
						spotifyFlyingLyrics = root.get("spotifyFlyingLyrics").getAsBoolean();
					}
					if (root.has("lyricsDistance")) lyricsDistance = clampLyrics(root.get("lyricsDistance").getAsDouble(), 4.0, 16.0);
					if (root.has("lyricsSize")) lyricsSize = clampLyrics(root.get("lyricsSize").getAsDouble(), 0.6, 1.8);
					if (root.has("lyricsSpread")) lyricsSpread = clampLyrics(root.get("lyricsSpread").getAsDouble(), 0.6, 1.6);
					if (root.has("lyricsHeight")) lyricsHeight = clampLyrics(root.get("lyricsHeight").getAsDouble(), -1.5, 1.5);
					if (root.has("lyricsStyle")) lyricsStyle = pick(root.get("lyricsStyle").getAsString(), "STRAIGHT", "STRAIGHT", "CLOUDS", "DEEP3D");
					if (root.has("lyricsRise")) lyricsRise = clampLyrics(root.get("lyricsRise").getAsDouble(), 0.3, 2.0);
					if (root.has("lyricsSway")) lyricsSway = clampLyrics(root.get("lyricsSway").getAsDouble(), 0.0, 2.0);
					if (root.has("lyricsImpact")) lyricsImpact = root.get("lyricsImpact").getAsBoolean();
					if (root.has("lyricsBattleWords")) lyricsBattleWords = root.get("lyricsBattleWords").getAsBoolean();
					if (root.has("lyricsPerspective")) lyricsPerspective = root.get("lyricsPerspective").getAsBoolean();
					if (root.has("lyricsThroughWalls")) lyricsThroughWalls = root.get("lyricsThroughWalls").getAsBoolean();
					if (root.has("lyricsColorMode")) lyricsColorMode = pick(root.get("lyricsColorMode").getAsString(), "CHROMA", "CHROMA", "GRADIENT", "ALBUM", "SOLID");
					if (root.has("lyricsColor1")) lyricsColor1 = root.get("lyricsColor1").getAsInt() & 0xFFFFFF;
					if (root.has("lyricsColor2")) lyricsColor2 = root.get("lyricsColor2").getAsInt() & 0xFFFFFF;
					if (root.has("lyricsGlow")) lyricsGlow = root.get("lyricsGlow").getAsBoolean();
					if (root.has("lyricsDynamicGlow")) lyricsDynamicGlow = root.get("lyricsDynamicGlow").getAsBoolean();
					if (root.has("lyricsChromatic")) lyricsChromatic = root.get("lyricsChromatic").getAsBoolean();
					if (root.has("lyricsSparkles")) lyricsSparkles = root.get("lyricsSparkles").getAsBoolean();
					if (root.has("lyricsShowNext")) lyricsShowNext = root.get("lyricsShowNext").getAsBoolean();
					if (root.has("lyricsWorldBoard")) lyricsWorldBoard = root.get("lyricsWorldBoard").getAsBoolean();
					if (root.has("uiScale")) {
						float v = root.get("uiScale").getAsFloat();
						uiScale = Math.max(UI_SCALE_MIN, Math.min(UI_SCALE_MAX, v));
					}
					if (root.has("visualTheme")) {
						String vt = root.get("visualTheme").getAsString();
						if (vt != null && !vt.isEmpty()) {
							visualTheme = vt;
						}
					}
					if (root.has("customSky")) {
						customSky = root.get("customSky").getAsBoolean();
					}
					if (root.has("customHome")) {
						customHome = root.get("customHome").getAsBoolean();
					}
					if (root.has("customLoading")) {
						customLoading = root.get("customLoading").getAsBoolean();
					}
					if (root.has("skyTime")) {
						String st = root.get("skyTime").getAsString();
						if (st != null && !st.isEmpty()) {
							skyTime = st;
						}
					}
				}
			}
			boolean existed = Files.exists(profileFile(activeProfile));
			loadProfileInternal(activeProfile);
			if (!existed) {
				saveNow();
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not load config: {}", t.toString());
		}
	}

	public static void markDirty() {
		if (!loading) {
			dirty = true;
		}
	}

	public static void tick() {
		if (dirty && System.currentTimeMillis() - lastSaveMs >= 1200L) {
			saveNow();
		}
		dev.nova.client.world.SusChunkStore.tick();
	}

	public static void loadProfile(String name) {
		String clean = sanitize(name);
		if (clean.isEmpty() || !Files.exists(profileFile(clean))) {
			return;
		}
		activeProfile = clean;
		loadProfileInternal(clean);
		saveNow();
	}

	private static boolean hudSyncDirty = false;

	private static void loadProfileInternal(String name) {
		Path file = profileFile(name);
		loading = true;
		try {
			if (Files.exists(file)) {
				JsonElement el = JsonParser.parseString(Files.readString(file));
				if (el.isJsonObject()) {
					applyProfile(el.getAsJsonObject());
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not read profile {}: {}", name, t.toString());
		} finally {
			loading = false;
		}
		if (hudSyncDirty) {
			hudSyncDirty = false;
			dirty = true; // persist the auto-enabled HUD widgets on the next tick
		}
	}

	private static void applyProfile(JsonObject root) {
		if (root.has("theme")) {
			ThemeManager.set(root.get("theme").getAsString());
		}
		if (root.has("modules") && root.get("modules").isJsonObject()) {
			JsonObject mods = root.getAsJsonObject("modules");
			for (Module m : ModuleManager.getModules()) {
				if (mods.has(m.getName()) && mods.get(m.getName()).isJsonObject()) {
					JsonObject mo = mods.getAsJsonObject(m.getName());
					m.readConfig(mo);
					boolean enabled = mo.has("enabled") && mo.get("enabled").getAsBoolean();
					m.setEnabled(enabled);
				} else {
					m.setEnabled(false);
					m.resetSettings();
					m.setKeybind(-1);
				}
			}
		}
		if (root.has("hud") && root.get("hud").isJsonObject()) {
			HudManager.readConfig(root.getAsJsonObject("hud"));
		}
		// A module that is enabled in the saved profile must also show its HUD widget
		// (previously onEnable() skipped this while loading, so the widgets stayed off).
		syncHudWithEnabledModules();
	}

	private static void syncHudWithEnabledModules() {
		Module bh = ModuleManager.getByName("BaseHunter");
		Module sc = ModuleManager.getByName("Sus Chunks");
		Module donut = ModuleManager.getByName("DonutSMP Mode");
		if (bh != null && bh.isEnabled()) {
			enableHud("base_radar");
		}
		if (sc != null && sc.isEnabled()) {
			enableHud("sus_chunks");
		}
		if (donut != null && donut.isEnabled()) {
			enableHud("donut_region");
			enableHud("base_radar");
			enableHud("sus_chunks");
		}
	}

	private static void enableHud(String id) {
		dev.nova.client.hud.HudElement el = HudManager.getElement(id);
		if (el != null && !el.isEnabled()) {
			HudManager.setEnabled(id, true);
			hudSyncDirty = true;
		}
	}

	private static JsonObject buildProfile() {
		JsonObject root = new JsonObject();
		root.addProperty("theme", ThemeManager.get().name);
		JsonObject mods = new JsonObject();
		for (Module m : ModuleManager.getModules()) {
			JsonObject mo = new JsonObject();
			mo.addProperty("enabled", m.isEnabled());
			m.writeConfig(mo);
			mods.add(m.getName(), mo);
		}
		root.add("modules", mods);
		JsonObject hud = new JsonObject();
		HudManager.writeConfig(hud);
		root.add("hud", hud);
		return root;
	}

	private static JsonObject buildRoot() {
		JsonObject root = new JsonObject();
		root.addProperty("activeProfile", activeProfile);
		root.addProperty("notificationsEnabled", notificationsEnabled);
		root.addProperty("menuBlur", menuBlur);
		root.addProperty("spotifyFlyingLyrics", spotifyFlyingLyrics);
		root.addProperty("lyricsDistance", lyricsDistance);
		root.addProperty("lyricsSize", lyricsSize);
		root.addProperty("lyricsSpread", lyricsSpread);
		root.addProperty("lyricsHeight", lyricsHeight);
		root.addProperty("lyricsStyle", lyricsStyle);
		root.addProperty("lyricsRise", lyricsRise);
		root.addProperty("lyricsSway", lyricsSway);
		root.addProperty("lyricsImpact", lyricsImpact);
		root.addProperty("lyricsBattleWords", lyricsBattleWords);
		root.addProperty("lyricsPerspective", lyricsPerspective);
		root.addProperty("lyricsThroughWalls", lyricsThroughWalls);
		root.addProperty("lyricsColorMode", lyricsColorMode);
		root.addProperty("lyricsColor1", lyricsColor1 & 0xFFFFFF);
		root.addProperty("lyricsColor2", lyricsColor2 & 0xFFFFFF);
		root.addProperty("lyricsGlow", lyricsGlow);
		root.addProperty("lyricsDynamicGlow", lyricsDynamicGlow);
		root.addProperty("lyricsChromatic", lyricsChromatic);
		root.addProperty("lyricsSparkles", lyricsSparkles);
		root.addProperty("lyricsShowNext", lyricsShowNext);
		root.addProperty("lyricsWorldBoard", lyricsWorldBoard);
		root.addProperty("uiScale", uiScale);
		root.addProperty("visualTheme", visualTheme);
		root.addProperty("customSky", customSky);
		root.addProperty("customHome", customHome);
		root.addProperty("customLoading", customLoading);
		root.addProperty("skyTime", skyTime);
		return root;
	}

	private static void writeJson(Path file, JsonObject obj) {
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(obj), StandardCharsets.UTF_8);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not save {}: {}", file, t.toString());
		}
	}

	public static void saveNow() {
		writeJson(profileFile(activeProfile), buildProfile());
		writeJson(rootFile(), buildRoot());
		lastSaveMs = System.currentTimeMillis();
		dirty = false;
	}

	/** Shrani trenutno stanje kot nov profil in ga nastavi za aktivnega. */
	public static void saveAsProfile(String name) {
		String clean = sanitize(name);
		if (clean.isEmpty()) {
			return;
		}
		activeProfile = clean;
		saveNow();
	}

	public static boolean deleteProfile(String name) {
		String clean = sanitize(name);
		if (clean.isEmpty() || clean.equalsIgnoreCase(activeProfile)) {
			return false;
		}
		try {
			return Files.deleteIfExists(profileFile(clean));
		} catch (Throwable t) {
			return false;
		}
	}

	public static List<String> listProfiles() {
		TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		names.add("default");
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(profilesDir(), "*.json")) {
			for (Path p : stream) {
				String n = p.getFileName().toString();
				names.add(n.substring(0, n.length() - 5));
			}
		} catch (Throwable ignored) {
		}
		return new ArrayList<>(names);
	}

	public static void resetCurrent() {
		loading = true;
		try {
			ThemeManager.set(ThemeManager.THEMES.get(0).name);
			for (Module m : ModuleManager.getModules()) {
				m.setEnabled(false);
				m.resetSettings();
				m.setKeybind(-1);
			}
			HudManager.resetAll();
		} finally {
			loading = false;
		}
		saveNow();
	}
}
