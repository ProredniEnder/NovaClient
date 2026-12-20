package dev.nova.client.ui;

import dev.nova.client.NovaClient;
import dev.nova.client.audio.NovaSounds;
import dev.nova.client.audio.SpotifyService;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.render.Render2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Nova Lyrics Studio — the Spotify world-lyrics control center, opened with Right Alt in game.
 * Dark glass window with a mini Spotify player (album art, title, artist, progress, "Wrong lyrics?"),
 * a sidebar (Home, Animation, Placement, Colours &amp; effects, Lyrics boards, Spotify), live search
 * across all settings, presets and two-column setting cards (toggles, sliders, enum chips, colour
 * swatches and action buttons). All settings are saved immediately in config/nova/config.json.
 */
public final class LyricsStudioScreen extends Screen {
	private static final int WW = 1180;
	private static final int WH = 676;
	private static final int SIDEBAR_X = 16;
	private static final int SIDEBAR_Y = 98;
	private static final int SIDEBAR_W = 220;
	private static final int SIDEBAR_H = 562;
	private static final int MAIN_X = 252;
	private static final int MAIN_Y = 98;
	private static final int MAIN_W = 912;
	private static final int MAIN_H = 562;
	private static final int PINK = 0xFFFF5FA2;
	private static final int PURPLE = 0xFF9B7CFF;
	private static final int TEXT = 0xFFF5F6FD;
	private static final int MUTED = 0xFFA6ADC8;
	private static final int MUTED2 = 0xFF7F86A4;

	private static final int[] SWATCHES = {
		0x9B7DFF, 0xFF5FA2, 0x66C7FF, 0x4ADE80, 0xFFC46B, 0xFF6B6B, 0xF5F6FD, 0xFF9F5A
	};
	private static final String[] STYLE_VALUES = {"STRAIGHT", "CLOUDS", "DEEP3D"};
	private static final String[] STYLE_NAMES = {"Straight ahead", "In the clouds", "Deep 3D"};
	private static final String[] COLOR_VALUES = {"CHROMA", "GRADIENT", "ALBUM", "SOLID"};
	private static final String[] COLOR_NAMES = {"Chroma rainbow", "Gradient", "Album colour", "Solid colour"};

	public enum Page {
		HOME("Home", "Welcome to your Spotify lyrics studio.", "home"),
		ANIMATION("Animation", "Style, size, float speed and motion.", "movement"),
		PLACEMENT("Placement", "Distance, spread and world visibility.", "hud"),
		EFFECTS("Colours & effects", "Colour modes, glow, sparkles and split.", "visuals"),
		BOARDS("Lyrics boards", "Now-playing board and lyric previews.", "list"),
		SPOTIFY("Spotify", "Connection, playback and lyric source.", "mods");

		final String title;
		final String subtitle;
		final String icon;

		Page(String title, String subtitle, String icon) {
			this.title = title;
			this.subtitle = subtitle;
			this.icon = icon;
		}
	}

	private enum RowType { TOGGLE, SLIDER, ENUM, COLOR, ACTION, INFO }

	private static final class Item {
		Page page;
		RowType type;
		String label;
		String sub;
		int height = 54;
		boolean primary;
		Supplier<Boolean> tGet;
		Consumer<Boolean> tSet;
		DoubleSupplier dGet;
		DoubleConsumer dSet;
		double min, max, step;
		String fmt = "%.2f";
		Supplier<String> eGet;
		Runnable eNext;
		Runnable ePrev;
		IntSupplier cGet;
		IntConsumer cSet;
		Runnable action;
	}

