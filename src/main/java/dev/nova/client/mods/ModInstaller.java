package dev.nova.client.mods;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nova.client.NovaClient;
import dev.nova.client.ui.NotificationManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Upravlja izbrane (curated) performance modove: prenasa jih z Modrintha
 * v mapo mods trenutnega game direktorija (v dev okolju run/mods).
 */
public final class ModInstaller {
	public record CuratedMod(String slug, String id, String name, String version, String description, List<String> requires) {
	}

	public static final class State {
		public volatile boolean downloading = false;
		public volatile String error = null;
	}

	/** One Modrinth search hit shown in the Mods -> Modrinth browser tab. */
	public record SearchResult(String projectId, String slug, String title, String description, String author, long downloads, String iconUrl) {
	}

	/** State of the Modrinth search browser (volatile fields read by the render thread). */
	public static final class BrowseState {
		public volatile boolean loading = false;
		public volatile String error = null;
		public volatile String query = "";
		public volatile List<SearchResult> results = List.of();
		public volatile int totalHits = 0;
		public volatile boolean hasMore = false;
		public volatile long updatedAt = 0L;
	}

	private record JarInfo(String id, String name, String version, Map<String, List<String>> depends,
						   Map<String, List<String>> breaks, List<String> provides, Map<String, String> nested) {
	}

	private static final class Candidate {
		final JsonObject version;
		final Path tmp;
		final String filename;
		final String url;
		final JarInfo info;

		Candidate(JsonObject version, Path tmp, String filename, String url, JarInfo info) {
			this.version = version;
			this.tmp = tmp;
			this.filename = filename;
			this.url = url;
			this.info = info;
		}
	}

	private record SearchPage(List<SearchResult> results, int totalHits) {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final BrowseState BROWSE = new BrowseState();
	private static final BrowseState SHADER_BROWSE = new BrowseState();
	/** Modrinth project id (and slug) -> Fabric mod id, so the browser knows what is installed. */
	private static final Map<String, String> PROJECT_MOD = new ConcurrentHashMap<>();
	/** Modrinth shader project id (and slug) -> installed .zip filename in shaderpacks/. */
	private static final Map<String, String> PROJECT_SHADER = new ConcurrentHashMap<>();
	private static final String IRIS_PROJECT_ID = "YL57xq9U";
	private static final String IRIS_SLUG = "iris";
	private static int searchToken = 0;
	private static int shaderSearchToken = 0;

