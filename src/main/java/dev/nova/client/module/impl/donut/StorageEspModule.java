package dev.nova.client.module.impl.donut;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.ui.EspOverlay;
import dev.nova.client.world.BaseStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Storage ESP (Prestige-style, original Nova implementation): outlines revealed storage blocks
 * (chests, trapped chests, ender chests, barrels, shulker boxes, hoppers, dispensers, droppers,
 * furnaces and brewing stands) as glowing 3D boxes with optional labels and tracers.
 *
 * <p>Only blocks the server has actually sent are drawn — on DonutSMP the anti-ESP masks
 * underground storage until you are deep below Y 0 (or the chunk is unmasked), so combine it
 * with a deep scan / Chunk Loader "Keep Unmasked".</p>
 */
public final class StorageEspModule extends Module {
	private static final long RESCAN_MS = 3500L;
	private static final int CHUNKS_PER_TICK = 2;

	private static final class Kind {
		final String label;
		final int color;

		Kind(String label, int color) {
			this.label = label;
			this.color = color;
		}
	}

	private static final Kind CHEST = new Kind("Chest", 0xFFFFB454);
	private static final Kind TRAPPED_CHEST = new Kind("Trapped Chest", 0xFFFF8A5B);
	private static final Kind ENDER_CHEST = new Kind("Ender Chest", 0xFFB388FF);
	private static final Kind BARREL = new Kind("Barrel", 0xFFD7A86E);
	private static final Kind SHULKER = new Kind("Shulker Box", 0xFFFF7AD9);
	private static final Kind HOPPER = new Kind("Hopper", 0xFF9AA9BA);
	private static final Kind DISPENSER = new Kind("Dispenser", 0xFF7FD1FF);
	private static final Kind DROPPER = new Kind("Dropper", 0xFF6CB6FF);
	private static final Kind FURNACE = new Kind("Furnace", 0xFFFF8A65);
	private static final Kind BREWING = new Kind("Brewing Stand", 0xFFFFE07A);

	private static volatile StorageEspModule instance;
	private static volatile List<EspOverlay.Target> snapshot = List.of();

	private final NumberSetting range = add(new NumberSetting("Range", "Block radius scanned around you (loaded chunks only).", 128, 48, 384, 16, "m"));
	private final NumberSetting maxRender = add(new NumberSetting("Max Render", "Maximum number of storage boxes drawn at once (nearest first).", 120, 10, 400, 10, ""));
	private final BoolSetting labels = add(new BoolSetting("Labels", "Show block name and distance above each box.", true));
	private final BoolSetting tracers = add(new BoolSetting("Tracers", "Draw a line from the bottom of the screen to each storage block.", false));

	private final Map<Long, Long> lastScan = new HashMap<>();
	private final Map<Long, List<EspOverlay.Target>> byChunk = new HashMap<>();
	private final ArrayDeque<long[]> queue = new ArrayDeque<>();
	private String lastDimension = "";
	private long lastPlayerChunk = Long.MIN_VALUE;
	private int refreshTimer = 0;
	private boolean refreshQueued = true;

	public StorageEspModule() {
		super("Storage ESP", "Highlights revealed chests, shulkers, barrels and other storage through walls.", Category.BASEFINDING);
		instance = this;
	}

	public static boolean isActive() {
		StorageEspModule m = instance;
		return m != null && m.isEnabled();
	}

	public static List<EspOverlay.Target> targets() {
		StorageEspModule m = instance;
		return m != null && m.isEnabled() ? snapshot : List.of();
	}

	public static int maxRender() {
		StorageEspModule m = instance;
		return m == null ? 120 : (int) Math.round(m.maxRender.get());
	}

	public static boolean labels() {
		StorageEspModule m = instance;
		return m != null && m.labels.get();
	}

	public static boolean tracers() {
		StorageEspModule m = instance;
		return m != null && m.tracers.get();
	}

	public static double rangeBlocks() {
		StorageEspModule m = instance;
		return m == null ? 128.0 : m.range.get();
	}

	@Override
	public void onEnable() {
		resetScan();
	}

	@Override
	public void onDisable() {
		resetScan();
	}

