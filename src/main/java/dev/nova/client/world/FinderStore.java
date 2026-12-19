package dev.nova.client.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nova.client.NovaClient;
import dev.nova.client.config.ConfigManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Persistent store for Base Finding point markers (spawners, portals, stashes).
 * Saved in config/nova/finders.json, scoped per server and dimension so findings
 * never leak between servers.
 */
public final class FinderStore {
	public static final class Entry {
		public String type = "";
		public String subtype = "";
		public String label = "";
		public String server = "";
		public String dimension = "";
		public int x;
		public int y;
		public int z;
		public int chunkX;
		public int chunkZ;
		public int count;
		public int minY;
		public int maxY;
		public long foundAt;

		public Entry() {
		}

		public Entry(String type, String subtype, String label, String dimension, int chunkX, int chunkZ,
					 int x, int y, int z, int count, int minY, int maxY, long foundAt) {
			this.type = type;
			this.subtype = subtype;
			this.label = label;
			this.dimension = dimension;
			this.chunkX = chunkX;
			this.chunkZ = chunkZ;
			this.x = x;
			this.y = y;
			this.z = z;
			this.count = count;
			this.minY = minY;
			this.maxY = maxY;
			this.foundAt = foundAt;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final List<Entry> ENTRIES = new ArrayList<>();
	private static final int MAX_ENTRIES = 8000;
	private static boolean loaded = false;

	private FinderStore() {
	}

	private static Path file() {
		return ConfigManager.baseDir().resolve("finders.json");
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
			if (el.isJsonObject() && el.getAsJsonObject().has("finders")) {
				JsonArray arr = el.getAsJsonObject().getAsJsonArray("finders");
				for (JsonElement e : arr) {
					if (!e.isJsonObject()) {
						continue;
					}
					JsonObject o = e.getAsJsonObject();
					Entry b = new Entry();
					b.type = o.has("type") ? o.get("type").getAsString() : "";
					b.subtype = o.has("subtype") ? o.get("subtype").getAsString() : b.type;
					b.label = o.has("label") ? o.get("label").getAsString() : "";
					b.server = o.has("server") ? o.get("server").getAsString() : "";
					b.dimension = o.has("dimension") ? o.get("dimension").getAsString() : "";
					b.x = o.has("x") ? o.get("x").getAsInt() : 0;
					b.y = o.has("y") ? o.get("y").getAsInt() : 64;
					b.z = o.has("z") ? o.get("z").getAsInt() : 0;
					b.chunkX = o.has("chunkX") ? o.get("chunkX").getAsInt() : 0;
					b.chunkZ = o.has("chunkZ") ? o.get("chunkZ").getAsInt() : 0;
					b.count = o.has("count") ? o.get("count").getAsInt() : 1;
					b.minY = o.has("minY") ? o.get("minY").getAsInt() : b.y;
					b.maxY = o.has("maxY") ? o.get("maxY").getAsInt() : b.y;
					b.foundAt = o.has("foundAt") ? o.get("foundAt").getAsLong() : 0L;
					if (!b.type.isBlank() && !b.server.isBlank()) {
						ENTRIES.add(b);
					}
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not read finders.json: {}", t.toString());
		}
	}

	private static synchronized void save() {
		try {
			Path f = file();
			Files.createDirectories(f.getParent());
			JsonObject root = new JsonObject();
			JsonArray arr = new JsonArray();
			for (Entry b : ENTRIES) {
				JsonObject o = new JsonObject();
				o.addProperty("type", b.type);
				o.addProperty("subtype", b.subtype);
				o.addProperty("label", b.label);
				o.addProperty("server", b.server);
				o.addProperty("dimension", b.dimension);
				o.addProperty("x", b.x);
				o.addProperty("y", b.y);
				o.addProperty("z", b.z);
				o.addProperty("chunkX", b.chunkX);
				o.addProperty("chunkZ", b.chunkZ);
				o.addProperty("count", b.count);
				o.addProperty("minY", b.minY);
				o.addProperty("maxY", b.maxY);
				o.addProperty("foundAt", b.foundAt);
				arr.add(o);
			}
			root.add("finders", arr);
			Path tmp = f.resolveSibling("finders.json.tmp");
			Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not save finders.json: {}", t.toString());
		}
	}

	private static boolean matchesScope(Entry b, String server) {
		return server.equals(b.server);
	}

	/** Adds an entry unless the same point type already exists in this chunk on this server/dimension. */
	public static synchronized boolean add(Entry entry) {
		ensureLoaded();
		if (entry == null || entry.type == null || entry.type.isBlank()) {
			return false;
		}
		if (entry.server == null || entry.server.isBlank()) {
			entry.server = BaseStore.currentServerKey();
		}
		if (entry.subtype == null || entry.subtype.isBlank()) {
			entry.subtype = entry.type;
		}
		String srv = BaseStore.currentServerKey();
		entry.server = srv;
		for (Entry b : ENTRIES) {
			if (b.type.equals(entry.type) && b.subtype.equals(entry.subtype)
				&& b.chunkX == entry.chunkX && b.chunkZ == entry.chunkZ
				&& b.dimension.equals(entry.dimension) && b.server.equals(srv)) {
				return false;
			}
		}
		if (ENTRIES.size() >= MAX_ENTRIES) {
			ENTRIES.remove(0);
		}
		ENTRIES.add(entry);
		save();
		return true;
	}

	/** Entries for the current server, optionally filtered by type ("spawner", "portal", "stash"). */
	public static synchronized List<Entry> current(String type) {
		ensureLoaded();
		String srv = BaseStore.currentServerKey();
		List<Entry> out = new ArrayList<>();
		for (Entry b : ENTRIES) {
			if (matchesScope(b, srv) && (type == null || type.isBlank() || b.type.equals(type))) {
				out.add(b);
			}
		}
		return out;
	}

	public static synchronized List<Entry> nearest(String type, String dimension, double px, double pz, int limit) {
		ensureLoaded();
		String srv = BaseStore.currentServerKey();
		List<Entry> out = new ArrayList<>();
		for (Entry b : ENTRIES) {
			if (matchesScope(b, srv) && b.dimension.equals(dimension) && (type == null || b.type.equals(type))) {
				out.add(b);
			}
		}
		out.sort(Comparator.comparingDouble(b -> Math.hypot(b.x - px, b.z - pz)));
		if (out.size() > limit) {
			return new ArrayList<>(out.subList(0, limit));
		}
		return out;
	}

	/** Clears entries for the current server (all or one type). Returns removed count. */
	public static synchronized int clearCurrent(String type) {
		ensureLoaded();
		String srv = BaseStore.currentServerKey();
		int before = ENTRIES.size();
		ENTRIES.removeIf(b -> matchesScope(b, srv) && (type == null || type.isBlank() || b.type.equals(type)));
		int removed = before - ENTRIES.size();
		if (removed > 0) {
			save();
		}
		return removed;
	}

	public static int typeCount(String type) {
		ensureLoaded();
		String srv = BaseStore.currentServerKey();
		int n = 0;
		for (Entry b : ENTRIES) {
			if (matchesScope(b, srv) && b.type.equals(type)) {
				n++;
			}
		}
		return n;
	}
}
