package dev.nova.client.world;

/** Pomožne funkcije za DonutSMP 9x9 region zemljevid (-225k .. +225k). */
public final class DonutRegions {
	public static final int GRID = 9;
	public static final int HALF_WORLD = 225_000;
	public static final int REGION_SIZE = 50_000;

	private DonutRegions() {
	}

	public static int regionIndex(double blockCoord) {
		int idx = (int) Math.floor((blockCoord + HALF_WORLD) / REGION_SIZE);
		return Math.max(0, Math.min(GRID - 1, idx));
	}

	public static boolean inside(double blockCoord) {
		return blockCoord >= -HALF_WORLD && blockCoord <= HALF_WORLD;
	}

	/** Odmik od sredisca regije v blokih (priblizno -25k .. +25k). */
	public static int offsetFromCenter(double blockCoord) {
		int idx = regionIndex(blockCoord);
		double left = -HALF_WORLD + (double) idx * REGION_SIZE;
		return (int) Math.round(blockCoord - (left + REGION_SIZE / 2.0));
	}

	public static String formatK(double value) {
		int k = (int) Math.round(value / 1000.0);
		return k + "k";
	}
}
