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
 * Spawner Finder (Base Finding): scans loaded chunks for monster spawners, trial spawners
 * and vaults. Useful for locating dungeons, trial chambers and hidden farms; persists
 * findings per server/dimension in finders.json.
 */
public final class SpawnerFinderModule extends ChunkFinderModule {
	private static final int MIN_Y = -64;
	private static final int MAX_Y = 120;

	public SpawnerFinderModule() {
		super("Spawner Finder", "Finds monster spawners, trial spawners and vaults in loaded chunks.", true);
	}

	private static boolean isTarget(Block b) {
		return b == Blocks.SPAWNER || b == Blocks.TRIAL_SPAWNER || b == Blocks.VAULT;
	}

	@Override
	protected void analyzeChunk(Minecraft mc, LocalPlayer player, LevelChunk chunk, int cx, int cz, String dim, int[] ground) {
		List<int[]> found = new ArrayList<>();
		int[] kinds = new int[3]; // spawner, trial spawner, vault
		int minS = chunk.getMinSectionY();
		int fromSec = Math.max(minS, MIN_Y >> 4);
		int toSec = Math.min(minS + chunk.getSections().length - 1, MAX_Y >> 4);
		for (int secY = fromSec; secY <= toSec; secY++) {
			int bottom = secY << 4;
			if (bottom > MAX_Y || bottom + 15 < MIN_Y) {
				continue;
			}
			LevelChunkSection section = chunk.getSection(secY - minS);
			if (section == null || section.hasOnlyAir()) {
				continue;
			}
			int[] hits = {0};
			section.getStates().count((BlockState st, int count) -> {
				if (st != null && !st.isAir() && isTarget(st.getBlock())) {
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
						if (!isTarget(b)) {
							continue;
						}
						found.add(new int[]{(cx << 4) + lx, wy, (cz << 4) + lz});
						if (b == Blocks.SPAWNER) {
							kinds[0]++;
						} else if (b == Blocks.TRIAL_SPAWNER) {
							kinds[1]++;
						} else {
							kinds[2]++;
						}
					}
				}
			}
		}
		if (found.isEmpty()) {
			return;
		}
		StringBuilder label = new StringBuilder();
		if (kinds[0] > 0) {
			label.append(kinds[0] == 1 ? "Monster Spawner" : "Monster Spawner x" + kinds[0]);
		}
		if (kinds[1] > 0) {
			if (label.length() > 0) {
				label.append(", ");
			}
			label.append(kinds[1] == 1 ? "Trial Spawner" : "Trial Spawner x" + kinds[1]);
		}
		if (kinds[2] > 0) {
			if (label.length() > 0) {
				label.append(", ");
			}
			label.append(kinds[2] == 1 ? "Vault" : "Vault x" + kinds[2]);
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
		report("spawner", "spawner", label.toString(), cx, cz, Math.round(sx / (float) n), Math.round(sy / (float) n),
			Math.round(sz / (float) n), n, lo, hi, dim, player);
	}
}
