package dev.nova.client.module.impl.donut;

import dev.nova.client.audio.NovaSounds;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.hud.HudManager;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import dev.nova.client.ui.NotificationManager;
import dev.nova.client.world.BaseStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.BlastFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.KelpPlantBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SmokerBlock;
import net.minecraft.world.level.block.SpawnerBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TrialSpawnerBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * BaseHunter za DonutSMP: pregleduje naložene chunke v radiju in oceni
 * "base potential" iz igralčevih blokov (shrambe, redstone, čebelnjaki,
 * ametist, globoke luči ...). Oznake shrani v config/nova/bases.json in
 * sporoči koordinate v chat + toast.
 */
public final class BaseHunterModule extends Module {
	private record Rule(String label, String group, int weight, int cap) {
	}

	private static final int CHUNKS_PER_TICK = 2;
	private static volatile boolean active = false;

	private static final Map<Block, Rule> RULES = new IdentityHashMap<>();
	private static final Map<String, Rule> RULE_BY_LABEL = new HashMap<>();

	private static void direct(Block block, String label, String group, int weight, int cap) {
		Rule r = new Rule(label, group, weight, cap);
		RULES.put(block, r);
		RULE_BY_LABEL.put(label, r);
	}

	private static void family(String label, String group, int weight, int cap) {
		RULE_BY_LABEL.put(label, new Rule(label, group, weight, cap));
	}

