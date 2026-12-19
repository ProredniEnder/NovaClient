package dev.nova.client.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nova.client.NovaClient;
import dev.nova.client.config.ConfigManager;
import net.minecraft.client.Minecraft;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Permanent peak memory" za Sus Chunks (enako kot delujoči DonutSMP chunk finderji):
 * za vsak chunk (po strežniku in dimenziji) se hrani NAJVIŠJI odstotek, kar ga je chunk
 * kdaj dosegel, skupaj z razčlenitvijo točk in Y razponom. Vrednost se nikoli ne zniža —
 * tudi ko strežnikov anti-ESP bloke spet zakrije (re-mask), ko se chunk unloada, ob relogu
 * ali restartu igre. Shranjeno je v config/nova/sus_chunks.json.
 */
public final class SusChunkStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final Map<String, Map<Long, SusChunk>> BY_SCOPE = new ConcurrentHashMap<>();
	private static boolean loaded = false;
	private static volatile boolean dirty = false;
	private static long lastSaveMs = 0L;

	private SusChunkStore() {
	}

	public static long key(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}

	private static String scope(String server, String dim) {
		return server + "|" + dim;
	}

	private static String currentScope(String dim) {
		return scope(BaseStore.currentServerKey(), dim);
	}

	private static Path file() {
		return ConfigManager.baseDir().resolve("sus_chunks.json");
	}

	// ------------------------------------------------------------------ persistence

	private static synchronized void ensureLoaded() {
		if (loaded) {
			return;
		}
		loaded = true;
		Path f = file();
		if (!Files.isRegularFile(f)) {
			return;
		}
		try {
			JsonElement el = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
			if (!el.isJsonObject() || !el.getAsJsonObject().has("chunks")) {
				return;
			}
			JsonArray arr = el.getAsJsonObject().getAsJsonArray("chunks");
			for (JsonElement e : arr) {
				if (!e.isJsonObject()) {
					continue;
				}
				try {
					JsonObject o = e.getAsJsonObject();
					String dim = o.has("dimension") ? o.get("dimension").getAsString() : "";
					String srv = o.has("server") ? o.get("server").getAsString() : "";
					if (dim.isEmpty()) {
						continue;
					}
					int cx = o.has("chunkX") ? o.get("chunkX").getAsInt() : 0;
					int cz = o.has("chunkZ") ? o.get("chunkZ").getAsInt() : 0;
					int minY = o.has("minY") ? o.get("minY").getAsInt() : -64;
					int maxY = o.has("maxY") ? o.get("maxY").getAsInt() : 0;
					int pct = o.has("percent") ? o.get("percent").getAsInt() : 0;
					String label = o.has("label") ? o.get("label").getAsString() : SusChunk.labelFor(pct);
					int[] counts = readIntArray(o, "counts");
					int[] points = readIntArray(o, "points");
					long at = o.has("scannedAt") ? o.get("scannedAt").getAsLong() : 0L;
					SusChunk sc = new SusChunk(dim, cx, cz, minY, maxY, pct, label, counts, points, at);
					sc.server = srv;
					Map<Long, SusChunk> map = BY_SCOPE.computeIfAbsent(scope(srv, dim), k -> new ConcurrentHashMap<>());
					SusChunk old = map.get(key(cx, cz));
					if (old == null || pct > old.percent) {
						map.put(key(cx, cz), sc);
					}
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not read sus_chunks.json: {}", t.toString());
		}
	}

	private static int[] readIntArray(JsonObject o, String key) {
		int[] out = new int[SusChunk.CATEGORIES];
		if (!o.has(key) || !o.get(key).isJsonArray()) {
			return out;
		}
		JsonArray a = o.getAsJsonArray(key);
		for (int i = 0; i < Math.min(a.size(), out.length); i++) {
			try {
				out[i] = a.get(i).getAsInt();
			} catch (Throwable ignored) {
			}
		}
		return out;
	}

	private static synchronized void save() {
		try {
			Path f = file();
			Files.createDirectories(f.getParent());
			JsonObject root = new JsonObject();
			JsonArray arr = new JsonArray();
			for (Map.Entry<String, Map<Long, SusChunk>> scope : BY_SCOPE.entrySet()) {
				for (SusChunk c : scope.getValue().values()) {
					JsonObject o = new JsonObject();
					o.addProperty("server", c.server == null ? "" : c.server);
					o.addProperty("dimension", c.dimension);
					o.addProperty("chunkX", c.chunkX);
					o.addProperty("chunkZ", c.chunkZ);
					o.addProperty("percent", c.percent);
					o.addProperty("label", c.label);
					o.addProperty("minY", c.minY);
					o.addProperty("maxY", c.maxY);
					JsonArray counts = new JsonArray();
					JsonArray points = new JsonArray();
					for (int i = 0; i < SusChunk.CATEGORIES; i++) {
						counts.add(c.counts[i]);
						points.add(c.points[i]);
					}
					o.add("counts", counts);
					o.add("points", points);
					o.addProperty("scannedAt", c.scannedAt);
					arr.add(o);
				}
			}
			root.add("chunks", arr);
			Path tmp = f.resolveSibling("sus_chunks.json.tmp");
			Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
			lastSaveMs = System.currentTimeMillis();
			dirty = false;
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not save sus_chunks.json: {}", t.toString());
		}
	}

	/** Debounced save — called every client tick from ConfigManager.tick(). */
	public static void tick() {
		if (dirty && System.currentTimeMillis() - lastSaveMs >= 1500L) {
			save();
		}
	}

	public static void requestSave() {
		dirty = true;
	}

	// ------------------------------------------------------------------ data access

	/**
	 * Stores a scan result, keeping the highest percentage ever seen for the chunk
	 * ("permanent peak memory"). A later, lower score (masked chunk, different scan mode)
	 * never overwrites a better finding.
	 */
	public static void put(SusChunk chunk) {
		if (chunk == null) {
			return;
		}
		ensureLoaded();
		String srv = chunk.server == null || chunk.server.isEmpty() ? BaseStore.currentServerKey() : chunk.server;
		chunk.server = srv;
		Map<Long, SusChunk> map = BY_SCOPE.computeIfAbsent(scope(srv, chunk.dimension), k -> new ConcurrentHashMap<>());
		long k = key(chunk.chunkX, chunk.chunkZ);
		SusChunk old = map.get(k);
		if (old != null) {
			if (old.percent > chunk.percent) {
				return; // keep the peak
			}
			if (old.percent == chunk.percent && old.scannedAt > chunk.scannedAt) {
				return;
			}
		}
		map.put(k, chunk);
		dirty = true;
	}

	/** Alias with a clearer name for callers. */
	public static void putPeak(SusChunk chunk) {
		put(chunk);
	}

	public static boolean has(String dimension, int cx, int cz) {
		ensureLoaded();
		Map<Long, SusChunk> map = BY_SCOPE.get(currentScope(dimension));
		return map != null && map.containsKey(key(cx, cz));
	}

	public static void remove(String dimension, int cx, int cz) {
		ensureLoaded();
		Map<Long, SusChunk> map = BY_SCOPE.get(currentScope(dimension));
		if (map != null && map.remove(key(cx, cz)) != null) {
			dirty = true;
		}
	}

	/** All saved peaks for the current server and dimension (sorted by percent descending). */
	public static List<SusChunk> snapshot(String dimension) {
		ensureLoaded();
		Map<Long, SusChunk> map = BY_SCOPE.get(currentScope(dimension));
		if (map == null || map.isEmpty()) {
			return new ArrayList<>();
		}
		return new ArrayList<>(map.values());
	}

	public static int count(String dimension) {
		ensureLoaded();
		Map<Long, SusChunk> map = BY_SCOPE.get(currentScope(dimension));
		return map == null ? 0 : map.size();
	}

	/** Clears only the current server + dimension. */
	public static void clearDimension(String dimension) {
		ensureLoaded();
		if (BY_SCOPE.remove(currentScope(dimension)) != null) {
			dirty = true;
		}
	}

	/** Clears everything for the current server (all dimensions). */
	public static int clearCurrentServer() {
		ensureLoaded();
		String srv = BaseStore.currentServerKey();
		int removed = 0;
		for (String sc : new ArrayList<>(BY_SCOPE.keySet())) {
			if (sc.startsWith(srv + "|")) {
				Map<Long, SusChunk> m = BY_SCOPE.remove(sc);
				if (m != null) {
					removed += m.size();
				}
			}
		}
		if (removed > 0) {
			dirty = true;
			save();
		}
		return removed;
	}

	public static void clear() {
		ensureLoaded();
		BY_SCOPE.clear();
		dirty = true;
		save();
	}

	// ------------------------------------------------------------------ helpers for other modules

	/** Dimension of the world the player is currently in (for callers that only have chunks). */
	public static String currentDimensionKey() {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc != null && mc.level != null) {
				return mc.level.dimension().identifier().toString();
			}
		} catch (Throwable ignored) {
		}
		return "minecraft:overworld";
	}
}