	private static final String USER_AGENT = "NovaClient/0.1.0-alpha (Minecraft 26.2 Fabric mod manager)";
	private static final List<CuratedMod> CURATED = new ArrayList<>();
	private static final Map<String, State> STATES = new ConcurrentHashMap<>();
	private static final Map<String, String> INSTALLED = new ConcurrentHashMap<>();
	/** Full metadata (version, depends, breaks) of every jar currently in the mods folder. */
	private static final Map<String, JarInfo> INSTALLED_MODS = new ConcurrentHashMap<>();
	private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "Nova-ModInstaller");
		t.setDaemon(true);
		return t;
	});
	private static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(15))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.build();

	private static String mcVersion = "26.2";
	private static String loader = "fabric";
	private static boolean loaded = false;

	private ModInstaller() {
	}

	public static void init() {
		ensureLoaded();
		loadProjectMap();
		loadShaderMap();
		for (CuratedMod m : CURATED) {
			PROJECT_MOD.putIfAbsent(normKey(m.slug()), m.id());
		}
		try {
			refreshInstalled();
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Initial mod scan failed: {}", t.toString());
		}
	}

	private static synchronized void ensureLoaded() {
		if (loaded) {
			return;
		}
		try (InputStream in = ModInstaller.class.getResourceAsStream("/assets/nova/curated_mods.json")) {
			if (in != null) {
				JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				if (root.has("minecraft")) {
					mcVersion = root.get("minecraft").getAsString();
				}
				if (root.has("loader")) {
					loader = root.get("loader").getAsString();
				}
				for (JsonElement e : root.getAsJsonArray("mods")) {
					JsonObject o = e.getAsJsonObject();
					List<String> req = new ArrayList<>();
					if (o.has("requires")) {
						for (JsonElement r : o.getAsJsonArray("requires")) {
							req.add(r.getAsString());
						}
					}
					String slug = o.get("slug").getAsString();
					String modId = o.has("id") && !o.get("id").getAsString().isBlank() ? o.get("id").getAsString() : slug;
					CURATED.add(new CuratedMod(
						slug,
						modId,
						o.get("name").getAsString(),
						o.has("version") ? o.get("version").getAsString() : "",
						o.has("description") ? o.get("description").getAsString() : "",
						List.copyOf(req)));
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] Could not read curated_mods.json: {}", t.toString());
		}
		loaded = true;
	}

	public static List<CuratedMod> getCurated() {
		ensureLoaded();
		return List.copyOf(CURATED);
	}

	public static String getMcVersion() {
		ensureLoaded();
		return mcVersion;
	}

	public static CuratedMod bySlug(String slug) {
		ensureLoaded();
		for (CuratedMod m : CURATED) {
			if (m.slug().equals(slug)) {
				return m;
			}
		}
		return null;
	}

	public static Path modsDir() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("mods");
	}

	public static Path shaderpacksDir() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("shaderpacks");
	}

	private static State state(String slug) {
		return STATES.computeIfAbsent(slug, k -> new State());
	}

	public static boolean isDownloading(String slug) {
		State st = STATES.get(slug);
		return st != null && st.downloading;
	}

	public static String getError(String slug) {
		State st = STATES.get(slug);
		return st == null ? null : st.error;
	}

	public static void clearErrors() {
		for (State st : STATES.values()) {
			if (!st.downloading) {
				st.error = null;
			}
		}
	}

	/** Skenira mods mapo in prebere fabric.mod.json vsakega jara (id, verzija, depends, breaks). */
	public static void refreshInstalled() {
		Path dir = modsDir();
		Map<String, String> found = new ConcurrentHashMap<>();
		Map<String, JarInfo> foundInfo = new ConcurrentHashMap<>();
		if (Files.isDirectory(dir)) {
			try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.jar")) {
				for (Path p : stream) {
					try {
						JarInfo info = readJarInfo(p);
						if (info != null) {
							found.put(info.id(), p.getFileName().toString());
							foundInfo.put(info.id(), info);
						}
					} catch (Throwable ignored) {
					}
				}
			} catch (Throwable t) {
				NovaClient.LOGGER.warn("[Nova] Mod scan failed: {}", t.toString());
			}
		}
		INSTALLED.clear();
		INSTALLED.putAll(found);
		INSTALLED_MODS.clear();
		INSTALLED_MODS.putAll(foundInfo);
	}

	public static boolean isInstalled(String slug) {
		ensureLoaded();
		CuratedMod mod = bySlug(slug);
		return mod != null && INSTALLED.containsKey(mod.id());
	}

	public static String getInstalledFile(String slug) {
		CuratedMod mod = bySlug(slug);
		return mod == null ? null : INSTALLED.get(mod.id());
	}

	public static int installedCount() {
		int count = 0;
		for (CuratedMod m : getCurated()) {
			if (INSTALLED.containsKey(m.id())) {
				count++;
			}
		}
		return count;
	}

	// ------------------------------------------------------------------ install

	public static void install(String slug) {
		CuratedMod mod = bySlug(slug);
		if (mod == null) {
			return;
		}
		State st = state(slug);
		synchronized (st) {
			if (st.downloading) {
				return;
			}
			st.downloading = true;
			st.error = null;
		}
		EXECUTOR.submit(() -> {
			try {
				Set<String> done = new HashSet<>();
				for (String depSlug : mod.requires()) {
					CuratedMod dep = bySlug(depSlug);
					if (dep != null && done.add(depSlug)) {
						installDependency(dep);
					}
				}
				installOneSync(mod);
				refreshInstalled();
				NotificationManager.toast("Mods", mod.name() + " installed — restart Minecraft to load it.", NotificationManager.Type.SUCCESS);
			} catch (Throwable t) {
				st.error = shortError(t);
				NovaClient.LOGGER.warn("[Nova] Failed to install {}: {}", slug, t.toString());
				NotificationManager.warn("Mods", "Failed to install " + mod.name() + ": " + st.error);
			} finally {
				st.downloading = false;
			}
		});
	}

	private static void installDependency(CuratedMod dep) throws Exception {
		State ds = state(dep.slug());
		synchronized (ds) {
			if (ds.downloading) {
				return;
			}
			ds.downloading = true;
			ds.error = null;
		}
		try {
			installOneSync(dep);
		} catch (Throwable t) {
			ds.error = shortError(t);
			throw t;
		} finally {
			ds.downloading = false;
		}
	}

	public static void installAll() {
		ensureLoaded();
		EXECUTOR.submit(() -> {
			int ok = 0;
			int failed = 0;
			try {
				refreshInstalled();
				for (CuratedMod mod : getCurated()) {
					if (INSTALLED.containsKey(mod.id())) {
						continue;
					}
					State st = state(mod.slug());
					if (st.downloading) {
						continue;
					}
					st.downloading = true;
					st.error = null;
					try {
						installOneSync(mod);
						refreshInstalled();
						ok++;
					} catch (Throwable t) {
						st.error = shortError(t);
						failed++;
						NovaClient.LOGGER.warn("[Nova] Failed to install {}: {}", mod.slug(), t.toString());
					} finally {
						st.downloading = false;
					}
				}
				if (ok > 0) {
					NotificationManager.toast("Mods", "Installed " + ok + " mod(s)" + (failed > 0 ? ", " + failed + " failed" : "") + " — restart Minecraft to load them.", failed > 0 ? NotificationManager.Type.WARN : NotificationManager.Type.SUCCESS);
				} else if (failed > 0) {
					NotificationManager.warn("Mods", failed + " mod(s) failed to install. Check your connection.");
				} else {
					NotificationManager.toast("Mods", "All curated mods are already installed.", NotificationManager.Type.INFO);
				}
			} catch (Throwable t) {
				NovaClient.LOGGER.warn("[Nova] installAll failed: {}", t.toString());
				NotificationManager.warn("Mods", "Install failed: " + shortError(t));
			}
		});
	}

	private static void installOneSync(CuratedMod mod) throws Exception {
		refreshInstalled();
		if (INSTALLED.containsKey(mod.id())) {
			return;
		}
		Path dir = modsDir();
		Files.createDirectories(dir);
		JsonObject version = resolveVersion(mod);
		JsonObject file = pickFile(version);
		String filename = file.get("filename").getAsString();
		String url = file.get("url").getAsString();
		String sha1 = null;
		if (file.has("hashes") && file.getAsJsonObject("hashes").has("sha1")) {
			sha1 = file.getAsJsonObject("hashes").get("sha1").getAsString();
		}
		Path target = dir.resolve(filename);
		Path tmp = dir.resolve(filename + ".part");
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
			.timeout(Duration.ofSeconds(180))
			.header("User-Agent", USER_AGENT)
			.GET()
			.build();
		HttpResponse<Path> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofFile(tmp));
		if (resp.statusCode() != 200) {
			Files.deleteIfExists(tmp);
			throw new IOException("download HTTP " + resp.statusCode());
		}
		if (sha1 != null) {
			String actual = sha1(tmp);
			if (!actual.equalsIgnoreCase(sha1)) {
				Files.deleteIfExists(tmp);
				throw new IOException("SHA-1 mismatch");
			}
		}
		refreshInstalled();
		String old = INSTALLED.get(mod.id());
		if (old != null && !old.equals(filename)) {
			try {
				Files.deleteIfExists(dir.resolve(old));
			} catch (Throwable ignored) {
			}
		}
		try {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			Files.deleteIfExists(tmp);
			throw e;
		}
	}

	public static void remove(String slug) {
		ensureLoaded();
		refreshInstalled();
		CuratedMod mod = bySlug(slug);
		if (mod == null) {
			return;
		}
		String file = INSTALLED.get(mod.id());
		if (file == null) {
			return;
		}
		State st = state(slug);
		if (st.downloading) {
			return;
		}
		try {
			Files.deleteIfExists(modsDir().resolve(file));
			st.error = null;
			refreshInstalled();
			NotificationManager.toast("Mods", mod.name() + " removed — restart Minecraft.", NotificationManager.Type.INFO);
		} catch (Throwable t) {
			st.error = "Could not delete " + file + " (file in use?)";
			NotificationManager.warn("Mods", st.error);
		}
	}

	// ------------------------------------------------------------------ modrinth browser

	public static BrowseState browse() {
		ensureLoaded();
		return BROWSE;
	}

	/** Searches Modrinth for Fabric mods compatible with the current Minecraft version. */
	public static void searchModrinth(String query, boolean append) {
		ensureLoaded();
		final String q = query == null ? "" : query.trim();
		final int token;
		final int offset;
		synchronized (BROWSE) {
			token = ++searchToken;
			offset = append ? BROWSE.results.size() : 0;
			BROWSE.loading = true;
			BROWSE.error = null;
			if (!append) {
				BROWSE.query = q;
				BROWSE.results = List.of();
				BROWSE.totalHits = 0;
				BROWSE.hasMore = false;
			}
		}
		EXECUTOR.submit(() -> {
			try {
				SearchPage page = fetchSearch(q, offset, 12, false);
				synchronized (BROWSE) {
					if (token != searchToken) {
						return;
					}
					List<SearchResult> merged = new ArrayList<>();
					if (append) {
						merged.addAll(BROWSE.results);
					}
					Set<String> seen = new HashSet<>();
					for (SearchResult r : merged) {
						seen.add(r.projectId());
					}
					for (SearchResult r : page.results()) {
						if (seen.add(r.projectId())) {
							merged.add(r);
						}
					}
					BROWSE.results = List.copyOf(merged);
					BROWSE.totalHits = page.totalHits();
					BROWSE.hasMore = !page.results().isEmpty() && merged.size() < page.totalHits();
					BROWSE.loading = false;
					BROWSE.query = q;
					BROWSE.updatedAt = System.currentTimeMillis();
				}
			} catch (Throwable t) {
				synchronized (BROWSE) {
					if (token != searchToken) {
						return;
					}
					BROWSE.error = shortError(t);
					BROWSE.loading = false;
					BROWSE.updatedAt = System.currentTimeMillis();
				}
				NovaClient.LOGGER.warn("[Nova] Modrinth search failed: {}", t.toString());
			}
		});
	}

	private static SearchPage fetchSearch(String query, int offset, int limit, boolean shader) throws Exception {
		String facets = shader
			? "[[\"project_type:shader\"],[\"versions:" + mcVersion + "\"]]"
			: "[[\"project_type:mod\"],[\"categories:" + loader + "\"],[\"versions:" + mcVersion + "\"],[\"client_side:required\",\"client_side:optional\"]]";
		String index = query.isEmpty() ? "downloads" : "relevance";
		String url = "https://api.modrinth.com/v2/search?query=" + enc(query)
			+ "&facets=" + enc(facets)
			+ "&index=" + index
			+ "&limit=" + limit
			+ "&offset=" + offset;
		JsonObject root = getJsonObject(url);
		int total = root.has("total_hits") ? root.get("total_hits").getAsInt() : 0;
		List<SearchResult> out = new ArrayList<>();
		if (root.has("hits") && root.get("hits").isJsonArray()) {
			for (JsonElement e : root.getAsJsonArray("hits")) {
				if (!e.isJsonObject()) {
					continue;
				}
				JsonObject h = e.getAsJsonObject();
				String projectId = str(h, "project_id", "");
				String slug = str(h, "slug", projectId);
				String title = str(h, "title", slug);
				String desc = str(h, "description", "");
				String author = str(h, "author", "");
				long downloads = 0L;
				try {
					if (h.has("downloads")) {
						downloads = h.get("downloads").getAsLong();
					}
				} catch (Throwable ignored) {
				}
				String icon = h.has("icon_url") && !h.get("icon_url").isJsonNull() ? h.get("icon_url").getAsString() : "";
				if (!projectId.isEmpty()) {
					out.add(new SearchResult(projectId, slug, title, desc, author, downloads, icon));
				}
			}
		}
		return new SearchPage(out, total);
	}

	// ------------------------------------------------------------------ modrinth shaderpacks

	public static BrowseState shaderBrowse() {
		ensureLoaded();
		return SHADER_BROWSE;
	}

	/** Searches Modrinth for shader packs compatible with the current Minecraft version. */
	public static void searchShaders(String query, boolean append) {
		ensureLoaded();
		final String q = query == null ? "" : query.trim();
		final int token;
		final int offset;
		synchronized (SHADER_BROWSE) {
			token = ++shaderSearchToken;
			offset = append ? SHADER_BROWSE.results.size() : 0;
			SHADER_BROWSE.loading = true;
			SHADER_BROWSE.error = null;
			if (!append) {
				SHADER_BROWSE.query = q;
				SHADER_BROWSE.results = List.of();
				SHADER_BROWSE.totalHits = 0;
				SHADER_BROWSE.hasMore = false;
			}
		}
		EXECUTOR.submit(() -> {
			try {
				SearchPage page = fetchSearch(q, offset, 12, true);
				synchronized (SHADER_BROWSE) {
					if (token != shaderSearchToken) {
						return;
					}
					List<SearchResult> merged = new ArrayList<>();
					if (append) {
						merged.addAll(SHADER_BROWSE.results);
					}
					Set<String> seen = new HashSet<>();
					for (SearchResult r : merged) {
						seen.add(r.projectId());
					}
					for (SearchResult r : page.results()) {
						if (seen.add(r.projectId())) {
							merged.add(r);
						}
					}
					SHADER_BROWSE.results = List.copyOf(merged);
					SHADER_BROWSE.totalHits = page.totalHits();
					SHADER_BROWSE.hasMore = !page.results().isEmpty() && merged.size() < page.totalHits();
					SHADER_BROWSE.loading = false;
					SHADER_BROWSE.query = q;
					SHADER_BROWSE.updatedAt = System.currentTimeMillis();
				}
			} catch (Throwable t) {
				synchronized (SHADER_BROWSE) {
					if (token != shaderSearchToken) {
						return;
					}
					SHADER_BROWSE.error = shortError(t);
					SHADER_BROWSE.loading = false;
					SHADER_BROWSE.updatedAt = System.currentTimeMillis();
				}
				NovaClient.LOGGER.warn("[Nova] Modrinth shader search failed: {}", t.toString());
			}
		});
	}

	public static boolean isShaderDownloading(String projectId) {
		State st = STATES.get("mrsh:" + projectId);
		return st != null && st.downloading;
	}

	public static String getShaderError(String projectId) {
		State st = STATES.get("mrsh:" + projectId);
		return st == null ? null : st.error;
	}

	public static boolean isShaderInstalled(SearchResult r) {
		if (r == null) {
			return false;
		}
		ensureLoaded();
		String filename = r.projectId() == null ? null : PROJECT_SHADER.get(normKey(r.projectId()));
		if (filename == null && r.slug() != null) {
			filename = PROJECT_SHADER.get(normKey(r.slug()));
		}
		return filename != null && Files.isRegularFile(shaderpacksDir().resolve(filename));
	}

	/** Installs a Modrinth shaderpack into shaderpacks/ (and ensures Iris Shaders + compatible Sodium are installed). */
	public static void installShader(SearchResult r) {
		if (r == null || r.projectId() == null || r.projectId().isBlank()) {
			return;
		}
		ensureLoaded();
		State st = state("mrsh:" + r.projectId());
		synchronized (st) {
			if (st.downloading) {
				return;
			}
			st.downloading = true;
			st.error = null;
		}
		EXECUTOR.submit(() -> {
			try {
				Set<String> visited = new HashSet<>();
				installProjectSync(IRIS_PROJECT_ID, "Iris Shaders", visited, 0);
				String filename = installShaderFileSync(r.projectId(), r.slug(), r.title());
				NotificationManager.toast("Shaders", r.title() + " installed (" + filename + ") — pick it in Video Settings > Shader Packs.", NotificationManager.Type.SUCCESS);
			} catch (Throwable t) {
				st.error = shortError(t);
				NovaClient.LOGGER.warn("[Nova] Failed to install Modrinth shader {}: {}", r.projectId(), t.toString());
				NotificationManager.warn("Shaders", "Failed to install " + r.title() + ": " + st.error);
			} finally {
				st.downloading = false;
			}
		});
	}

	public static void removeShader(String projectId, String slug) {
		ensureLoaded();
		String filename = projectId == null ? null : PROJECT_SHADER.get(normKey(projectId));
		if (filename == null && slug != null) {
			filename = PROJECT_SHADER.get(normKey(slug));
		}
		String lookup = projectId == null || projectId.isBlank() ? slug : projectId;
		State st = state("mrsh:" + (lookup == null ? "" : lookup));
		synchronized (st) {
			if (st.downloading) {
				return;
			}
		}
		if (filename == null || !Files.isRegularFile(shaderpacksDir().resolve(filename))) {
			NotificationManager.info("Shaders", "That shaderpack is not installed in shaderpacks.");
			return;
		}
		try {
			Files.deleteIfExists(shaderpacksDir().resolve(filename));
			if (projectId != null) {
				PROJECT_SHADER.remove(normKey(projectId));
			}
			if (slug != null) {
				PROJECT_SHADER.remove(normKey(slug));
			}
			saveShaderMap();
			NotificationManager.toast("Shaders", "Shaderpack removed from shaderpacks.", NotificationManager.Type.INFO);
		} catch (Throwable t) {
			NotificationManager.warn("Shaders", "Could not delete " + filename + " (file in use?)");
		}
	}

	private static String installShaderFileSync(String projectId, String slug, String title) throws Exception {
		String gv = enc("[\"" + mcVersion + "\"]");
		JsonArray versions = null;
		try {
			versions = getJsonArray("https://api.modrinth.com/v2/project/" + enc(projectId) + "/version?game_versions=" + gv + "&loaders=" + enc("[\"iris\"]"));
		} catch (Throwable ignored) {
		}
		if (versions == null || versions.isEmpty()) {
			versions = getJsonArray("https://api.modrinth.com/v2/project/" + enc(projectId) + "/version?game_versions=" + gv);
		}
		if (versions == null || versions.isEmpty()) {
			throw new IOException("No " + mcVersion + " shaderpack build on Modrinth for " + (title == null ? projectId : title));
		}
		List<JsonObject> ordered = new ArrayList<>();
		for (String type : new String[]{"release", "beta", "alpha"}) {
			for (JsonElement e : versions) {
				if (e.isJsonObject()) {
					JsonObject v = e.getAsJsonObject();
					if (type.equals(str(v, "version_type", ""))) {
						ordered.add(v);
					}
				}
			}
		}
		if (ordered.isEmpty()) {
			ordered.add(versions.get(0).getAsJsonObject());
		}
		Path dir = shaderpacksDir();
		Files.createDirectories(dir);
		String lastReason = null;
		for (JsonObject version : ordered) {
			String versionNumber = str(version, "version_number", "?");
			Path tmp = null;
			try {
				JsonObject file = pickFile(version);
				String filename = str(file, "filename", null);
				String fileUrl = str(file, "url", null);
				if (filename == null || fileUrl == null) {
					lastReason = "Version " + versionNumber + " has no downloadable file";
					continue;
				}
				if (!filename.toLowerCase(Locale.ROOT).endsWith(".zip")) {
					filename = filename + ".zip";
				}
				String sha1 = null;
				if (file.has("hashes") && file.get("hashes").isJsonObject()) {
					JsonObject hashes = file.getAsJsonObject("hashes");
					if (hashes.has("sha1")) {
						sha1 = hashes.get("sha1").getAsString();
					}
				}
				tmp = dir.resolve(filename + ".checking");
				HttpRequest req = HttpRequest.newBuilder(URI.create(fileUrl))
					.timeout(Duration.ofSeconds(180))
					.header("User-Agent", USER_AGENT)
					.GET()
					.build();
				HttpResponse<Path> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofFile(tmp));
				if (resp.statusCode() != 200) {
					Files.deleteIfExists(tmp);
					lastReason = "Download HTTP " + resp.statusCode();
					continue;
				}
				if (sha1 != null) {
					String actual = sha1(tmp);
					if (!actual.equalsIgnoreCase(sha1)) {
						Files.deleteIfExists(tmp);
						lastReason = "SHA-1 mismatch for " + versionNumber;
						continue;
					}
				}
				boolean validZip;
				try (ZipFile zip = new ZipFile(tmp.toFile())) {
					validZip = zip.size() > 0;
				}
				if (!validZip) {
					Files.deleteIfExists(tmp);
					lastReason = "Downloaded shaderpack is not a valid zip";
					continue;
				}
				String old = PROJECT_SHADER.get(normKey(projectId));
				if (old == null && slug != null) {
					old = PROJECT_SHADER.get(normKey(slug));
				}
				if (old != null && !old.equals(filename)) {
					try {
						Files.deleteIfExists(dir.resolve(old));
					} catch (Throwable ignored) {
					}
				}
				Files.move(tmp, dir.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
				tmp = null;
				PROJECT_SHADER.put(normKey(projectId), filename);
				if (slug != null && !slug.isBlank()) {
					PROJECT_SHADER.put(normKey(slug), filename);
				}
				saveShaderMap();
				NovaClient.LOGGER.info("[Nova] Installed Modrinth shaderpack {} ({}) -> {}", title, versionNumber, filename);
				return filename;
			} catch (Throwable t) {
				if (tmp != null) {
					try {
						Files.deleteIfExists(tmp);
					} catch (Throwable ignored) {
					}
				}
				lastReason = shortError(t);
			}
		}
		throw new IOException(lastReason != null ? lastReason : "No compatible shaderpack version found for " + (title == null ? projectId : title));
	}

	public static boolean isDownloadingProject(String projectId) {
		State st = STATES.get("mr:" + projectId);
		return st != null && st.downloading;
	}

	public static String getProjectError(String projectId) {
		State st = STATES.get("mr:" + projectId);
		return st == null ? null : st.error;
	}

	public static boolean isProjectInstalled(SearchResult r) {
		if (r == null) {
			return false;
		}
		ensureLoaded();
		String modId = PROJECT_MOD.get(normKey(r.projectId()));
		if (modId == null) {
			modId = PROJECT_MOD.get(normKey(r.slug()));
		}
		if (modId != null && INSTALLED.containsKey(modId)) {
			return true;
		}
		return r.slug() != null && INSTALLED.containsKey(r.slug());
	}

	/** Installs a Modrinth search result (and its required dependencies) into the mods folder. */
	public static void installProject(SearchResult r) {
		if (r == null || r.projectId() == null || r.projectId().isBlank()) {
			return;
		}
		ensureLoaded();
		State st = state("mr:" + r.projectId());
		synchronized (st) {
			if (st.downloading) {
				return;
			}
			st.downloading = true;
			st.error = null;
		}
		EXECUTOR.submit(() -> {
			try {
				Set<String> visited = new HashSet<>();
				installProjectSync(r.projectId(), r.title(), visited, 0);
				refreshInstalled();
				NotificationManager.toast("Mods", r.title() + " installed — restart Minecraft to load it.", NotificationManager.Type.SUCCESS);
			} catch (Throwable t) {
				st.error = shortError(t);
				NovaClient.LOGGER.warn("[Nova] Failed to install Modrinth project {}: {}", r.projectId(), t.toString());
				NotificationManager.warn("Mods", "Failed to install " + r.title() + ": " + st.error);
			} finally {
				st.downloading = false;
			}
		});
	}

	/** Removes a mod installed through the Modrinth browser. */
	public static void removeProject(String projectId, String slug) {
		ensureLoaded();
		refreshInstalled();
		String modId = projectId == null ? null : PROJECT_MOD.get(normKey(projectId));
		if (modId == null && slug != null) {
			modId = PROJECT_MOD.get(normKey(slug));
		}
		String file = modId == null ? null : INSTALLED.get(modId);
		if (file == null && slug != null) {
			file = INSTALLED.get(slug);
		}
		if (file == null) {
			NotificationManager.info("Mods", "That mod is not installed in this mods folder.");
			return;
		}
		State st = state("mr:" + (projectId == null ? slug : projectId));
		if (st.downloading) {
			return;
		}
		try {
			Files.deleteIfExists(modsDir().resolve(file));
			st.error = null;
			refreshInstalled();
			NotificationManager.toast("Mods", (slug != null && !slug.isBlank() ? slug : projectId) + " removed — restart Minecraft.", NotificationManager.Type.INFO);
		} catch (Throwable t) {
			st.error = "Could not delete " + file + " (file in use?)";
			NotificationManager.warn("Mods", st.error);
		}
	}

	private static void installProjectSync(String projectRef, String fallbackTitle, Set<String> visited, int depth) throws Exception {
		if (depth > 4 || projectRef == null || projectRef.isBlank()) {
			return;
		}
		String ref = projectRef.trim();
		if (!visited.add("ref:" + normKey(ref))) {
			return;
		}
		refreshInstalled();
		JsonObject proj = getJsonObject("https://api.modrinth.com/v2/project/" + enc(ref));
		String projectId = str(proj, "id", ref);
		String slug = str(proj, "slug", projectId);
		String title = str(proj, "title", fallbackTitle != null ? fallbackTitle : slug);
		if (!visited.add("pid:" + normKey(projectId))) {
			return;
		}
		if (isInstalledProject(projectId, slug)) {
			return;
		}
		if (IRIS_PROJECT_ID.equalsIgnoreCase(projectId) || IRIS_SLUG.equals(normKey(slug))) {
			prepareIrisCompat(visited, depth);
		}
		Candidate candidate = resolveCandidate(projectId, title);
		installCandidate(projectId, slug, title, candidate, visited, depth);
	}

	/**
	 * Iris 1.11.x for MC 26.2 needs Sodium 0.9.2; newer Sodium builds declare Iris as broken.
	 * Installs the exact pinned Sodium dependency before resolving Iris so the pair stays compatible.
	 */
	private static void prepareIrisCompat(Set<String> visited, int depth) throws Exception {
		String gv = enc("[\"" + mcVersion + "\"]");
		String ld = enc("[\"" + loader + "\"]");
		JsonArray versions = getJsonArray("https://api.modrinth.com/v2/project/" + IRIS_PROJECT_ID + "/version?game_versions=" + gv + "&loaders=" + ld);
		if (versions == null || versions.isEmpty()) {
			return;
		}
		JsonObject picked = null;
		for (String type : new String[]{"release", "beta", "alpha"}) {
			for (JsonElement e : versions) {
				if (!e.isJsonObject()) {
					continue;
				}
				JsonObject v = e.getAsJsonObject();
				if (type.equals(str(v, "version_type", ""))) {
					picked = v;
					break;
				}
			}
			if (picked != null) {
				break;
			}
		}
		if (picked == null && versions.get(0).isJsonObject()) {
			picked = versions.get(0).getAsJsonObject();
		}
		if (picked == null) {
			return;
		}
		JsonArray deps = picked.get("dependencies") instanceof JsonArray a ? a : null;
		if (deps == null) {
			return;
		}
		for (JsonElement de : deps) {
			if (!de.isJsonObject()) {
				continue;
			}
			JsonObject d = de.getAsJsonObject();
			if (!"required".equals(str(d, "dependency_type", ""))) {
				continue;
			}
			String depVersion = str(d, "version_id", null);
			if (depVersion != null && !depVersion.isBlank()) {
				installExactDependency(depVersion, visited, depth + 1);
			}
		}
	}

	/** Downloads and installs one exact Modrinth version (used for pinned dependencies such as Sodium for Iris). */
	private static void installExactDependency(String versionId, Set<String> visited, int depth) throws Exception {
		if (depth > 4 || versionId == null || versionId.isBlank()) {
			return;
		}
		if (!visited.add("ver:" + normKey(versionId))) {
			return;
		}
		JsonObject v = getJsonObject("https://api.modrinth.com/v2/version/" + enc(versionId));
		String projectId = str(v, "project_id", null);
		String versionLabel = str(v, "version_number", "?");
		String slug = null;
		String title = versionLabel;
		if (projectId != null) {
			try {
				JsonObject proj = getJsonObject("https://api.modrinth.com/v2/project/" + enc(projectId));
				slug = str(proj, "slug", null);
				title = str(proj, "title", title);
			} catch (Throwable ignored) {
			}
		}
		JsonObject file = pickFile(v);
		String filename = str(file, "filename", null);
		String fileUrl = str(file, "url", null);
		if (filename == null || fileUrl == null) {
			throw new IOException("Pinned dependency " + versionLabel + " has no downloadable file");
		}
		String sha1 = null;
		if (file.has("hashes") && file.get("hashes").isJsonObject()) {
			JsonObject hashes = file.getAsJsonObject("hashes");
			if (hashes.has("sha1")) {
				sha1 = hashes.get("sha1").getAsString();
			}
		}
		Path dir = modsDir();
		Files.createDirectories(dir);
		Path tmp = dir.resolve(filename + ".exact");
		boolean moved = false;
		try {
			HttpRequest req = HttpRequest.newBuilder(URI.create(fileUrl))
				.timeout(Duration.ofSeconds(180))
				.header("User-Agent", USER_AGENT)
				.GET()
				.build();
			HttpResponse<Path> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofFile(tmp));
			if (resp.statusCode() != 200) {
				throw new IOException("Download HTTP " + resp.statusCode() + " for " + title + " " + versionLabel);
			}
			if (sha1 != null) {
				String actual = sha1(tmp);
				if (!actual.equalsIgnoreCase(sha1)) {
					throw new IOException("SHA-1 mismatch for " + title + " " + versionLabel);
				}
			}
			JarInfo info = readJarInfo(tmp);
			if (info == null || info.id() == null || info.id().isBlank()) {
				throw new IOException("Downloaded dependency is not a Fabric mod jar");
			}
			refreshInstalled();
			JarInfo current = INSTALLED_MODS.get(info.id());
			if (current != null && info.version().equals(current.version())) {
				return; // already installed at this exact version
			}
			String reason = validateBasic(info, versionLabel);
			if (reason != null) {
				throw new IOException(reason);
			}
			if (depth < 4 && v.has("dependencies") && v.get("dependencies").isJsonArray()) {
				for (JsonElement de : v.getAsJsonArray("dependencies")) {
					if (!de.isJsonObject()) {
						continue;
					}
					JsonObject d = de.getAsJsonObject();
					if (!"required".equals(str(d, "dependency_type", ""))) {
						continue;
					}
					String depProject = str(d, "project_id", null);
					String depVersion = str(d, "version_id", null);
					if (depVersion != null && !depVersion.isBlank()) {
						installExactDependency(depVersion, visited, depth + 1);
					} else if (depProject != null) {
						installProjectSync(depProject, null, visited, depth + 1);
					}
				}
			}
			refreshInstalled();
			reason = validateBasic(info, versionLabel);
			if (reason == null) {
				reason = validateDepends(info);
			}
			if (reason != null) {
				throw new IOException(reason);
			}
			String old = INSTALLED.get(info.id());
			if (old != null && !old.equals(filename)) {
				try {
					Files.deleteIfExists(dir.resolve(old));
				} catch (Throwable ignored) {
				}
			}
			Files.move(tmp, dir.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
			moved = true;
			refreshInstalled();
			if (projectId != null) {
				PROJECT_MOD.put(normKey(projectId), info.id());
			}
			if (slug != null && !slug.isBlank()) {
				PROJECT_MOD.put(normKey(slug), info.id());
			}
			saveProjectMap();
			NovaClient.LOGGER.info("[Nova] Installed pinned {} {} -> {}", title, versionLabel, filename);
		} finally {
			if (!moved) {
				try {
					Files.deleteIfExists(tmp);
				} catch (Throwable ignored) {
				}
			}
		}
	}

	/**
	 * Picks the newest version compatible with the installed Fabric Loader, Minecraft, Java and
	 * already installed mods (fabric.mod.json depends + breaks, checked on both sides). Older
	 * versions are tried when the newest requires a newer loader or conflicts with installed mods.
	 */
	private static Candidate resolveCandidate(String projectId, String displayName) throws Exception {
		String gv = enc("[\"" + mcVersion + "\"]");
		String ld = enc("[\"" + loader + "\"]");
		String url = "https://api.modrinth.com/v2/project/" + enc(projectId)
			+ "/version?game_versions=" + gv + "&loaders=" + ld;
		JsonArray versions = getJsonArray(url);
		if (versions == null || versions.isEmpty()) {
			throw new IOException("No " + mcVersion + " " + loader + " build on Modrinth for " + displayName);
		}
		List<JsonObject> ordered = new ArrayList<>();
		for (String type : new String[]{"release", "beta", "alpha"}) {
			for (JsonElement e : versions) {
				if (e.isJsonObject()) {
					JsonObject v = e.getAsJsonObject();
					if (type.equals(str(v, "version_type", ""))) {
						ordered.add(v);
					}
				}
			}
		}
		if (ordered.isEmpty()) {
			ordered.add(versions.get(0).getAsJsonObject());
		}
		String lastReason = null;
		for (JsonObject version : ordered) {
			String versionNumber = str(version, "version_number", "?");
			Path tmp = null;
			try {
				JsonObject file = pickFile(version);
				String filename = str(file, "filename", null);
				String fileUrl = str(file, "url", null);
				if (filename == null || fileUrl == null) {
					lastReason = "Version " + versionNumber + " has no downloadable file";
					continue;
				}
				String sha1 = null;
				if (file.has("hashes") && file.get("hashes").isJsonObject()) {
					JsonObject hashes = file.getAsJsonObject("hashes");
					if (hashes.has("sha1")) {
						sha1 = hashes.get("sha1").getAsString();
					}
				}
				Path dir = modsDir();
				Files.createDirectories(dir);
				tmp = dir.resolve(filename + ".checking");
				HttpRequest req = HttpRequest.newBuilder(URI.create(fileUrl))
					.timeout(Duration.ofSeconds(180))
					.header("User-Agent", USER_AGENT)
					.GET()
					.build();
				HttpResponse<Path> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofFile(tmp));
				if (resp.statusCode() != 200) {
					Files.deleteIfExists(tmp);
					lastReason = "Download HTTP " + resp.statusCode();
					continue;
				}
				if (sha1 != null) {
					String actual = sha1(tmp);
					if (!actual.equalsIgnoreCase(sha1)) {
						Files.deleteIfExists(tmp);
						lastReason = "SHA-1 mismatch for " + versionNumber;
						continue;
					}
				}
				JarInfo info = readJarInfo(tmp);
				if (info == null || info.id() == null || info.id().isBlank()) {
					Files.deleteIfExists(tmp);
					lastReason = "Downloaded file is not a Fabric mod jar";
					continue;
				}
				String reason = validateBasic(info, versionNumber);
				if (reason != null) {
					Files.deleteIfExists(tmp);
					lastReason = reason;
					continue;
				}
				return new Candidate(version, tmp, filename, fileUrl, info);
			} catch (Throwable t) {
				if (tmp != null) {
					try {
						Files.deleteIfExists(tmp);
					} catch (Throwable ignored) {
					}
				}
				lastReason = shortError(t);
			}
		}
		throw new IOException(lastReason != null ? lastReason : "No compatible version found for " + displayName);
	}

	private static void installCandidate(String projectId, String slug, String title, Candidate candidate, Set<String> visited, int depth) throws Exception {
		boolean moved = false;
		try {
			// 1) required dependencies from the Modrinth version metadata
			JsonObject version = candidate.version;
			if (depth < 4 && version.has("dependencies") && version.get("dependencies").isJsonArray()) {
				for (JsonElement de : version.getAsJsonArray("dependencies")) {
					if (!de.isJsonObject()) {
						continue;
					}
					JsonObject d = de.getAsJsonObject();
					if (!"required".equals(str(d, "dependency_type", ""))) {
						continue;
					}
					String depProject = str(d, "project_id", null);
					String depVersion = str(d, "version_id", null);
					if (depProject == null && depVersion != null) {
						try {
							JsonObject dv = getJsonObject("https://api.modrinth.com/v2/version/" + enc(depVersion));
							depProject = str(dv, "project_id", null);
						} catch (Throwable ignored) {
						}
					}
					if (depProject != null || (depVersion != null && !depVersion.isBlank())) {
						try {
							if (depVersion != null && !depVersion.isBlank()) {
								installExactDependency(depVersion, visited, depth + 1);
							} else {
								installProjectSync(depProject, null, visited, depth + 1);
							}
						} catch (Throwable t) {
							throw new IOException("Dependency " + (depProject != null ? depProject : depVersion) + " failed: " + shortError(t));
						}
					}
				}
			}
			refreshInstalled();
			// 2) validate against the environment + freshly installed dependencies
			String reason = validateBasic(candidate.info, str(version, "version_number", "?"));
			if (reason == null) {
				reason = validateDepends(candidate.info);
			}
			if (reason != null) {
				throw new IOException(reason);
			}
			// 3) finalise
			Path dir = modsDir();
			Path target = dir.resolve(candidate.filename);
			String old = INSTALLED.get(candidate.info.id());
			if (old != null && !old.equals(candidate.filename)) {
				try {
					Files.deleteIfExists(dir.resolve(old));
				} catch (Throwable ignored) {
				}
			}
			Files.move(candidate.tmp, target, StandardCopyOption.REPLACE_EXISTING);
			moved = true;
			refreshInstalled();
			PROJECT_MOD.put(normKey(projectId), candidate.info.id());
			if (slug != null && !slug.isBlank()) {
				PROJECT_MOD.put(normKey(slug), candidate.info.id());
			}
			saveProjectMap();
			NovaClient.LOGGER.info("[Nova] Installed Modrinth mod {} ({}) -> {}", title, candidate.info.id(), candidate.filename);
		} finally {
			if (!moved) {
				try {
					Files.deleteIfExists(candidate.tmp);
				} catch (Throwable ignored) {
				}
			}
		}
	}

	/** Checks Fabric Loader / Minecraft / Java constraints and breaks/conflicts with installed mods. */
	private static String validateBasic(JarInfo info, String versionLabel) {
		String loaderVer = loaderVersion();
		int javaVer = Runtime.version().feature();
		for (Map.Entry<String, List<String>> e : info.depends().entrySet()) {
			String depId = e.getKey();
			List<String> preds = e.getValue();
			if ("fabricloader".equals(depId)) {
				if (!satisfiesAny(loaderVer, preds)) {
					return "Needs Fabric Loader " + joinPreds(preds) + " (have " + loaderVer + ")";
				}
			} else if ("minecraft".equals(depId)) {
				if (!satisfiesAny(mcVersion, preds)) {
					return "Needs Minecraft " + joinPreds(preds) + " (have " + mcVersion + ")";
				}
			} else if ("java".equals(depId)) {
				if (!satisfiesAny(String.valueOf(javaVer), preds)) {
					return "Needs Java " + joinPreds(preds) + " (have " + javaVer + ")";
				}
			}
		}
		// this mod declares an installed mod as broken
		for (Map.Entry<String, List<String>> e : info.breaks().entrySet()) {
			JarInfo other = findInstalled(e.getKey());
			if (other != null && !other.id().equals(info.id()) && satisfiesAny(other.version(), e.getValue())) {
				return "Breaks " + other.id() + " " + other.version() + " (" + joinPreds(e.getValue()) + ")";
			}
		}
		// an installed mod declares this mod as broken (e.g. Sodium breaks old Iris)
		for (JarInfo other : INSTALLED_MODS.values()) {
			if (other.id().equals(info.id())) {
				continue;
			}
			List<String> rules = breakRulesAgainst(other, info);
			if (rules != null && satisfiesAny(info.version(), rules)) {
				return other.id() + " " + other.version() + " breaks " + info.id() + " (" + joinPreds(rules) + ")";
			}
		}
		return null;
	}

	private static List<String> breakRulesAgainst(JarInfo owner, JarInfo target) {
		if (owner.breaks() == null || owner.breaks().isEmpty()) {
			return null;
		}
		for (Map.Entry<String, List<String>> e : owner.breaks().entrySet()) {
			String key = e.getKey();
			if (key.equals(target.id()) || (target.provides() != null && target.provides().contains(key))) {
				return e.getValue();
			}
		}
		return null;
	}

	/** Checks required mod dependencies (from fabric.mod.json) against installed mods / Fabric API. */
	private static String validateDepends(JarInfo info) {
		boolean fabricApi = INSTALLED_MODS.containsKey("fabric-api");
		for (Map.Entry<String, List<String>> e : info.depends().entrySet()) {
			String depId = e.getKey();
			List<String> preds = e.getValue();
			if ("fabricloader".equals(depId) || "minecraft".equals(depId) || "java".equals(depId)) {
				continue;
			}
			if (fabricApi && depId.startsWith("fabric-")) {
				continue; // Fabric API ships its modules as nested jars
			}
			// nested jars bundled inside this mod itself (fabric.mod.json "jars")
			String ownNested = info.nested() == null ? null : info.nested().get(depId);
			if (ownNested != null) {
				if (!satisfiesAny(ownNested, preds)) {
					return "Needs " + depId + " " + joinPreds(preds) + " (bundled " + ownNested + ")";
				}
				continue;
			}
			JarInfo provider = findInstalled(depId);
			if (provider == null) {
				String nestedVer = findNestedInstalled(depId);
				if (nestedVer != null) {
					if (!satisfiesAny(nestedVer, preds)) {
						return "Needs " + depId + " " + joinPreds(preds) + " (have " + nestedVer + ")";
					}
					continue;
				}
				return "Missing dependency " + depId + " " + joinPreds(preds);
			}
			if (!satisfiesAny(provider.version(), preds)) {
				return "Needs " + depId + " " + joinPreds(preds) + " (have " + provider.version() + ")";
			}
		}
		return null;
	}

	private static String findNestedInstalled(String id) {
		for (JarInfo info : INSTALLED_MODS.values()) {
			if (info.nested() != null && info.nested().containsKey(id)) {
				return info.nested().get(id);
			}
		}
		return null;
	}

	private static JarInfo findInstalled(String id) {
		if (id == null || id.isBlank()) {
			return null;
		}
		JarInfo direct = INSTALLED_MODS.get(id);
		if (direct != null) {
			return direct;
		}
		for (JarInfo info : INSTALLED_MODS.values()) {
			if (info.provides() != null && info.provides().contains(id)) {
				return info;
			}
		}
		if (id.startsWith("fabric-")) {
			return INSTALLED_MODS.get("fabric-api");
		}
		return null;
	}

	private static String loaderVersion() {
		try {
			String override = System.getProperty("nova.test.loaderVersion");
			if (override != null && !override.isBlank()) {
				return override.trim();
			}
			return FabricLoader.getInstance().getModContainer("fabricloader")
				.map(c -> c.getMetadata().getVersion().getFriendlyString())
				.orElse("0.0.0");
		} catch (Throwable t) {
			return "0.0.0";
		}
	}

	/** Version of an installed mod id (from its fabric.mod.json), or null when not installed. */
	public static String installedVersion(String modId) {
		JarInfo info = INSTALLED_MODS.get(modId);
		return info == null ? null : info.version();
	}

	private static String joinPreds(List<String> preds) {
		if (preds == null || preds.isEmpty()) {
			return "*";
		}
		return String.join(" ", preds).trim();
	}

	// ---- version predicates (Fabric SemVer subset: ranges, ~, ^, x-wildcards, AND terms, OR arrays)

	private static final class SemVer {
		final int major;
		final int minor;
		final int patch;
		final String[] pre;
		final boolean valid;

		SemVer(int major, int minor, int patch, String[] pre, boolean valid) {
			this.major = major;
			this.minor = minor;
			this.patch = patch;
			this.pre = pre == null ? new String[0] : pre;
			this.valid = valid;
		}
	}

	private static SemVer semver(String raw) {
		if (raw == null) {
			return new SemVer(0, 0, 0, new String[0], false);
		}
		String s = raw.trim();
		int plus = s.indexOf('+');
		if (plus >= 0) {
			s = s.substring(0, plus);
		}
		String preStr = "";
		int dash = s.indexOf('-');
		if (dash >= 0) {
			preStr = s.substring(dash + 1);
			s = s.substring(0, dash);
		}
		String[] parts = s.split("\\.");
		try {
			int major = parts.length > 0 && !parts[0].isEmpty() ? Integer.parseInt(parts[0]) : 0;
			int minor = parts.length > 1 && !parts[1].isEmpty() ? Integer.parseInt(parts[1]) : 0;
			int patch = parts.length > 2 && !parts[2].isEmpty() ? Integer.parseInt(parts[2]) : 0;
			String[] pre = preStr.isEmpty() ? new String[0] : preStr.split("\\.");
			return new SemVer(major, minor, patch, pre, true);
		} catch (Throwable t) {
			return new SemVer(0, 0, 0, new String[0], false);
		}
	}

	private static int compareSemVer(SemVer a, SemVer b) {
		int c = Integer.compare(a.major, b.major);
		if (c != 0) {
			return c;
		}
		c = Integer.compare(a.minor, b.minor);
		if (c != 0) {
			return c;
		}
		c = Integer.compare(a.patch, b.patch);
		if (c != 0) {
			return c;
		}
		boolean ae = a.pre.length == 0;
		boolean be = b.pre.length == 0;
		if (ae && be) {
			return 0;
		}
		if (ae) {
			return 1;
		}
		if (be) {
			return -1;
		}
		int n = Math.min(a.pre.length, b.pre.length);
		for (int i = 0; i < n; i++) {
			String x = a.pre[i];
			String y = b.pre[i];
			boolean xn = x.matches("\\d+");
			boolean yn = y.matches("\\d+");
			if (xn && yn) {
				int ci = Long.compare(Long.parseLong(x), Long.parseLong(y));
				if (ci != 0) {
					return ci;
				}
			} else if (xn) {
				return -1;
			} else if (yn) {
				return 1;
			} else {
				int ci = x.compareTo(y);
				if (ci != 0) {
					return ci;
				}
			}
		}
		return Integer.compare(a.pre.length, b.pre.length);
	}

	private static boolean satisfiesAny(String version, List<String> predicates) {
		if (predicates == null || predicates.isEmpty()) {
			return true;
		}
		for (String p : predicates) {
			if (satisfies(version, p)) {
				return true;
			}
		}
		return false;
	}

	private static boolean satisfies(String version, String predicate) {
		if (predicate == null) {
			return true;
		}
		String p = predicate.trim();
		if (p.isEmpty() || p.equals("*")) {
			return true;
		}
		SemVer v = semver(version);
		if (!v.valid) {
			return p.replace("*", "").replace("x", "").replace("X", "").equalsIgnoreCase(version == null ? "" : version.trim());
		}
		String[] terms = p.replace(',', ' ').trim().split("\\s+");
		for (String term : terms) {
			if (!term.isEmpty() && !satisfiesTerm(v, term)) {
				return false;
			}
		}
		return true;
	}

	private static boolean satisfiesTerm(SemVer v, String term) {
		if (term.isEmpty() || term.equals("*")) {
			return true;
		}
		String op = "";
		for (String candidate : new String[]{">=", "<=", ">", "<", "=", "~", "^"}) {
			if (term.startsWith(candidate)) {
				op = candidate;
				term = term.substring(candidate.length());
				break;
			}
		}
		if (term.isEmpty()) {
			return true;
		}
		if (term.contains("x") || term.contains("X") || term.contains("*")) {
			String[] parts = term.split("\\.");
			int[] comps = {v.major, v.minor, v.patch};
			for (int i = 0; i < parts.length && i < 3; i++) {
				String part = parts[i];
				if (part.equals("x") || part.equals("X") || part.equals("*")) {
					break;
				}
				try {
					if (Integer.parseInt(part) != comps[i]) {
						return false;
					}
				} catch (Throwable t) {
					return false;
				}
			}
			return true;
		}
		SemVer t = semver(term);
		if (!t.valid) {
			return false;
		}
		int c = compareSemVer(v, t);
		switch (op) {
			case ">=":
				return c >= 0;
			case "<=":
				return c <= 0;
			case ">":
				return c > 0;
			case "<":
				return c < 0;
			case "~": {
				if (c < 0) {
					return false;
				}
				int dots = term.split("\\.").length;
				SemVer upper = dots >= 2
					? new SemVer(t.major, t.minor + 1, 0, new String[0], true)
					: new SemVer(t.major + 1, 0, 0, new String[0], true);
				return compareSemVer(v, upper) < 0;
			}
			case "^": {
				if (c < 0) {
					return false;
				}
				SemVer upper;
				if (t.major > 0) {
					upper = new SemVer(t.major + 1, 0, 0, new String[0], true);
				} else if (t.minor > 0) {
					upper = new SemVer(0, t.minor + 1, 0, new String[0], true);
				} else {
					upper = new SemVer(0, 0, t.patch + 1, new String[0], true);
				}
				return compareSemVer(v, upper) < 0;
			}
			default:
				return c == 0;
		}
	}

	private static boolean isInstalledProject(String projectId, String slug) {
		if (projectId != null) {
			String id = PROJECT_MOD.get(normKey(projectId));
			if (id != null && INSTALLED.containsKey(id)) {
				return true;
			}
		}
		if (slug != null) {
			String id = PROJECT_MOD.get(normKey(slug));
			if (id != null && INSTALLED.containsKey(id)) {
				return true;
			}
			if (INSTALLED.containsKey(slug) || INSTALLED.containsKey(slug.toLowerCase(Locale.ROOT))) {
				return true;
			}
		}
		return false;
	}

	private static Map<String, List<String>> parseVersionMap(JsonObject o, String key) {
		Map<String, List<String>> out = new LinkedHashMap<>();
		if (o == null || !o.has(key) || !o.get(key).isJsonObject()) {
			return out;
		}
		for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(key).entrySet()) {
			List<String> preds = new ArrayList<>();
			JsonElement v = e.getValue();
			if (v.isJsonPrimitive()) {
				preds.add(v.getAsString());
			} else if (v.isJsonArray()) {
				for (JsonElement x : v.getAsJsonArray()) {
					if (x.isJsonPrimitive()) {
						preds.add(x.getAsString());
					}
				}
			}
			if (!preds.isEmpty()) {
				out.put(e.getKey(), preds);
			}
		}
		return out;
	}

	private static JarInfo parseJarInfo(JsonObject o) {
		String id = str(o, "id", "");
		if (id.isBlank()) {
			return null;
		}
		Map<String, List<String>> depends = parseVersionMap(o, "depends");
		Map<String, List<String>> breaks = parseVersionMap(o, "breaks");
		Map<String, List<String>> legacyConflicts = parseVersionMap(o, "conflicts");
		for (Map.Entry<String, List<String>> e : legacyConflicts.entrySet()) {
			breaks.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(e.getValue());
		}
		List<String> provides = new ArrayList<>();
		if (o.has("provides") && o.get("provides").isJsonArray()) {
			for (JsonElement e : o.getAsJsonArray("provides")) {
				if (e.isJsonPrimitive()) {
					provides.add(e.getAsString());
				}
			}
		}
		return new JarInfo(id, str(o, "name", id), str(o, "version", ""), depends, breaks, provides, new LinkedHashMap<>());
	}

	private static JarInfo readJarInfo(Path jar) {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry entry = zip.getEntry("fabric.mod.json");
			if (entry == null) {
				return null;
			}
			JsonObject o = JsonParser.parseReader(new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)).getAsJsonObject();
			JarInfo base = parseJarInfo(o);
			if (base == null) {
				return null;
			}
			Map<String, String> nested = new LinkedHashMap<>();
			parseNestedJars(zip, o, nested);
			return new JarInfo(base.id(), base.name(), base.version(), base.depends(), base.breaks(), base.provides(), nested);
		} catch (Throwable t) {
			return null;
		}
	}

	/** Reads nested jar mods (fabric.mod.json "jars") so bundled libraries like XaeroLib satisfy depends. */
	private static void parseNestedJars(ZipFile zip, JsonObject o, Map<String, String> nested) {
		if (o == null || !o.has("jars")) {
			return;
		}
		List<String> files = new ArrayList<>();
		JsonElement jarsEl = o.get("jars");
		if (jarsEl.isJsonArray()) {
			for (JsonElement e : jarsEl.getAsJsonArray()) {
				if (e.isJsonObject()) {
					String f = str(e.getAsJsonObject(), "file", null);
					if (f != null && !f.isBlank()) {
						files.add(f);
					}
				}
			}
		} else if (jarsEl.isJsonObject()) {
			String f = str(jarsEl.getAsJsonObject(), "file", null);
			if (f != null && !f.isBlank()) {
				files.add(f);
			}
		}
		for (String path : files) {
			ZipEntry ne = zip.getEntry(path);
			if (ne == null) {
				continue;
			}
			try (InputStream in = zip.getInputStream(ne); java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(in)) {
				ZipEntry inner;
				while ((inner = zis.getNextEntry()) != null) {
					if ("fabric.mod.json".equals(inner.getName())) {
						JsonObject no = JsonParser.parseReader(new InputStreamReader(zis, StandardCharsets.UTF_8)).getAsJsonObject();
						String nid = str(no, "id", "");
						String nver = str(no, "version", "");
						if (!nid.isBlank()) {
							nested.put(nid, nver);
						}
						if (no.has("provides") && no.get("provides").isJsonArray()) {
							for (JsonElement x : no.getAsJsonArray("provides")) {
								if (x.isJsonPrimitive()) {
									nested.put(x.getAsString(), nver);
								}
							}
						}
						break;
					}
				}
			} catch (Throwable ignored) {
			}
		}
	}

	private static Path projectMapFile() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("nova").resolve("modrinth_projects.json");
	}

	private static Path shaderMapFile() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("nova").resolve("modrinth_shaders.json");
	}

	private static void loadShaderMap() {
		try {
			Path f = shaderMapFile();
			if (!Files.exists(f)) {
				return;
			}
			JsonElement el = JsonParser.parseString(Files.readString(f));
			if (!el.isJsonObject()) {
				return;
			}
			for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
				if (e.getValue().isJsonPrimitive()) {
					PROJECT_SHADER.put(normKey(e.getKey()), e.getValue().getAsString());
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not read modrinth_shaders.json: {}", t.toString());
		}
	}

	private static synchronized void saveShaderMap() {
		try {
			Path f = shaderMapFile();
			Files.createDirectories(f.getParent());
			JsonObject o = new JsonObject();
			for (Map.Entry<String, String> e : new LinkedHashMap<>(PROJECT_SHADER).entrySet()) {
				o.addProperty(e.getKey(), e.getValue());
			}
			Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(o), StandardCharsets.UTF_8);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not save modrinth_shaders.json: {}", t.toString());
		}
	}

	private static void loadProjectMap() {
		try {
			Path f = projectMapFile();
			if (!Files.exists(f)) {
				return;
			}
			JsonElement el = JsonParser.parseString(Files.readString(f));
			if (!el.isJsonObject()) {
				return;
			}
			for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
				if (e.getValue().isJsonPrimitive()) {
					PROJECT_MOD.put(normKey(e.getKey()), e.getValue().getAsString());
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not read modrinth_projects.json: {}", t.toString());
		}
	}

	private static synchronized void saveProjectMap() {
		try {
			Path f = projectMapFile();
			Files.createDirectories(f.getParent());
			JsonObject o = new JsonObject();
			for (Map.Entry<String, String> e : new LinkedHashMap<>(PROJECT_MOD).entrySet()) {
				o.addProperty(e.getKey(), e.getValue());
			}
			Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(o), StandardCharsets.UTF_8);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not save modrinth_projects.json: {}", t.toString());
		}
	}

	private static JsonObject getJsonObject(String url) throws Exception {
		String body = httpGetText(url);
		JsonElement el = JsonParser.parseString(body);
		if (!el.isJsonObject()) {
			throw new IOException("Unexpected Modrinth response");
		}
		return el.getAsJsonObject();
	}

	private static JsonArray getJsonArray(String url) throws Exception {
		String body = httpGetText(url);
		JsonElement el = JsonParser.parseString(body);
		if (!el.isJsonArray()) {
			throw new IOException("Unexpected Modrinth response");
		}
		return el.getAsJsonArray();
	}

	private static String httpGetText(String url) throws Exception {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
			.timeout(Duration.ofSeconds(25))
			.header("User-Agent", USER_AGENT)
			.header("Accept", "application/json")
			.GET()
			.build();
		HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
		if (resp.statusCode() != 200) {
			throw new IOException("Modrinth API HTTP " + resp.statusCode());
		}
		return resp.body();
	}

	private static String str(JsonObject o, String key, String def) {
		if (o != null && o.has(key) && !o.get(key).isJsonNull()) {
			try {
				return o.get(key).getAsString();
			} catch (Throwable ignored) {
			}
		}
		return def;
	}

	private static String normKey(String s) {
		return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
	}

	private static String enc(String s) {
		return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
	}

	// ------------------------------------------------------------------ modrinth

	private static JsonObject resolveVersion(CuratedMod mod) throws Exception {
		String gv = URLEncoder.encode("[\"" + mcVersion + "\"]", StandardCharsets.UTF_8);
		String ld = URLEncoder.encode("[\"" + loader + "\"]", StandardCharsets.UTF_8);
		String url = "https://api.modrinth.com/v2/project/" + URLEncoder.encode(mod.slug(), StandardCharsets.UTF_8)
			+ "/version?game_versions=" + gv + "&loaders=" + ld;
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
			.timeout(Duration.ofSeconds(25))
			.header("User-Agent", USER_AGENT)
			.header("Accept", "application/json")
			.GET()
			.build();
		HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
		if (resp.statusCode() != 200) {
			throw new IOException("Modrinth API HTTP " + resp.statusCode());
		}
		JsonArray versions = JsonParser.parseString(resp.body()).getAsJsonArray();
		if (versions.isEmpty()) {
			throw new IOException("No " + mcVersion + " " + loader + " build on Modrinth");
		}
		JsonObject chosen = null;
		String wanted = mod.version();
		if (wanted != null && !wanted.isEmpty()) {
			for (JsonElement e : versions) {
				JsonObject v = e.getAsJsonObject();
				if (wanted.equals(v.get("version_number").getAsString())) {
					chosen = v;
					break;
				}
			}
		}
		if (chosen == null) {
			for (JsonElement e : versions) {
				JsonObject v = e.getAsJsonObject();
				if ("release".equals(v.get("version_type").getAsString())) {
					chosen = v;
					break;
				}
			}
		}
		if (chosen == null) {
			chosen = versions.get(0).getAsJsonObject();
		}
		return chosen;
	}

	private static JsonObject pickFile(JsonObject version) throws IOException {
		JsonArray files = version.getAsJsonArray("files");
		if (files == null || files.isEmpty()) {
			throw new IOException("No files in Modrinth version");
		}
		for (JsonElement e : files) {
			JsonObject f = e.getAsJsonObject();
			if (f.has("primary") && f.get("primary").getAsBoolean()) {
				return f;
			}
		}
		return files.get(0).getAsJsonObject();
	}

	private static String sha1(Path file) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-1");
		try (InputStream in = Files.newInputStream(file)) {
			byte[] buf = new byte[8192];
			int n;
			while ((n = in.read(buf)) > 0) {
				md.update(buf, 0, n);
			}
		}
		return HexFormat.of().formatHex(md.digest());
	}

	private static String shortError(Throwable t) {
		String msg = t.getMessage();
		if (msg == null || msg.isBlank()) {
			msg = t.getClass().getSimpleName();
		}
		return msg.length() > 110 ? msg.substring(0, 107) + "..." : msg;
	}
}
