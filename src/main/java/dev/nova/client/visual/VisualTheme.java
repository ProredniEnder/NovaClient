package dev.nova.client.visual;

import net.minecraft.resources.Identifier;

/**
 * One Nova visual theme: in-game day/night skybox pair, home/loading background art,
 * fog colours and UI accent. Purely visual - independent from the 10 UI colour palettes.
 */
public final class VisualTheme {
	public final int index;          // 1..8 (shown as "01 / 08")
	public final String id;
	public final String name;
	public final String tag;         // "NIGHT" or "DAY" (primary mood)
	public final String description;
	public final int accent;         // ARGB accent for cards / tags
	public final int fogDay;         // ARGB fog / sky colour during day
	public final int fogNight;       // ARGB fog / sky colour during night
	public final boolean nightPrimary;
	public final Identifier background;
	public final Identifier skyDay;
	public final Identifier skyNight;

	public VisualTheme(int index, String id, String name, String tag, String description, int accent,
					   int fogDay, int fogNight, boolean nightPrimary) {
		this.index = index;
		this.id = id;
		this.name = name;
		this.tag = tag;
		this.description = description;
		this.accent = accent;
		this.fogDay = fogDay;
		this.fogNight = fogNight;
		this.nightPrimary = nightPrimary;
		this.background = Identifier.fromNamespaceAndPath("nova", "textures/gui/visuals/bg_" + id + ".png");
		this.skyDay = Identifier.fromNamespaceAndPath("nova", "textures/environment/sky/" + id + "_day.png");
		this.skyNight = Identifier.fromNamespaceAndPath("nova", "textures/environment/sky/" + id + "_night.png");
	}

	public String counter() {
		return String.format("%02d", index);
	}
}