	static {
		try {
			// --- shramba
			direct(Blocks.CHEST, "chest", "storage", 6, 5);
			direct(Blocks.TRAPPED_CHEST, "trapped chest", "storage", 6, 4);
			direct(Blocks.BARREL, "barrel", "storage", 5, 5);
			direct(Blocks.HOPPER, "hopper", "storage", 5, 5);
			direct(Blocks.DISPENSER, "dispenser", "storage", 4, 4);
			direct(Blocks.DROPPER, "dropper", "storage", 4, 4);
			direct(Blocks.FURNACE, "furnace", "storage", 3, 4);
			direct(Blocks.BLAST_FURNACE, "blast furnace", "storage", 3, 3);
			direct(Blocks.SMOKER, "smoker", "storage", 3, 3);
			direct(Blocks.ENDER_CHEST, "ender chest", "storage", 6, 3);
			direct(Blocks.SPAWNER, "spawner", "storage", 3, 3);
			direct(Blocks.TRIAL_SPAWNER, "trial spawner", "storage", 4, 2);
			direct(Blocks.VAULT, "vault", "storage", 4, 2);
			direct(Blocks.DECORATED_POT, "decorated pot", "storage", 2, 3);
			family("shulker box", "storage", 7, 5);
			// --- baza / utility
			direct(Blocks.ENCHANTING_TABLE, "enchanting table", "storage", 5, 2);
			family("anvil", "storage", 3, 3);
			direct(Blocks.BEACON, "beacon", "storage", 10, 2);
			direct(Blocks.LODESTONE, "lodestone", "storage", 5, 2);
			direct(Blocks.RESPAWN_ANCHOR, "respawn anchor", "storage", 4, 2);
			direct(Blocks.BREWING_STAND, "brewing stand", "storage", 3, 2);
			direct(Blocks.NETHER_PORTAL, "nether portal", "storage", 4, 2);
			direct(Blocks.END_PORTAL_FRAME, "end portal", "storage", 8, 2);
			direct(Blocks.JUKEBOX, "jukebox", "storage", 3, 2);
			direct(Blocks.NOTE_BLOCK, "note block", "storage", 2, 3);
			direct(Blocks.CAKE, "cake", "storage", 3, 2);
			direct(Blocks.BOOKSHELF, "bookshelf", "storage", 1, 8);
			direct(Blocks.CHISELED_BOOKSHELF, "chiseled bookshelf", "storage", 2, 6);
			direct(Blocks.TARGET, "target", "storage", 2, 3);
			family("bed", "storage", 2, 4);
			// --- workstations (player-placed utility blocks)
			direct(Blocks.CRAFTING_TABLE, "crafting table", "workstations", 2, 3);
			direct(Blocks.SMITHING_TABLE, "smithing table", "workstations", 2, 2);
			direct(Blocks.GRINDSTONE, "grindstone", "workstations", 2, 2);
			direct(Blocks.STONECUTTER, "stonecutter", "workstations", 2, 2);
			direct(Blocks.LOOM, "loom", "workstations", 2, 2);
			direct(Blocks.CARTOGRAPHY_TABLE, "cartography table", "workstations", 2, 2);
			direct(Blocks.FLETCHING_TABLE, "fletching table", "workstations", 2, 2);
			direct(Blocks.LECTERN, "lectern", "workstations", 2, 2);
			direct(Blocks.COMPOSTER, "composter", "workstations", 2, 2);
			// --- redstone
			direct(Blocks.CRAFTER, "crafter", "redstone", 3, 2);
			family("redstone dust", "redstone", 1, 8);
			family("redstone torch", "redstone", 2, 4);
			direct(Blocks.REDSTONE_LAMP, "redstone lamp", "redstone", 2, 3);
			family("repeater/comparator", "redstone", 2, 5);
			direct(Blocks.OBSERVER, "observer", "redstone", 2, 3);
			family("piston", "redstone", 2, 4);
			family("piston head", "redstone", 1, 3);
			direct(Blocks.DAYLIGHT_DETECTOR, "daylight detector", "redstone", 2, 2);
			direct(Blocks.LEVER, "lever", "redstone", 2, 3);
			family("pressure plate", "redstone", 2, 3);
			family("button", "redstone", 1, 4);
			direct(Blocks.TRIPWIRE_HOOK, "tripwire hook", "redstone", 1, 3);
			// --- farme (naravne strukture kot so geode, bambus, kelp izkljucene zaradi false pozitivov)
			family("beehive", "farms", 5, 3);
			direct(Blocks.HONEY_BLOCK, "honey block", "farms", 2, 4);
			direct(Blocks.MELON, "melon", "farms", 1, 4);
			direct(Blocks.PUMPKIN, "pumpkin", "farms", 1, 4);
			// --- globoke luci (samo pod Y 0)
			direct(Blocks.GLOWSTONE, "glowstone", "light", 2, 4);
			direct(Blocks.SHROOMLIGHT, "shroomlight", "light", 2, 4);
			direct(Blocks.SEA_LANTERN, "sea lantern", "light", 2, 4);
			direct(Blocks.OCHRE_FROGLIGHT, "froglight", "light", 2, 3);
			direct(Blocks.VERDANT_FROGLIGHT, "froglight", "light", 2, 3);
			direct(Blocks.PEARLESCENT_FROGLIGHT, "froglight", "light", 2, 3);
			direct(Blocks.TORCH, "torch", "light", 1, 6);
			direct(Blocks.WALL_TORCH, "torch", "light", 1, 6);
			direct(Blocks.SOUL_TORCH, "soul torch", "light", 1, 3);
			direct(Blocks.SOUL_WALL_TORCH, "soul torch", "light", 1, 3);
			direct(Blocks.LANTERN, "lantern", "light", 2, 3);
			direct(Blocks.SOUL_LANTERN, "soul lantern", "light", 2, 3);
			direct(Blocks.CAMPFIRE, "campfire", "light", 2, 2);
			direct(Blocks.SOUL_CAMPFIRE, "soul campfire", "light", 2, 2);
			direct(Blocks.JACK_O_LANTERN, "jack o'lantern", "light", 2, 2);
		} catch (Throwable ignored) {
			// ce kak blok v 26.2 ne obstaja, modul se vseeno nalozi
		}
	}

