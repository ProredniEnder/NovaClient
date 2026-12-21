package dev.nova.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

/**
 * Nova Launcher auto-updater.
 *
 * Checks the latest GitHub release of ProredniEnder/NovaClient, downloads the raw
 * nova-client-*.jar and NovaLauncher.jar release assets and verifies their SHA-256 digest
 * (the "digest" field returned by the GitHub Releases API) before installing anything.
 *
 * - The Nova Client mod jar is installed into the Fabric 26.2 profile mods folder and
 *   .minecraft\mods (and replaces the bundled jar next to the launcher) when the game is
 *   not running.
 * - A newer Nova Launcher jar is staged as NovaLauncher.jar.new and swapped + relaunched
 *   automatically on the next launcher start (never while the JVM is executing it).
 * - When GitHub is unreachable or rate-limited the launcher simply keeps working offline
 *   with its bundled Nova jar.
 */
public final class LauncherUpdater {
	public record Asset(String name, String url, long size, String sha256) {
	}

	public record ReleaseInfo(String tag, String name, List<Asset> assets) {
		public Asset novaJar() {
			for (Asset a : assets) {
				String n = a.name() == null ? "" : a.name().toLowerCase(Locale.ROOT);
				if (n.startsWith("nova-client-") && n.endsWith(".jar")
					&& !n.contains("-sources") && !n.contains("-javadoc")) {
					return a;
				}
			}
			return null;
		}

		public Asset launcherJar() {
			for (Asset a : assets) {
				if (a.name() != null && a.name().equalsIgnoreCase("NovaLauncher.jar")) {
					return a;
				}
			}
			return null;
		}
	}

	public record UpdateOutcome(boolean updated, String tag) {
	}

	private static final String LATEST_RELEASE_URL = "https://api.github.com/repos/ProredniEnder/NovaClient/releases/latest";
	private static final String USER_AGENT = "NovaLauncher/0.1.0 (Minecraft 26.2 auto-updater)";
	private static final long CACHE_TTL_MS = 60_000L;

	private static volatile ReleaseInfo cachedInfo;
	private static volatile long cachedAt = 0L;

	private LauncherUpdater() {
	}

	// ------------------------------------------------------------------ GitHub release

	/** Fetches the latest release metadata (cached for 60 s unless {@code force} is set). */
	public static ReleaseInfo fetchLatest(boolean force) throws Exception {
		long now = System.currentTimeMillis();
		ReleaseInfo cached = cachedInfo;
		if (!force && cached != null && now - cachedAt < CACHE_TTL_MS) {
			return cached;
		}
		String json = httpGetString(cacheBusted(LATEST_RELEASE_URL), "application/vnd.github+json");
		Map<String, Object> root = MiniJson.parseObject(json);
		String tag = MiniJson.str(root, "tag_name", "");
		if (tag == null || tag.isBlank()) {
			throw new IOException("Latest GitHub release has no tag name");
		}
		String name = MiniJson.str(root, "name", tag);
		List<Asset> assets = new ArrayList<>();
		List<Object> arr = MiniJson.arr(root.get("assets"));
		if (arr != null) {
			for (Object o : arr) {
				Map<String, Object> a = MiniJson.obj(o);
				if (a == null) {
					continue;
				}
				String an = MiniJson.str(a, "name", "");
				String url = MiniJson.str(a, "browser_download_url", "");
				long size = 0L;
				Object sv = a.get("size");
				if (sv instanceof Number n) {
					size = n.longValue();
				}
				String digest = MiniJson.str(a, "digest", "");
				String sha = "";
				if (digest != null && digest.toLowerCase(Locale.ROOT).startsWith("sha256:")) {
					sha = digest.substring("sha256:".length()).trim().toLowerCase(Locale.ROOT);
				}
				assets.add(new Asset(an, url, size, sha));
			}
		}
		ReleaseInfo info = new ReleaseInfo(tag, name, List.copyOf(assets));
		cachedInfo = info;
		cachedAt = now;
		return info;
	}

	// ------------------------------------------------------------------ Nova Client jar

