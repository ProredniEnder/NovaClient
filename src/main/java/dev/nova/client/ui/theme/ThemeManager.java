package dev.nova.client.ui.theme;

import dev.nova.client.config.ConfigManager;

import java.util.List;

public final class ThemeManager {
	public static final List<Theme> THEMES = List.of(
		new Theme("Vault", "Deep indigo with violet glow",
			0xFF0B0E1A, 0xFF111525, 0xFF191E35, 0xFF0D1020,
			0xFF7161F5, 0x337161F5, 0xFFF4F6FF, 0xFF8A91AC, 0x24FFFFFF,
			0xFF3DDC97, 0xFFFF5C7A, 0xFF252B48, 0x80000000),
		new Theme("Cobalt", "Uniform deep blue",
			0xFF070D1A, 0xFF0C1528, 0xFF14213C, 0xFF0A1222,
			0xFF4C8DFF, 0x334C8DFF, 0xFFF2F6FF, 0xFF7F93B5, 0x24FFFFFF,
			0xFF3DDC97, 0xFFFF5C7A, 0xFF1C2C4C, 0x80000000),
		new Theme("Mauve", "Dusty muted purple",
			0xFF120E18, 0xFF1A1523, 0xFF251E31, 0xFF150F1C,
			0xFFB48CF2, 0x33B48CF2, 0xFFF6F1FF, 0xFF9C8FAE, 0x24FFFFFF,
			0xFF7FE0B0, 0xFFFF6B8A, 0xFF322843, 0x80000000),
		new Theme("Sage", "Soft muted green",
			0xFF0B120E, 0xFF111B15, 0xFF19271F, 0xFF0E1611,
			0xFF7DD08C, 0x337DD08C, 0xFFF1FAF3, 0xFF8CA695, 0x24FFFFFF,
			0xFF6FE39B, 0xFFFF6B7D, 0xFF203328, 0x80000000),
		new Theme("Sand", "Beige paper with warm gold",
			0xFF14110C, 0xFF1D1912, 0xFF2A2319, 0xFF17130E,
			0xFFE2B25A, 0x33E2B25A, 0xFFFFF8EC, 0xFFA89B86, 0x24FFFFFF,
			0xFF8FD08A, 0xFFFF6B5E, 0xFF362E21, 0x80000000),
		new Theme("Ink", "Jet black with cyan ink",
			0xFF05080B, 0xFF0B1015, 0xFF121A22, 0xFF070B0F,
			0xFF2DD4E8, 0x332DD4E8, 0xFFF0FAFC, 0xFF7C919B, 0x24FFFFFF,
			0xFF3DDC97, 0xFFFF5C7A, 0xFF16242C, 0x80000000),
		new Theme("Wine", "Burgundy with bronze accents",
			0xFF120A0C, 0xFF1C1013, 0xFF2A171C, 0xFF150C0F,
			0xFFE0915C, 0x33E0915C, 0xFFFFF1EA, 0xFFAD8F86, 0x24FFFFFF,
			0xFF8FD08A, 0xFFFF5C6B, 0xFF382026, 0x80000000),
		new Theme("Plum", "Deep plum with bright violet",
			0xFF0F0A14, 0xFF181020, 0xFF24182F, 0xFF120C18,
			0xFFB36BE8, 0x33B36BE8, 0xFFFAF1FF, 0xFF9F8CAD, 0x24FFFFFF,
			0xFF7FE0B0, 0xFFFF6B8A, 0xFF31203F, 0x80000000),
		new Theme("Ember", "Warm orange on charcoal",
			0xFF120C0A, 0xFF1B1311, 0xFF2A1E19, 0xFF150F0D,
			0xFFFF7A45, 0x33FF7A45, 0xFFFFF5EF, 0xFFA9948A, 0x24FFFFFF,
			0xFF6BD87A, 0xFFFF4D5E, 0xFF3B2A22, 0x80000000),
		new Theme("Ocean", "Cool teal and cyan",
			0xFF061219, 0xFF0C1D28, 0xFF142C3A, 0xFF091821,
			0xFF2EC4F1, 0x332EC4F1, 0xFFF0FAFF, 0xFF8AA6B5, 0x24FFFFFF,
			0xFF3DDC97, 0xFFFF5C7A, 0xFF1C3B4C, 0x80000000)
	);

	private static final long TRANSITION_MS = 280L;
	private static Theme from = THEMES.get(0);
	private static Theme to = THEMES.get(0);
	private static long startedAt = 0L;

	private ThemeManager() {
	}

	/** Trenutna tema; med menjavo se barve gladko prelivajo (280 ms). */
	public static Theme get() {
		if (from == to) {
			return to;
		}
		long now = System.currentTimeMillis();
		float t = Math.min(1f, (now - startedAt) / (float) TRANSITION_MS);
		if (t >= 1f) {
			from = to;
			return to;
		}
		return blend(from, to, dev.nova.client.ui.Ui.easeOutCubic(t));
	}

	private static Theme blend(Theme a, Theme b, float t) {
		return new Theme(b.name, b.description,
			dev.nova.client.render.Render2D.mix(a.bg, b.bg, t),
			dev.nova.client.render.Render2D.mix(a.panel, b.panel, t),
			dev.nova.client.render.Render2D.mix(a.panelAlt, b.panelAlt, t),
			dev.nova.client.render.Render2D.mix(a.sidebar, b.sidebar, t),
			dev.nova.client.render.Render2D.mix(a.accent, b.accent, t),
			dev.nova.client.render.Render2D.mix(a.accentSoft, b.accentSoft, t),
			dev.nova.client.render.Render2D.mix(a.text, b.text, t),
			dev.nova.client.render.Render2D.mix(a.muted, b.muted, t),
			dev.nova.client.render.Render2D.mix(a.border, b.border, t),
			dev.nova.client.render.Render2D.mix(a.success, b.success, t),
			dev.nova.client.render.Render2D.mix(a.danger, b.danger, t),
			dev.nova.client.render.Render2D.mix(a.track, b.track, t),
			dev.nova.client.render.Render2D.mix(a.shadow, b.shadow, t));
	}

	public static Theme byName(String name) {
		for (Theme theme : THEMES) {
			if (theme.name.equalsIgnoreCase(name)) {
				return theme;
			}
		}
		return THEMES.get(0);
	}

	public static void set(String name) {
		Theme next = byName(name);
		if (next != to) {
			from = get();
			to = next;
			startedAt = System.currentTimeMillis();
			ConfigManager.markDirty();
		}
	}

	public static void set(Theme theme) {
		set(theme.name);
	}
}