	private record Hit(int x, int y, int w, int h, Runnable action) {
		boolean has(int px, int py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	private static final class SliderDrag {
		int x, w;
		double min, max, step;
		DoubleConsumer set;

		void apply(int mouseX) {
			float ratio = Math.max(0f, Math.min(1f, (mouseX - x) / (float) Math.max(1, w)));
			double v = min + ratio * (max - min);
			if (step > 1e-6) {
				v = Math.round(v / step) * step;
			}
			v = Math.max(min, Math.min(max, v));
			set.accept(v);
			ConfigManager.markDirty();
		}
	}

	private final List<Hit> hits = new ArrayList<>();
	private Page page = Page.HOME;
	private SliderDrag dragSlider;
	private String searchQuery = "";
	private boolean searchFocused;
	private int vmx = -9999;
	private int vmy = -9999;
	private float winX, winY, winScale = 1f;
	private final long openedAt = System.currentTimeMillis();

	public LyricsStudioScreen() {
		this(Page.HOME);
	}

	public LyricsStudioScreen(Page startPage) {
		super(Component.literal("Nova Lyrics Studio"));
		this.page = startPage == null ? Page.HOME : startPage;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void tick() {
		SpotifyService.requestRefresh();
	}

	// ------------------------------------------------------------------ layout / background

	private void updateLayout(float gw, float gh) {
		float s = Math.min(gw / 1280f, gh / 720f);
		if (s < 0.15f) s = 0.15f;
		winScale = s;
		winX = (gw - 1280f * s) * 0.5f + 50f * s;
		winY = (gh - 720f * s) * 0.5f + 22f * s;
	}

	private void updateVirtualFromScreen(double sx, double sy) {
		updateLayout(this.width, this.height);
		vmx = (int) Math.round((sx - winX) / winScale);
		vmy = (int) Math.round((sy - winY) / winScale);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		if (ConfigManager.menuBlur) {
			try {
				g.blurBeforeThisStratum();
			} catch (Throwable ignored) {
			}
		}
		g.fill(0, 0, this.width, this.height, 0xA8070712);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		hits.clear();
		float gw = g.guiWidth();
		float gh = g.guiHeight();
		updateLayout(gw, gh);
		vmx = (int) Math.round((mouseX - winX) / winScale);
		vmy = (int) Math.round((mouseY - winY) / winScale);
		float ease = 1f - (float) Math.pow(1f - Math.min(1f, (System.currentTimeMillis() - openedAt) / 220f), 3);
		float z = winScale * (0.972f + 0.028f * ease);
		float ox = winX + (WW * winScale - WW * z) * 0.5f;
		float oy = winY + (WH * winScale - WH * z) * 0.5f + (1f - ease) * 8f * winScale;
		Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(ox, oy);
			pose.scale(z, z);
			drawWindow(g, mc);
		} finally {
			pose.popMatrix();
		}
	}

	// ------------------------------------------------------------------ window drawing

	private void drawWindow(GuiGraphicsExtractor g, Minecraft mc) {
		Render2D.shadow(g, 0, 0, WW, WH, 24, 14, 0x99000000);
		Render2D.roundedBox(g, 0, 0, WW, WH, 24, 0xF50B0A14, 0x1CFFFFFF);
		Render2D.roundedRect(g, 0, 0, 520, 150, 24, 0x0CFF5FA2);
		Render2D.roundedRect(g, WW - 430, WH - 230, 430, 230, 24, 0x0C8B6DFF);
		Render2D.fill(g, 16, 88, WW - 32, 1, 0x14FFFFFF);

		// logo + title
		Render2D.roundedBox(g, 20, 17, 46, 46, 14, 0xFF8B6DFF, 0x44FFFFFF);
		Render2D.roundedRect(g, 20, 17, 46, 22, 14, 0x30FF5FA2);
		drawIcon(g, "star", 22, 19, 4.7f, 0xFFFFFFFF);
		drawScaled(g, Fonts.MEDIUM_BOLD, "Nova Lyrics Studio", 80, 19, 1.7f, TEXT);
		drawScaled(g, Fonts.SMALL_BOLD, "SPOTIFY  ·  WORLD LYRICS", 81, 48, 1.25f, 0xFFB7A4FF, 0.8f);

		drawMiniPlayer(g, mc);

		// close button
		int cx = WW - 42, cy = 24;
		boolean hovClose = inRect(vmx, vmy, cx, cy, 30, 30);
		Render2D.roundedRect(g, cx, cy, 30, 30, 15, hovClose ? 0x26FFFFFF : 0x12FFFFFF);
		drawIcon(g, "close", cx + 8.5f, cy + 8.5f, 1.45f, hovClose ? 0xFFFFFFFF : 0xFFD6D9EC);
		hit(cx, cy, 30, 30, this::closeToGame);

		drawSidebar(g);
		drawMain(g, mc);

		// footer hints
		drawScaled(g, Fonts.SMALL, "R-Alt or Esc closes the studio  ·  Settings save automatically", MAIN_X, WH - 22, 1.3f, 0xFF707793);
		drawScaled(g, Fonts.SMALL_BOLD, "NOVA STUDIO", WW - 142, WH - 22, 1.3f, 0xFFB7A4FF, 0.8f);
	}

	private void drawMiniPlayer(GuiGraphicsExtractor g, Minecraft mc) {
		int x = 322, y = 13, w = 600, h = 60;
		Render2D.roundedBox(g, x, y, w, h, 16, 0xEA14121F, 0x18FFFFFF);
		boolean session = SpotifyService.hasSession();
		int ax = x + 9, ay = y + 9, as = 42;
		boolean art = false;
		if (session && SpotifyService.artReady()) {
			try {
				Render2D.roundedRect(g, ax - 1, ay - 1, as + 2, as + 2, 11, 0x30FFFFFF);
				Render2D.texCover(g, SpotifyService.ART_ID, SpotifyService.artWidth(), SpotifyService.artHeight(), ax, ay, as, as, 0.5f, 0.5f, -1);
				art = true;
			} catch (Throwable ignored) {
			}
		}
		if (!art) {
			Render2D.roundedRect(g, ax, ay, as, as, 10, session ? 0xFF1E7A45 : 0xFF241F38);
			Render2D.roundedRect(g, ax + 1, ay + 1, as - 2, as / 2, 9, 0x16FFFFFF);
			drawMusicNote(g, ax + as / 2 - 1, ay + as / 2 - 1, session ? 0xFFE9FFF0 : 0xFFB7A4FF);
		}
		String title;
		String line2;
		long pos = SpotifyService.positionMs();
		long dur = SpotifyService.durationMs();
		boolean playing = SpotifyService.isPlaying();
		if (session) {
			title = SpotifyService.title().isBlank() ? "Unknown track" : SpotifyService.title();
			String artist = SpotifyService.artist().isBlank() ? "Unknown artist" : SpotifyService.artist();
			line2 = artist + "  ·  " + formatTime(pos) + " / " + formatTime(dur) + "  ·  " + (playing ? "Playing" : "Paused");
		} else {
			title = "Spotify not connected";
			line2 = "Open the Spotify desktop app to sync live lyrics";
		}
		drawScaled(g, Fonts.MEDIUM_BOLD, Fonts.MEDIUM_BOLD.trim(title, 330), x + 62, y + 10, 1.5f, TEXT);
		drawScaled(g, Fonts.SMALL, Fonts.SMALL.trim(line2, 350), x + 62, y + 32, 1.4f, 0xFFB9BED6);
		// progress bar
		int barX = x + 62, barW = w - 62 - 122, barY = y + 50;
		Render2D.roundedRect(g, barX, barY, barW, 3, 2, 0x30FFFFFF);
		float ratio = dur > 0L ? Math.max(0f, Math.min(1f, pos / (float) dur)) : 0f;
		int fw = Math.round(barW * ratio);
		if (fw > 0) {
			Render2D.roundedRect(g, barX, barY, fw, 3, 2, PINK);
		}
		if (dur > 0L) {
			Render2D.roundedRect(g, barX + fw - 3, barY - 2, 6, 7, 3, 0xFFFFFFFF);
		}
		// wrong lyrics / connect button
		int bx = x + w - 114, by = y + 16, bw = 104, bh = 28;
		boolean hovB = inRect(vmx, vmy, bx, by, bw, bh) && !(dragSlider != null);
		Render2D.roundedBox(g, bx, by, bw, bh, 14, hovB ? 0x30FF5FA2 : 0x14FFFFFF, hovB ? Render2D.withAlpha(PINK, 0xC0) : 0x24FFFFFF);
		String btn = session ? "Wrong lyrics?" : "Connect";
		float bscale = 1.28f;
		float btw = Fonts.SMALL_BOLD.width(btn) * bscale;
		drawScaled(g, Fonts.SMALL_BOLD, btn, bx + (bw - btw) / 2f, by + 9, bscale, 0xFFFFFFFF, 0.6f);
		if (session) {
			hit(bx, by, bw, bh, () -> {
				SpotifyService.reloadLyrics();
				NotificationManager.push("Lyrics Studio", "Reloading synced lyrics…", NotificationManager.Type.INFO);
			});
		} else {
			hit(bx, by, bw, bh, SpotifyService::connect);
		}
	}

	private void drawSidebar(GuiGraphicsExtractor g) {
		Render2D.roundedBox(g, SIDEBAR_X, SIDEBAR_Y, SIDEBAR_W, SIDEBAR_H, 18, 0xE611101C, 0x14FFFFFF);
		drawScaled(g, Fonts.MEDIUM_BOLD, "Spotify Lyrics", SIDEBAR_X + 18, SIDEBAR_Y + 16, 1.42f, TEXT);
		boolean on = ConfigManager.spotifyFlyingLyrics;
		drawScaled(g, Fonts.SMALL, "Lyrics on", SIDEBAR_X + 18, SIDEBAR_Y + 42, 1.45f, on ? 0xFFD9DDF2 : 0xFF8A90AC);
		drawToggleSwitch(g, SIDEBAR_X + SIDEBAR_W - 62, SIDEBAR_Y + 35, on, false);
		hit(SIDEBAR_X + SIDEBAR_W - 66, SIDEBAR_Y + 29, 54, 34, () -> {
			ConfigManager.spotifyFlyingLyrics = !ConfigManager.spotifyFlyingLyrics;
			ConfigManager.markDirty();
			if (!ConfigManager.spotifyFlyingLyrics) {
				SpotifyLyricsOverlay.clear();
			} else {
				SpotifyService.requestRefresh();
			}
		});
		Render2D.fill(g, SIDEBAR_X + 16, SIDEBAR_Y + 74, SIDEBAR_W - 32, 1, 0x12FFFFFF);

		int iy = SIDEBAR_Y + 88;
		for (Page p : Page.values()) {
			int ix = SIDEBAR_X + 10, iw = SIDEBAR_W - 20, ih = 38;
			boolean sel = p == page;
			boolean hov = inRect(vmx, vmy, ix, iy, iw, ih) && dragSlider == null;
			if (sel) {
				Render2D.roundedBox(g, ix, iy, iw, ih, 12, 0x46B45CFF, Render2D.withAlpha(PINK, 0xA8));
				Render2D.roundedRect(g, ix + 2, iy + 8, 3, ih - 16, 2, 0xFFFF7FD0);
			} else if (hov) {
				Render2D.roundedRect(g, ix, iy, iw, ih, 12, 0x12FFFFFF);
			}
			drawIcon(g, p.icon, ix + 14, iy + 11, 1.65f, sel ? 0xFFFFFFFF : (hov ? 0xFFE8EBF8 : 0xFFC0C5DA));
			drawScaled(g, Fonts.MEDIUM_BOLD, p.title, ix + 40, iy + 11, 1.42f, sel ? 0xFFFFFFFF : (hov ? 0xFFF0F1FB : 0xFFD2D6EA));
			final Page target = p;
			hit(ix, iy, iw, ih, () -> {
				page = target;
				searchQuery = "";
				searchFocused = false;
				scrollReset();
			});
			iy += 42;
		}

		// sidebar footer
		int fy = SIDEBAR_Y + SIDEBAR_H - 78;
		Render2D.fill(g, SIDEBAR_X + 16, fy, SIDEBAR_W - 32, 1, 0x12FFFFFF);
		boolean connected = SpotifyService.hasSession() && SpotifyService.bridgeAlive();
		Render2D.roundedRect(g, SIDEBAR_X + 18, fy + 18, 7, 7, 3, connected ? 0xFF4ADE80 : (SpotifyService.hasSession() ? 0xFFFFC46B : 0xFF6F7591));
		drawScaled(g, Fonts.SMALL_BOLD, connected ? "Spotify connected" : (SpotifyService.hasSession() ? "Spotify idle" : "Spotify offline"), SIDEBAR_X + 32, fy + 15, 1.32f, connected ? 0xFFC7F9D9 : 0xFFB9BED6);
		drawScaled(g, Fonts.SMALL, "R-Alt opens  ·  Esc closes", SIDEBAR_X + 18, fy + 38, 1.3f, MUTED2);
		drawScaled(g, Fonts.SMALL_BOLD, "Studio  ·  Nova", SIDEBAR_X + 18, fy + 56, 1.3f, 0xFFB7A4FF, 0.6f);
	}

	private void scrollReset() {
		dragSlider = null;
	}

	private void drawMain(GuiGraphicsExtractor g, Minecraft mc) {
		boolean searching = !searchQuery.isBlank();
		Page active = searching ? null : page;
		if (active != null) {
			drawScaled(g, Fonts.MEDIUM_BOLD, active.title, MAIN_X, MAIN_Y + 4, 2.15f, TEXT);
			drawScaled(g, Fonts.SMALL, active.subtitle, MAIN_X + 1, MAIN_Y + 36, 1.45f, MUTED);
		} else {
			drawScaled(g, Fonts.MEDIUM_BOLD, "Search results", MAIN_X, MAIN_Y + 4, 2.0f, TEXT);
			drawScaled(g, Fonts.SMALL, "\"" + searchQuery + "\"  ·  " + filteredItems().size() + " matching setting(s)", MAIN_X + 1, MAIN_Y + 36, 1.45f, MUTED);
		}
		// search box
		int sx = MAIN_X + MAIN_W - 232, sy = MAIN_Y + 8, sw = 232, sh = 32;
		boolean hovS = inRect(vmx, vmy, sx, sy, sw, sh);
		Render2D.roundedBox(g, sx, sy, sw, sh, 16, 0xFF15131F, searchFocused ? Render2D.withAlpha(PINK, 0xC8) : (hovS ? 0x38FFFFFF : 0x18FFFFFF));
		drawIcon(g, "search", sx + 11, sy + 9, 1.55f, searchFocused ? 0xFFFFFFFF : 0xFF9BA2BF);
		if (searchQuery.isEmpty()) {
			drawScaled(g, Fonts.SMALL, "Search settings", sx + 31, sy + 10, 1.42f, 0xFF7F86A4);
		} else {
			String shown = Fonts.SMALL.trim(searchQuery, sw - 52) + (searchFocused && ((System.currentTimeMillis() / 500) % 2 == 0) ? "|" : "");
			drawScaled(g, Fonts.SMALL, shown, sx + 31, sy + 10, 1.42f, TEXT);
		}
		hit(sx, sy, sw, sh, () -> searchFocused = true);

		int startY = MAIN_Y + 72;
		if (active == Page.HOME) {
			drawPresets(g, MAIN_X, startY, MAIN_W);
			startY += 66;
		}
		List<Item> items = searching ? filteredItems() : pageItems(page);
		int colGap = 18;
		int colW = (MAIN_W - colGap) / 2;
		int[] colY = {startY, startY};
		int bottomLimit = WH - 34;
		int shown = 0;
		int maxShow = searching ? 12 : 20;
		for (Item it : items) {
			if (shown >= maxShow) {
				break;
			}
			int ci = colY[0] <= colY[1] ? 0 : 1;
			int x = MAIN_X + ci * (colW + colGap);
			int y = colY[ci];
			if (y + it.height > bottomLimit) {
				ci = 1 - ci;
				x = MAIN_X + ci * (colW + colGap);
				y = colY[ci];
				if (y + it.height > bottomLimit) {
					continue;
				}
			}
			drawItem(g, it, x, y, colW);
			colY[ci] = y + it.height + 10;
			shown++;
		}
		if (items.isEmpty()) {
			Render2D.roundedBox(g, MAIN_X, startY, MAIN_W, 72, 16, 0xE615131F, 0x14FFFFFF);
			drawScaled(g, Fonts.MEDIUM_BOLD, searching ? "No settings match your search." : "Nothing here yet.", MAIN_X + 20, startY + 18, 1.5f, TEXT);
			drawScaled(g, Fonts.SMALL, searching ? "Try another word or clear the search box." : "Pick another page from the sidebar.", MAIN_X + 20, startY + 40, 1.4f, MUTED);
		}
	}

	private void drawPresets(GuiGraphicsExtractor g, int x, int y, int w) {
		Render2D.roundedBox(g, x, y, w, 54, 16, 0xE613111E, 0x14FFFFFF);
		drawScaled(g, Fonts.SMALL_BOLD, "PRESETS", x + 16, y + 21, 1.3f, 0xFFB7A4FF, 0.9f);
		String[] names = {"Default", "Chroma", "Album rain", "Deep 3D", "In the clouds", "Battle words"};
		String[] keys = {"default", "chroma", "album", "deep3d", "clouds", "battle"};
		int px = x + 92;
		int pw = (w - 92 - 14 - 5 * 8) / 6;
		for (int i = 0; i < names.length; i++) {
			int bx = px + i * (pw + 8), by = y + 10, bh = 34;
			boolean hov = inRect(vmx, vmy, bx, by, pw, bh) && dragSlider == null;
			Render2D.roundedBox(g, bx, by, pw, bh, 12, hov ? 0x3AFF5FA2 : 0x16FFFFFF, hov ? Render2D.withAlpha(PINK, 0xB8) : 0x1FFFFFFF);
			float sc = 1.3f;
			float tw = Fonts.SMALL_BOLD.width(names[i]) * sc;
			drawScaled(g, Fonts.SMALL_BOLD, names[i], bx + (pw - tw) / 2f, by + 11, sc, hov ? 0xFFFFFFFF : 0xFFE4E7F5, 0.5f);
			final String key = keys[i];
			hit(bx, by, pw, bh, () -> applyPreset(key));
		}
	}

	private void applyPreset(String key) {
		switch (key) {
			case "default" -> ConfigManager.resetLyricsDefaults();
			case "chroma" -> {
				ConfigManager.resetLyricsDefaults();
				ConfigManager.lyricsColorMode = "CHROMA";
				ConfigManager.lyricsStyle = "STRAIGHT";
				ConfigManager.lyricsSize = 1.05;
				ConfigManager.lyricsDistance = 8.0;
			}
			case "album" -> {
				ConfigManager.resetLyricsDefaults();
				ConfigManager.lyricsColorMode = "ALBUM";
				ConfigManager.lyricsStyle = "STRAIGHT";
				ConfigManager.lyricsSize = 1.1;
				ConfigManager.lyricsSpread = 1.1;
				ConfigManager.lyricsRise = 1.2;
				ConfigManager.lyricsWorldBoard = true;
			}
			case "deep3d" -> {
				ConfigManager.resetLyricsDefaults();
				ConfigManager.lyricsStyle = "DEEP3D";
				ConfigManager.lyricsSize = 1.1;
				ConfigManager.lyricsColorMode = "CHROMA";
				ConfigManager.lyricsWorldBoard = false;
			}
			case "clouds" -> {
				ConfigManager.resetLyricsDefaults();
				ConfigManager.lyricsStyle = "CLOUDS";
				ConfigManager.lyricsSpread = 1.15;
				ConfigManager.lyricsRise = 1.3;
				ConfigManager.lyricsWorldBoard = false;
				ConfigManager.lyricsColorMode = "CHROMA";
			}
			case "battle" -> {
				ConfigManager.resetLyricsDefaults();
				ConfigManager.lyricsStyle = "STRAIGHT";
				ConfigManager.lyricsColorMode = "CHROMA";
				ConfigManager.lyricsBattleWords = true;
				ConfigManager.lyricsImpact = true;
			}
			default -> {
			}
		}
		ConfigManager.markDirty();
		NotificationManager.push("Lyrics Studio", "Preset applied: " + key, NotificationManager.Type.INFO);
	}

	// ------------------------------------------------------------------ item rows

	private void drawItem(GuiGraphicsExtractor g, Item it, int x, int y, int w) {
		boolean interactive = it.type != RowType.INFO;
		boolean hov = interactive && inRect(vmx, vmy, x, y, w, it.height) && dragSlider == null;
		int fill = it.type == RowType.INFO ? 0xE6110F1C : (hov ? 0xFF1B1829 : 0xFF15131F);
		int border = it.primary ? Render2D.withAlpha(PINK, hov ? 0xD8 : 0x98) : (hov ? 0x66FF8FD0 : 0x14FFFFFF);
		Render2D.roundedBox(g, x, y, w, it.height, 14, fill, border);
		switch (it.type) {
			case TOGGLE -> {
				drawScaled(g, Fonts.MEDIUM_BOLD, it.label, x + 16, y + 11, 1.55f, TEXT);
				if (it.sub != null) {
					drawScaled(g, Fonts.SMALL, Fonts.SMALL.trim(it.sub, w - 86), x + 16, y + 31, 1.38f, MUTED);
				}
				boolean on = Boolean.TRUE.equals(it.tGet.get());
				drawToggleSwitch(g, x + w - 60, y + (it.height - 24) / 2, on, hov);
				hit(x, y, w, it.height, () -> it.tSet.accept(!on));
			}
			case SLIDER -> {
				drawScaled(g, Fonts.MEDIUM_BOLD, it.label, x + 16, y + 10, 1.55f, TEXT);
				double val = it.dGet.getAsDouble();
				String vs = String.format(Locale.ROOT, it.fmt, val);
				drawScaledRight(g, Fonts.MEDIUM_BOLD, vs, x + w - 16, y + 10, 1.45f, 0xFFFF9CCB);
				int tx = x + 16, tw = w - 32, ty = y + 42;
				Render2D.roundedRect(g, tx, ty, tw, 5, 3, 0x28FFFFFF);
				float ratio = (float) Math.max(0.0, Math.min(1.0, (val - it.min) / Math.max(1e-9, it.max - it.min)));
				int fw = Math.max(2, Math.round(tw * ratio));
				Render2D.roundedRect(g, tx, ty, fw, 5, 3, PINK);
				Render2D.roundedRect(g, tx, ty, Math.max(2, fw / 2), 5, 3, 0x80A77BFF);
				int kx = tx + fw - 6;
				Render2D.shadow(g, kx - 2, ty - 5, 16, 16, 5, 2, 0x66000000);
				Render2D.roundedRect(g, kx, ty - 4, 12, 13, 6, hov ? 0xFFFFFFFF : 0xFFF3EEFF);
				final SliderDrag sd = new SliderDrag();
				sd.x = tx; sd.w = tw; sd.min = it.min; sd.max = it.max; sd.step = it.step; sd.set = it.dSet;
				hit(tx - 8, ty - 12, tw + 16, 28, () -> {
					sd.apply(vmx);
					dragSlider = sd;
				});
			}
			case ENUM -> {
				drawScaled(g, Fonts.MEDIUM_BOLD, it.label, x + 16, y + 10, 1.55f, TEXT);
				if (it.sub != null) {
					drawScaled(g, Fonts.SMALL, Fonts.SMALL.trim(it.sub, w - 206), x + 16, y + 30, 1.38f, MUTED);
				}
				int cw = 176, ch = 28, cx = x + w - cw - 12, cy = y + (it.height - ch) / 2;
				Render2D.roundedBox(g, cx, cy, cw, ch, 14, 0xFF1F1C2F, hov ? 0x55FFFFFF : 0x24FFFFFF);
				boolean hovL = inRect(vmx, vmy, cx, cy, 32, ch);
				boolean hovR = inRect(vmx, vmy, cx + cw - 32, cy, 32, ch);
				drawScaled(g, Fonts.MEDIUM_BOLD, "‹", cx + 11, cy + 6, 1.35f, hovL ? 0xFFFFFFFF : 0xFF9EA5C2);
				drawScaled(g, Fonts.MEDIUM_BOLD, "›", cx + cw - 21, cy + 6, 1.35f, hovR ? 0xFFFFFFFF : 0xFF9EA5C2);
				String v = it.eGet.get();
				float vw = Fonts.MEDIUM_BOLD.width(v) * 1.32f;
				drawScaled(g, Fonts.MEDIUM_BOLD, v, cx + (cw - vw) / 2f, cy + 7, 1.32f, 0xFFFFD1E6);
				hit(x, y, w - 16, it.height, it.eNext);
				hit(cx, cy, 32, ch, it.ePrev);
				hit(cx + 32, cy, cw - 32, ch, it.eNext);
			}
			case COLOR -> {
				drawScaled(g, Fonts.MEDIUM_BOLD, it.label, x + 16, y + 10, 1.55f, TEXT);
				int cur = it.cGet.getAsInt() & 0xFFFFFF;
				int cy = y + 46;
				for (int i = 0; i < SWATCHES.length; i++) {
					int col = SWATCHES[i];
					int cx = x + 23 + i * 30;
					boolean selected = (col & 0xFFFFFF) == cur;
					boolean hs = inRect(vmx, vmy, cx - 13, cy - 13, 26, 26);
					if (selected || hs) {
						Render2D.roundedRect(g, cx - 13, cy - 13, 26, 26, 13, selected ? 0xFFFFFFFF : 0x55FFFFFF);
					}
					Render2D.roundedRect(g, cx - 10, cy - 10, 20, 20, 10, 0xFF000000 | col);
					Render2D.roundedRect(g, cx - 7, cy - 8, 10, 5, 3, 0x2AFFFFFF);
					final int picked = col;
					hit(cx - 13, cy - 13, 26, 26, () -> {
						it.cSet.accept(picked);
						ConfigManager.markDirty();
					});
				}
			}
			case ACTION -> {
				drawScaled(g, Fonts.MEDIUM_BOLD, it.label, x + 16, it.sub == null ? y + 18 : y + 11, 1.55f, TEXT);
				if (it.sub != null) {
					drawScaled(g, Fonts.SMALL, Fonts.SMALL.trim(it.sub, w - 64), x + 16, y + 31, 1.38f, it.primary ? 0xFFFFD1E6 : MUTED);
				}
				drawScaled(g, Fonts.MEDIUM_BOLD, "›", x + w - 26, y + (it.height - 18) / 2, 1.6f, hov ? 0xFFFFFFFF : 0xFFFF9CCB);
				hit(x, y, w, it.height, it.action);
			}
			case INFO -> {
				drawScaled(g, Fonts.SMALL_BOLD, it.label, x + 16, y + 12, 1.36f, 0xFFB7A4FF, 0.5f);
				drawScaled(g, Fonts.SMALL, Fonts.SMALL.trim(it.sub == null ? "" : it.sub, w - 32), x + 16, y + 32, 1.38f, MUTED);
			}
		}
	}

	private void drawToggleSwitch(GuiGraphicsExtractor g, int x, int y, boolean on, boolean hov) {
		Render2D.roundedBox(g, x, y, 42, 24, 12, on ? 0xFFE45CFF : (hov ? 0xFF353247 : 0xFF2A2838), on ? 0x66FFFFFF : 0x24FFFFFF);
		if (on) {
			Render2D.roundedRect(g, x + 20, y + 1, 21, 22, 11, Render2D.withAlpha(PURPLE, 0xCC));
		}
		int kx = on ? x + 20 : x + 4;
		Render2D.shadow(g, kx, y + 3, 18, 18, 4, 1, 0x55000000);
		Render2D.roundedRect(g, kx, y + 3, 18, 18, 9, 0xFFFFFFFF);
	}

	// ------------------------------------------------------------------ items per page

	private Item toggle(Page p, String label, String sub, Supplier<Boolean> get, Consumer<Boolean> set) {
		Item it = new Item();
		it.page = p; it.type = RowType.TOGGLE; it.label = label; it.sub = sub; it.height = sub == null ? 48 : 54;
		it.tGet = get;
		it.tSet = v -> {
			set.accept(v);
			ConfigManager.markDirty();
		};
		return it;
	}

	private Item slider(Page p, String label, double min, double max, double step, String fmt, DoubleSupplier get, DoubleConsumer set) {
		Item it = new Item();
		it.page = p; it.type = RowType.SLIDER; it.label = label; it.height = 68;
		it.dGet = get; it.dSet = set; it.min = min; it.max = max; it.step = step; it.fmt = fmt;
		return it;
	}

	private Item enumRow(Page p, String label, String sub, Supplier<String> get, Runnable next, Runnable prev) {
		Item it = new Item();
		it.page = p; it.type = RowType.ENUM; it.label = label; it.sub = sub; it.height = sub == null ? 54 : 62;
		it.eGet = get;
		it.eNext = () -> {
			next.run();
			ConfigManager.markDirty();
		};
		it.ePrev = () -> {
			prev.run();
			ConfigManager.markDirty();
		};
		return it;
	}

	private Item colorRow(Page p, String label, IntSupplier get, IntConsumer set) {
		Item it = new Item();
		it.page = p; it.type = RowType.COLOR; it.label = label; it.height = 74;
		it.cGet = get; it.cSet = set;
		return it;
	}

	private Item action(Page p, String label, String sub, boolean primary, Runnable action) {
		Item it = new Item();
		it.page = p; it.type = RowType.ACTION; it.label = label; it.sub = sub; it.primary = primary; it.height = sub == null ? 46 : 54;
		it.action = action;
		return it;
	}

	private Item info(Page p, String label, String sub) {
		Item it = new Item();
		it.page = p; it.type = RowType.INFO; it.label = label; it.sub = sub; it.height = 64;
		return it;
	}

	private static String cycle(String current, String[] values, int dir) {
		int idx = 0;
		for (int i = 0; i < values.length; i++) {
			if (values[i].equalsIgnoreCase(current)) {
				idx = i;
				break;
			}
		}
		return values[Math.floorMod(idx + dir, values.length)];
	}

	private static String display(String current, String[] values, String[] names) {
		for (int i = 0; i < values.length; i++) {
			if (values[i].equalsIgnoreCase(current)) {
				return names[i];
			}
		}
		return names[0];
	}

	private List<Item> filteredItems() {
		List<Item> out = new ArrayList<>();
		String q = searchQuery.trim().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) {
			return out;
		}
		for (Page p : Page.values()) {
			for (Item it : pageItems(p)) {
				if (it.type == RowType.INFO) {
					continue;
				}
				String hay = (it.label + " " + (it.sub == null ? "" : it.sub) + " " + p.title).toLowerCase(Locale.ROOT);
				if (hay.contains(q)) {
					out.add(it);
				}
			}
		}
		return out;
	}

