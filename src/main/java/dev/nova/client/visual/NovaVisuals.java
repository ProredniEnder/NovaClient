package dev.nova.client.visual;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.render.Render2D;

import java.util.List;

/**
 * Registry and selection logic for Nova visual themes (skyboxes, home and loading art).
 * Persistent choices live in {@link ConfigManager} (root config.json).
 */
public final class NovaVisuals {
	public static final int BG_W = 1344;
	public static final int BG_H = 768;

	public static final List<VisualTheme> THEMES = List.of(
		new VisualTheme(1, "nebula", "Nebula Night", "NIGHT",
			"A cinematic night. The Milky Way, glowing nebulae and shooting stars.",
			0xFFB46CFF, 0xFF9C8AE0, 0xFF231646, true),
		new VisualTheme(2, "aurora", "Aurora Veil", "NIGHT",
			"Northern lights dancing over frozen peaks and quiet lakes.",
			0xFF3CE8C0, 0xFF9CD2E8, 0xFF0E3442, true),
		new VisualTheme(3, "moonlit", "Moonlit Peaks", "NIGHT",
			"A full moon rising above misty valleys, pines and waterfalls.",
			0xFF8CB8FF, 0xFFB4D2EC, 0xFF12294E, true),
		new VisualTheme(4, "void", "Void Storm", "NIGHT",
			"Electric violet storms over obsidian towers and floating isles.",
			0xFFB44CFF, 0xFF63549E, 0xFF271048, true),
		new VisualTheme(5, "zenith", "Zenith Day", "DAY",
			"Endless summer blue, towering clouds and bright alpine air.",
			0xFF57B0FF, 0xFFBFE4FF, 0xFF0F2A55, false),
		new VisualTheme(6, "golden", "Golden Hour", "DAY",
			"Warm sunset gradients, glowing clouds and amber horizons.",
			0xFFFFB25A, 0xFFFFC488, 0xFF54284A, false),
		new VisualTheme(7, "alpine", "Alpine Morning", "DAY",
			"Crisp morning light over snow-capped peaks and glassy lakes.",
			0xFF7CD4F0, 0xFFD2ECFA, 0xFF0D2C4C, false),
		new VisualTheme(8, "sakura", "Sakura Dawn", "DAY",
			"Pastel dawn skies, drifting petals and blossom-covered hills.",
			0xFFFF9CC8, 0xFFFFD0DC, 0xFF38205A, false)
	);

	public static final String[] SKY_TIMES = {"AUTO", "DAY", "NIGHT"};

	private NovaVisuals() {
	}

	public static VisualTheme get() {
		return byId(ConfigManager.visualTheme);
	}

	public static VisualTheme byId(String id) {
		if (id != null) {
			for (VisualTheme t : THEMES) {
				if (t.id.equalsIgnoreCase(id)) {
					return t;
				}
			}
		}
		return THEMES.get(0);
	}

	public static int indexOf(VisualTheme theme) {
		int i = THEMES.indexOf(theme);
		return i < 0 ? 0 : i;
	}

	/** 0-based index of the currently selected visual theme. */
	public static int index() {
		return indexOf(get());
	}

	public static boolean customSky() {
		return ConfigManager.customSky;
	}

	public static boolean customHome() {
		return ConfigManager.customHome;
	}

	public static boolean customLoading() {
		return ConfigManager.customLoading;
	}

	public static void select(int index) {
		int i = Math.floorMod(index, THEMES.size());
		String id = THEMES.get(i).id;
		if (!id.equalsIgnoreCase(ConfigManager.visualTheme)) {
			ConfigManager.visualTheme = id;
			ConfigManager.markDirty();
		}
	}

	public static void cycle(int direction) {
		select(indexOf(get()) + direction);
	}

	public static String skyTime() {
		String s = ConfigManager.skyTime;
		if (s == null) {
			return "AUTO";
		}
		for (String v : SKY_TIMES) {
			if (v.equalsIgnoreCase(s)) {
				return v;
			}
		}
		return "AUTO";
	}

	public static void cycleSkyTime() {
		String cur = skyTime();
		int idx = 0;
		for (int i = 0; i < SKY_TIMES.length; i++) {
			if (SKY_TIMES[i].equals(cur)) {
				idx = i;
				break;
			}
		}
		ConfigManager.skyTime = SKY_TIMES[(idx + 1) % SKY_TIMES.length];
		ConfigManager.markDirty();
	}

	/** Crossfade factor: 0 = night skybox, 1 = day skybox. */
	public static float dayFactor(float sunHeightCos) {
		String mode = skyTime();
		if ("DAY".equals(mode)) {
			return 1.0f;
		}
		if ("NIGHT".equals(mode)) {
			return 0.0f;
		}
		float t = Render2D.clamp01((sunHeightCos + 0.12f) / 0.34f);
		return t * t * (3.0f - 2.0f * t);
	}

	public static int fogColor(VisualTheme theme, float dayFactor) {
		return Render2D.mix(theme.fogNight | 0xFF000000, theme.fogDay | 0xFF000000, dayFactor);
	}
}
