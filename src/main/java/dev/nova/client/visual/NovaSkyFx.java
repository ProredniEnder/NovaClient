package dev.nova.client.visual;

/**
 * Deterministic timing/parameters for animated visual-theme effects:
 * sky drift, lightning strikes (Void Storm), shooting stars and HUD particles.
 */
public final class NovaSkyFx {
	private static final long STRIKE_PERIOD = 4600L;
	private static final long STRIKE_LEN = 780L;
	private static final long STAR_PERIOD = 3900L;

	private NovaSkyFx() {
	}

	/** SplitMix-style deterministic hash -> [0, 1). */
	public static float hash(long x) {
		x ^= (x >>> 33);
		x *= 0xff51afd7ed558ccdL;
		x ^= (x >>> 33);
		x *= 0xc4ceb9fe1a85ec53L;
		x ^= (x >>> 33);
		return (x >>> 40) / (float) (1L << 24);
	}

	public static float hash(long a, long b) {
		return hash(a * 0x9E3779B97F4A7C15L + b * 0xBF58476D1CE4E5B9L + 0x1234567L);
	}

	/** Deterministic particle rand [0,1) from integer index + salt. */
	public static float rnd(int i, int salt) {
		int x = i * 374761393 + salt * 668265263;
		x = (x ^ (x >>> 13)) * 1274126177;
		x ^= (x >>> 16);
		return (x & 0x7FFFFFFF) / (float) 0x7FFFFFFF;
	}

	/** Void Storm = rain + lightning + dark clouds. */
	public static boolean isStorm(String id) {
		return "void".equals(id);
	}

	/** Sky dome drift speed in degrees per second. */
	public static float driftSpeed(String id) {
		if (id == null) {
			return 0.35f;
		}
		return switch (id) {
			case "aurora" -> 0.85f;
			case "void" -> 0.9f;
			case "zenith" -> 0.55f;
			case "golden" -> 0.45f;
			case "sakura" -> 0.42f;
			case "alpine" -> 0.32f;
			default -> 0.33f; // nebula, moonlit
		};
	}

	public static boolean shootingStars(String id) {
		return id != null && !"void".equals(id);
	}

	// ------------------------------------------------------------------ lightning

	public static long strikeIndex(long nowMs) {
		return Math.floorDiv(nowMs + 1200L, STRIKE_PERIOD);
	}

	/** 0 when no strike is active; up to ~1.2 during the double-pulse flash. */
	public static float lightningFlash(String id, long nowMs) {
		if (!isStorm(id)) {
			return 0.0f;
		}
		long idx = strikeIndex(nowMs);
		if (hash(idx, 7L) < 0.20f) {
			return 0.0f; // occasional quiet cycle
		}
		long t = Math.floorMod(nowMs + 1200L, STRIKE_PERIOD);
		float f = 0.0f;
		f += pulse(t, 20, 75f) * 1.0f;
		f += pulse(t, 175, 95f) * 0.75f;
		f += pulse(t, 330, 65f) * 0.35f;
		return Math.min(1.2f, f);
	}

	private static float pulse(long t, long start, float width) {
		if (t < start) {
			return 0.0f;
		}
		return (float) Math.exp(-(t - start) / width);
	}

	public static float strikeTilt(long idx) {
		return (hash(idx, 11L) - 0.5f) * 0.5f;
	}

	/** -1..1 horizontal position in camera sky space. */
	public static float strikeX(long idx) {
		return hash(idx, 13L) * 2.0f - 1.0f;
	}

	public static float strikeAlt(long idx) {
		return hash(idx, 17L);
	}

	// ------------------------------------------------------------------ shooting stars

	/**
	 * Returns {t (0..1), x0, y0, dx, dy} in camera-space sky units at z=-90, or null when inactive.
	 * index 0/1 selects one of two independent streaks.
	 */
	public static float[] shootingStar(int index, long nowMs) {
		long period = STAR_PERIOD + index * 1500L;
		long phase = nowMs + index * 1700L + 400L;
		long cycle = Math.floorDiv(phase, period);
		long tms = Math.floorMod(phase, period);
		if (hash(cycle, 31L + index) < 0.22f) {
			return null;
		}
		long dur = 980L;
		if (tms > dur) {
			return null;
		}
		float t = tms / (float) dur;
		float sx = (hash(cycle, 41L + index) * 2.0f - 1.0f) * 46.0f - (index == 0 ? 16.0f : -16.0f);
		float sy = 12.0f + hash(cycle, 43L + index) * 24.0f;
		float dir = (index == 0 ? 1.0f : -1.0f) * (hash(cycle, 47L + index) > 0.35f ? 1.0f : -1.0f);
		float dx = dir * (58.0f + hash(cycle, 53L + index) * 28.0f);
		float dy = -13.0f - hash(cycle, 59L + index) * 13.0f;
		return new float[]{t, sx, sy, dx, dy};
	}
}
