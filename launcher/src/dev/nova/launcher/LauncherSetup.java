package dev.nova.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Zero-dependency automatic setup for Nova Client: installs the Fabric Loader profile for
 * Minecraft 26.2, writes the interface choices (Nova / vanilla main menu, multiplayer and
 * singleplayer), copies the bundled Nova Client jar and Fabric API into the profile and, in
 * Optimized mode, downloads the 9 curated performance mods from Modrinth (with SHA-1
 * verification). Works both in the dev tree and in the portable friend package (no Gradle,
 * no JDK required).
 */
public final class LauncherSetup {
	public interface Progress {
		void accept(String message);
	}

	public record Result(String fabricVersion, String gameDir, int mods, int copied, int downloaded) {
	}

	/** Choices made in the Nova Setup Wizard (stored in launcher.properties). */
	public record Choices(String performanceMode, String mainMenu, String multiplayer, String singleplayer, boolean kangetsuLyrics) {
		/** True for both Optimized and Max Performance (installs performance mods + FPS Boost). */
		public boolean optimized() {
			return !"vanilla".equalsIgnoreCase(performanceMode);
		}

		/** Aggressive PvP preset: minimal graphics, 12 chunks, lightweight Distant Horizons. */
		public boolean maxPerformance() {
			return "max".equalsIgnoreCase(performanceMode);
		}

		public String performanceLabel() {
			if (maxPerformance()) {
				return "Max Performance (PvP)";
			}
			return optimized() ? "Optimized" : "Vanilla";
		}

		public boolean novaMainMenu() {
			return !"vanilla".equalsIgnoreCase(mainMenu);
		}

		public boolean novaMultiplayer() {
			return !"vanilla".equalsIgnoreCase(multiplayer);
		}

		public boolean novaSingleplayer() {
			return !"vanilla".equalsIgnoreCase(singleplayer);
		}
	}

	private static String normalizePerfMode(String raw) {
		if (raw == null) {
			return "optimized";
		}
		String v = raw.trim().toLowerCase(Locale.ROOT);
		if ("vanilla".equals(v)) {
			return "vanilla";
		}
		if ("max".equals(v) || "maxperf".equals(v) || "max-performance".equals(v) || "pvp".equals(v)) {
			return "max";
		}
		return "optimized";
	}

	public static Choices loadChoices() {
		Properties p = LauncherTasks.loadPrefs();
		String perf = normalizePerfMode(p.getProperty("performanceMode", "optimized"));
		boolean kangetsu = "true".equalsIgnoreCase(p.getProperty("kangetsuLyrics", "false").trim());
		return new Choices(perf, uiChoice(p.getProperty("uiMainMenu", "nova")),
			uiChoice(p.getProperty("uiMultiplayer", "nova")), uiChoice(p.getProperty("uiSingleplayer", "nova")), kangetsu);
	}

	private static String uiChoice(String raw) {
		return raw != null && "vanilla".equalsIgnoreCase(raw.trim()) ? "vanilla" : "nova";
	}

	public static void saveChoices(boolean optimized, boolean novaMainMenu, boolean novaMultiplayer, boolean novaSingleplayer) {
		Choices c = loadChoices();
		saveChoices(optimized ? "optimized" : "vanilla", novaMainMenu, novaMultiplayer, novaSingleplayer, c.kangetsuLyrics());
	}

	public static void saveChoices(boolean optimized, boolean novaMainMenu, boolean novaMultiplayer, boolean novaSingleplayer, boolean kangetsuLyrics) {
		saveChoices(optimized ? "optimized" : "vanilla", novaMainMenu, novaMultiplayer, novaSingleplayer, kangetsuLyrics);
	}

	public static void saveChoices(String performanceMode, boolean novaMainMenu, boolean novaMultiplayer, boolean novaSingleplayer, boolean kangetsuLyrics) {
		Properties p = LauncherTasks.loadPrefs();
		p.setProperty("performanceMode", normalizePerfMode(performanceMode));
		p.setProperty("uiMainMenu", novaMainMenu ? "nova" : "vanilla");
		p.setProperty("uiMultiplayer", novaMultiplayer ? "nova" : "vanilla");
		p.setProperty("uiSingleplayer", novaSingleplayer ? "nova" : "vanilla");
		p.setProperty("kangetsuLyrics", kangetsuLyrics ? "true" : "false");
		LauncherTasks.savePrefs(p);
	}

	/** Enables or disables the optional Kangetsu Lyrics (Spotify lyrics) mod without changing the other choices. */
	public static void setKangetsuLyrics(boolean include) {
		Choices c = loadChoices();
		saveChoices(c.performanceMode(), c.novaMainMenu(), c.novaMultiplayer(), c.novaSingleplayer(), include);
	}

	private static final String MC_VERSION = "26.2";
	private static final String FABRIC_API_VERSION = "0.161.2+26.2";
	private static final String FABRIC_META = "https://meta.fabricmc.net/v2";
	private static final String MODRINTH_API = "https://api.modrinth.com/v2";
	private static final String MOJANG_MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
	private static final String USER_AGENT = "NovaLauncher/0.1.0 (Minecraft 26.2 Fabric auto-setup)";

	// Optional third-party Spotify lyrics mod (Kangetsu Lyrics by Kangetsu, all rights reserved).
	// It is NOT bundled or reuploaded: the launcher downloads the official file directly from the
	// author's CurseForge page/CDN and verifies its SHA-1 hash before installing it.
	public static final String KANGETSU_ID = "kangetsulyrics";
	public static final String KANGETSU_NAME = "Kangetsu Lyrics";
	public static final String KANGETSU_SLUG = "kangetsu-lyrics";
	public static final String KANGETSU_VERSION = "1.3.0+26.2";
	public static final String KANGETSU_FILENAME = "kangetsulyrics-1.3.0+26.2.jar";
	public static final String KANGETSU_URL = "https://mediafilez.forgecdn.net/files/9319/385/kangetsulyrics-1.3.0%2B26.2.jar";
	public static final String KANGETSU_PAGE = "https://www.curseforge.com/minecraft/mc-mods/kangetsu-lyrics";
	public static final String KANGETSU_SHA1 = "3afd807067179217583026bdb80d2cb9427bb2e4";
	public static final long KANGETSU_SIZE = 565366L;

	private LauncherSetup() {
	}

	// ------------------------------------------------------------------ status helpers

