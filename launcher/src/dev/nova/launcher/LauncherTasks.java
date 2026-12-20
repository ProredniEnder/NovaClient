package dev.nova.launcher;

import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Pomožne funkcije launcherja: poti, Modrinth seznam, nameščeni modi, zaganjanje Gradle ukazov. */
public final class LauncherTasks {
	public record CuratedMod(String slug, String id, String name, String version, String description) {
	}

	public record ModStatus(CuratedMod mod, boolean installed, String file) {
	}

	private static final String OFFICIAL_APP = "shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft";
	private static final String OFFICIAL_PFN = "Microsoft.4297127D64EC6_8wekyb3d8bbwe";
	private static final String OFFICIAL_APP_ID = "Minecraft";
	public static final String NOVA_PROFILE_KEY = "fabric-loader-26.2";
	private static Path cachedJarDir = null;
	private static Path cachedProject = null;

	private LauncherTasks() {
	}

	// ------------------------------------------------------------------ poti

	/** Folder that contains NovaLauncher.jar (launcher/ in dev, the portable package folder in dist). */
	public static Path launcherDir() {
		if (cachedJarDir == null) {
			Path dir = null;
			try {
				Path start = Paths.get(LauncherTasks.class.getProtectionDomain().getCodeSource().getLocation().toURI());
				dir = Files.isDirectory(start) ? start : start.getParent();
			} catch (Throwable ignored) {
			}
			if (dir == null) {
				dir = Paths.get("").toAbsolutePath();
			}
			cachedJarDir = dir.toAbsolutePath().normalize();
		}
		return cachedJarDir;
	}

	/** True when the launcher runs from the source tree's launcher/ folder (Gradle project available). */
	public static boolean isDevProject() {
		Path dir = launcherDir();
		return "launcher".equalsIgnoreCase(dir.getFileName() == null ? "" : dir.getFileName().toString())
			&& dir.getParent() != null
			&& Files.isRegularFile(dir.getParent().resolve("gradlew.bat"))
			&& Files.isRegularFile(dir.getParent().resolve("build.gradle"));
	}

	public static Path projectDir() {
		if (cachedProject != null) {
			return cachedProject;
		}
		if (isDevProject()) {
			cachedProject = launcherDir().getParent();
		} else {
			cachedProject = launcherDir();
		}
		return cachedProject;
	}

	public static Path mcDir() {
		String override = System.getProperty("nova.mcDir");
		if (override != null && !override.isBlank()) {
			return Paths.get(override);
		}
		String appData = System.getenv("APPDATA");
		if (appData != null && !appData.isBlank()) {
			return Paths.get(appData, ".minecraft");
		}
		return Paths.get(System.getProperty("user.home"), ".minecraft");
	}

	public static Path modsDir() {
		return mcDir().resolve("mods");
	}

	public static Path devModsDir() {
		return projectDir().resolve("run").resolve("mods");
	}

	public static Path configDir() {
		return isDevProject() ? projectDir().resolve("run").resolve("config").resolve("nova") : profileGameDir().resolve("config").resolve("nova");
	}

	public static Path screenshotsDir() {
		return isDevProject() ? projectDir().resolve("run").resolve("screenshots") : profileGameDir().resolve("screenshots");
	}

