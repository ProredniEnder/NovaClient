package dev.nova.client.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** En sumljiv chunk, ki ga je ocenil SusChunks modul (odstotek + razčlenitev točk). */
public final class SusChunk {
	public static final int MACHINES = 0;
	public static final int STORAGE = 1;
	public static final int BUILT = 2;
	public static final int LIGHT = 3;
	public static final int FARMS = 4;
	public static final int CATEGORIES = 5;
	public static final String[] NAMES = {"machines", "storage", "built blocks", "light", "farms"};

	public final String dimension;
	/** Server the chunk was found on (set by SusChunkStore.put; peaks never leak between servers). */
	public String server = "";
	public final int chunkX;
	public final int chunkZ;
	public final int x;
	public final int z;
	public final int minY;
	public final int maxY;
	public final int percent;
	public final String label;
	public final int[] counts;
	public final int[] points;
	public final long scannedAt;

	public SusChunk(String dimension, int chunkX, int chunkZ, int minY, int maxY, int percent, String label,
					int[] counts, int[] points, long scannedAt) {
		this.dimension = dimension;
		this.chunkX = chunkX;
		this.chunkZ = chunkZ;
		this.x = (chunkX << 4) + 8;
		this.z = (chunkZ << 4) + 8;
		this.minY = minY;
		this.maxY = maxY;
		this.percent = percent;
		this.label = label;
		this.counts = counts.clone();
		this.points = points.clone();
		this.scannedAt = scannedAt;
	}

	public static String labelFor(int pct) {
		if (pct >= 85) {
			return "Very likely base";
		}
		if (pct >= 65) {
			return "Likely base";
		}
		if (pct >= 45) {
			return "Suspicious chunk";
		}
		if (pct >= 25) {
			return "Possible activity";
		}
		return "Quiet";
	}

	/** Razčlenitev točk, urejena po prispevku (padajoče): {kategorija, točke, št. blokov}. */
	public List<int[]> breakdown() {
		List<int[]> list = new ArrayList<>();
		for (int i = 0; i < CATEGORIES; i++) {
			if (points[i] > 0) {
				list.add(new int[]{i, points[i], counts[i]});
			}
		}
		list.sort(Comparator.comparingInt((int[] a) -> -a[1]));
		return list;
	}

	/** Barva glede na odstotek (0xAARRGGBB). */
	public static int colorFor(int pct) {
		if (pct >= 85) {
			return 0xFFFF6F8E;
		}
		if (pct >= 65) {
			return 0xFFFF9F6B;
		}
		if (pct >= 45) {
			return 0xFFFFD166;
		}
		if (pct >= 25) {
			return 0xFF7FDCB0;
		}
		return 0xFF9AA3B8;
	}
}
