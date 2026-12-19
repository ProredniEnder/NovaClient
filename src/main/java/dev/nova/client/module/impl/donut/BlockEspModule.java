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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Block ESP (base-hunting block scanner): finds valuable / player-made blocks the server has sent
 * in loaded chunks and draws glowing boxes with optional labels and tracers.
 *
 * <p>Useful for spawners, amethyst geode clusters, portals, ancient debris, utility blocks and —
 * while mining — exposed ores. Anti-XRay/anti-ESP on DonutSMP still decides what is actually sent;
 * unmasked chunks (deep scan, Keep Unmasked) reveal the real blocks.</p>
 */
public final class BlockEspModule extends Module {
	private static final long RESCAN_MS = 3500L;
	private static final int CHUNKS_PER_TICK = 2;
	private static final int MAX_PER_CHUNK = 96;

	private static final class Kind {
		final String label;
		final int color;

		Kind(String label, int color) {
			this.label = label;
			this.color = color;
		}
	}

	private static volatile BlockEspModule instance;
	private static volatile List<EspOverlay.Target> snapshot = List.of();

	private final NumberSetting range = add(new NumberSetting("Range", "Block radius scanned around you (loaded chunks only).", 96, 32, 256, 16, "m"));
	private final NumberSetting maxRender = add(new NumberSetting("Max Render", "Maximum number of block boxes drawn at once (nearest first).", 100, 10, 400, 10, ""));
	private final NumberSetting minY = add(new NumberSetting("Min Y", "Lowest Y level scanned.", -64, -64, 0, 16, ""));
	private final NumberSetting maxY = add(new NumberSetting("Max Y", "Highest Y level scanned.", 320, 0, 320, 16, ""));
	private final BoolSetting groupSpawners = add(new BoolSetting("Spawners", "Monster spawners, trial spawners and vaults.", true));
	private final BoolSetting groupAmethyst = add(new BoolSetting("Amethyst", "Budding amethyst and amethyst clusters/buds.", true));
	private final BoolSetting groupPortals = add(new BoolSetting("Portals", "Nether portals, end portals, end gateways and portal frames.", true));
	private final BoolSetting groupDebris = add(new BoolSetting("Ancient Debris", "Ancient debris (Nether).", true));
	private final BoolSetting groupUtility = add(new BoolSetting("Utility Blocks", "Enchanting tables, beacons, lodestones, respawn anchors, conduits.", true));
	private final BoolSetting groupOres = add(new BoolSetting("Valuable Ores", "Diamond, emerald, gold and quartz ores — only what the server actually sends (anti-XRay hides most).", false));
	private final BoolSetting labels = add(new BoolSetting("Labels", "Show block name and distance above each box.", true));
	private final BoolSetting tracers = add(new BoolSetting("Tracers", "Draw a line from the bottom of the screen to each found block.", false));

	private final Map<Long, Long> lastScan = new HashMap<>();
	private final Map<Long, List<EspOverlay.Target>> byChunk = new HashMap<>();
	private final ArrayDeque<long[]> queue = new ArrayDeque<>();
	private String lastDimension = "";
	private long lastPlayerChunk = Long.MIN_VALUE;
	private int refreshTimer = 0;
	private boolean refreshQueued = true;

	public BlockEspModule() {
		super("Block ESP", "Finds spawners, amethyst, portals, ancient debris and utility blocks the server sends.", Category.BASEFINDING);
		instance = this;
	}

	public static boolean isActive() {
		BlockEspModule m = instance;
		return m != null && m.isEnabled();
	}

	public static List<EspOverlay.Target> targets() {
		BlockEspModule m = instance;
		return m != null && m.isEnabled() ? snapshot : List.of();
	}

	public static int maxRender() {
		BlockEspModule m = instance;
		return m == null ? 100 : (int) Math.round(m.maxRender.get());
	}

	public static boolean labels() {
		BlockEspModule m = instance;
		return m != null && m.labels.get();
	}

	public static boolean tracers() {
		BlockEspModule m = instance;
		return m != null && m.tracers.get();
	}