	/** True when the Fabric 26.2 profile, interface choices or any required mod is missing. */
	public static boolean needsSetup() {
		try {
			Choices choices = loadChoices();
			if (!LauncherTasks.officialProfileExists()) {
				return true;
			}
			Path profileMods = LauncherTasks.profileGameDir().resolve("mods");
			Map<String, String> have = new LinkedHashMap<>();
			if (Files.isDirectory(profileMods)) {
				try (DirectoryStream<Path> ds = Files.newDirectoryStream(profileMods, "*.jar")) {
					for (Path p : ds) {
						String id = jarId(p);
						if (id != null) {
							have.putIfAbsent(id, p.getFileName().toString());
						}
					}
				}
			}
			if (!have.containsKey("fabric-api")) {
				return true;
			}
			if (!LauncherTasks.clientJarInstalled()) {
				return true;
			}
			if (!have.containsKey("nova") && !haveKeyStartingWith(have, "nova")) {
				return true;
			}
			Path uiFile = LauncherTasks.profileGameDir().resolve("config").resolve("nova").resolve("ui_choices.json");
			if (!Files.isRegularFile(uiFile)) {
				return true;
			}
			if (choices.optimized()) {
				for (LauncherTasks.CuratedMod m : LauncherTasks.curatedMods()) {
					if (!have.containsKey(m.id())) {
						return true;
					}
				}
			}
			if (choices.kangetsuLyrics() && !have.containsKey(KANGETSU_ID)) {
				return true;
			}
			return false;
		} catch (Throwable t) {
			return true;
		}
	}