	private List<Item> pageItems(Page p) {
		List<Item> l = new ArrayList<>();
		switch (p) {
			case HOME -> {
				l.add(toggle(p, "Lyrics on", "Show synced Spotify lyrics in the world", () -> ConfigManager.spotifyFlyingLyrics, v -> {
					ConfigManager.spotifyFlyingLyrics = v;
					if (!v) SpotifyLyricsOverlay.clear(); else SpotifyService.requestRefresh();
				}));
				l.add(toggle(p, "World board", "Now-playing panel floating above the lyrics", () -> ConfigManager.lyricsWorldBoard, v -> ConfigManager.lyricsWorldBoard = v));
				l.add(toggle(p, "Next line preview", "Show the upcoming line smaller below", () -> ConfigManager.lyricsShowNext, v -> ConfigManager.lyricsShowNext = v));
				l.add(toggle(p, "Battle words", "Burst lyric words when you attack", () -> ConfigManager.lyricsBattleWords, v -> ConfigManager.lyricsBattleWords = v));
				l.add(toggle(p, "Glow", "Soft coloured halo around words", () -> ConfigManager.lyricsGlow, v -> ConfigManager.lyricsGlow = v));
				l.add(toggle(p, "Chromatic split", "RGB split offset on sung words", () -> ConfigManager.lyricsChromatic, v -> ConfigManager.lyricsChromatic = v));
				l.add(toggle(p, "Sparkles", "Twinkling stars around the current word", () -> ConfigManager.lyricsSparkles, v -> ConfigManager.lyricsSparkles = v));
				l.add(action(p, "Test lyrics in world", "Preview this style with a demo line", true, () -> {
					Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
					if (ConfigManager.spotifyFlyingLyrics) {
						SpotifyLyricsOverlay.debugSpawn(mc, "Nova", "rainbow", "lyrics", "float", "up", "in", "the", "world");
					}
					closeToGame();
				}));
				l.add(action(p, "Open ClickGUI", "Modules, HUD editor, themes and more", false, () -> {
					Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
					if (mc != null && mc.gui != null) mc.gui.setScreen(new ClickGuiScreen());
				}));
				l.add(action(p, "Reset defaults", "Restore every Lyrics Studio setting", false, () -> {
					ConfigManager.resetLyricsDefaults();
					NotificationManager.push("Lyrics Studio", "Settings reset to defaults", NotificationManager.Type.INFO);
				}));
			}
			case ANIMATION -> {
				l.add(enumRow(p, "Style", "Where and how the lyric plane floats",
					() -> display(ConfigManager.lyricsStyle, STYLE_VALUES, STYLE_NAMES),
					() -> ConfigManager.lyricsStyle = cycle(ConfigManager.lyricsStyle, STYLE_VALUES, 1),
					() -> ConfigManager.lyricsStyle = cycle(ConfigManager.lyricsStyle, STYLE_VALUES, -1)));
				l.add(slider(p, "Size", 0.6, 1.8, 0.05, "%.2fx", () -> ConfigManager.lyricsSize, v -> ConfigManager.lyricsSize = v));
				l.add(slider(p, "Float up speed", 0.3, 2.0, 0.05, "%.2fx", () -> ConfigManager.lyricsRise, v -> ConfigManager.lyricsRise = v));
				l.add(slider(p, "Sway", 0.0, 2.0, 0.05, "%.2fx", () -> ConfigManager.lyricsSway, v -> ConfigManager.lyricsSway = v));
				l.add(toggle(p, "Impact pulse", "Current word pops and flashes on each new word", () -> ConfigManager.lyricsImpact, v -> ConfigManager.lyricsImpact = v));
				l.add(toggle(p, "Battle words", "Burst lyric words when you attack", () -> ConfigManager.lyricsBattleWords, v -> ConfigManager.lyricsBattleWords = v));
				l.add(toggle(p, "Next line preview", "Show the upcoming line smaller below", () -> ConfigManager.lyricsShowNext, v -> ConfigManager.lyricsShowNext = v));
				l.add(info(p, "TIP", "Use Test lyrics in world on the Home page to preview the current style."));
			}
			case PLACEMENT -> {
				l.add(slider(p, "Distance", 4.0, 16.0, 0.5, "%.1f blocks", () -> ConfigManager.lyricsDistance, v -> ConfigManager.lyricsDistance = v));
				l.add(slider(p, "Spread", 0.6, 1.6, 0.05, "%.2fx", () -> ConfigManager.lyricsSpread, v -> ConfigManager.lyricsSpread = v));
				l.add(slider(p, "Height offset", -1.5, 1.5, 0.1, "%+.1f blocks", () -> ConfigManager.lyricsHeight, v -> ConfigManager.lyricsHeight = v));
				l.add(toggle(p, "3D perspective", "Scale words by depth so near words look bigger", () -> ConfigManager.lyricsPerspective, v -> ConfigManager.lyricsPerspective = v));
				l.add(toggle(p, "Through walls", "Show lyrics even when terrain is in the way", () -> ConfigManager.lyricsThroughWalls, v -> ConfigManager.lyricsThroughWalls = v));
				l.add(toggle(p, "World board", "Now-playing panel above the lyrics", () -> ConfigManager.lyricsWorldBoard, v -> ConfigManager.lyricsWorldBoard = v));
				l.add(info(p, "PLACEMENT", "Lyrics always float in front of your view. The default distance is 8 blocks."));
			}
			case EFFECTS -> {
				l.add(enumRow(p, "Colour mode", "How the letters are coloured",
					() -> display(ConfigManager.lyricsColorMode, COLOR_VALUES, COLOR_NAMES),
					() -> ConfigManager.lyricsColorMode = cycle(ConfigManager.lyricsColorMode, COLOR_VALUES, 1),
					() -> ConfigManager.lyricsColorMode = cycle(ConfigManager.lyricsColorMode, COLOR_VALUES, -1)));
				l.add(colorRow(p, "Primary colour", () -> ConfigManager.lyricsColor1, v -> ConfigManager.lyricsColor1 = v));
				l.add(colorRow(p, "Secondary colour", () -> ConfigManager.lyricsColor2, v -> ConfigManager.lyricsColor2 = v));
				l.add(toggle(p, "Glow", "Soft coloured halo around words", () -> ConfigManager.lyricsGlow, v -> ConfigManager.lyricsGlow = v));
				l.add(toggle(p, "Dynamic glow", "Glow breathes and reacts on the current word", () -> ConfigManager.lyricsDynamicGlow, v -> ConfigManager.lyricsDynamicGlow = v));
				l.add(toggle(p, "Chromatic split", "RGB split offset on sung words", () -> ConfigManager.lyricsChromatic, v -> ConfigManager.lyricsChromatic = v));
				l.add(toggle(p, "Sparkles", "Twinkling stars around the current word", () -> ConfigManager.lyricsSparkles, v -> ConfigManager.lyricsSparkles = v));
				l.add(toggle(p, "Impact shake + flash", "Pulse and flash the current word as it lands", () -> ConfigManager.lyricsImpact, v -> ConfigManager.lyricsImpact = v));
				l.add(info(p, "ALBUM COLOUR", "Album colour uses the dominant colour of the current Spotify cover art."));
			}
			case BOARDS -> {
				l.add(toggle(p, "World now-playing board", "Floating panel with title, artist, time and progress", () -> ConfigManager.lyricsWorldBoard, v -> ConfigManager.lyricsWorldBoard = v));
				l.add(toggle(p, "Next line preview", "Show the upcoming line smaller below the current line", () -> ConfigManager.lyricsShowNext, v -> ConfigManager.lyricsShowNext = v));
				l.add(toggle(p, "Battle words", "Spawn extra lyric words around you when attacking", () -> ConfigManager.lyricsBattleWords, v -> ConfigManager.lyricsBattleWords = v));
				l.add(action(p, "Reload lyrics", "Wrong lyrics? Fetch the synced lyrics again", false, SpotifyService::reloadLyrics));
				l.add(action(p, "Test lyrics in world", "Preview the current style with demo words", true, () -> {
					Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
					if (ConfigManager.spotifyFlyingLyrics) {
						SpotifyLyricsOverlay.debugSpawn(mc, "Nova", "rainbow", "lyrics", "float", "up", "in", "the", "world");
					}
					closeToGame();
				}));
				l.add(info(p, "LYRIC SOURCE", "Synced lyrics are fetched from LRCLIB in the background for the track playing on Spotify."));
			}
			case SPOTIFY -> {
				String status = SpotifyService.hasSession()
					? (SpotifyService.title().isBlank() ? "Unknown track" : SpotifyService.title()) + " — " + SpotifyService.artist()
					: "Not connected. Open the Spotify desktop app, then click Connect.";
				l.add(info(p, "SPOTIFY STATUS", status));
				l.add(action(p, "Connect / Open Spotify", "Start the desktop app and connect via Windows SMTC", true, SpotifyService::connect));
				l.add(action(p, "Play / Pause", "Toggle playback in Spotify", false, SpotifyService::toggle));
				l.add(action(p, "Next track", "Skip to the next song", false, SpotifyService::next));
				l.add(action(p, "Previous track", "Go back to the previous song", false, SpotifyService::previous));
				l.add(action(p, "Reload lyrics", "Wrong lyrics? Fetch them again from LRCLIB", false, SpotifyService::reloadLyrics));
				l.add(toggle(p, "Lyrics on", "Show synced lyrics in the world", () -> ConfigManager.spotifyFlyingLyrics, v -> {
					ConfigManager.spotifyFlyingLyrics = v;
					if (!v) SpotifyLyricsOverlay.clear(); else SpotifyService.requestRefresh();
				}));
				l.add(info(p, "NO LOGIN NEEDED", "Uses the Windows media bridge (SMTC) and public LRCLIB lyrics — no API keys or Premium required."));
			}
		}
		return l;
	}

