package dev.nova.client.module.impl.donut;

import dev.nova.client.audio.NovaSounds;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.ui.NotificationManager;
import dev.nova.client.world.BaseStore;
import dev.nova.client.world.FinderStore;
import dev.nova.client.world.GroundUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared chunk scanner for Base Finding point markers (Spawner Finder, Portal Finder,
 * Stash Finder). Runs on loaded client chunks, optionally restricted to blocks below the
 * natural terrain surface, and persists new findings scoped per server + dimension.
 */
public abstract class ChunkFinderModule extends Module {
	private static final int CHUNKS_PER_TICK = 2;
	private static final long RESCAN_INTERVAL_MS = 6000L;
	private static final int MAX_TRACKED_CHUNKS = 30000;

	protected final NumberSetting scanRadius = add(new NumberSetting("Scan Radius", "Chunk radius scanned around you.", 8, 2, 16, 1, " ch"));
	protected final BoolSetting undergroundOnly;
	protected final BoolSetting chatAlert = add(new BoolSetting("Chat Alert", "Send new finding coordinates to chat.", true));
	protected final BoolSetting toastAlert = add(new BoolSetting("Toast Alert", "Show a toast notification for new findings.", true));

	private final Map<Long, Long> lastScan = new HashMap<>();
	private final ArrayDeque<long[]> queue = new ArrayDeque<>();
	private String lastDimension = "";
	private long lastPlayerChunk = Long.MIN_VALUE;
	private int refreshTimer = 0;
	private boolean refreshQueued = true;

	protected ChunkFinderModule(String name, String description, boolean undergroundDefault) {
		super(name, description, Category.BASEFINDING);
		this.undergroundOnly = add(new BoolSetting("Only Below Ground", "Only count blocks strictly below the natural terrain surface (ignores surface / sky builds).", undergroundDefault));
	}

	protected abstract void analyzeChunk(Minecraft mc, LocalPlayer player, LevelChunk chunk, int cx, int cz, String dim, int[] ground);

	public void resetScan() {
		lastScan.clear();
		queue.clear();
		refreshQueued = true;
		refreshTimer = 0;
	}

	@Override
	public void onEnable() {
		resetScan();
		lastPlayerChunk = Long.MIN_VALUE;
	}

	@Override
	public void onDisable() {
		queue.clear();
		lastScan.clear();
	}

	@Override
	public void onTick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (level == null || player == null) {
			return;
		}
		String dim = BaseStore.currentDimension();
		if (!dim.equals(lastDimension)) {
			lastDimension = dim;
			resetScan();
			lastPlayerChunk = Long.MIN_VALUE;
		}
		long now = System.currentTimeMillis();
		long playerChunk = chunkKey(player.chunkPosition().x(), player.chunkPosition().z());
		refreshTimer++;
		boolean moved = false;
		if (playerChunk != lastPlayerChunk) {
			lastPlayerChunk = playerChunk;
			refreshQueued = true;
			moved = true;
		}
		if (refreshTimer >= 40) {
			refreshTimer = 0;
			refreshQueued = true;
		}
		if (refreshQueued) {
			refreshQueued = false;
			enqueueAround(player, now, moved);
		}
		int scanned = 0;
		while (scanned < CHUNKS_PER_TICK && !queue.isEmpty()) {
			long[] c = queue.poll();
			int cx = (int) c[0];
			int cz = (int) c[1];
			long key = chunkKey(cx, cz);
			if (now - lastScan.getOrDefault(key, 0L) < RESCAN_INTERVAL_MS) {
				continue;
			}
			LevelChunk chunk;
			try {
				chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
			} catch (Throwable t) {
				chunk = null;
			}
			if (chunk == null) {
				continue;
			}
			scanned++;
			lastScan.put(key, now);
			try {
				int[] ground = null;
				if (undergroundOnly.get()) {
					int[] map = GroundUtil.surfaceMap(chunk);
					for (int g : map) {
						if (g != Integer.MIN_VALUE) {
							ground = map;
							break;
						}
					}
				}
				analyzeChunk(mc, player, chunk, cx, cz, dim, ground);
			} catch (Throwable ignored) {
			}
		}
		if (lastScan.size() > MAX_TRACKED_CHUNKS) {
			lastScan.clear();
		}
	}

	private void enqueueAround(LocalPlayer player, long now, boolean force) {
		if (!force && !queue.isEmpty()) {
			return;
		}
		int pcx = player.chunkPosition().x();
		int pcz = player.chunkPosition().z();
		int r = (int) Math.round(scanRadius.get());
		List<long[]> list = new ArrayList<>();
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				if (dx * dx + dz * dz > r * r + r) {
					continue;
				}
				int cx = pcx + dx;
				int cz = pcz + dz;
				long key = chunkKey(cx, cz);
				if (now - lastScan.getOrDefault(key, 0L) < RESCAN_INTERVAL_MS) {
					continue;
				}
				list.add(new long[]{cx, cz, (long) dx * dx + (long) dz * dz});
			}
		}
		list.sort(Comparator.comparingLong(a -> a[2]));
		for (long[] c : list) {
			queue.addLast(new long[]{c[0], c[1]});
		}
	}

	protected static boolean belowGround(int wy, int lx, int lz, int[] ground) {
		return ground == null || wy < ground[(lx << 4) | lz];
	}

	/** Reports a new finding; returns true when it was new (not already saved for this chunk). */
	protected boolean report(String type, String subtype, String label, int cx, int cz, int x, int y, int z,
							 int count, int minY, int maxY, String dim, LocalPlayer player) {
		FinderStore.Entry e = new FinderStore.Entry(type, subtype, label, dim, cx, cz, x, y, z, count, minY, maxY, System.currentTimeMillis());
		if (!FinderStore.add(e)) {
			return false;
		}
		if (chatAlert.get() && player != null) {
			double dx = x - player.getX();
			double dz = z - player.getZ();
			String where = BaseStore.formatDistance(Math.hypot(dx, dz)) + " " + BaseStore.compass(dx, dz);
			String msg = "\u00a7b\u00a7l[" + getName() + "]\u00a7r \u00a7f" + label + " \u00a77at \u00a7bX " + x + " Y " + y + " Z " + z
				+ " \u00a77(" + where + ")";
			player.sendSystemMessage(Component.literal(msg));
		}
		if (toastAlert.get()) {
			NotificationManager.toast(getName(), label + " at X " + x + " Y " + y + " Z " + z, NotificationManager.Type.SUCCESS);
		}
		NovaSounds.playFound();
		return true;
	}

	private static long chunkKey(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}
}