	private final NumberSetting scanRadius = add(new NumberSetting("Scan Radius", "Chunk radius scanned around you.", 10, 4, 24, 1, " ch"));
	private final NumberSetting minScore = add(new NumberSetting("Min Score", "Minimum chunk score required to flag a base.", 16, 6, 60, 1, ""));
	private final NumberSetting minY = add(new NumberSetting("Bottom Y", "Lowest Y level scanned.", -64, -64, 0, 1, ""));
	private final NumberSetting maxY = add(new NumberSetting("Top Y", "Highest Y level scanned.", 120, 0, 256, 4, ""));
	private final BoolSetting undergroundOnly = add(new BoolSetting("Underground Only", "Only scan blocks below the natural ground surface (ignores surface / sky builds).", true));
	private final BoolSetting checkStorage = add(new BoolSetting("Storage & Utility", "Chests, shulkers, hoppers, enchanting tables, beacons...", true));
	private final BoolSetting checkRedstone = add(new BoolSetting("Redstone", "Dust, pistons, observers, repeaters...", true));
	private final BoolSetting checkFarms = add(new BoolSetting("Farms & Beehives", "Crafted beehives, honey blocks, melons and pumpkins...", true));
	private final BoolSetting checkLight = add(new BoolSetting("Deep Light", "Unnatural light sources below Y 0 (glowstone, lanterns...).", true));
	private final BoolSetting checkWorkstations = add(new BoolSetting("Workstations", "Crafting tables, smithing tables, stonecutters, looms, lecterns...", true));
	private final BoolSetting chatAlert = add(new BoolSetting("Chat Alert", "Send base coordinates to chat.", true));
	private final BoolSetting toastAlert = add(new BoolSetting("Toast Alert", "Show a toast when a base is flagged.", true));

	/** A chunk is re-analysed after this much time, so chunks revealed later (anti-ESP unmask, block changes) are picked up. */
	private static final long RESCAN_INTERVAL_MS = 5000L;
	private static final int MAX_TRACKED_CHUNKS = 40000;

	private final Map<Long, Long> lastScan = new HashMap<>();
	private final ArrayDeque<long[]> queue = new ArrayDeque<>();
	private String lastDimension = "";
	private long lastPlayerChunk = Long.MIN_VALUE;
	private int refreshTimer = 0;
	private boolean refreshQueued = true;

	public BaseHunterModule() {
		super("BaseHunter", "DonutSMP base hunting — rates chunks and flags potential bases.", Category.BASEFINDING);
	}

	public static boolean isActive() {
		return active;
	}

	public void resetScan() {
		lastScan.clear();
		queue.clear();
		refreshQueued = true;
		refreshTimer = 0;
	}

	@Override
	public void onEnable() {
		active = true;
		resetScan();
		lastPlayerChunk = Long.MIN_VALUE;
		if (!ConfigManager.isLoading()) {
			HudManager.setEnabled("base_radar", true);
		}
	}

	@Override
	public void onDisable() {
		active = false;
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

		int scannedNow = 0;
		while (scannedNow < CHUNKS_PER_TICK && !queue.isEmpty()) {
			long[] c = queue.poll();
			int cx = (int) c[0];
			int cz = (int) c[1];
			long key = chunkKey(cx, cz);
			long last = lastScan.getOrDefault(key, 0L);
			if (now - last < RESCAN_INTERVAL_MS) {
				continue; // already analysed recently
			}
			LevelChunk chunk;
			try {
				chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
			} catch (Throwable t) {
				chunk = null;
			}
			if (chunk == null) {
				continue; // se ni naloadan — poskusi ob naslednjem refreshu
			}
			scannedNow++;
			lastScan.put(key, now);
			try {
				analyzeChunk(mc, player, chunk, cx, cz, dim);
			} catch (Throwable t) {
				// posamezen chunk naj ne ustavi skeniranja
			}
		}
		if (lastScan.size() > MAX_TRACKED_CHUNKS) {
			lastScan.clear();
		}
	}