	// ------------------------------------------------------------------ helpers

	private void hit(int x, int y, int w, int h, Runnable action) {
		if (w > 0 && h > 0 && action != null) {
			hits.add(new Hit(x, y, w, h, action));
		}
	}

	private static boolean inRect(int px, int py, int x, int y, int w, int h) {
		return w > 0 && h > 0 && px >= x && px < x + w && py >= y && py < y + h;
	}

	private void closeToGame() {
		Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
		if (mc != null && mc.gui != null) {
			mc.gui.setScreen(null);
			try {
				mc.mouseHandler.grabMouse();
			} catch (Throwable ignored) {
			}
		}
	}

	@Override
	public void onClose() {
		NovaSounds.playClose();
		dragSlider = null;
		closeToGame();
	}

	private static void drawScaled(GuiGraphicsExtractor g, dev.nova.client.ui.NovaFont font, String s, float x, float y, float scale, int color) {
		drawScaled(g, font, s, x, y, scale, color, 0f);
	}

	private static void drawScaled(GuiGraphicsExtractor g, dev.nova.client.ui.NovaFont font, String s, float x, float y, float scale, int color, float tracking) {
		if (s == null || s.isEmpty()) {
			return;
		}
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(x, y);
			pose.scale(scale, scale);
			if (tracking <= 0.001f) {
				font.draw(g, s, 0, 0, color);
			} else {
				float cx = 0;
				for (int i = 0; i < s.length(); i++) {
					String ch = s.substring(i, i + 1);
					font.draw(g, ch, Math.round(cx), 0, color);
					cx += font.width(ch) + tracking;
				}
			}
		} finally {
			pose.popMatrix();
		}
	}