	private static boolean haveKeyStartingWith(Map<String, String> map, String prefix) {
		for (String k : map.keySet()) {
			if (k != null && k.toLowerCase(Locale.ROOT).startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	private static String jarId(Path jar) {
		try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
			java.util.zip.ZipEntry e = zip.getEntry("fabric.mod.json");
			if (e == null) {
				return null;
			}
			try (InputStream in = zip.getInputStream(e)) {
				Map<String, Object> o = MiniJson.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
				String id = MiniJson.str(o, "id", "");
				return id.isBlank() ? null : id;
			}
		} catch (Throwable t) {
			return null;
		}
	}

	/** Detects a running Minecraft/Fabric game process (never overwrite jars while the game is open). */
	public static boolean isMinecraftRunning() {
		try {
			return ProcessHandle.allProcesses().anyMatch(ph -> {
				try {
					if (ph.pid() == ProcessHandle.current().pid()) {
						return false;
					}
					String cmd = ph.info().commandLine().orElse("");
					if (cmd.isEmpty()) {
						return false;
					}
					String low = cmd.toLowerCase(Locale.ROOT);
					if (!low.contains("java")) {
						return false;
					}
					if (cmd.contains("NovaLauncher") || low.contains("gradle-wrapper") || low.contains("gradle-daemon")) {
						return false;
					}
					return cmd.contains("net.fabricmc.loader.impl.launch.knot.KnotClient")
						|| cmd.contains("fabric.dli.env=client")
						|| cmd.contains("net.minecraft.client.main.Main");
				} catch (Throwable t) {
					return false;
				}
			});
		} catch (Throwable t) {
			return false;
		}
	}

	// ------------------------------------------------------------------ main entry

	public static Result installAll(Progress progress) throws Exception {
		if (isMinecraftRunning()) {
			throw new IOException("Minecraft is running - close the game before updating mods.");
		}
		Choices choices = loadChoices();
		boolean optimized = choices.optimized();
		Path mc = LauncherTasks.mcDir();
		Files.createDirectories(mc);
		log(progress, "Checking Fabric 26.2 profile...");
		String fabricId = ensureFabricProfile(progress);
		List<Path> targets = LauncherTasks.modTargetDirs();
		for (Path dir : targets) {
			Files.createDirectories(dir);
		}
		writeStarterProfileIfMissing(progress, optimized);
		applyPerformanceModeToProfile(choices);
		writeUiChoices(choices, progress);

		// 1) Nova Client jar: prefer the latest GitHub release when auto-update is enabled
		//    (SHA-256 verified), otherwise fall back to the bundled jar next to the launcher.
		boolean autoUpdate = !"false".equalsIgnoreCase(LauncherTasks.loadPrefs().getProperty("autoUpdate", "true").trim());
		boolean installedOnline = false;
		if (autoUpdate) {
			log(progress, "Checking GitHub for Nova Client updates...");
			try {
				LauncherUpdater.ReleaseInfo info = LauncherUpdater.fetchLatest(false);
				if (info != null) {
					if (info.novaJar() != null) {
						LauncherUpdater.UpdateOutcome out = LauncherUpdater.updateNovaJar(info, msg -> log(progress, msg));
						installedOnline = true;
						if (out.updated()) {
							log(progress, "Auto-updated Nova Client from GitHub release " + info.tag() + ".");
						} else {
							log(progress, "Nova Client is up to date (" + info.tag() + ").");
						}
					}
					try {
						if (LauncherUpdater.stageLauncherUpdate(info, msg -> log(progress, msg))) {
							log(progress, "Nova Launcher update staged - it will apply on next start.");
						}
					} catch (Throwable t) {
						String m = t.getMessage();
						log(progress, "Launcher update skipped: " + (m == null || m.isBlank() ? t.toString() : m));
					}
				}
			} catch (Throwable t) {
				String m = t.getMessage();
				log(progress, "Update check skipped (" + (m == null || m.isBlank() ? t.toString() : m) + ") - using bundled Nova jar.");
			}
		}
		if (!installedOnline) {
			Path novaSrc = findNovaJar();
			if (novaSrc == null) {
				throw new IOException("Nova client jar not found next to the launcher (nova-client-*.jar).");
			}
			log(progress, "Installing Nova Client jar...");
			installNovaJar(novaSrc, targets);
		}

		// 2) Collect files to download: Fabric API always, curated performance mods only in Optimized mode,
		//    and the optional Kangetsu Lyrics (Spotify lyrics) mod when selected in the Setup Wizard.
		List<FileTask> tasks = new ArrayList<>();
		Map<String, Object> fapiVersion = resolveFabricApi();
		tasks.add(fileTask("fabric-api", "Fabric API", "fabric-api", FABRIC_API_VERSION, fapiVersion));
		List<LauncherTasks.CuratedMod> curated = LauncherTasks.curatedMods();
		Set<String> curatedIds = new HashSet<>();
		for (LauncherTasks.CuratedMod m : curated) {
			curatedIds.add(m.id());
		}
		boolean kangetsu = choices.kangetsuLyrics();
		// Never downgrade a newer local Kangetsu Lyrics build (e.g. 3.0 beta) to the official CurseForge 1.3.0 file.
		Path newerKangetsu = kangetsu ? findNewerKangetsu(targets) : null;
		boolean downloadKangetsu = kangetsu && newerKangetsu == null;
		int totalSteps = 1 + (optimized ? curated.size() : 0) + (downloadKangetsu ? 1 : 0);
		int step = 1;
		log(progress, "Downloading Fabric API (" + step + "/" + totalSteps + ")...");
		if (optimized) {
			for (LauncherTasks.CuratedMod mod : curated) {
				step++;
				log(progress, "Downloading " + mod.name() + " (" + step + "/" + totalSteps + ")...");
				Map<String, Object> version = resolveCuratedVersion(mod);
				tasks.add(fileTask(mod.slug(), mod.name(), mod.id(), mod.version(), version));
			}
		} else {
			log(progress, "Vanilla mode: performance mods skipped...");
			int removedPerf = 0;
			for (Path dir : targets) {
				removedPerf += removePerformanceMods(dir, curatedIds);
			}
			if (removedPerf > 0) {
				log(progress, "Removed " + removedPerf + " performance mod file(s) (Vanilla mode).");
			}
		}
		if (kangetsu) {
			if (newerKangetsu != null) {
				String keepName = newerKangetsu.getFileName().toString();
				String keepVer = jarVersion(newerKangetsu);
				log(progress, "Keeping existing newer Kangetsu Lyrics " + keepVer + " (not downgrading to " + KANGETSU_VERSION + ").");
				for (Path dir : targets) {
					removeModById(dir, KANGETSU_ID, keepName);
					if (!dir.equals(newerKangetsu.getParent())) {
						copyVerified(newerKangetsu, dir.resolve(keepName), null);
					}
				}
			} else {
				step++;
				log(progress, "Downloading Kangetsu Lyrics (optional Spotify lyrics mod, " + step + "/" + totalSteps + ")...");
				tasks.add(kangetsuTask());
			}
		} else {
			int removedKangetsu = 0;
			for (Path dir : targets) {
				removedKangetsu += removeModById(dir, KANGETSU_ID, null);
			}
			if (removedKangetsu > 0) {
				log(progress, "Removed Kangetsu Lyrics (optional mod not selected).");
			}
		}

		// 3) Download/cache, verify and sync into every target mods folder
		Path cache = mc.resolve(".nova-cache");
		Files.createDirectories(cache);
		int copied = 0;
		int downloaded = 0;
		List<Map<String, Object>> oldManifests = new ArrayList<>();
		for (int i = 0; i < targets.size(); i++) {
			oldManifests.add(readManifest(targets.get(i)));
		}
		for (FileTask task : tasks) {
			Path cached = ensureCached(cache, task);
			if (Files.getLastModifiedTime(cached).toMillis() >= task.downloadedAt) {
				downloaded++;
			}
			for (int i = 0; i < targets.size(); i++) {
				Path dir = targets.get(i);
				Map<String, Object> oldManifest = oldManifests.get(i);
				Map<String, Object> oldEntry = MiniJson.obj(oldManifest.get(task.slug));
				String oldFile = oldEntry == null ? null : MiniJson.str(oldEntry, "filename", null);
				if (oldFile != null && !oldFile.equals(task.filename)) {
					try {
						Files.deleteIfExists(dir.resolve(oldFile));
					} catch (Throwable ignored) {
					}
				}
				if ("fabric-api".equals(task.slug)) {
					deleteOtherFabricApi(dir, task.filename);
				}
				if (KANGETSU_SLUG.equals(task.slug)) {
					removeModById(dir, KANGETSU_ID, task.filename);
				}
				if (copyVerified(cached, dir.resolve(task.filename), task.sha1)) {
					copied++;
				}
			}
		}
		// 4) Update manifests and drop entries that are no longer part of the selected set
		Map<String, FileTask> taskBySlug = new LinkedHashMap<>();
		for (FileTask t : tasks) {
			taskBySlug.put(t.slug, t);
		}
		for (int i = 0; i < targets.size(); i++) {
			Path dir = targets.get(i);
			Map<String, Object> manifest = new LinkedHashMap<>();
			for (Map.Entry<String, Object> e : oldManifests.get(i).entrySet()) {
				if (!taskBySlug.containsKey(e.getKey())) {
					Map<String, Object> old = MiniJson.obj(e.getValue());
					String fn = old == null ? null : MiniJson.str(old, "filename", null);
					if (fn != null) {
						try {
							Files.deleteIfExists(dir.resolve(fn));
						} catch (Throwable ignored) {
						}
					}
				}
			}
			for (FileTask t : tasks) {
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("filename", t.filename);
				entry.put("version", t.versionLabel);
				entry.put("name", t.name);
				entry.put("sha1", t.sha1);
				manifest.put(t.slug, entry);
			}
			Path mf = dir.resolve(".nova-manifest.json");
			Path tmp = dir.resolve(".nova-manifest.json.tmp");
			Files.writeString(tmp, MiniJson.stringify(manifest, 2), StandardCharsets.UTF_8);
			Files.move(tmp, mf, StandardCopyOption.REPLACE_EXISTING);
		}
		int perfCount = optimized ? curated.size() : 0;
		String optional = kangetsu ? ", optional Kangetsu Lyrics" : "";
		log(progress, "Fabric " + fabricId + " ready (" + (optimized ? perfCount + " performance mods" : "Vanilla mode, no performance mods") + optional + ").");
		return new Result(fabricId, LauncherTasks.profileGameDir().toString(), perfCount, copied, downloaded);
	}

	private static FileTask kangetsuTask() {
		return new FileTask(KANGETSU_SLUG, KANGETSU_NAME, KANGETSU_FILENAME, KANGETSU_VERSION,
			KANGETSU_URL, KANGETSU_SHA1, KANGETSU_SIZE, System.currentTimeMillis());
	}

	/** Finds an installed Kangetsu Lyrics jar newer than the official CurseForge build, if any. */
	private static Path findNewerKangetsu(List<Path> targets) {
		for (Path dir : targets) {
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.jar")) {
				for (Path p : ds) {
					if (!KANGETSU_ID.equals(jarId(p))) {
						continue;
					}
					String ver = jarVersion(p);
					if (!ver.isBlank() && compareVersions(ver, KANGETSU_VERSION) > 0) {
						return p;
					}
				}
			} catch (Throwable ignored) {
			}
		}
		return null;
	}

	private static String jarVersion(Path jar) {
		try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
			java.util.zip.ZipEntry e = zip.getEntry("fabric.mod.json");
			if (e == null) {
				return "";
			}
			try (InputStream in = zip.getInputStream(e)) {
				Map<String, Object> o = MiniJson.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
				return MiniJson.str(o, "version", "");
			}
		} catch (Throwable t) {
			return "";
		}
	}