	/** Game directory of the Nova Fabric 26.2 profile (defaults to .minecraft\\installations\\fabric-loader-26.2). */
	public static Path profileGameDir() {
		Path def = mcDir().resolve("installations").resolve(NOVA_PROFILE_KEY);
		try {
			Path lp = mcDir().resolve("launcher_profiles.json");
			if (Files.isRegularFile(lp)) {
				Map<String, Object> root = MiniJson.parseObject(Files.readString(lp, StandardCharsets.UTF_8));
				Map<String, Object> profiles = MiniJson.obj(root.get("profiles"));
				if (profiles != null) {
					Map<String, Object> chosen = null;
					Object exact = profiles.get(NOVA_PROFILE_KEY);
					if (exact instanceof Map<?, ?>) {
						chosen = MiniJson.obj(exact);
					}
					if (chosen == null) {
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
							if (lvid.startsWith("fabric-loader-") && lvid.contains("-26.2")) {
								chosen = p;
								break;
							}
						}
					}
					if (chosen != null) {
						String gd = MiniJson.str(chosen, "gameDir", "");
						if (!gd.isBlank()) {
							return Paths.get(gd).toAbsolutePath().normalize();
						}
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return def;
	}

	/** Directories that receive Nova + curated mods: profile gameDir\\mods first, then .minecraft\\mods. */
	public static List<Path> modTargetDirs() {
		List<Path> out = new ArrayList<>();
		Path a = profileGameDir().resolve("mods").toAbsolutePath().normalize();
		Path b = modsDir().toAbsolutePath().normalize();
		out.add(a);
		if (!b.equals(a)) {
			out.add(b);
		}
		return out;
	}

	public static boolean officialProfileExists() {
		try {
			Path versions = mcDir().resolve("versions");
			if (Files.isDirectory(versions)) {
				try (DirectoryStream<Path> ds = Files.newDirectoryStream(versions, "fabric-loader-*-26.2")) {
					for (Path v : ds) {
						String id = v.getFileName().toString();
						if (Files.isRegularFile(v.resolve(id + ".json"))) {
							return true;
						}
					}
				}
			}
			Path lp = mcDir().resolve("launcher_profiles.json");
			if (Files.isRegularFile(lp)) {
				Map<String, Object> root = MiniJson.parseObject(Files.readString(lp, StandardCharsets.UTF_8));
				Map<String, Object> profiles = MiniJson.obj(root.get("profiles"));
				if (profiles != null) {
					for (Map.Entry<String, Object> e : profiles.entrySet()) {
						Map<String, Object> p = MiniJson.obj(e.getValue());
						if (p == null) {
							continue;
						}
						String lvid = MiniJson.str(p, "lastVersionId", "");
						if (lvid.startsWith("fabric-loader-") && lvid.contains("-26.2")) {
							return true;
						}
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	// ------------------------------------------------------------------ nastavitve launcherja

	public static Properties loadPrefs() {
		Properties p = new Properties();
		Path f = launcherDir().resolve("launcher.properties");
		if (Files.isRegularFile(f)) {
			try (InputStream in = Files.newInputStream(f)) {
				p.load(in);
			} catch (Throwable ignored) {
			}
		}
		return p;
	}

	public static void savePrefs(Properties p) {
		try {
			Path f = launcherDir().resolve("launcher.properties");
			Files.createDirectories(f.getParent());
			try (java.io.OutputStream out = Files.newOutputStream(f)) {
				p.store(out, "Nova Launcher settings");
			}
		} catch (Throwable ignored) {
		}
	}

	// ------------------------------------------------------------------ curated mods (branje iz projekta)

	@SuppressWarnings("unchecked")
	public static List<CuratedMod> curatedMods() {
		List<CuratedMod> out = new ArrayList<>();
		// 1) embedded copy first (portable friend package has no source tree)
		try (InputStream in = LauncherTasks.class.getResourceAsStream("/curated_mods.json")) {
			if (in != null) {
				parseCurated(new String(in.readAllBytes(), StandardCharsets.UTF_8), out);
			}
		} catch (Throwable ignored) {
		}
		// 2) project copy in dev mode
		if (out.isEmpty()) {
			Path f = projectDir().resolve("src/main/resources/assets/nova/curated_mods.json");
			if (Files.isRegularFile(f)) {
				try {
					parseCurated(Files.readString(f, StandardCharsets.UTF_8), out);
				} catch (Throwable ignored) {
				}
			}
		}
		if (!out.isEmpty()) {
			return out;
		}
		// 3) hardcoded fallback
		out.add(new CuratedMod("sodium", "sodium", "Sodium", "mc26.2-0.9.2-fabric", "Modern rendering engine - huge FPS boost."));
		out.add(new CuratedMod("lithium", "lithium", "Lithium", "mc26.2-0.25.3-fabric", "Optimizes game logic (ticks, physics, AI)."));
		out.add(new CuratedMod("ferrite-core", "ferritecore", "FerriteCore", "9.0.0-fabric", "Reduces memory usage and GC pauses."));
		out.add(new CuratedMod("immediatelyfast", "immediatelyfast", "ImmediatelyFast", "1.16.6+26.2-fabric", "Speeds up immediate-mode rendering."));
		out.add(new CuratedMod("entityculling", "entityculling", "EntityCulling", "1.12.3", "Skips rendering entities behind obstacles."));
		out.add(new CuratedMod("moreculling", "moreculling", "MoreCulling", "1.8.2", "Extra block culling. Requires Cloth Config."));
		out.add(new CuratedMod("cloth-config", "cloth-config", "Cloth Config", "26.2.171+fabric", "Library required by MoreCulling."));
		out.add(new CuratedMod("krypton", "krypton", "Krypton", "0.3.1", "Optimizes the networking stack."));
		out.add(new CuratedMod("badoptimizations", "badoptimizations", "BadOptimizations", "3.0.2", "Micro-optimizations for rendering."));
		return out;
	}

	private static void parseCurated(String json, List<CuratedMod> out) {
		Map<String, Object> root = MiniJson.parseObject(json);
		List<Object> mods = MiniJson.arr(root.get("mods"));
		if (mods == null) {
			return;
		}
		for (Object e : mods) {
			Map<String, Object> o = MiniJson.obj(e);
			if (o == null) {
				continue;
			}
			String slug = MiniJson.str(o, "slug", null);
			if (slug == null || slug.isBlank()) {
				continue;
			}
			String id = MiniJson.str(o, "id", slug);
			if (id == null || id.isBlank()) {
				id = slug;
			}
			String name = MiniJson.str(o, "name", slug);
			String version = MiniJson.str(o, "version", "");
			String desc = MiniJson.str(o, "description", "");
			out.add(new CuratedMod(slug, id, name, version, desc));
		}
	}

	// ------------------------------------------------------------------ nameščeni modi

	public static Map<String, String> scanInstalledModIds() {
		Map<String, String> out = new LinkedHashMap<>();
		for (Path dir : modTargetDirs()) {
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.jar")) {
				for (Path p : stream) {
					try (ZipFile zip = new ZipFile(p.toFile())) {
						ZipEntry e = zip.getEntry("fabric.mod.json");
						if (e == null) {
							continue;
						}
						String text;
						try (InputStream in = zip.getInputStream(e)) {
							text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
						}
						Matcher m = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(text);
						if (m.find()) {
							out.putIfAbsent(m.group(1), p.getFileName().toString());
						}
					} catch (Throwable ignored) {
					}
				}
			} catch (Throwable ignored) {
			}
		}
		return out;
	}

	public static List<ModStatus> modStatuses() {
		Map<String, String> installed = scanInstalledModIds();
		List<ModStatus> list = new ArrayList<>();
		for (CuratedMod m : curatedMods()) {
			String file = installed.get(m.id());
			list.add(new ModStatus(m, file != null, file == null ? "" : file));
		}
		return list;
	}

	public static String findModFile(String prefix) {
		for (Path dir : modTargetDirs()) {
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, prefix + "*.jar")) {
				for (Path p : stream) {
					return p.getFileName().toString();
				}
			} catch (Throwable ignored) {
			}
		}
		return null;
	}

	public static boolean clientJarInstalled() {
		return findModFile("nova-client-") != null;
	}

	// ------------------------------------------------------------------ zaganjanje

	/** Zažene gradlew.bat <args> v projectDir v ozadju; naLine se kliče za vsako vrstico izhoda. */
	public static void runGradle(String args, Consumer<String> onLine, IntConsumer onExit) {
		Thread t = new Thread(() -> {
			int code = -1;
			try {
				ProcessBuilder pb = new ProcessBuilder("cmd.exe", "/c", "gradlew.bat " + args + " --console=plain");
				pb.directory(projectDir().toFile());
				pb.redirectErrorStream(true);
				Process proc = pb.start();
				try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
					String line;
					while ((line = br.readLine()) != null) {
						if (onLine != null) {
							onLine.accept(line);
						}
					}
				}
				code = proc.waitFor();
			} catch (Throwable t1) {
				if (onLine != null) {
					onLine.accept("Error: " + t1.getMessage());
				}
			}
			if (onExit != null) {
				onExit.accept(code);
			}
		}, "Nova-Launcher-Task");
		t.setDaemon(true);
		t.start();
	}

	public static void openPath(Path p) {
		try {
			Files.createDirectories(p);
		} catch (Throwable ignored) {
		}
		try {
			new ProcessBuilder("explorer.exe", p.toAbsolutePath().toString()).start();
		} catch (Throwable t) {
			try {
				Desktop.getDesktop().open(p.toFile());
			} catch (Throwable ignored) {
			}
		}
	}

	public static void openFile(Path f) {
		try {
			new ProcessBuilder("notepad.exe", f.toAbsolutePath().toString()).start();
		} catch (Throwable ignored) {
		}
	}

	public static boolean openOfficialLauncher() {
		// 1) Classic / self-updating Minecraft Launcher (most reliable; works even when the MS Store
		//    package activation exits immediately, e.g. %LOCALAPPDATA%\Programs\Minecraft Launcher)
		String[] candidates = {
			System.getenv("LOCALAPPDATA") + "\\Programs\\Minecraft Launcher\\MinecraftLauncher.exe",
			"C:\\Program Files (x86)\\Minecraft Launcher\\MinecraftLauncher.exe",
			"C:\\Program Files\\Minecraft Launcher\\MinecraftLauncher.exe"
		};
		for (String c : candidates) {
			if (c != null && !c.startsWith("null") && Files.isRegularFile(Paths.get(c))) {
				try {
					new ProcessBuilder(c).start();
					return true;
				} catch (Throwable ignored) {
				}
			}
		}
		// 2) MS Store Minecraft Launcher: AUMID <PackageFamilyName>!<Application Id> (Id = "Minecraft")
		//    (the old "!App" id no longer exists and made explorer.exe fall back to opening Documents)
		try {
			new ProcessBuilder("explorer.exe", OFFICIAL_APP).start();
			return true;
		} catch (Throwable ignored) {
		}
		// 3) directly start the packaged launcher executable (e.g. WindowsApps\Microsoft.4297127D64EC6_*\Minecraft.exe)
		try {
			Path winApps = Paths.get("C:\\Program Files\\WindowsApps");
			if (Files.isDirectory(winApps)) {
				try (DirectoryStream<Path> ds = Files.newDirectoryStream(winApps, "Microsoft.4297127D64EC6_*")) {
					for (Path pkg : ds) {
						for (String exe : new String[]{"Minecraft.exe", "GameLaunchHelper.exe"}) {
							Path exePath = pkg.resolve(exe);
							if (Files.isRegularFile(exePath)) {
								try {
									new ProcessBuilder(exePath.toString()).start();
									return true;
								} catch (Throwable ignored) {
								}
							}
						}
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	public static void openUri(String uri) {
		try {
			Desktop.getDesktop().browse(new URI(uri));
		} catch (Throwable ignored) {
		}
	}

	/**
	 * Marks the given launcher profile as the most recently used one in launcher_profiles.json.
	 * Called before a cold start of the official launcher so its profile dropdown preselects this
	 * profile (profiles are sorted "ByLastPlayed"). Only call while the official launcher is closed.
	 */
	public static boolean touchProfileLastUsed(String profileName) {
		try {
			if (profileName == null || profileName.isBlank()) {
				return false;
			}
			Path f = mcDir().resolve("launcher_profiles.json");
			if (!Files.isRegularFile(f)) {
				return false;
			}
			String raw = Files.readString(f, StandardCharsets.UTF_8);
			Matcher m = Pattern.compile("(\"([^\"]+)\"\\s*:\\s*\\{)([^{}]*)(\\})").matcher(raw);
			StringBuilder sb = new StringBuilder();
			boolean changed = false;
			String now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString();
			while (m.find()) {
				String body = m.group(3);
				if (!body.contains("\"lastVersionId\"")) {
					m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
					continue;
				}
				String name = jsonField(body, "name");
				String key = m.group(2);
				if (profileName.equals(name) || profileName.equals(key)) {
					String newBody;
					if (body.contains("\"lastUsed\"")) {
						newBody = body.replaceAll("\"lastUsed\"\\s*:\\s*\"[^\"]*\"", "\"lastUsed\" : \"" + now + "\"");
					} else {
						newBody = body + ",\n      \"lastUsed\" : \"" + now + "\"";
					}
					m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + newBody + m.group(4)));
					changed = true;
				} else {
					m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
				}
			}
			m.appendTail(sb);
			if (changed) {
				Path tmp = f.resolveSibling("launcher_profiles.json.nova.tmp");
				Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
				Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
			return changed;
		} catch (Throwable t) {
			return false;
		}
	}

	// ------------------------------------------------------------------ versions / profiles

	public record GameVersion(String id, String label, String detail, String profile, String gameDir, boolean fabric, boolean supported) {
	}

	private static String jsonField(String obj, String key) {
		Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(obj);
		if (!m.find()) {
			return null;
		}
		return m.group(1).replace("\\\\", "\\").replace("\\\"", "\"").replace("\\/", "/");
	}

	private static String prettyVersion(String versionId) {
		if (versionId == null) {
			return "Minecraft";
		}
		Matcher fm = Pattern.compile("fabric-loader-([0-9][^\\-]*)-(.+)").matcher(versionId);
		if (fm.matches()) {
			return "Fabric " + fm.group(1) + " · Minecraft " + fm.group(2);
		}
		return versionId;
	}

	private static boolean isNovaReadyVersion(String versionId) {
		return versionId != null && versionId.startsWith("fabric-loader-") && versionId.contains("-26.2");
	}

	/** All launch profiles from launcher_profiles.json + other installed versions from .minecraft/versions. */
	public static List<GameVersion> listGameVersions() {
		List<GameVersion> out = new ArrayList<>();
		java.util.Set<String> usedVersions = new java.util.HashSet<>();
		Path mc = mcDir();
		// 1) profiles from the official launcher
		try {
			Path lp = mc.resolve("launcher_profiles.json");
			if (Files.isRegularFile(lp)) {
				String raw = Files.readString(lp, StandardCharsets.UTF_8);
				int pi = raw.indexOf("\"profiles\"");
				if (pi >= 0) {
					String body = raw.substring(pi);
					Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\\{([^{}]*)\\}").matcher(body);
					while (m.find()) {
						String key = m.group(1);
						String obj = m.group(2);
						if (key.equals("profiles") || !obj.contains("\"lastVersionId\"")) {
							continue;
						}
						String lvid = jsonField(obj, "lastVersionId");
						if (lvid == null) {
							continue;
						}
						String gameDir = jsonField(obj, "gameDir");
						String name = jsonField(obj, "name");
						if (name == null || name.isBlank()) {
							name = key;
						}
						// never list / launch non-Nova client profiles (e.g. Kuro)
						if ((key + " " + name + " " + (gameDir == null ? "" : gameDir)).toLowerCase(java.util.Locale.ROOT).contains("kuro")) {
							continue;
						}
						boolean fabric = lvid.startsWith("fabric-loader");
						boolean supported = isNovaReadyVersion(lvid);
						String label = prettyVersion(lvid);
						String detail = "profile: " + name + (supported ? "  ·  Nova ready" : (fabric ? "  ·  Nova needs Fabric 26.2" : "  ·  official profile"));
						out.add(new GameVersion("p:" + key, label, detail, name, gameDir, fabric, supported));
						usedVersions.add(lvid);
					}
				}
			}
		} catch (Throwable ignored) {
		}
		// 2) other installed versions
		List<GameVersion> extra = new ArrayList<>();
		Path versions = mc.resolve("versions");
		if (Files.isDirectory(versions)) {
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(versions)) {
				for (Path p : ds) {
					if (!Files.isDirectory(p)) {
						continue;
					}
					String vid = p.getFileName().toString();
					if (usedVersions.contains(vid)) {
						continue;
					}
					boolean fabric = vid.startsWith("fabric-loader");
					boolean supported = isNovaReadyVersion(vid);
					String label = prettyVersion(vid);
					String detail = supported ? "installed  ·  Nova ready" : (fabric ? "installed  ·  Nova needs Fabric 26.2" : "installed version  ·  vanilla");
					extra.add(new GameVersion("v:" + vid, label, detail, null, null, fabric, supported));
				}
			} catch (Throwable ignored) {
			}
		}
		extra.sort((a, b) -> {
			if (a.supported() != b.supported()) {
				return a.supported() ? -1 : 1;
			}
			String va = a.id().substring(2);
			String vb = b.id().substring(2);
			boolean sa = isSnapshotLike(va);
			boolean sb = isSnapshotLike(vb);
			if (sa != sb) {
				return sa ? 1 : -1;
			}
			return versionCompare(vb, va);
		});
		out.addAll(extra);
		// sort: supported first (profiles keep stable order), then other fabric, then rest
		out.sort((a, b) -> {
			if (a.supported() != b.supported()) {
				return a.supported() ? -1 : 1;
			}
			if (a.fabric() != b.fabric()) {
				return a.fabric() ? -1 : 1;
			}
			boolean ap = a.id().startsWith("p:");
			boolean bp = b.id().startsWith("p:");
			if (ap != bp) {
				return ap ? -1 : 1;
			}
			return 0;
		});
		if (out.size() > 40) {
			out = new ArrayList<>(out.subList(0, 40));
		}
		return out;
	}

	private static boolean isSnapshotLike(String id) {
		String s = id.toLowerCase();
		return s.contains("snapshot") || s.contains("-pre") || s.contains("-rc") || s.matches("^\\d+w\\d+[a-z]?$");
	}

	private static int versionCompare(String a, String b) {
		String[] pa = a.split("[^0-9]+");
		String[] pb = b.split("[^0-9]+");
		for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
			int x = i < pa.length && !pa[i].isEmpty() ? parseIntSafe(pa[i]) : 0;
			int y = i < pb.length && !pb[i].isEmpty() ? parseIntSafe(pb[i]) : 0;
			if (x != y) {
				return Integer.compare(x, y);
			}
		}
		return a.compareToIgnoreCase(b);
	}

	private static int parseIntSafe(String s) {
		try {
			return Integer.parseInt(s);
		} catch (Throwable t) {
			return 0;
		}
	}
}
