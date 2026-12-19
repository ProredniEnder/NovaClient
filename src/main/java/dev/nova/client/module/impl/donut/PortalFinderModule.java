package dev.nova.client.module.impl.donut;

import dev.nova.client.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.List;

/**
 * Portal Finder (Base Finding): scans loaded chunks for Nether portals and End portal
 * frames (stronghold portals). Reports the portal center / coordinates and stores every
 * portal per server + dimension in finders.json.
 */
public final class PortalFinderModule extends ChunkFinderModule {
	private static final int MIN_Y = -64;
	private static final int MAX_Y = 320;

	public PortalFinderModule() {
		super("Portal Finder", "Finds Nether portals and End portal frames in loaded chunks.", false);
	}

	@Override
	protected void analyzeChunk(Minecraft mc, LocalPlayer player, LevelChunk chunk, int cx, int cz, String dim, int[] ground) {
		List<int[]> nether = new ArrayList<>();
		List<int[]> endFrames = new ArrayList<>();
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
				if (st != null && !st.isAir()) {
					Block b = st.getBlock();
					if (b == Blocks.NETHER_PORTAL || b == Blocks.END_PORTAL_FRAME) {
						hits[0] += count;
					}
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
						if (b == Blocks.NETHER_PORTAL) {
							nether.add(new int[]{(cx << 4) + lx, wy, (cz << 4) + lz});
						} else if (b == Blocks.END_PORTAL_FRAME) {
							endFrames.add(new int[]{(cx << 4) + lx, wy, (cz << 4) + lz});
						}
					}
				}
			}
		}
		if (!nether.isEmpty()) {
			reportGroup("portal", "nether_portal", "Nether Portal", nether, cx, cz, dim, player);
		}
		if (!endFrames.isEmpty()) {
			reportGroup("portal", "end_portal", "End Portal Frame", endFrames, cx, cz, dim, player);
		}
	}

	private void reportGroup(String type, String subtype, String baseLabel, List<int[]> pts, int cx, int cz, String dim, LocalPlayer player) {
		int sx = 0, sy = 0, sz = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int[] p : pts) {
			sx += p[0];
			sy += p[1];
			sz += p[2];
			lo = Math.min(lo, p[1]);
			hi = Math.max(hi, p[1]);
		}
		int n = pts.size();
		String label = (baseLabel.equals("End Portal Frame") || n == 1) ? baseLabel : baseLabel + " (" + n + " blocks)";
		report(type, subtype, label, cx, cz, Math.round(sx / (float) n), Math.round(sy / (float) n),
			Math.round(sz / (float) n), n, lo, hi, dim, player);
	}
}
