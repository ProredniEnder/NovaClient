package dev.nova.client.module.impl.donut;

import dev.nova.client.NovaClient;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.hud.HudManager;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.world.BaseStore;
import dev.nova.client.world.SusChunk;
import dev.nova.client.world.SusChunkStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Sus Chunks (Base Finding): za vsak chunk v radiju izračuna odstotek verjetnosti,
 * da je v njem baza — iz strojev/redstone, shrambe, grajenih blokov, luči in farm.
 * Rezultati se prikažejo kot 3D obris chunkov + info kartica + odstotek (overlay)
 * in v HUD listi "Sus Chunks".
 */
public final class SusChunksModule extends Module {
	private static final int CHUNKS_PER_TICK = 2;
	private static final int SCAN_MIN_Y = -64;
	private static final int SCAN_MAX_Y = 120;
	private static final double[] PER_BLOCK = {0.25, 3.5, 0.45, 1.5, 2.0};
	private static final int[] CAPS = {85, 70, 55, 25, 25};

	private static volatile boolean active = false;
	private static volatile boolean showBoxes = true;
	private static volatile boolean showCard = true;
	private static volatile boolean showPill = true;

	private static final IdentityHashMap<Block, Integer> RULES = new IdentityHashMap<>();
	private static final Set<String> MACHINE_PATHS = Set.of(
		"hopper", "dispenser", "dropper", "furnace", "blast_furnace", "smoker", "brewing_stand", "enchanting_table",
		"anvil", "chipped_anvil", "damaged_anvil", "beacon", "lodestone", "respawn_anchor", "redstone_wire",
		"redstone_torch", "redstone_wall_torch", "redstone_lamp", "repeater", "comparator", "observer", "piston",
		"sticky_piston", "piston_head", "daylight_detector", "lever", "tripwire_hook", "target", "note_block", "jukebox",
		"spawner", "trial_spawner", "vault", "crafter",
		// workstations (surface-visible base evidence, like other DonutSMP chunk finders)
		"crafting_table", "smithing_table", "loom", "stonecutter", "grindstone", "cartography_table", "fletching_table",
		"lectern", "composter", "cauldron", "water_cauldron", "lava_cauldron", "powder_snow_cauldron");
	/** Surface-visible farm blocks (crops, farmland, stems, hay). */
	private static final Set<String> FARM_PATHS = Set.of(
		"beehive", "honey_block", "melon", "pumpkin", "farmland", "wheat", "carrots", "potatoes", "beetroots",
		"sugar_cane", "nether_wart", "sweet_berry_bush", "hay_block", "pumpkin_stem", "melon_stem",
		"attached_pumpkin_stem", "attached_melon_stem", "cocoa", "torchflower_crop", "pitcher_crop");
	private static final Set<String> LIGHT_PATHS = Set.of(
		"glowstone", "shroomlight", "sea_lantern", "ochre_froglight", "verdant_froglight", "pearlescent_froglight",
		"lantern", "soul_lantern", "campfire", "soul_campfire", "jack_o_lantern", "torch", "wall_torch", "soul_torch",
		"soul_wall_torch", "sea_pickle", "end_rod");
	private static final String[] BUILT_TOKENS = {
		"planks", "_stairs", "_slab", "_wall", "_fence", "_door", "_trapdoor", "stone_bricks", "concrete", "terracotta",
		"glass", "wool", "carpet", "quartz", "smooth_", "bricks", "iron_block", "gold_block", "diamond_block",
		"emerald_block", "lapis_block", "redstone_block", "coal_block", "netherite_block", "hay_block",
		"dried_kelp_block", "bookshelf"
	};
	private static final String[] BUILT_EXCLUDE = {
		"copper", "tuff", "deepslate_brick", "deepslate_tile", "polished_deepslate", "mossy", "prismarine", "purpur",
		"end_stone", "blackstone", "nether_brick", "resin", "pale_"
	};