	private void enqueueAround(LocalPlayer player, long now, boolean force) {
		if (!force && !queue.isEmpty()) {
			return; // queue still has work — don't stack duplicates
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

	private static boolean allowed(Rule rule, boolean deep, boolean useStorage, boolean useRedstone, boolean useFarms, boolean useLight, boolean useWorkstations) {
		return switch (rule.group()) {
			case "storage" -> useStorage;
			case "redstone" -> useRedstone;
			case "farms" -> useFarms;
			case "light" -> useLight && deep;
			case "workstations" -> useWorkstations;
			default -> true;
		};
	}

	private void analyzeChunk(Minecraft mc, LocalPlayer player, LevelChunk chunk, int cx, int cz, String dim) {
		int yLo = (int) Math.round(minY.get());
		int yHi = (int) Math.round(maxY.get());
		if (yHi < yLo) {
			yHi = yLo;
		}
		boolean useStorage = checkStorage.get();
		boolean useRedstone = checkRedstone.get();
		boolean useFarms = checkFarms.get();
		boolean useLight = checkLight.get();
		boolean useWorkstations = checkWorkstations.get();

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
				underground = false;
				ground = null;
			}
		}

		Map<String, Integer> counts = new HashMap<>();
		int foundLo = Integer.MAX_VALUE;
		int foundHi = Integer.MIN_VALUE;
		int minSec = chunk.getMinSectionY();
		int maxSec = minSec + chunk.getSections().length - 1;
		int fromSec = Math.max(minSec, yLo >> 4);
		int toSec = Math.min(maxSec, yHi >> 4);

		for (int secY = fromSec; secY <= toSec; secY++) {
			int bottom = secY << 4;
			if (bottom + 15 < yLo || bottom > yHi) {
				continue;
			}
			LevelChunkSection section = chunk.getSection(secY - minSec);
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
						if (wy < yLo || wy > yHi) {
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
								Rule rule = ruleFor(st.getBlock());
								if (rule == null || !allowed(rule, deep, useStorage, useRedstone, useFarms, useLight, useWorkstations)) {
									continue;
								}
								int current = counts.getOrDefault(rule.label(), 0);
								if (current < rule.cap()) {
									counts.put(rule.label(), current + 1);
									foundLo = Math.min(foundLo, wy);
									foundHi = Math.max(foundHi, wy);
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
				Rule rule = ruleFor(state.getBlock());
				if (rule == null || !allowed(rule, deep, useStorage, useRedstone, useFarms, useLight, useWorkstations)) {
					return;
				}
				int current = counts.getOrDefault(rule.label(), 0);
				int add = Math.min(count, rule.cap() - current);
				if (add > 0) {
					counts.put(rule.label(), current + add);
					hits[0] += count;
				}
			});
			if (hits[0] > 0) {
				// exact Y range of the matching blocks in this section (only sections with hits)
				for (int ly = 0; ly < 16; ly++) {
					boolean rowHit = false;
					for (int lx = 0; lx < 16 && !rowHit; lx++) {
						for (int lz = 0; lz < 16; lz++) {
							BlockState st = section.getBlockState(lx, ly, lz);
							Rule rule = ruleFor(st.getBlock());
							if (rule != null && allowed(rule, deep, useStorage, useRedstone, useFarms, useLight, useWorkstations)) {
								rowHit = true;
								break;
							}
						}
					}
					if (rowHit) {
						int wy = bottom + ly;
						if (wy >= yLo && wy <= yHi) {
							foundLo = Math.min(foundLo, wy);
							foundHi = Math.max(foundHi, wy);
						}
					}
				}
			}
		}

		if (counts.isEmpty()) {
			return;
		}
		int score = 0;
		List<String[]> ranked = new ArrayList<>();
		for (Map.Entry<String, Integer> e : counts.entrySet()) {
			Rule r = RULE_BY_LABEL.get(e.getKey());
			if (r == null) {
				continue;
			}
			int contribution = r.weight() * e.getValue();
			if (contribution <= 0) {
				continue;
			}
			score += contribution;
			ranked.add(new String[]{r.label(), String.valueOf(e.getValue()), String.valueOf(contribution)});
		}
		if (score < (int) Math.round(minScore.get())) {
			return;
		}
		if (BaseStore.contains(dim, cx, cz)) {
			return;
		}
		ranked.sort((a, b) -> Integer.compare(Integer.parseInt(b[2]), Integer.parseInt(a[2])));
		StringBuilder sig = new StringBuilder();
		for (int i = 0; i < Math.min(3, ranked.size()); i++) {
			if (i > 0) {
				sig.append(", ");
			}
			sig.append(ranked.get(i)[0]).append(" ×").append(ranked.get(i)[1]);
		}
		int bx = (cx << 4) + 8;
		int bz = (cz << 4) + 8;
		if (foundLo == Integer.MAX_VALUE) {
			foundLo = Math.max(yLo, Math.min(yHi, player.getBlockY()) - 2);
			foundHi = Math.min(yHi, foundLo + 8);
		}
		int by = Math.max(yLo, Math.min(yHi, (foundLo + foundHi) / 2));
		BaseStore.BaseEntry entry = new BaseStore.BaseEntry(dim, cx, cz, bx, by, bz, score, sig.toString(), System.currentTimeMillis(),
			Math.max(-64, foundLo - 1), Math.min(120, foundHi + 1));
		BaseStore.add(entry);
		notifyFound(mc, player, entry);
	}

