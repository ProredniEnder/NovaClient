package dev.nova.client.module.impl.donut;

import dev.nova.client.module.Module;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.List;

/**
 * Stash Finder (Base Finding): flags chunks that contain a cluster of containers
 * (chests, barrels, shulker boxes, hoppers, dispensers, droppers, ender chests). Shulker
 * boxes count as two containers. By default only containers below the natural ground
 * surface are counted so surface houses/villages are ignored.
 */
public final class StashFinderModule extends ChunkFinderModule {
	private static final int MIN_Y = -64;
	private static final int MAX_Y = 120;

	private final NumberSetting minContainers = add(new NumberSetting("Min Containers", "Minimum weighted container count in one chunk to flag a stash (shulker box = 2).", 4, 2, 20, 1, ""));

	public StashFinderModule() {
		super("Stash Finder", "Flags chunks with a cluster of chests, shulkers, barrels or hoppers.", true);
	}

	private static boolean isContainer(Block b) {
		return b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST || b == Blocks.BARREL || b == Blocks.ENDER_CHEST
			|| b == Blocks.HOPPER || b == Blocks.DISPENSER || b == Blocks.DROPPER || b instanceof ShulkerBoxBlock;
	}

	@Override
	protected void analyzeChunk(Minecraft mc, LocalPlayer player, LevelChunk chunk, int cx, int cz, String dim, int[] ground) {
		List<int[]> found = new ArrayList<>();
		int weight = 0;
		int shulkers = 0;
		int minS = chunk.getMinSectionY();
		int fromSec = Math.max(minS, MIN_Y >> 4);
		int toSec = Math.min(minS + chunk.getSections().length - 1, MAX_Y >> 4);
		for (int secY = fromSec; secY <= toSec; secY++) {
			int bottom = secY << 4;
			LevelChunkSection section = chunk.getSection(secY - minS);
			if (section == null || section.hasOnlyAir()) {
				continue;
			}
			int[] hits = {0};
			section.getStates().count((BlockState st, int count) -> {
				if (st != null && !st.isAir() && isContainer(st.getBlock())) {
					hits[0] += count;
				}
			});
			if (hits[0] == 0) {
				continue;
			}
			for (int ly = 0; ly < 16; ly++) {
				int wy = bottom + ly;
				if (wy < MIN_Y || wy > MAX_Y) {
					continue;
				}
				for (int lx = 0; lx < 16; lx++) {
					for (int lz = 0; lz < 16; lz++) {
						if (!belowGround(wy, lx, lz, ground)) {
							continue;
						}
						BlockState st = section.getBlockState(lx, ly, lz);
						if (st.isAir()) {
							continue;
						}
						Block b = st.getBlock();
						if (!isContainer(b)) {
							continue;
						}
						found.add(new int[]{(cx << 4) + lx, wy, (cz << 4) + lz});
						if (b instanceof ShulkerBoxBlock) {
							weight += 2;
							shulkers++;
						} else {
							weight++;
						}
					}
				}
			}
		}
		if (found.isEmpty() || weight < (int) Math.round(minContainers.get())) {
			return;
		}
		int sx = 0, sy = 0, sz = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int[] p : found) {
			sx += p[0];
			sy += p[1];
			sz += p[2];
			lo = Math.min(lo, p[1]);
			hi = Math.max(hi, p[1]);
		}
		int n = found.size();
		String label = "Stash (" + n + " container" + (n == 1 ? "" : "s") + (shulkers > 0 ? ", " + shulkers + " shulker" + (shulkers == 1 ? "" : "s") : "") + ")";
		report("stash", "stash", label, cx, cz, Math.round(sx / (float) n), Math.round(sy / (float) n),
			Math.round(sz / (float) n), weight, lo, hi, dim, player);
	}
}