	/** True when every target mods folder (and the bundled jar in the launcher folder) has the latest jar. */
	public static boolean isNovaJarUpToDate(ReleaseInfo info) {
		Asset jar = info == null ? null : info.novaJar();
		if (jar == null || jar.sha256() == null || jar.sha256().isBlank()) {
			return true;
		}
		for (Path dir : LauncherTasks.modTargetDirs()) {
			if (findJarWithSha(dir, jar.sha256()) == null) {
				return false;
			}
		}
		if (!LauncherTasks.isDevProject()) {
			if (findJarWithSha(LauncherTasks.launcherDir(), jar.sha256()) == null) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Downloads (with SHA-256 verification) and installs the latest Nova Client jar into the
	 * Fabric 26.2 profile mods folder, .minecraft\mods and the launcher's bundled jar.
	 */
	public static UpdateOutcome updateNovaJar(ReleaseInfo info, Consumer<String> log) throws Exception {
		Asset jar = info == null ? null : info.novaJar();
		if (jar == null) {
			return new UpdateOutcome(false, info == null ? "" : info.tag());
		}
		if (jar.sha256() == null || !jar.sha256().matches("[0-9a-f]{64}")) {
			throw new IOException("Release " + info.tag() + " has no SHA-256 digest for " + jar.name());
		}
		if (isNovaJarUpToDate(info)) {
			return new UpdateOutcome(false, info.tag());
		}
		if (LauncherSetup.isMinecraftRunning()) {
			throw new IOException("Minecraft is running - close the game before updating mods.");
		}
		Path downloaded = ensureDownloaded(jar, log);
		List<Path> targets = LauncherTasks.modTargetDirs();
		for (Path dir : targets) {
			Files.createDirectories(dir);
		}
		if (!LauncherTasks.isDevProject()) {
			Path dir = LauncherTasks.launcherDir();
			if (findJarWithSha(dir, jar.sha256()) == null) {
				installBundledCopy(downloaded, dir, jar);
			}
		}
		LauncherSetup.installNovaJar(downloaded, targets);
		return new UpdateOutcome(true, info.tag());
	}

	private static void installBundledCopy(Path downloaded, Path dir, Asset asset) throws Exception {
		Files.createDirectories(dir);
		Path dst = dir.resolve(asset.name());
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "nova-client-*.jar")) {
			for (Path old : ds) {
				if (!old.getFileName().toString().equals(asset.name())) {
					try {
						Files.deleteIfExists(old);
					} catch (Throwable ignored) {
					}
				}
			}
		} catch (Throwable ignored) {
		}
		boolean same = Files.isRegularFile(dst) && Files.size(dst) == Files.size(downloaded)
			&& asset.sha256().equalsIgnoreCase(sha256(dst));
		if (!same) {
			Path tmp = dir.resolve(asset.name() + ".nova-tmp");
			Files.copy(downloaded, tmp, StandardCopyOption.REPLACE_EXISTING);
			Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static Path findJarWithSha(Path dir, String sha256) {
		if (dir == null || !Files.isDirectory(dir)) {
			return null;
		}
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "nova-client-*.jar")) {
			for (Path p : ds) {
				String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
				if (n.contains("-sources") || n.contains("-javadoc")) {
					continue;
				}
				try {
					if (sha256.equalsIgnoreCase(sha256(p))) {
						return p;
					}
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	// ------------------------------------------------------------------ Nova Launcher jar

	/**
	 * Downloads a newer NovaLauncher.jar (verified SHA-256) to NovaLauncher.jar.new.
	 * It is swapped in and the launcher is relaunched by {@link #applyPendingLauncherUpdate(boolean)}
	 * on the next start (a running jar cannot be overwritten on Windows).
	 *
	 * @return true when an update is staged and waiting for the next start
	 */
	public static boolean stageLauncherUpdate(ReleaseInfo info, Consumer<String> log) throws Exception {
		if (LauncherTasks.isDevProject()) {
			return false;
		}
		Asset asset = info == null ? null : info.launcherJar();
		if (asset == null || asset.sha256() == null || !asset.sha256().matches("[0-9a-f]{64}")) {
			return false;
		}
		Path dir = LauncherTasks.launcherDir();
		Path current = dir.resolve("NovaLauncher.jar");
		Path pending = dir.resolve("NovaLauncher.jar.new");
		if (!Files.isRegularFile(current)) {
			return false; // running from classes (dev/test), never stage there
		}
		if (asset.sha256().equalsIgnoreCase(sha256(current))) {
			try {
				Files.deleteIfExists(pending);
			} catch (Throwable ignored) {
			}
			return false;
		}
		if (Files.isRegularFile(pending) && asset.sha256().equalsIgnoreCase(sha256(pending))) {
			return true;
		}
		Path downloaded = ensureDownloaded(asset, log);
		Path tmp = dir.resolve("NovaLauncher.jar.new.tmp");
		Files.copy(downloaded, tmp, StandardCopyOption.REPLACE_EXISTING);
		String actual = sha256(tmp);
		if (!asset.sha256().equalsIgnoreCase(actual)) {
			try {
				Files.deleteIfExists(tmp);
			} catch (Throwable ignored) {
			}
			throw new IOException("SHA-256 mismatch for NovaLauncher.jar update");
		}
		Files.move(tmp, pending, StandardCopyOption.REPLACE_EXISTING);
		return true;
	}

	/**
	 * If NovaLauncher.jar.new is waiting from a previous update check, starts a tiny detached
	 * command script that waits for this JVM to exit, swaps the jar and starts the new launcher.
	 *
	 * @return true when a restart helper was started and the caller should exit
	 */
	public static boolean applyPendingLauncherUpdate(boolean setupMode) {
		if (LauncherTasks.isDevProject()) {
			return false;
		}
		Path dir = LauncherTasks.launcherDir();
		Path pending = dir.resolve("NovaLauncher.jar.new");
		Path jar = dir.resolve("NovaLauncher.jar");
		if (!Files.isRegularFile(pending) || !Files.isRegularFile(jar)) {
			return false;
		}
		try (ZipFile zip = new ZipFile(pending.toFile())) {
			if (zip.getEntry("dev/nova/launcher/NovaLauncher.class") == null) {
				Files.deleteIfExists(pending);
				return false;
			}
		} catch (Throwable t) {
			try {
				Files.deleteIfExists(pending);
			} catch (Throwable ignored) {
			}
			return false;
		}
		try {
			Path java = Paths.get(System.getProperty("java.home"), "bin", "javaw.exe");
			if (!Files.isRegularFile(java)) {
				java = Paths.get(System.getProperty("java.home"), "bin", "java.exe");
			}
			String qJar = jar.toAbsolutePath().toString();
			String qNew = pending.toAbsolutePath().toString();
			String qJava = java.toAbsolutePath().toString();
			String setup = setupMode ? " -Dnova.setup=true" : "";
			String script = "@echo off\r\n"
				+ "chcp 65001 >nul\r\n"
				+ "ping -n 3 127.0.0.1 >nul\r\n"
				+ "move /Y \"" + qNew + "\" \"" + qJar + "\" >nul\r\n"
				+ "if errorlevel 1 exit /b 1\r\n"
				+ "start \"\" \"" + qJava + "\" -Dfile.encoding=UTF-8" + setup + " -jar \"" + qJar + "\"\r\n"
				+ "(goto) 2>nul & del \"%~f0\" >nul 2>nul\r\n";
			Path scriptPath = dir.resolve("NovaUpdate.cmd");
			Files.writeString(scriptPath, script, StandardCharsets.UTF_8);
			ProcessBuilder pb = new ProcessBuilder("cmd.exe", "/c", "start", "", "/min", scriptPath.toAbsolutePath().toString());
			pb.directory(dir.toFile());
			pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
			pb.redirectError(ProcessBuilder.Redirect.DISCARD);
			pb.start();
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	// ------------------------------------------------------------------ downloads / hashes

	private static Path ensureDownloaded(Asset asset, Consumer<String> log) throws Exception {
		String sha = asset.sha256() == null ? "" : asset.sha256().trim().toLowerCase(Locale.ROOT);
		if (!sha.matches("[0-9a-f]{64}")) {
			throw new IOException("Release asset " + asset.name() + " has no SHA-256 digest");
		}
		if (asset.url() == null || asset.url().isBlank()) {
			throw new IOException("Release asset " + asset.name() + " has no download URL");
		}
		String safe = asset.name().replaceAll("[^A-Za-z0-9._+\\-]", "_");
		Path dir = LauncherTasks.mcDir().resolve(".nova-cache").resolve("updater").resolve(sha);
		Path cached = dir.resolve(safe);
		if (Files.isRegularFile(cached)) {
			boolean sizeOk = asset.size() <= 0 || Files.size(cached) == asset.size();
			if (sizeOk) {
				try {
					if (sha.equalsIgnoreCase(sha256(cached))) {
						return cached;
					}
				} catch (Throwable ignored) {
				}
			}
			try {
				Files.deleteIfExists(cached);
			} catch (Throwable ignored) {
			}
		}
		Files.createDirectories(dir);
		Path part = dir.resolve(safe + ".part");
		if (log != null) {
			log.accept("Downloading " + asset.name() + "...");
		}
		for (int attempt = 0; attempt < 2; attempt++) {
			downloadTo(cacheBusted(asset.url()), part, log);
			String actual = sha256(part);
			if (sha.equalsIgnoreCase(actual)) {
				Files.move(part, cached, StandardCopyOption.REPLACE_EXISTING);
				return cached;
			}
			try {
				Files.deleteIfExists(part);
			} catch (Throwable ignored) {
			}
		}
		throw new IOException("SHA-256 mismatch for " + asset.name());
	}

	public static String sha256(Path file) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		try (InputStream in = Files.newInputStream(file)) {
			byte[] buf = new byte[32768];
			int n;
			while ((n = in.read(buf)) >= 0) {
				md.update(buf, 0, n);
			}
		}
		return HexFormat.of().formatHex(md.digest());
	}

	private static String httpGetString(String url, String accept) throws Exception {
		HttpURLConnection c = open(url, accept, 6000, 20000);
		try (InputStream in = c.getInputStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} finally {
			c.disconnect();
		}
	}

	private static void downloadTo(String url, Path target, Consumer<String> log) throws Exception {
		HttpURLConnection c = open(url, "application/octet-stream", 8000, 120000);
		long total = c.getContentLengthLong();
		try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(target)) {
			byte[] buf = new byte[32768];
			long done = 0L;
			long nextLog = 4L * 1024 * 1024;
			int n;
			while ((n = in.read(buf)) >= 0) {
				out.write(buf, 0, n);
				done += n;
				if (log != null && total > 0 && done >= nextLog && done < total) {
					log.accept("Downloading update... " + (done * 100L / total) + "%");
					nextLog += 4L * 1024 * 1024;
				}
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

	/** Appends a unique query parameter so GitHub API/CDN caches never return stale release metadata. */
	private static String cacheBusted(String url) {
		return url + (url.contains("?") ? "&" : "?") + "nova_cb=" + System.currentTimeMillis();
	}

	private static HttpURLConnection open(String url, String accept, int connectTimeout, int readTimeout) throws Exception {
		String current = url;
		for (int redirects = 0; redirects < 8; redirects++) {
			HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
			c.setConnectTimeout(connectTimeout);
			c.setReadTimeout(readTimeout);
			c.setInstanceFollowRedirects(false);
			c.setUseCaches(false);
			c.setRequestProperty("User-Agent", USER_AGENT);
			c.setRequestProperty("Accept", accept);
			c.setRequestProperty("Cache-Control", "no-cache");
			c.setRequestProperty("Pragma", "no-cache");
			if (current.contains("api.github.com")) {
				c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
			}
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
				String msg = "HTTP " + code;
				if (code == 403 || code == 429) {
					msg += " (GitHub rate limit?)";
				}
				c.disconnect();
				throw new IOException(msg + " for " + current);
			}
			return c;
		}
		throw new IOException("Too many redirects for " + url);
	}

	/** Test hook used with -Dnova.test.update=1 (writes UPDATE_TEST lines to stdout). */
	public static void selfTest() {
		try {
			ReleaseInfo info = fetchLatest(true);
			Asset nova = info.novaJar();
			Asset launcher = info.launcherJar();
			System.out.println("UPDATE_TEST tag=" + info.tag()
				+ " nova=" + (nova == null ? "null" : nova.name() + " " + nova.sha256())
				+ " launcher=" + (launcher == null ? "null" : launcher.name() + " " + launcher.sha256()));
			UpdateOutcome out = updateNovaJar(info, s -> System.out.println("UPDATE_TEST log=" + s));
			System.out.println("UPDATE_TEST modUpdated=" + out.updated() + " currentAfter=" + isNovaJarUpToDate(info));
			UpdateOutcome out2 = updateNovaJar(info, s -> {
			});
			System.out.println("UPDATE_TEST secondRunUpdated=" + out2.updated());
			boolean staged = stageLauncherUpdate(info, s -> System.out.println("UPDATE_TEST log=" + s));
			Path pending = LauncherTasks.launcherDir().resolve("NovaLauncher.jar.new");
			System.out.println("UPDATE_TEST launcherStaged=" + staged + " pendingExists=" + Files.isRegularFile(pending)
				+ (Files.isRegularFile(pending) ? " pendingSha=" + sha256(pending) : ""));
		} catch (Throwable t) {
			t.printStackTrace();
			System.out.println("UPDATE_TEST error=" + t);
		}
	}
}