	private void resetScan() {
		lastScan.clear();
		byChunk.clear();
		queue.clear();
		lastPlayerChunk = Long.MIN_VALUE;
		refreshQueued = true;
		refreshTimer = 0;
		snapshot = List.of();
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
			lastScan.clear();
			byChunk.clear();
			queue.clear();
			lastPlayerChunk = Long.MIN_VALUE;
			refreshQueued = true;
		}
		long now = System.currentTimeMillis();
		long playerChunk = chunkKey(player.chunkPosition().x(), player.chunkPosition().z());
		if (playerChunk != lastPlayerChunk) {
			lastPlayerChunk = playerChunk;
			queue.clear();
			refreshQueued = true;
		}
		if (++refreshTimer >= 40) {
			refreshTimer = 0;
			refreshQueued = true;
		}
		if (refreshQueued) {
			refreshQueued = false;
			enqueueAround(player, now);
		}

		int scanned = 0;
		while (scanned < CHUNKS_PER_TICK && !queue.isEmpty()) {
			long[] c = queue.poll();
			int cx = (int) c[0];
			int cz = (int) c[1];
			long key = chunkKey(cx, cz);
			if (now - lastScan.getOrDefault(key, 0L) < RESCAN_MS) {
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
			lastScan.put(key, now);
			scanned++;
			try {
				scanChunk(player, chunk, cx, cz);
			} catch (Throwable ignored) {
			}
		}
		if (scanned > 0) {
			rebuildSnapshot(player);
		}
		if (lastScan.size() > 40000) {
			lastScan.clear();
		}
	}

	private void enqueueAround(LocalPlayer player, long now) {
		int pcx = player.chunkPosition().x();
		int pcz = player.chunkPosition().z();
		int r = Math.max(2, (int) Math.ceil(range.get() / 16.0));
		List<long[]> list = new ArrayList<>();
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				if (dx * dx + dz * dz > r * r + r) {
					continue;
				}
				int cx = pcx + dx;
				int cz = pcz + dz;
				long key = chunkKey(cx, cz);
				if (now - lastScan.getOrDefault(key, 0L) < RESCAN_MS) {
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

	private void scanChunk(LocalPlayer player, LevelChunk chunk, int cx, int cz) {
		List<EspOverlay.Target> list = new ArrayList<>();
		double px = player.getX();
		double py = player.getEyePosition().y;
		double pz = player.getZ();
		for (Map.Entry<BlockPos, ?> e : chunk.getBlockEntities().entrySet()) {
			BlockPos pos = e.getKey();
			Block block = chunk.getBlockState(pos).getBlock();
			Kind kind = classify(block);
			if (kind == null) {
				continue;
			}
			double dx = pos.getX() + 0.5 - px;
			double dy = pos.getY() + 0.5 - py;
			double dz = pos.getZ() + 0.5 - pz;
			double distSq = dx * dx + dy * dy + dz * dz;
			list.add(new EspOverlay.Target(
				pos.getX() + 0.1, pos.getY() + 0.05, pos.getZ() + 0.1,
				pos.getX() + 0.9, pos.getY() + 0.95, pos.getZ() + 0.9,
				kind.color, kind.label, distSq));
		}
		byChunk.put(chunkKey(cx, cz), list);
	}

	private void rebuildSnapshot(LocalPlayer player) {
		int pcx = player.chunkPosition().x();
		int pcz = player.chunkPosition().z();
		int keep = Math.max(3, (int) Math.ceil(range.get() / 16.0) + 2);
		List<EspOverlay.Target> out = new ArrayList<>();
		var it = byChunk.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Long, List<EspOverlay.Target>> e = it.next();
			long key = e.getKey();
			int cx = (int) (key >> 32);
			int cz = (int) key;
			if (Math.abs(cx - pcx) > keep || Math.abs(cz - pcz) > keep) {
				it.remove();
				continue;
			}
			out.addAll(e.getValue());
		}
		snapshot = out;
	}

	private static Kind classify(Block block) {
		if (block == Blocks.CHEST) {
			return CHEST;
		}
		if (block == Blocks.TRAPPED_CHEST) {
			return TRAPPED_CHEST;
		}
		if (block == Blocks.ENDER_CHEST) {
			return ENDER_CHEST;
		}
		if (block == Blocks.BARREL) {
			return BARREL;
		}
		if (block instanceof ShulkerBoxBlock) {
			return SHULKER;
		}
		if (block == Blocks.HOPPER) {
			return HOPPER;
		}
		if (block == Blocks.DISPENSER) {
			return DISPENSER;
		}
		if (block == Blocks.DROPPER) {
			return DROPPER;
		}
		if (block == Blocks.FURNACE || block == Blocks.BLAST_FURNACE || block == Blocks.SMOKER) {
			return FURNACE;
		}
		if (block == Blocks.BREWING_STAND) {
			return BREWING;
		}
		return null;
	}

	private static long chunkKey(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}
}
