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
import net.minecraft.client.multiplayer.ClientLevel;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Shramba zaznanih baz (BaseHunter). Trajno shranjena v config/nova/bases.json,
 * locena po dimenziji in chunk koordinatah.
 */
public final class BaseStore {
	public static final class BaseEntry {
		public String dimension = "";
		public int chunkX;
		public int chunkZ;
		public int x;
		public int y;
		public int z;
		public int score;
		public String signals = "";
		public long foundAt;
		/** Vertical extent of the flagged blocks (used for the 3D chunk box). */
		public int minY;
		public int maxY;
		/** Server address the base was found on (bases never leak between servers). */
		public String server = "";
		/** True for entries found with the current (underground-only) scanner; legacy entries without it are dropped. */
		public boolean underground = true;

		public BaseEntry() {
		}

		public BaseEntry(String dimension, int chunkX, int chunkZ, int x, int y, int z, int score, String signals, long foundAt) {
			this(dimension, chunkX, chunkZ, x, y, z, score, signals, foundAt, y - 6, y + 6);
		}

		public BaseEntry(String dimension, int chunkX, int chunkZ, int x, int y, int z, int score, String signals, long foundAt, int minY, int maxY) {
			this.dimension = dimension;
			this.chunkX = chunkX;
			this.chunkZ = chunkZ;
			this.x = x;
			this.y = y;
			this.z = z;
			this.score = score;
			this.signals = signals == null ? "" : signals;
			this.foundAt = foundAt;
			this.minY = minY;
			this.maxY = maxY;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final List<BaseEntry> ENTRIES = new ArrayList<>();
	private static boolean loaded = false;
	/**
	 * Maximum horizontal distance at which a saved base is considered "nearby".
	 * Scanning itself only covers the loaded chunks around the player (Scan Radius, max 24 chunks = 384 blocks),
	 * so old far-away entries (e.g. from another trip thousands of blocks away) must never appear on the
	 * Base Radar / overlay as if they were found now.
	 */
	public static final double MAX_NEARBY_DISTANCE = 512.0;

	private BaseStore() {
	}

	private static Path file() {
		return ConfigManager.baseDir().resolve("bases.json");
	}

	private static synchronized void ensureLoaded() {
		if (loaded) {
			return;
		}
		loaded = true;
		Path f = file();
		if (!Files.exists(f)) {
			return;
		}
		try {
			JsonElement el = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
			if (el.isJsonObject() && el.getAsJsonObject().has("bases")) {
				JsonArray arr = el.getAsJsonObject().getAsJsonArray("bases");
				for (JsonElement e : arr) {
					if (!e.isJsonObject()) {
						continue;
					}
					JsonObject o = e.getAsJsonObject();
					BaseEntry b = new BaseEntry();
					b.dimension = o.has("dimension") ? o.get("dimension").getAsString() : "";
					b.chunkX = o.has("chunkX") ? o.get("chunkX").getAsInt() : 0;
					b.chunkZ = o.has("chunkZ") ? o.get("chunkZ").getAsInt() : 0;
					b.x = o.has("x") ? o.get("x").getAsInt() : 0;
					b.y = o.has("y") ? o.get("y").getAsInt() : 64;
					b.z = o.has("z") ? o.get("z").getAsInt() : 0;
					b.score = o.has("score") ? o.get("score").getAsInt() : 0;
					b.signals = o.has("signals") ? o.get("signals").getAsString() : "";
					b.foundAt = o.has("foundAt") ? o.get("foundAt").getAsLong() : 0L;
					b.minY = o.has("minY") ? o.get("minY").getAsInt() : b.y - 6;
					b.maxY = o.has("maxY") ? o.get("maxY").getAsInt() : b.y + 6;
					if (b.maxY < b.minY) {
						b.maxY = b.minY;
					}
					// legacy entries (from before the underground-only / per-server scanner) are discarded
					if (!o.has("underground") || !o.get("underground").getAsBoolean() || !o.has("server")) {
						continue;
					}
					b.underground = true;
					b.server = o.get("server").getAsString();
					ENTRIES.add(b);
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not read bases.json: {}", t.toString());
		}
	}

	private static synchronized void save() {
		try {
			Path f = file();
			Files.createDirectories(f.getParent());
			JsonObject root = new JsonObject();
			JsonArray arr = new JsonArray();
			for (BaseEntry b : ENTRIES) {
				JsonObject o = new JsonObject();
				o.addProperty("dimension", b.dimension);
				o.addProperty("chunkX", b.chunkX);
				o.addProperty("chunkZ", b.chunkZ);
				o.addProperty("x", b.x);
				o.addProperty("y", b.y);
				o.addProperty("z", b.z);
				o.addProperty("score", b.score);
				o.addProperty("signals", b.signals);
				o.addProperty("foundAt", b.foundAt);
				o.addProperty("minY", b.minY);
				o.addProperty("maxY", b.maxY);
				o.addProperty("server", b.server == null ? "" : b.server);
				o.addProperty("underground", b.underground);
				arr.add(o);
			}
			root.add("bases", arr);
			Path tmp = f.resolveSibling("bases.json.tmp");
			Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not save bases.json: {}", t.toString());
		}
	}

	public static String currentDimension() {
		try {
			ClientLevel level = Minecraft.getInstance().level;
			if (level != null) {
				return level.dimension().identifier().toString();
			}
		} catch (Throwable ignored) {
		}
		return "minecraft:overworld";
	}

	/** Key of the server the player is currently connected to ("local" for singleplayer). */
	public static String currentServerKey() {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc != null) {
				if (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null && !mc.getCurrentServer().ip.isBlank()) {
					return mc.getCurrentServer().ip.toLowerCase(java.util.Locale.ROOT);
				}
				if (mc.hasSingleplayerServer()) {
					return "local";
				}
			}
		} catch (Throwable ignored) {
		}
		return "local";
	}

	public static synchronized boolean contains(String dimension, int chunkX, int chunkZ) {
		ensureLoaded();
		String srv = currentServerKey();
		for (BaseEntry b : ENTRIES) {
			if (b.chunkX == chunkX && b.chunkZ == chunkZ && b.dimension.equals(dimension) && srv.equals(b.server)) {
				return true;
			}
		}
		return false;
	}

	public static synchronized void add(BaseEntry entry) {
		ensureLoaded();
		if (entry == null) {
			return;
		}
		if (entry.server == null || entry.server.isEmpty()) {
			entry.server = currentServerKey();
		}
		if (contains(entry.dimension, entry.chunkX, entry.chunkZ)) {
			return;
		}
		ENTRIES.add(entry);
		save();
	}

	/** Entries found on the server the player is currently connected to. */
	public static synchronized List<BaseEntry> all() {
		ensureLoaded();
		String srv = currentServerKey();
		List<BaseEntry> out = new ArrayList<>();
		for (BaseEntry b : ENTRIES) {
			if (srv.equals(b.server)) {
				out.add(b);
			}
		}
		return out;
	}

	public static synchronized int count() {
		return all().size();
	}

	public static synchronized int clear() {
		ensureLoaded();
		int n = ENTRIES.size();
		ENTRIES.clear();
		save();
		return n;
	}

	public static synchronized int removeAt(int index) {
		ensureLoaded();
		if (index < 0 || index >= ENTRIES.size()) {
			return 0;
		}
		ENTRIES.remove(index);
		save();
		return ENTRIES.size();
	}

	/** Nearest saved base in the current dimension within `maxDistance` blocks (ignores far-away entries). */
	public static synchronized BaseEntry nearest(String dimension, double px, double pz, double maxDistance) {
		ensureLoaded();
		BaseEntry best = null;
		double bestDist = maxDistance <= 0 ? Double.MAX_VALUE : maxDistance * maxDistance;
		boolean limited = maxDistance > 0;
		String srv = currentServerKey();
		for (BaseEntry b : ENTRIES) {
			if (!b.dimension.equals(dimension) || !srv.equals(b.server)) {
				continue;
			}
			double dx = b.x - px;
			double dz = b.z - pz;
			double d = dx * dx + dz * dz;
			if (limited && d > bestDist) {
				continue;
			}
			if (best == null || d < bestDist) {
				bestDist = d;
				best = b;
			}
		}
		return best;
	}

	/** Nearest saved base within {@link #MAX_NEARBY_DISTANCE} blocks. */
	public static BaseEntry nearest(String dimension, double px, double pz) {
		return nearest(dimension, px, pz, MAX_NEARBY_DISTANCE);
	}

	/** Saved bases in this dimension within `maxDistance` blocks of the player, nearest first. */
	public static synchronized List<BaseEntry> nearby(String dimension, double px, double pz, double maxDistance) {
		ensureLoaded();
		String srv = currentServerKey();
		double maxSq = maxDistance * maxDistance;
		List<BaseEntry> out = new ArrayList<>();
		for (BaseEntry b : ENTRIES) {
			if (!b.dimension.equals(dimension) || !srv.equals(b.server)) {
				continue;
			}
			double dx = b.x - px;
			double dz = b.z - pz;
			if (dx * dx + dz * dz <= maxSq) {
				out.add(b);
			}
		}
		out.sort((a, b) -> Double.compare(distance(a, px, pz), distance(b, px, pz)));
		return out;
	}

	public static double distance(BaseEntry b, double px, double pz) {
		return Math.hypot(b.x - px, b.z - pz);
	}

	/** Smer neba (N, NE, E, SE, S, SW, W, NW) iz vektorja dx/dz (SV = +Z, V = +X). */
	public static String compass(double dx, double dz) {
		if (Math.abs(dx) < 1.0E-6 && Math.abs(dz) < 1.0E-6) {
			return "here";
		}
		double deg = Math.toDegrees(Math.atan2(dx, -dz));
		int idx = (int) Math.floor(((deg + 360.0) % 360.0 + 22.5) / 45.0) % 8;
		String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
		return names[idx];
	}

	public static String formatDistance(double blocks) {
		if (blocks >= 1000.0) {
			return Math.round(blocks / 100.0) / 10.0 + "k";
		}
		return Math.round(blocks) + "m";
	}

	/** Odstrani morebitne podvojene vnose (npr. po rocnem urejanju datoteke). */
	public static synchronized void dedupe() {
		ensureLoaded();
		Iterator<BaseEntry> it = ENTRIES.iterator();
		List<String> seen = new ArrayList<>();
		boolean changed = false;
		while (it.hasNext()) {
			BaseEntry b = it.next();
			String key = b.dimension + "|" + b.chunkX + "|" + b.chunkZ;
			if (seen.contains(key)) {
				it.remove();
				changed = true;
			} else {
				seen.add(key);
			}
		}
		if (changed) {
			save();
		}
	}
}