	static {
		try {
			for (Block block : BuiltInRegistries.BLOCK) {
				Identifier id = BuiltInRegistries.BLOCK.getKey(block);
				if (id == null || !"minecraft".equals(id.getNamespace())) {
					continue;
				}
				int kind = classify(id.getPath());
				if (kind >= 0) {
					RULES.put(block, kind);
				}
			}
			NovaClient.LOGGER.info("[Nova] SusChunks rules: {} blocks classified", RULES.size());
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] SusChunks rule init failed: {}", t.toString());
		}
	}

	/** Rule category of a block (SusChunk.*), or -1 if the block is not classified. Used by GroundUtil. */
	public static int ruleKind(Block block) {
		Integer k = RULES.get(block);
		return k == null ? -1 : k;
	}

	private static int classify(String p) {
		if (p.equals("chest") || p.equals("trapped_chest") || p.equals("ender_chest") || p.equals("barrel") || p.endsWith("shulker_box")) {
			return SusChunk.STORAGE;
		}
		if (FARM_PATHS.contains(p)) {
			return SusChunk.FARMS;
		}
		if (MACHINE_PATHS.contains(p) || p.endsWith("_pressure_plate") || p.endsWith("_button")) {
			return SusChunk.MACHINES;
		}
		if (LIGHT_PATHS.contains(p)) {
			return SusChunk.LIGHT;
		}
		for (String ex : BUILT_EXCLUDE) {
			if (p.contains(ex)) {
				return -1;
			}
		}
		// surface clues: dug-out deepslate/cobble (tunnels), obsidian portals, shaft blocks, markers
		if (p.equals("cobblestone") || p.equals("cobbled_deepslate") || p.equals("obsidian") || p.equals("ladder")
			|| p.equals("scaffolding") || p.equals("chain") || p.equals("iron_bars") || p.endsWith("_sign")
			|| p.contains("banner") || p.endsWith("_bed")) {
			return SusChunk.BUILT;
		}
		for (String tok : BUILT_TOKENS) {
			if (p.contains(tok)) {
				return SusChunk.BUILT;
			}
		}
		return -1;
	}

	private final NumberSetting scanRadius = add(new NumberSetting("Scan Radius", "Chunk radius scanned around you.", 10, 4, 24, 1, " ch"));
	private final NumberSetting minPercent = add(new NumberSetting("Min Percent", "Only chunks at or above this base chance are flagged.", 35, 10, 90, 1, "%"));
	private final BoolSetting undergroundOnly = add(new BoolSetting("Only Below Ground", "Restrict the scan to blocks under the natural terrain surface. OFF (default) = score everything the server actually sends (surface evidence, like other DonutSMP chunk finders).", false));
	private final BoolSetting boxes = add(new BoolSetting("Show Boxes", "Draw a 3D outline around suspicious chunks in the world.", true));
	private final BoolSetting card = add(new BoolSetting("Show Info Card", "Floating card with chance and score breakdown near the chunk.", true));
	private final BoolSetting pill = add(new BoolSetting("Show Pill", "Small 'Base 99%' pill above the hotbar.", true));

	/** Chunks are re-analysed after this much time so data revealed later (anti-ESP unmask) is picked up. */
	private static final long RESCAN_INTERVAL_MS = 5000L;
	private static final int MAX_TRACKED_CHUNKS = 40000;

	private final java.util.Map<Long, Long> lastScan = new java.util.HashMap<>();
	private final ArrayDeque<long[]> queue = new ArrayDeque<>();
	private String lastDimension = "";
	private long lastPlayerChunk = Long.MIN_VALUE;
	private int refreshTimer = 0;
	private boolean refreshQueued = true;

	public SusChunksModule() {
		super("Sus Chunks", "Beta — currently inactive while the chunk scoring rework is finished.", Category.BASEFINDING);
		markBeta();
	}

	public static boolean isActive() {
		return false;
	}

	public static boolean showBoxes() {
		return false;
	}

	public static boolean showCard() {
		return false;
	}

	public static boolean showPill() {
		return false;
	}

	public void resetScan() {
		lastScan.clear();
		queue.clear();
		refreshQueued = true;
		refreshTimer = 0;
	}

	@Override
	public void onEnable() {
		// Beta: kept in the module list as a placeholder, scanning is disabled.
		active = false;
		showBoxes = false;
		showCard = false;
		showPill = false;
	}

	@Override
	public void onDisable() {
		active = false;
		queue.clear();
		lastScan.clear();
		// findings are kept in the permanent peak memory (SusChunkStore), so re-enabling restores them
	}

	@Override
	public void onTick(Minecraft mc) {
		if (!active) {
			return;
		}
		showBoxes = false;
		showCard = false;
		showPill = false;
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

		int scannedNow = 0;
		while (scannedNow < CHUNKS_PER_TICK && !queue.isEmpty()) {
			long[] c = queue.poll();
			int cx = (int) c[0];
			int cz = (int) c[1];
			long key = chunkKey(cx, cz);
			long last = lastScan.getOrDefault(key, 0L);
			if (now - last < RESCAN_INTERVAL_MS) {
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
			scannedNow++;
			lastScan.put(key, now);
			try {
				analyze(level, chunk, cx, cz, dim);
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

	private void analyze(ClientLevel level, LevelChunk chunk, int cx, int cz, String dim) {
		int[] counts = new int[SusChunk.CATEGORIES];
		int[] yLoArr = {Integer.MAX_VALUE};
		int[] yHiArr = {Integer.MIN_VALUE};
		// Underground Only: natural ground surface for every column; blocks at/above it (surface/sky builds) are ignored.
		boolean underground = undergroundOnly.get();
		int[] ground = null;
		int minGround = Integer.MAX_VALUE;
		int maxGround = Integer.MIN_VALUE;
		if (underground) {
			ground = dev.nova.client.world.GroundUtil.surfaceMap(chunk);
			for (int g : ground) {
				if (g != Integer.MIN_VALUE) {
					minGround = Math.min(minGround, g);
					maxGround = Math.max(maxGround, g);
				}
			}
			if (maxGround == Integer.MIN_VALUE) {
				underground = false; // no terrain in this chunk — fall back to a normal scan
				ground = null;
			}
		}
		int minS = chunk.getMinSectionY();
		int fromSec = Math.max(minS, SCAN_MIN_Y >> 4);
		int toSec = Math.min(minS + chunk.getSections().length - 1, SCAN_MAX_Y >> 4);
		for (int secY = fromSec; secY <= toSec; secY++) {
			int bottom = secY << 4;
			LevelChunkSection section = chunk.getSection(secY - minS);
			if (section == null || section.hasOnlyAir()) {
				continue;
			}
			boolean deep = bottom < 0;
			if (underground) {
				if (bottom >= maxGround) {
					continue; // whole section is at/above the highest ground column
				}
				if (bottom + 15 >= minGround) {
					// mixed section: per-block pass, count only blocks strictly below their column's ground
					for (int ly = 0; ly < 16; ly++) {
						int wy = bottom + ly;
						if (wy < SCAN_MIN_Y || wy > SCAN_MAX_Y) {
							continue;
						}
						for (int lx = 0; lx < 16; lx++) {
							int gBase = lx << 4;
							for (int lz = 0; lz < 16; lz++) {
								if (wy >= ground[gBase | lz]) {
									continue;
								}
								BlockState st = section.getBlockState(lx, ly, lz);
								if (st.isAir()) {
									continue;
								}
								Integer kind = RULES.get(st.getBlock());
								if (kind == null || (kind == SusChunk.LIGHT && !deep)) {
									continue;
								}
								counts[kind]++;
								if (wy < yLoArr[0]) {
									yLoArr[0] = wy;
								}
								if (wy > yHiArr[0]) {
									yHiArr[0] = wy;
								}
							}
						}
					}
					continue;
				}
			}
			int[] hits = {0};
			section.getStates().count((BlockState state, int count) -> {
				if (state == null || state.isAir()) {
					return;
				}
				Integer kind = RULES.get(state.getBlock());
				if (kind == null) {
					return;
				}
				if (kind == SusChunk.LIGHT && !deep) {
					return;
				}
				counts[kind] += count;
				hits[0] += count;
			});
			if (hits[0] > 0) {
				// natancen razpon Y med najdenimi bloki (samo v sekcijah z zadetki)
				for (int ly = 0; ly < 16; ly++) {
					boolean rowHit = false;
					for (int lx = 0; lx < 16 && !rowHit; lx++) {
						for (int lz = 0; lz < 16; lz++) {
							Integer kind = RULES.get(section.getBlockState(lx, ly, lz).getBlock());
							if (kind != null && (kind != SusChunk.LIGHT || deep)) {
								rowHit = true;
								break;
							}
						}
					}
					if (rowHit) {
						int wy = bottom + ly;
						if (wy >= SCAN_MIN_Y && wy <= SCAN_MAX_Y) {
							yLoArr[0] = Math.min(yLoArr[0], wy);
							yHiArr[0] = Math.max(yHiArr[0], wy);
						}
					}
				}
			}
		}
		int total = 0;
		boolean any = false;
		int[] points = new int[SusChunk.CATEGORIES];
		for (int i = 0; i < SusChunk.CATEGORIES; i++) {
			if (counts[i] > 0) {
				points[i] = (int) Math.min(CAPS[i], Math.round(counts[i] * PER_BLOCK[i]));
				total += points[i];
				any = true;
			}
		}
		if (!any || total <= 0) {
			return; // peak memory: keep whatever was found here earlier
		}
		int pct = (int) Math.round(100.0 * (1.0 - Math.exp(-total / 45.0)));
		pct = Math.max(0, Math.min(99, pct));
		if (counts[SusChunk.MACHINES] == 0 && counts[SusChunk.STORAGE] == 0) {
			pct = Math.min(pct, 34); // samo grajeni bloki (npr. vas) niso dovolj za visok odstotek
		}
		if (pct < (int) Math.round(minPercent.get())) {
			return; // below threshold — do not erase a higher peak saved earlier
		}
		int yLo = yLoArr[0] == Integer.MAX_VALUE ? Math.max(SCAN_MIN_Y, (int) level.getMinY()) : yLoArr[0];
		int yHi = yHiArr[0] == Integer.MIN_VALUE ? yLo : yHiArr[0];
		SusChunk sc = new SusChunk(dim, cx, cz, yLo, yHi, pct, SusChunk.labelFor(pct), counts, points, System.currentTimeMillis());
		SusChunkStore.put(sc);
	}

	private static long chunkKey(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}
}
