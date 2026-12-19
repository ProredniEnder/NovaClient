package dev.nova.client.ui.theme;

/** Paleta ene teme (glass/dark stil po zgledu Prestige). */
public final class Theme {
	public final String name;
	public final String description;
	public final int bg;
	public final int panel;
	public final int panelAlt;
	public final int sidebar;
	public final int accent;
	public final int accentSoft;
	public final int text;
	public final int muted;
	public final int border;
	public final int success;
	public final int danger;
	public final int track;
	public final int shadow;

	public Theme(String name, String description, int bg, int panel, int panelAlt, int sidebar, int accent,
				 int accentSoft, int text, int muted, int border, int success, int danger, int track, int shadow) {
		this.name = name;
		this.description = description;
		this.bg = bg;
		this.panel = panel;
		this.panelAlt = panelAlt;
		this.sidebar = sidebar;
		this.accent = accent;
		this.accentSoft = accentSoft;
		this.text = text;
		this.muted = muted;
		this.border = border;
		this.success = success;
		this.danger = danger;
		this.track = track;
		this.shadow = shadow;
	}
}