	private static int compareVersions(String a, String b) {
		int[] pa = versionParts(a);
		int[] pb = versionParts(b);
		int n = Math.max(pa.length, pb.length);
		for (int i = 0; i < n; i++) {
			int va = i < pa.length ? pa[i] : 0;
			int vb = i < pb.length ? pb[i] : 0;
			if (va != vb) {
				return Integer.compare(va, vb);
			}
		}
		return 0;
	}

	private static int[] versionParts(String v) {
		if (v == null || v.isBlank()) {
			return new int[]{0};
		}
		String core = v.trim().split("[+\\-]", 2)[0];
		String[] parts = core.split("\\.");
		int[] out = new int[parts.length];
		for (int i = 0; i < parts.length; i++) {
			try {
				out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9].*$", ""));
			} catch (Throwable t) {
				out[i] = 0;
			}
		}
		return out;
	}

	private static int removePerformanceMods(Path dir, Set<String> curatedIds) {
		int removed = 0;
		if (!Files.isDirectory(dir)) {
			return 0;
		}
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.jar")) {
			for (Path p : ds) {
				String id = jarId(p);
				if (id != null && curatedIds.contains(id)) {
					try {
						if (Files.deleteIfExists(p)) {
							removed++;
						}
					} catch (Throwable ignored) {
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return removed;
	}

	/** Deletes jars with a matching fabric.mod.json id; keeps keepFilename when it is non-null. */
	private static int removeModById(Path dir, String modId, String keepFilename) {
		int removed = 0;
		if (!Files.isDirectory(dir)) {
			return 0;
		}
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.jar")) {
			for (Path p : ds) {
				if (keepFilename != null && p.getFileName().toString().equals(keepFilename)) {
					continue;
				}
				String id = jarId(p);
				if (modId.equals(id)) {
					try {
						if (Files.deleteIfExists(p)) {
							removed++;
						}
					} catch (Throwable ignored) {
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return removed;
	}

	private static void writeUiChoices(Choices choices, Progress progress) {
		try {
			Path f = LauncherTasks.profileGameDir().resolve("config").resolve("nova").resolve("ui_choices.json");
			Files.createDirectories(f.getParent());
			Map<String, Object> root = new LinkedHashMap<>();
			root.put("mainMenu", choices.novaMainMenu() ? "nova" : "vanilla");
			root.put("multiplayer", choices.novaMultiplayer() ? "nova" : "vanilla");
			root.put("singleplayer", choices.novaSingleplayer() ? "nova" : "vanilla");
			root.put("performance", normalizePerfMode(choices.performanceMode()));
			Path tmp = f.resolveSibling("ui_choices.json.tmp");
			Files.writeString(tmp, MiniJson.stringify(root, 2), StandardCharsets.UTF_8);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (Throwable t) {
			log(progress, "Could not write ui_choices.json: " + t.getMessage());
		}
	}

	/**
	 * Vanilla mode disables FPS Boost; Optimized enables it; Max Performance (PvP) enables it
	 * with aggressive settings and also applies minimal Minecraft graphics options and a
	 * lightweight Distant Horizons config (if DH is installed).
	 */
	static void applyPerformanceModeToProfile(Choices choices) {
		boolean optimized = choices.optimized();
		boolean max = choices.maxPerformance();
		try {
			Path gameDir = LauncherTasks.profileGameDir();
			Path cfg = gameDir.resolve("config").resolve("nova").resolve("profiles").resolve("default.json");
			if (Files.isRegularFile(cfg)) {
				Map<String, Object> root = MiniJson.parseObject(Files.readString(cfg, StandardCharsets.UTF_8));
				Map<String, Object> modules = MiniJson.obj(root.get("modules"));
				boolean changed = false;
				if (modules == null) {
					if (optimized) {
						modules = new LinkedHashMap<>();
						root.put("modules", modules);
						changed = true;
					}
				}
				if (modules != null) {
					Map<String, Object> fps = MiniJson.obj(modules.get("FPS Boost"));
					if (optimized) {
						if (fps == null) {
							fps = new LinkedHashMap<>();
							modules.put("FPS Boost", fps);
							changed = true;
						}
						if (!Boolean.TRUE.equals(fps.get("enabled"))) {
							fps.put("enabled", Boolean.TRUE);
							changed = true;
						}
						if (max) {
							fps.put("enabled", Boolean.TRUE);
							fps.put("Particles", Boolean.TRUE);
							fps.put("Clouds", Boolean.TRUE);
							fps.put("View Bobbing", Boolean.TRUE);
							fps.put("Entity Shadows", Boolean.TRUE);
							fps.put("Smooth Lighting", Boolean.TRUE);
							fps.put("Vignette", Boolean.TRUE);
							fps.put("Entity Distance", 50.0);
							fps.put("Clamp Render Distance", Boolean.TRUE);
							fps.put("Max Chunks", 12.0);
							if (!fps.containsKey("__keybind")) {
								fps.put("__keybind", -1L);
							}
							changed = true;
						}
					} else if (fps != null && !Boolean.FALSE.equals(fps.get("enabled"))) {
						fps.put("enabled", Boolean.FALSE);
						changed = true;
					}
				}
				if (changed) {
					Path tmp = cfg.resolveSibling("default.json.tmp");
					Files.writeString(tmp, MiniJson.stringify(root, 2), StandardCharsets.UTF_8);
					Files.move(tmp, cfg, StandardCopyOption.REPLACE_EXISTING);
				}
			}
			if (max) {
				applyMaxPerformanceOptions(gameDir);
				applyMaxPerformanceDistantHorizons(gameDir);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void applyMaxPerformanceOptions(Path gameDir) {
		Path opts = gameDir.resolve("options.txt");
		Map<String, String> want = new LinkedHashMap<>();
		want.put("renderDistance", "12");
		want.put("simulationDistance", "5");
		want.put("particles", "2");
		want.put("renderClouds", "\"false\"");
		want.put("entityShadows", "false");
		want.put("ao", "false");
		want.put("vignette", "false");
		want.put("bobView", "false");
		want.put("damageTiltStrength", "0.0");
		want.put("fovEffectScale", "0.0");
		want.put("screenEffectScale", "0.0");
		want.put("entityDistanceScaling", "0.5");
		want.put("biomeBlendRadius", "0");
		want.put("mipmapLevels", "0");
		want.put("hideLightningFlashes", "true");
		want.put("enableVsync", "false");
		want.put("chunkSectionFadeInTime", "0.0");
		try {
			List<String> lines = new ArrayList<>();
			if (Files.isRegularFile(opts)) {
				lines.addAll(Files.readAllLines(opts, StandardCharsets.UTF_8));
			}
			Set<String> seen = new HashSet<>();
			boolean changed = !Files.isRegularFile(opts);
			List<String> out = new ArrayList<>();
			for (String line : lines) {
				int idx = line.indexOf(':');
				String key = idx > 0 ? line.substring(0, idx) : "";
				if (idx > 0 && want.containsKey(key)) {
					String next = key + ":" + want.get(key);
					if (!line.equals(next)) {
						changed = true;
					}
					out.add(next);
					seen.add(key);
				} else {
					out.add(line);
				}
			}
			for (Map.Entry<String, String> e : want.entrySet()) {
				if (!seen.contains(e.getKey())) {
					out.add(e.getKey() + ":" + e.getValue());
					changed = true;
				}
			}
			if (changed) {
				Files.createDirectories(opts.getParent());
				Path tmp = opts.resolveSibling("options.txt.nova-tmp");
				Files.writeString(tmp, String.join("\n", out) + "\n", StandardCharsets.UTF_8);
				Files.move(tmp, opts, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void applyMaxPerformanceDistantHorizons(Path gameDir) {
		Map<String, String> want = new LinkedHashMap<>();
		want.put("enableRealTimeUpdates", "false");
		want.put("numberOfThreads", "4");
		want.put("threadRunTimeRatio", "\"0.5\"");
		want.put("threadPriority", "4");
		want.put("enableAntiAliasing", "false");
		want.put("enableSsao", "false");
		want.put("enableCaveCulling", "true");
		want.put("maxTexturedLodDetailLevel", "0");
		want.put("enableTexturedLods", "false");
		want.put("enableNoiseTexture", "false");
		want.put("enableBlockModels", "false");
		want.put("enableNonCollidingBlockModels", "false");
		want.put("enableCloudRendering", "false");
		want.put("enableBeaconRendering", "false");
		want.put("enableGenericRendering", "false");
		want.put("enableMultiLayerClouds", "false");
		want.put("maxHorizontalResolution", "\"CHUNK\"");
		want.put("ditherDhFade", "false");
		want.put("maxZoomQualityIncrease", "0");
		want.put("verticalQuality", "\"LOW\"");
		want.put("lodChunkRenderDistanceRadius", "128");
		want.put("horizontalQuality", "\"LOW\"");
		want.put("transparency", "\"DISABLED\"");
		want.put("lodBiomeBlending", "0");
		want.put("vanillaFadeMode", "\"NONE\"");
		want.put("increaseQualityWhenZoomedIn", "false");
		want.put("enableVanillaFog", "false");
		want.put("enableDhFog", "false");
		want.put("generatorPlan", "\"SURFACE_ONLY\"");
		want.put("surfaceRegenMaxDistancePercent", "\"0.0\"");
		List<Path> files = new ArrayList<>();
		Path profileDh = gameDir.resolve("config").resolve("DistantHorizons.toml");
		files.add(profileDh);
		try {
			Path mcDh = LauncherTasks.mcDir().resolve("config").resolve("DistantHorizons.toml");
			if (!mcDh.equals(profileDh)) {
				files.add(mcDh);
			}
		} catch (Throwable ignored) {
		}
		for (Path file : files) {
			if (!Files.isRegularFile(file)) {
				continue;
			}
			try {
				List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
				boolean changed = false;
				List<String> out = new ArrayList<>(lines.size());
				for (String line : lines) {
					String trimmed = line.trim();
					if (!trimmed.startsWith("#") && trimmed.contains("=")) {
						int eq = line.indexOf('=');
						String key = line.substring(0, eq).trim();
						if (want.containsKey(key)) {
							String next = line.substring(0, eq) + "= " + want.get(key);
							if (!line.equals(next)) {
								changed = true;
							}
							out.add(next);
							continue;
						}
					}
					out.add(line);
				}
				if (changed) {
					Path tmp = file.resolveSibling(file.getFileName() + ".nova-tmp");
					Files.writeString(tmp, String.join("\n", out) + "\n", StandardCharsets.UTF_8);
					Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
				}
			} catch (Throwable ignored) {
			}
		}
	}

	private static void log(Progress p, String msg) {

		if (p != null) {
			try {
				p.accept(msg);
			} catch (Throwable ignored) {
			}
		}
	}

	private record FileTask(String slug, String name, String filename, String versionLabel, String url, String sha1, long size, long downloadedAt) {
	}

	private static FileTask fileTask(String slug, String name, String fallbackSlug, String fallbackVersion, Map<String, Object> version) throws IOException {
		Map<String, Object> file = pickFile(version);
		String filename = MiniJson.str(file, "filename", null);
		String url = MiniJson.str(file, "url", null);
		if (filename == null || filename.isBlank() || url == null || url.isBlank()) {
			throw new IOException("Modrinth version has no downloadable file for " + name);
		}
		String sha1 = null;
		Map<String, Object> hashes = MiniJson.obj(file.get("hashes"));
		if (hashes != null) {
			sha1 = MiniJson.str(hashes, "sha1", null);
		}
		long size = 0;
		Object sz = file.get("size");
		if (sz instanceof Number n) {
			size = n.longValue();
		}
		String ver = MiniJson.str(version, "version_number", fallbackVersion == null ? "" : fallbackVersion);
		return new FileTask(slug, name, filename, ver, url, sha1, size, System.currentTimeMillis());
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> pickFile(Map<String, Object> version) throws IOException {
		List<Object> files = MiniJson.arr(version == null ? null : version.get("files"));
		if (files == null || files.isEmpty()) {
			throw new IOException("Modrinth version has no files");
		}
		Map<String, Object> first = null;
		for (Object o : files) {
			Map<String, Object> f = MiniJson.obj(o);
			if (f == null) {
				continue;
			}
			if (first == null) {
				first = f;
			}
			if (MiniJson.bool(f, "primary", false)) {
				return f;
			}
		}
		return first;
	}

	// ------------------------------------------------------------------ Fabric profile

	private static String ensureFabricProfile(Progress progress) throws Exception {
		Path mc = LauncherTasks.mcDir();
		Files.createDirectories(mc);
		Path lp = mc.resolve("launcher_profiles.json");
		Map<String, Object> root;
		if (Files.isRegularFile(lp)) {
			try {
				root = MiniJson.parseObject(Files.readString(lp, StandardCharsets.UTF_8));
			} catch (Throwable t) {
				Path backup = mc.resolve("launcher_profiles.json.nova-backup");
				try {
					Files.copy(lp, backup, StandardCopyOption.REPLACE_EXISTING);
				} catch (Throwable ignored) {
				}
				root = new LinkedHashMap<>();
			}
		} else {
			root = new LinkedHashMap<>();
		}
		Map<String, Object> profiles = MiniJson.obj(root.get("profiles"));
		if (profiles == null) {
			profiles = new LinkedHashMap<>();
			root.put("profiles", profiles);
		}
		if (MiniJson.obj(root.get("settings")) == null) {
			Map<String, Object> settings = new LinkedHashMap<>();
			settings.put("crashAssistance", true);
			settings.put("enableAdvanced", false);
			settings.put("enableAnalytics", true);
			settings.put("enableHistorical", false);
			settings.put("enableReleases", true);
			settings.put("enableSnapshots", false);
			settings.put("keepLauncherOpen", true);
			settings.put("profileSorting", "ByLastPlayed");
			settings.put("showGameLog", false);
			settings.put("showMenu", false);
			settings.put("soundOn", false);
			root.put("settings", settings);
		}
		if (!(root.get("version") instanceof Number)) {
			root.put("version", 6L);
		}

		String key = LauncherTasks.NOVA_PROFILE_KEY;
		Map<String, Object> profile = MiniJson.obj(profiles.get(key));
		boolean created = false;
		if (profile == null) {
			// maybe an existing Fabric 26.2 profile uses a different key (e.g. from Fabric installer)
			for (Map.Entry<String, Object> e : profiles.entrySet()) {
				Map<String, Object> p = MiniJson.obj(e.getValue());
				if (p == null) {
					continue;
				}
				String lvid = MiniJson.str(p, "lastVersionId", "");
				String name = MiniJson.str(p, "name", e.getKey());
				String gd = MiniJson.str(p, "gameDir", "");
				if ((e.getKey() + " " + name + " " + gd).toLowerCase(Locale.ROOT).contains("kuro")) {
					continue;
				}
				if (lvid.startsWith("fabric-loader-") && lvid.contains("-" + MC_VERSION)) {
					profile = p;
					break;
				}
			}
		}
		if (profile == null) {
			profile = new LinkedHashMap<>();
			profile.put("created", now());
			profile.put("lastUsed", now());
			profile.put("lastVersionId", "");
			profile.put("name", key);
			profile.put("type", "custom");
			profiles.put(key, profile);
			created = true;
		}
		Path defaultGameDir = mc.resolve("installations").resolve(key);
		String gd = MiniJson.str(profile, "gameDir", "");
		if (gd == null || gd.isBlank()) {
			profile.put("gameDir", defaultGameDir.toString());
		}
		if (MiniJson.str(profile, "name", "").isBlank()) {
			profile.put("name", key);
		}
		if (MiniJson.str(profile, "type", "").isBlank()) {
			profile.put("type", "custom");
		}

		// Decide which Fabric version to use: keep an already installed fabric-loader-*-26.2,
		// otherwise fetch the latest stable Fabric Loader for 26.2 from Fabric Meta.
		String lvid = MiniJson.str(profile, "lastVersionId", "");
		String chosen = null;
		if (lvid.matches("fabric-loader-.+-" + java.util.regex.Pattern.quote(MC_VERSION))) {
			Path vjson = mc.resolve("versions").resolve(lvid).resolve(lvid + ".json");
			if (Files.isRegularFile(vjson)) {
				chosen = lvid;
			}
		}
		if (chosen == null) {
			log(progress, "Installing Fabric Loader for Minecraft " + MC_VERSION + "…");
			String loaderVer = fetchLatestStableFabricLoader();
			String profileUrl = FABRIC_META + "/versions/loader/" + enc(MC_VERSION) + "/" + enc(loaderVer) + "/profile/json";
			String raw = httpGetString(profileUrl);
			Map<String, Object> fjson = MiniJson.parseObject(raw);
			String id = MiniJson.str(fjson, "id", "fabric-loader-" + loaderVer + "-" + MC_VERSION);
			Path vdir = mc.resolve("versions").resolve(id);
			Files.createDirectories(vdir);
			Path target = vdir.resolve(id + ".json");
			Path tmp = vdir.resolve(id + ".json.tmp");
			Files.writeString(tmp, MiniJson.stringify(fjson, 2), StandardCharsets.UTF_8);
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
			profile.put("lastVersionId", id);
			chosen = id;
		}
		// Make sure the base 26.2 version metadata exists so the official launcher can start the profile.
		ensureVanillaMetadata(mc);

		Path tmp = lp.resolveSibling("launcher_profiles.json.nova.tmp");
		Files.writeString(tmp, MiniJson.stringify(root, 2), StandardCharsets.UTF_8);
		Files.move(tmp, lp, StandardCopyOption.REPLACE_EXISTING);
		Path gdir = MiniJson.str(profile, "gameDir", defaultGameDir.toString()).isBlank()
			? defaultGameDir : Path.of(MiniJson.str(profile, "gameDir", defaultGameDir.toString()));
		Files.createDirectories(gdir.resolve("mods"));
		if (created) {
			log(progress, "Fabric 26.2 profile created (" + chosen + ").");
		}
		return chosen;
	}

	private static String fetchLatestStableFabricLoader() throws Exception {
		String url = FABRIC_META + "/versions/loader/" + enc(MC_VERSION);
		List<Object> list = MiniJson.arr(MiniJson.parse(httpGetString(url)));
		if (list == null || list.isEmpty()) {
			throw new IOException("Fabric Meta returned no loader for Minecraft " + MC_VERSION);
		}
		String first = null;
		for (Object o : list) {
			Map<String, Object> entry = MiniJson.obj(o);
			if (entry == null) {
				continue;
			}
			Map<String, Object> loader = MiniJson.obj(entry.get("loader"));
			if (loader == null) {
				continue;
			}
			String ver = MiniJson.str(loader, "version", null);
			if (ver == null || ver.isBlank()) {
				continue;
			}
			if (first == null) {
				first = ver;
			}
			if (MiniJson.bool(loader, "stable", false)) {
				return ver;
			}
		}
		if (first == null) {
			throw new IOException("No Fabric Loader version found for Minecraft " + MC_VERSION);
		}
		return first;
	}

	private static void ensureVanillaMetadata(Path mc) {
		try {
			Path vdir = mc.resolve("versions").resolve(MC_VERSION);
			Path target = vdir.resolve(MC_VERSION + ".json");
			if (Files.isRegularFile(target)) {
				return;
			}
			String manifest = httpGetString(MOJANG_MANIFEST);
			Map<String, Object> root = MiniJson.parseObject(manifest);
			List<Object> versions = MiniJson.arr(root.get("versions"));
			if (versions == null) {
				return;
			}
			String url = null;
			for (Object o : versions) {
				Map<String, Object> v = MiniJson.obj(o);
				if (v != null && MC_VERSION.equals(MiniJson.str(v, "id", ""))) {
					url = MiniJson.str(v, "url", null);
					break;
				}
			}
			if (url == null) {
				return;
			}
			String json = httpGetString(url);
			Files.createDirectories(vdir);
			Path tmp = vdir.resolve(MC_VERSION + ".json.tmp");
			Files.writeString(tmp, MiniJson.stringify(MiniJson.parseObject(json), 2), StandardCharsets.UTF_8);
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (Throwable ignored) {
			// the official launcher can still fetch the metadata itself
		}
	}

	private static String now() {
		return Instant.now().truncatedTo(ChronoUnit.MILLIS).toString();
	}

	/** Starter Nova profile for new installs: optimized enables FPS Boost + Sprint + Fullbright; vanilla only keeps UI/QoL modules. */
	private static void writeStarterProfileIfMissing(Progress progress, boolean optimized) {
		try {
			Path gd = LauncherTasks.profileGameDir();
			Path cfg = gd.resolve("config").resolve("nova").resolve("profiles").resolve("default.json");
			if (Files.exists(cfg)) {
				return;
			}
			Files.createDirectories(cfg.getParent());
			Map<String, Object> root = new LinkedHashMap<>();
			root.put("theme", "Ink");
			Map<String, Object> modules = new LinkedHashMap<>();
			String[] names = optimized
				? new String[]{"Sprint", "Fullbright", "FPS Boost", "Nova Sounds", "Nova Pause"}
				: new String[]{"Nova Sounds", "Nova Pause"};
			for (String name : names) {
				Map<String, Object> mo = new LinkedHashMap<>();
				mo.put("enabled", true);
				modules.put(name, mo);
			}
			root.put("modules", modules);
			Files.writeString(cfg, MiniJson.stringify(root, 2), StandardCharsets.UTF_8);
			log(progress, optimized ? "Performance preset created (FPS Boost + Sprint + Fullbright)." : "Starter profile created (Vanilla mode, no FPS Boost).");
		} catch (Throwable ignored) {
		}
	}
	// ------------------------------------------------------------------ mod resolution

	private static Map<String, Object> resolveFabricApi() throws Exception {
		String url = MODRINTH_API + "/project/fabric-api/version?game_versions=" + enc("[\"" + MC_VERSION + "\"]")
			+ "&loaders=" + enc("[\"fabric\"]");
		List<Object> versions = MiniJson.arr(MiniJson.parse(httpGetString(url)));
		if (versions == null || versions.isEmpty()) {
			throw new IOException("No Fabric API build for Minecraft " + MC_VERSION + " on Modrinth");
		}
		Map<String, Object> exact = null;
		Map<String, Object> release = null;
		for (Object o : versions) {
			Map<String, Object> v = MiniJson.obj(o);
			if (v == null) {
				continue;
			}
			String vn = MiniJson.str(v, "version_number", "");
			if (FABRIC_API_VERSION.equals(vn)) {
				exact = v;
				break;
			}
			if (release == null && "release".equals(MiniJson.str(v, "version_type", ""))) {
				release = v;
			}
		}
		Map<String, Object> pick = exact != null ? exact : (release != null ? release : MiniJson.obj(versions.get(0)));
		if (pick == null) {
			throw new IOException("Fabric API metadata is invalid");
		}
		return pick;
	}

	private static Map<String, Object> resolveCuratedVersion(LauncherTasks.CuratedMod mod) throws Exception {
		String url = MODRINTH_API + "/project/" + enc(mod.slug()) + "/version?game_versions=" + enc("[\"" + MC_VERSION + "\"]")
			+ "&loaders=" + enc("[\"fabric\"]");
		List<Object> versions = MiniJson.arr(MiniJson.parse(httpGetString(url)));
		if (versions == null || versions.isEmpty()) {
			throw new IOException("No " + MC_VERSION + " Fabric build on Modrinth for " + mod.name());
		}
		Map<String, Object> wanted = null;
		Map<String, Object> release = null;
		Map<String, Object> first = null;
		for (Object o : versions) {
			Map<String, Object> v = MiniJson.obj(o);
			if (v == null) {
				continue;
			}
			if (first == null) {
				first = v;
			}
			String vn = MiniJson.str(v, "version_number", "");
			if (mod.version() != null && !mod.version().isBlank() && mod.version().equals(vn)) {
				wanted = v;
				break;
			}
			if (release == null && "release".equals(MiniJson.str(v, "version_type", ""))) {
				release = v;
			}
		}
		Map<String, Object> pick = wanted != null ? wanted : (release != null ? release : first);
		if (pick == null) {
			throw new IOException("No downloadable version for " + mod.name());
		}
		return pick;
	}

	// ------------------------------------------------------------------ files / downloads

	static Path findNovaJar() {
		Path best = null;
		long bestTime = -1;
		List<Path> dirs = new ArrayList<>();
		dirs.add(LauncherTasks.launcherDir());
		if (LauncherTasks.isDevProject()) {
			dirs.add(LauncherTasks.projectDir().resolve("build").resolve("libs"));
		} else {
			Path parent = LauncherTasks.launcherDir().getParent();
			if (parent != null) {
				dirs.add(parent);
			}
		}
		for (Path dir : dirs) {
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "nova-client-*.jar")) {
				for (Path p : ds) {
					String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
					if (n.contains("-sources") || n.contains("-javadoc")) {
						continue;
					}
					long t = Files.getLastModifiedTime(p).toMillis();
					if (best == null || t > bestTime) {
						best = p;
						bestTime = t;
					}
				}
			} catch (Throwable ignored) {
			}
			if (best != null) {
				return best;
			}
		}
		return null;
	}

	static void installNovaJar(Path src, List<Path> targets) throws Exception {
		String filename = src.getFileName().toString();
		String srcSha = sha1(src);
		for (Path dir : targets) {
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "nova-client-*.jar")) {
				for (Path old : ds) {
					if (!old.getFileName().toString().equals(filename)) {
						try {
							Files.deleteIfExists(old);
						} catch (Throwable ignored) {
						}
					}
				}
			} catch (Throwable ignored) {
			}
			Path dst = dir.resolve(filename);
			boolean same = Files.isRegularFile(dst) && Files.size(dst) == Files.size(src) && srcSha.equals(sha1(dst));
			if (!same) {
				Path tmp = dir.resolve(filename + ".nova-tmp");
				Files.copy(src, tmp, StandardCopyOption.REPLACE_EXISTING);
				Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
			}
		}
	}

	private static void deleteOtherFabricApi(Path dir, String keepName) {
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "fabric-api-*.jar")) {
			for (Path p : ds) {
				if (!p.getFileName().toString().equals(keepName)) {
					try {
						Files.deleteIfExists(p);
					} catch (Throwable ignored) {
					}
				}
			}
		} catch (Throwable ignored) {
		}
	}

	private static Path ensureCached(Path cache, FileTask task) throws Exception {
		String safe = task.filename.replaceAll("[^A-Za-z0-9._+\\-]", "_");
		String prefix = (task.sha1 != null && !task.sha1.isBlank()) ? task.sha1.toLowerCase(Locale.ROOT) + "-" : "";
		Path cached = cache.resolve(prefix + safe);
		if (Files.isRegularFile(cached)) {
			if (task.sha1 == null || task.sha1.isBlank() || task.sha1.equalsIgnoreCase(sha1(cached))) {
				if (task.size <= 0 || Files.size(cached) == task.size || task.sha1 == null) {
					return cached;
				}
			}
			try {
				Files.deleteIfExists(cached);
			} catch (Throwable ignored) {
			}
		}
		Path part = cache.resolve(prefix + safe + ".part");
		downloadTo(task.url, part);
		if (task.sha1 != null && !task.sha1.isBlank()) {
			String actual = sha1(part);
			if (!actual.equalsIgnoreCase(task.sha1)) {
				Files.deleteIfExists(part);
				throw new IOException("SHA-1 mismatch for " + task.filename);
			}
		}
		Files.move(part, cached, StandardCopyOption.REPLACE_EXISTING);
		return cached;
	}

	private static boolean copyVerified(Path src, Path dst, String sha1) throws Exception {
		if (Files.isRegularFile(dst) && Files.size(dst) == Files.size(src)) {
			if (sha1 == null || sha1.isBlank() || sha1.equalsIgnoreCase(sha1(dst))) {
				return false;
			}
		}
		Path tmp = dst.resolveSibling(dst.getFileName() + ".nova-tmp");
		Files.copy(src, tmp, StandardCopyOption.REPLACE_EXISTING);
		Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
		return true;
	}

	private static Map<String, Object> readManifest(Path dir) {
		Path f = dir.resolve(".nova-manifest.json");
		if (!Files.isRegularFile(f)) {
			return new LinkedHashMap<>();
		}
		try {
			return MiniJson.parseObject(Files.readString(f, StandardCharsets.UTF_8));
		} catch (Throwable t) {
			return new LinkedHashMap<>();
		}
	}

	// ------------------------------------------------------------------ HTTP

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	private static String httpGetString(String url) throws Exception {
		HttpURLConnection c = open(url);
		try (InputStream in = c.getInputStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} finally {
			c.disconnect();
		}
	}

	private static HttpURLConnection open(String url) throws Exception {
		String current = url;
		for (int redirects = 0; redirects < 6; redirects++) {
			HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
			c.setConnectTimeout(15000);
			c.setReadTimeout(120000);
			c.setInstanceFollowRedirects(false);
			c.setRequestProperty("User-Agent", USER_AGENT);
			c.setRequestProperty("Accept", "application/json, application/octet-stream, */*");
			int code = c.getResponseCode();
			if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
				String loc = c.getHeaderField("Location");
				c.disconnect();
				if (loc == null || loc.isBlank()) {
					throw new IOException("HTTP " + code + " without redirect target");
				}
				current = URI.create(current).resolve(loc).toString();
				continue;
			}
			if (code != 200) {
				c.disconnect();
				throw new IOException("HTTP " + code + " for " + current);
			}
			return c;
		}
		throw new IOException("Too many redirects for " + url);
	}

	private static void downloadTo(String url, Path target) throws Exception {
		HttpURLConnection c = open(url);
		try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(target)) {
			byte[] buf = new byte[16384];
			int n;
			while ((n = in.read(buf)) >= 0) {
				out.write(buf, 0, n);
			}
		} catch (Exception e) {
			try {
				Files.deleteIfExists(target);
			} catch (Throwable ignored) {
			}
			throw e;
		} finally {
			c.disconnect();
		}
	}

	private static String sha1(Path f) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-1");
		try (InputStream in = Files.newInputStream(f)) {
			byte[] buf = new byte[16384];
			int n;
			while ((n = in.read(buf)) >= 0) {
				md.update(buf, 0, n);
			}
		}
		return HexFormat.of().formatHex(md.digest());
	}
}