	private static Rule ruleFor(Block block) {
		Rule direct = RULES.get(block);
		if (direct != null) {
			return direct;
		}
		if (block instanceof ShulkerBoxBlock) {
			return RULE_BY_LABEL.get("shulker box");
		}
		if (block instanceof BedBlock) {
			return RULE_BY_LABEL.get("bed");
		}
		if (block instanceof AnvilBlock) {
			return RULE_BY_LABEL.get("anvil");
		}
		if (block == Blocks.BEE_NEST) {
			return null; // naravni bee nest ni igralcev blok
		}
		if (block instanceof BeehiveBlock) {
			return RULE_BY_LABEL.get("beehive");
		}
		if (block instanceof RedStoneWireBlock) {
			return RULE_BY_LABEL.get("redstone dust");
		}
		if (block instanceof RedstoneTorchBlock || block instanceof RedstoneWallTorchBlock) {
			return RULE_BY_LABEL.get("redstone torch");
		}
		if (block instanceof DiodeBlock) {
			return RULE_BY_LABEL.get("repeater/comparator");
		}
		if (block instanceof PistonBaseBlock) {
			return RULE_BY_LABEL.get("piston");
		}
		if (block instanceof PistonHeadBlock) {
			return RULE_BY_LABEL.get("piston head");
		}
		if (block instanceof BasePressurePlateBlock) {
			return RULE_BY_LABEL.get("pressure plate");
		}
		if (block instanceof ButtonBlock) {
			return RULE_BY_LABEL.get("button");
		}
		if (block instanceof ChestBlock) {
			return RULES.get(Blocks.CHEST);
		}
		if (block instanceof BarrelBlock) {
			return RULES.get(Blocks.BARREL);
		}
		if (block instanceof HopperBlock) {
			return RULES.get(Blocks.HOPPER);
		}
		if (block instanceof DispenserBlock) {
			return RULES.get(Blocks.DISPENSER);
		}
		if (block instanceof BlastFurnaceBlock) {
			return RULES.get(Blocks.BLAST_FURNACE);
		}
		if (block instanceof SmokerBlock) {
			return RULES.get(Blocks.SMOKER);
		}
		if (block instanceof AbstractFurnaceBlock) {
			return RULES.get(Blocks.FURNACE);
		}
		if (block instanceof EnderChestBlock) {
			return RULES.get(Blocks.ENDER_CHEST);
		}
		if (block instanceof SpawnerBlock) {
			return RULES.get(Blocks.SPAWNER);
		}
		if (block instanceof RedstoneLampBlock) {
			return RULES.get(Blocks.REDSTONE_LAMP);
		}
		if (block instanceof ObserverBlock) {
			return RULES.get(Blocks.OBSERVER);
		}
		if (block instanceof DaylightDetectorBlock) {
			return RULES.get(Blocks.DAYLIGHT_DETECTOR);
		}
		if (block instanceof LeverBlock) {
			return RULES.get(Blocks.LEVER);
		}
		if (block instanceof TripWireHookBlock) {
			return RULES.get(Blocks.TRIPWIRE_HOOK);
		}
		return null;
	}

	private void notifyFound(Minecraft mc, LocalPlayer player, BaseStore.BaseEntry e) {
		double dx = e.x - player.getX();
		double dz = e.z - player.getZ();
		double dist = Math.hypot(dx, dz);
		String where = BaseStore.formatDistance(dist) + " " + BaseStore.compass(dx, dz);
		if (chatAlert.get() && mc.player != null) {
			String msg = "§b§l[BaseHunter]§r §fBase potential §b" + e.score + " §7• §fX §b" + e.x + " §fY §b" + e.y
				+ " §fZ §b" + e.z + " §7(§f" + where + "§7) §7• §f" + e.signals;
			mc.player.sendSystemMessage(Component.literal(msg));
		}
		if (toastAlert.get()) {
			NotificationManager.toast("BaseHunter", "Score " + e.score + " at X " + e.x + " Z " + e.z + " (" + where + ")", NotificationManager.Type.SUCCESS);
		}
		NovaSounds.playFound();
	}

	private static long chunkKey(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}
}