	public static double rangeBlocks() {
		BlockEspModule m = instance;
		return m == null ? 96.0 : m.range.get();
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
		Map<Block, Kind> active = buildTargets();
		if (active.isEmpty()) {
			if (!snapshot.isEmpty()) {
				byChunk.clear();
				snapshot = List.of();
			}
			return;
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
				scanChunk(player, chunk, cx, cz, active);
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

	private Map<Block, Kind> buildTargets() {
		IdentityHashMap<Block, Kind> map = new IdentityHashMap<>(32);
		if (groupSpawners.get()) {
			put(map, Blocks.SPAWNER, "Spawner", 0xFFFF7A59);
			put(map, Blocks.TRIAL_SPAWNER, "Trial Spawner", 0xFFFFB454);
			put(map, Blocks.VAULT, "Vault", 0xFFFFD166);
		}
		if (groupAmethyst.get()) {
			put(map, Blocks.BUDDING_AMETHYST, "Budding Amethyst", 0xFFD580FF);
			put(map, Blocks.AMETHYST_CLUSTER, "Amethyst Cluster", 0xFFB388FF);
			put(map, Blocks.LARGE_AMETHYST_BUD, "Amethyst Bud", 0xFFB388FF);
			put(map, Blocks.MEDIUM_AMETHYST_BUD, "Amethyst Bud", 0xFFB388FF);
			put(map, Blocks.SMALL_AMETHYST_BUD, "Amethyst Bud", 0xFFB388FF);
		}
		if (groupPortals.get()) {
			put(map, Blocks.NETHER_PORTAL, "Nether Portal", 0xFFB06CFF);
			put(map, Blocks.END_PORTAL, "End Portal", 0xFF6CE5FF);
			put(map, Blocks.END_GATEWAY, "End Gateway", 0xFF6CE5FF);
			put(map, Blocks.END_PORTAL_FRAME, "End Portal Frame", 0xFF8BE8A8);
		}
		if (groupDebris.get()) {
			put(map, Blocks.ANCIENT_DEBRIS, "Ancient Debris", 0xFFC98A5B);
		}
		if (groupUtility.get()) {
			put(map, Blocks.ENCHANTING_TABLE, "Enchanting Table", 0xFF7FE08A);
			put(map, Blocks.BEACON, "Beacon", 0xFF6CE5FF);
			put(map, Blocks.LODESTONE, "Lodestone", 0xFFB8C2D6);
			put(map, Blocks.RESPAWN_ANCHOR, "Respawn Anchor", 0xFFFF7A93);
			put(map, Blocks.CONDUIT, "Conduit", 0xFF7FD1FF);
		}
		if (groupOres.get()) {
			put(map, Blocks.DIAMOND_ORE, "Diamond Ore", 0xFF6CE5FF);
			put(map, Blocks.DEEPSLATE_DIAMOND_ORE, "Diamond Ore", 0xFF6CE5FF);
			put(map, Blocks.EMERALD_ORE, "Emerald Ore", 0xFF6BE38A);
			put(map, Blocks.DEEPSLATE_EMERALD_ORE, "Emerald Ore", 0xFF6BE38A);
			put(map, Blocks.GOLD_ORE, "Gold Ore", 0xFFFFD166);
			put(map, Blocks.DEEPSLATE_GOLD_ORE, "Gold Ore", 0xFFFFD166);
			put(map, Blocks.NETHER_GOLD_ORE, "Nether Gold Ore", 0xFFFFD166);
			put(map, Blocks.NETHER_QUARTZ_ORE, "Nether Quartz Ore", 0xFFF0E6D2);
		}
		return map;
	}

	private static void put(Map<Block, Kind> map, Block block, String label, int color) {
		if (block != null) {
			map.put(block, new Kind(label, color));
		}
	}

	private void scanChunk(LocalPlayer player, LevelChunk chunk, int cx, int cz, Map<Block, Kind> active) {
		List<EspOverlay.Target> list = new ArrayList<>();
		double px = player.getX();
		double py = player.getEyePosition().y;
		double pz = player.getZ();
		int yLo = (int) Math.round(Math.min(minY.get(), maxY.get()));
		int yHi = (int) Math.round(Math.max(minY.get(), maxY.get()));
		LevelChunkSection[] sections = chunk.getSections();
		int minSec = chunk.getMinSectionY();
		outer:
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			if (section == null || section.hasOnlyAir()) {
				continue;
			}
			int baseY = (minSec + i) << 4;
			if (baseY + 15 < yLo || baseY > yHi) {
				continue;
			}
			if (!section.maybeHas(state -> active.containsKey(state.getBlock()))) {
				continue;
			}
			for (int ly = 0; ly < 16; ly++) {
				int wy = baseY + ly;
				if (wy < yLo || wy > yHi) {
					continue;
				}
				for (int lx = 0; lx < 16; lx++) {
					for (int lz = 0; lz < 16; lz++) {
						BlockState state = section.getBlockState(lx, ly, lz);
						if (state.isAir()) {
							continue;
						}
						Kind kind = active.get(state.getBlock());
						if (kind == null) {
							continue;
						}
						int wx = (cx << 4) + lx;
						int wz = (cz << 4) + lz;
						double dx = wx + 0.5 - px;
						double dy = wy + 0.5 - py;
						double dz = wz + 0.5 - pz;
						double distSq = dx * dx + dy * dy + dz * dz;
						list.add(new EspOverlay.Target(
							wx + 0.08, wy + 0.05, wz + 0.08,
							wx + 0.92, wy + 0.95, wz + 0.92,
							kind.color, kind.label, distSq));
						if (list.size() >= MAX_PER_CHUNK) {
							break outer;
						}
					}
				}
			}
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

	private static long chunkKey(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}
}
