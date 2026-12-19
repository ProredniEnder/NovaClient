package dev.nova.client.world;

import dev.nova.client.module.impl.donut.SusChunksModule;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.KelpPlantBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Arrays;

/**
 * Natural ground surface of a chunk, used by the "Underground Only" scan mode of
 * BaseHunter and Sus Chunks: only blocks strictly below the natural terrain surface
 * (stone, dirt, grass, sand, deepslate, ...) are counted, so chests/portals/machines
 * placed on the surface or in the sky ("above ground") are ignored.
 */
public final class GroundUtil {
	private GroundUtil() {
	}

	/** true if this block can be the natural terrain surface (not air/fluid/plant/built/utility). */
	public static boolean isGround(BlockState st) {
		try {
			if (st == null || st.isAir()) {
				return false;
			}
			if (!st.getFluidState().isEmpty()) {
				return false; // water / lava
			}
			if (st.canBeReplaced()) {
				return false; // grass, flowers, snow layers, ...
			}
			if (!st.isSolidRender()) {
				return false; // fences, signs, slabs, stairs, chests, torches ...
			}
			if (st.is(BlockTags.LOGS, s -> true) || st.is(BlockTags.LEAVES, s -> true)) {
				return false; // trees
			}
			Block b = st.getBlock();
			if (b instanceof BambooStalkBlock || b instanceof BambooSaplingBlock || b instanceof KelpBlock
				|| b instanceof KelpPlantBlock || b instanceof SugarCaneBlock) {
				return false;
			}
			// anything the scanners classify as built / storage / machine / light / farm is never "ground"
			return SusChunksModule.ruleKind(b) < 0;
		} catch (Throwable t) {
			return false;
		}
	}

	/**
	 * Highest natural ground block Y for every (x,z) column of the chunk; index = (lx << 4) | lz.
	 * A column without any terrain block gets Integer.MIN_VALUE.
	 */
	public static int[] surfaceMap(LevelChunk chunk) {
		int[] map = new int[256];
		Arrays.fill(map, Integer.MIN_VALUE);
		int minSec = chunk.getMinSectionY();
		LevelChunkSection[] secs = chunk.getSections();
		int maxSec = minSec + secs.length - 1;
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				int found = Integer.MIN_VALUE;
				for (int secY = maxSec; secY >= minSec; secY--) {
					LevelChunkSection sec = secs[secY - minSec];
					if (sec == null || sec.hasOnlyAir()) {
						continue;
					}
					for (int ly = 15; ly >= 0; ly--) {
						if (isGround(sec.getBlockState(lx, ly, lz))) {
							found = (secY << 4) + ly;
							break;
						}
					}
					if (found != Integer.MIN_VALUE) {
						break;
					}
				}
				map[(lx << 4) | lz] = found;
			}
		}
		return map;
	}
}