	private static void drawScaledRight(GuiGraphicsExtractor g, dev.nova.client.ui.NovaFont font, String s, float rightX, float y, float scale, int color) {
		if (s == null || s.isEmpty()) {
			return;
		}
		float w = font.width(s) * scale;
		drawScaled(g, font, s, rightX - w, y, scale, color);
	}

	private static void drawIcon(GuiGraphicsExtractor g, String id, float x, float y, float scale, int color) {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(x, y);
			pose.scale(scale, scale);
			Icons.draw(g, id, 0, 0, color);
		} finally {
			pose.popMatrix();
		}
	}

	private static void drawMusicNote(GuiGraphicsExtractor g, int cx, int cy, int color) {
		Render2D.roundedRect(g, cx - 8, cy + 3, 10, 7, 3, color);
		g.fill(cx - 0, cy - 10, cx + 2, cy + 7, color);
		g.fill(cx, cy - 11, cx + 6, cy - 8, color);
	}

	private static String formatTime(long ms) {
		if (ms < 0L) ms = 0L;
		long s = ms / 1000L;
		return (s / 60L) + ":" + String.format(Locale.ROOT, "%02d", s % 60L);
	}

	// ------------------------------------------------------------------ test helpers

	public void selftestSelectPage(Page p) {
		if (p != null) {
			page = p;
			searchQuery = "";
			searchFocused = false;
			scrollReset();
		}
	}

	public void selftestClickLocal(int lx, int ly) {
		updateLayout(this.width, this.height);
		float sx = winX + lx * winScale;
		float sy = winY + ly * winScale;
		mouseClicked(new MouseButtonEvent(sx, sy, new MouseButtonInfo(0, 0)), false);
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		updateVirtualFromScreen(event.x(), event.y());
		if (event.button() == 0) {
			// search box focus is registered via hits as well; run hits from topmost to bottom
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.has(vmx, vmy)) {
					if (dragSlider != null) {
						dragSlider = null;
					}
					try {
						NovaSounds.playClick();
						h.action.run();
					} catch (Throwable t) {
						NovaClient.LOGGER.error("[Nova] Lyrics Studio action failed: {}", t.toString());
					}
					return true;
				}
			}
			searchFocused = false;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == 0 && dragSlider != null) {
			dragSlider = null;
			ConfigManager.markDirty();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		updateVirtualFromScreen(event.x(), event.y());
		if (dragSlider != null && event.button() == 0) {
			dragSlider.apply(vmx);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			if (searchFocused || !searchQuery.isEmpty()) {
				searchFocused = false;
				searchQuery = "";
				return true;
			}
			onClose();
			return true;
		}
		int key = event.key();
		if (key == GLFW.GLFW_KEY_RIGHT_ALT) {
			onClose();
			return true;
		}
		if (searchFocused) {
			if (key == GLFW.GLFW_KEY_BACKSPACE) {
				if (!searchQuery.isEmpty()) {
					searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
				}
				return true;
			}
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				searchFocused = false;
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (searchFocused) {
			String s = event.codepointAsString();
			if (s != null) {
				for (int i = 0; i < s.length() && searchQuery.length() < 36; i++) {
					char c = s.charAt(i);
					if (c >= 32 && c != 127) {
						searchQuery += c;
					}
				}
			}
			return true;
		}
		return super.charTyped(event);
	}
}
