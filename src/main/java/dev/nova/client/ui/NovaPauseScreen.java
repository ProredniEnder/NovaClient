package dev.nova.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nova.client.NovaClient;
import dev.nova.client.audio.NovaSounds;
import dev.nova.client.audio.SpotifyService;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.module.impl.misc.NovaPauseModule;
import dev.nova.client.render.Render2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Nova Pause — custom Esc pause screen (shown instead of the vanilla pause menu while the
 * "Nova Pause" module is enabled):
 *  - left column: Spotify now-playing card (reads and controls the Spotify desktop app via the
 *    Windows SMTC bridge), Scene check (dimension/biome/chunk), Performance (FPS/frame time/RAM),
 *    Clock &amp; weather, user card;
 *  - centre: 3D player model + name pill;
 *  - right column: server info, Back to Game, Options, Advancements, Statistics, Mods, More,
 *    Disconnect.
 */
public final class NovaPauseScreen extends Screen {
	private static final int VW = 1280;
	private static final int VH = 720;
	private static final Identifier MEDIA_ICONS = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "textures/gui/media_icons.png");
	private static final int ICON_PLAY = 0;
	private static final int ICON_PAUSE = 1;
	private static final int ICON_PREV = 2;
	private static final int ICON_NEXT = 3;
	private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
	private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.ENGLISH);

	private record Hit(int x, int y, int w, int h, Runnable action) {
	}

	private final List<Hit> hits = new ArrayList<>();
	private boolean moreExpanded = false;
	private int vmx = -9999;
	private int vmy = -9999;
	private float vScale = 1f;
	private float vOffX = 0f;
	private float vOffY = 0f;

	public NovaPauseScreen() {
		super(Component.literal("Nova Pause"));
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void tick() {
		SpotifyService.requestRefresh();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		// keep the world clearly visible like the reference; just a soft dark veil + edge gradients
		g.fill(0, 0, this.width, this.height, 0x3A0D0A18);
		int band = Math.max(1, this.height / 4);
		Render2D.gradientV(g, 0, 0, this.width, band, 0x66100B1C, 0x00000000);
		Render2D.gradientV(g, 0, this.height - band, this.width, band, 0x00000000, 0x77100B1C);
	}

	private void updateVirtual(int gw, int gh) {
		float s = Math.min(gw / (float) VW, gh / (float) VH);
		if (s < 0.15f) {
			s = 0.15f;
		}
		vScale = s;
		vOffX = (gw - VW * s) * 0.5f;
		vOffY = (gh - VH * s) * 0.5f;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		hits.clear();
		int gw = g.guiWidth();
		int gh = g.guiHeight();
		updateVirtual(gw, gh);
		vmx = (int) Math.round((mouseX - vOffX) / vScale);
		vmy = (int) Math.round((mouseY - vOffY) / vScale);
		// 3D player model: GuiGraphicsExtractor.entity renders in real GUI coordinates (independent of
		// our virtual pose), so call it before the pose transform with converted coordinates.
		NovaPauseModule cfg = NovaPauseModule.get();
		Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
		if (cfg != null && cfg.playerModel() && mc != null && mc.player != null) {
			try {
				int x1 = Math.round(vOffX + 370 * vScale);
				int y1 = Math.round(vOffY + 6 * vScale);
				int x2 = Math.round(vOffX + 830 * vScale);
				int y2 = Math.round(vOffY + 715 * vScale);
				int sc = Math.max(1, Math.round(185 * vScale));
				InventoryScreen.extractEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, sc, 0.0625f, mouseX, mouseY, mc.player);
			} catch (Throwable ignored) {
			}
		}
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(vOffX, vOffY);
			pose.scale(vScale, vScale);
			draw(g);
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] Pause screen render error", t);
		} finally {
			pose.popMatrix();
		}
	}

	private void draw(GuiGraphicsExtractor g) {
		Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
		if (mc == null || mc.player == null) {
			return;
		}
		NovaPauseModule cfg = NovaPauseModule.get();
		if (cfg == null) {
			return;
		}
		// ---- centre: name pill (the 3D player model itself is drawn in extractRenderState before the pose)
		drawNamePill(g, mc);

		// ---- left column cards
		if (cfg.spotifyCard()) {
			drawSpotifyCard(g, mc, 18, 282, 264, 102);
		}
		if (cfg.sceneCard()) {
			drawSceneCard(g, mc, 18, 394, 264, 70);
		}
		if (cfg.perfCard()) {
			drawPerfCard(g, mc, 18, 474, 264, 52);
		}
		if (cfg.clockCard()) {
			drawClockCard(g, mc, 18, 536, 264, 72);
		}
		if (cfg.userCard()) {
			drawUserCard(g, mc, 18, 618, 264, 44);
		}
		// ---- right column
		drawRightColumn(g, mc);
	}

	// ------------------------------------------------------------------ centre

	private void drawNamePill(GuiGraphicsExtractor g, Minecraft mc) {
		String name = mc.player.getName().getString();
		int w = Math.max(86, Fonts.BOLD.width(name) + 24);
		int x = 600 - w / 2;
		int y = 12;
		Render2D.shadow(g, x, y, w, 34, 8, 3, 0x55000000);
		Render2D.roundedBox(g, x, y, w, 34, 9, 0xE60B0B12, 0x26FFFFFF);
		Fonts.BOLD.drawCentered(g, name, 600, y + 6, 0xFFFFFFFF);
		Fonts.SMALL.drawCentered(g, "You", 600, y + 19, Render2D.withAlpha(0xC9D1E3, 0xAA));
	}

	// ------------------------------------------------------------------ cards

	private void drawSpotifyCard(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int w, int h) {
		Render2D.shadow(g, x, y, w, h, 10, 5, 0x66000000);
		Render2D.roundedBox(g, x, y, w, h, 14, 0xEE0B0B12, 0x24FFFFFF);
		boolean live = SpotifyService.bridgeAlive();
		boolean session = SpotifyService.hasSession() && live;
		int ax = x + 12;
		int ay = y + 11;
		int as = 64;
		// album art (rounded-corner PNG uploaded as a dynamic texture) or gradient placeholder
		Render2D.roundedRect(g, ax - 1, ay - 1, as + 2, as + 2, 11, 0x28FFFFFF);
		boolean artDrawn = false;
		if (session && SpotifyService.artReady()) {
			try {
				Render2D.texCover(g, SpotifyService.ART_ID, SpotifyService.artWidth(), SpotifyService.artHeight(), ax, ay, as, as, 0.5f, 0.5f, -1);
				artDrawn = true;
			} catch (Throwable ignored) {
			}
		}
		if (!artDrawn) {
			Render2D.roundedRect(g, ax, ay, as, as, 10, session ? 0xFF1E7A45 : 0xFF201E30);
			Render2D.roundedRect(g, ax + 1, ay + 1, as - 2, as / 2, 9, 0x18FFFFFF);
			drawMusicNote(g, ax + as / 2 - 1, ay + as / 2 - 1, session ? 0xFFE9FFF0 : 0xFF9B82FF);
		}
		int tx = x + 88;
		int textW = w - 88 - 50;
		int buttonCx = x + w - 30;
		int buttonCy = y + 36;
		if (!session) {
			Fonts.MEDIUM_BOLD.draw(g, "Spotify", tx, y + 17, 0xFFFFFFFF);
			String st;
			if (!SpotifyService.isAvailable()) {
				st = "Bridge unavailable";
			} else if (SpotifyService.error() != null) {
				st = "Bridge error - click play to retry";
			} else if (live) {
				st = "Open Spotify to connect";
			} else {
				st = "Connecting...";
			}
			Fonts.SMALL.draw(g, Render2D.trim(Fonts.SMALL, st, textW + 10), tx, y + 34, Render2D.withAlpha(0xC9D1E3, 0xB0));
			boolean hovPlay = inRect(vmx, vmy, buttonCx - 18, buttonCy - 18, 36, 36);
			if (hovPlay) {
				Render2D.roundedRect(g, buttonCx - 20, buttonCy - 20, 40, 40, 20, 0x339B82FF);
			}
			Render2D.roundedRect(g, buttonCx - 16, buttonCy - 16, 32, 32, 16, Render2D.mix(0xFF8B6FF5, 0xFFA991FF, hovPlay ? 0.9f : 0.0f));
			drawMediaIcon(g, ICON_PLAY, buttonCx + 1, buttonCy, 15, 0xFFFFFFFF);
			hit(buttonCx - 18, buttonCy - 18, 36, 36, SpotifyService::connect);
			Fonts.SMALL.draw(g, Render2D.trim(Fonts.SMALL, "Click play to open the Spotify desktop app", w - 28), ax, y + h - 18, Render2D.withAlpha(0xC9D1E3, 0x70));
			return;
		}
		String tTitle = SpotifyService.title().isBlank() ? "Unknown track" : SpotifyService.title();
		String tArtist = SpotifyService.artist().isBlank() ? "Unknown artist" : SpotifyService.artist();
		Fonts.MEDIUM_BOLD.draw(g, Render2D.trim(Fonts.MEDIUM_BOLD, tTitle, textW), tx, y + 16, 0xFFFFFFFF);
		// quick toggle for the Spotify flying-lyrics effect (also in Nova Settings -> General)
		{
			int lw = 34, lh = 13, lx = x + w - 46, ly = y + 6;
			boolean lyricsOn = ConfigManager.spotifyFlyingLyrics;
			boolean hovLyr = inRect(vmx, vmy, lx, ly, lw, lh);
			Render2D.roundedBox(g, lx, ly, lw, lh, 6,
				lyricsOn ? Render2D.withAlpha(0xFF8B6FF5, hovLyr ? 0xCC : 0x88) : (hovLyr ? 0x30FFFFFF : 0x18FFFFFF),
				lyricsOn ? Render2D.withAlpha(0xFFFFFFFF, 0x88) : Render2D.withAlpha(0xFFFFFFFF, 0x38));
			Fonts.SMALL_BOLD.drawCentered(g, "LYR", lx + lw / 2, ly + 2, lyricsOn ? 0xFFFFFFFF : Render2D.withAlpha(0xC9D1E3, 0xA8));
			hit(lx, ly, lw, lh, () -> {
				ConfigManager.spotifyFlyingLyrics = !ConfigManager.spotifyFlyingLyrics;
				ConfigManager.markDirty();
				if (!ConfigManager.spotifyFlyingLyrics) {
					dev.nova.client.ui.SpotifyLyricsOverlay.clear();
				}
				SpotifyService.requestRefresh();
			});
		}
		Fonts.SMALL.draw(g, Render2D.trim(Fonts.SMALL, tArtist + "  ·  Spotify", textW), tx, y + 33, Render2D.withAlpha(0xC9D1E3, 0xBB));

		boolean playing = SpotifyService.isPlaying();
		boolean hovPlay = inRect(vmx, vmy, buttonCx - 18, buttonCy - 18, 36, 36);
		if (hovPlay) {
			Render2D.roundedRect(g, buttonCx - 20, buttonCy - 20, 40, 40, 20, 0x339B82FF);
		}
		Render2D.roundedRect(g, buttonCx - 16, buttonCy - 16, 32, 32, 16, Render2D.mix(0xFF8B6FF5, 0xFFA991FF, hovPlay ? 0.9f : 0.0f));
		drawMediaIcon(g, playing ? ICON_PAUSE : ICON_PLAY, buttonCx + (playing ? 0 : 1), buttonCy, 15, 0xFFFFFFFF);
		hit(buttonCx - 18, buttonCy - 18, 36, 36, SpotifyService::toggle);

		// bottom controls row — fully below the album art
		int rowY = y + 86;
		boolean hovPrev = inRect(vmx, vmy, x + 4, y + 72, 28, 28);
		if (hovPrev) {
			Render2D.roundedRect(g, x + 8, y + 76, 20, 20, 6, 0x1EFFFFFF);
		}
		drawMediaIcon(g, ICON_PREV, x + 18, rowY, 13, hovPrev ? 0xFFFFFFFF : 0xD6E8EBF8);
		hit(x + 4, y + 72, 28, 28, SpotifyService::previous);

		long pos = SpotifyService.positionMs();
		long dur = SpotifyService.durationMs();
		Fonts.SMALL.drawRight(g, formatTime(pos), x + 52, rowY - 4, Render2D.withAlpha(0xE8EBF8, 0xC8));
		int barX = x + 58;
		int barW = w - 58 - 56;
		int barY = rowY - 2;
		boolean hovBar = inRect(vmx, vmy, barX - 4, barY - 9, barW + 8, 20);
		Render2D.roundedRect(g, barX, barY - 1, barW, 7, 3, 0x2EFFFFFF);
		float ratio = dur > 0L ? Math.max(0f, Math.min(1f, pos / (float) dur)) : 0f;
		int fillW = Math.round(barW * ratio);
		if (fillW > 0) {
			Render2D.roundedRect(g, barX, barY - 1, fillW, 7, 3, hovBar ? 0xFFB9A5FF : 0xFF9B7CFF);
		}
		Render2D.roundedRect(g, barX + fillW - 5, barY - 4, 12, 13, 6, hovBar ? 0xFFFFFFFF : 0xFFF2EEFF);
		final long durForSeek = dur;
		hit(barX - 4, barY - 9, barW + 8, 20, () -> {
			if (durForSeek <= 0L) {
				return;
			}
			float r = (vmx - barX) / (float) Math.max(1, barW);
			r = Math.max(0f, Math.min(1f, r));
			SpotifyService.seekTo(Math.round(r * durForSeek));
		});
		Fonts.SMALL.draw(g, formatTime(dur), x + w - 52, rowY - 4, Render2D.withAlpha(0xE8EBF8, 0x96));
		boolean hovNext = inRect(vmx, vmy, x + w - 32, y + 72, 28, 28);
		if (hovNext) {
			Render2D.roundedRect(g, x + w - 28, y + 76, 20, 20, 6, 0x1EFFFFFF);
		}
		drawMediaIcon(g, ICON_NEXT, x + w - 18, rowY, 13, hovNext ? 0xFFFFFFFF : 0xD6E8EBF8);
		hit(x + w - 32, y + 72, 28, 28, SpotifyService::next);
	}

	private void drawSceneCard(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int w, int h) {
		Render2D.shadow(g, x, y, w, h, 10, 5, 0x66000000);
		Render2D.roundedBox(g, x, y, w, h, 12, 0xEA0B0B12, 0x22FFFFFF);
		Render2D.roundedRect(g, x + 10, y + 14, 42, 42, 21, 0x26FFFFFF);
		drawIconCentered(g, "basefinding", x + 31, y + 35, 1.7f, 0xFFB9A5FF);
		Fonts.MEDIUM_BOLD.draw(g, "Scene check", x + 64, y + 13, 0xFFFFFFFF);
		String biome = biomeName(mc);
		String dim = dimensionName(mc);
		Fonts.SMALL.draw(g, Render2D.trim(Fonts.SMALL, biome + "  ·  " + dim, w - 64 - 24), x + 64, y + 29, Render2D.withAlpha(0xC9D1E3, 0xB8));
		String coords = "Chunk " + mc.player.chunkPosition().x() + ", " + mc.player.chunkPosition().z()
			+ "  ·  X " + mc.player.getBlockX() + " Z " + mc.player.getBlockZ();
		Fonts.SMALL.draw(g, Render2D.trim(Fonts.SMALL, coords, w - 64 - 16), x + 64, y + 42, Render2D.withAlpha(0xC9D1E3, 0x88));
		drawIconCentered(g, "chevron_right", x + w - 16, y + 35, 1.25f, Render2D.withAlpha(0xC9D1E3, 0x99));
		hit(x, y, w, h, () -> openClickGui(mc, ClickGuiScreen.Page.BASEFINDING));
	}

	private void drawPerfCard(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int w, int h) {
		Render2D.shadow(g, x, y, w, h, 10, 5, 0x66000000);
		Render2D.roundedBox(g, x, y, w, h, 12, 0xEA0B0B12, 0x22FFFFFF);
		drawIcon(g, "refresh", x + 13, y + 20, 1.35f, 0xFFB9A5FF);
		int fps = Math.max(0, mc.getFps());
		float ms = fps > 0 ? 1000f / fps : 0f;
		Fonts.MEDIUM_BOLD.draw(g, fps + " FPS", x + 34, y + 10, 0xFFFFFFFF);
		Fonts.SMALL.draw(g, String.format(Locale.ROOT, "%.1f ms per frame", ms), x + 34, y + 27, Render2D.withAlpha(0xC9D1E3, 0xA8));
		int ramPct = 0;
		try {
			Runtime rt = Runtime.getRuntime();
			long used = rt.totalMemory() - rt.freeMemory();
			long max = rt.maxMemory();
			ramPct = max > 0 ? (int) Math.round(used * 100.0 / max) : 0;
		} catch (Throwable ignored) {
		}
		Fonts.MEDIUM_BOLD.drawRight(g, ramPct + "%", x + w - 12, y + 10, 0xFFFFFFFF);
		Fonts.SMALL.drawRight(g, "RAM", x + w - 12, y + 27, Render2D.withAlpha(0xC9D1E3, 0xA8));
	}

	private void drawClockCard(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int w, int h) {
		Render2D.shadow(g, x, y, w, h, 10, 5, 0x66000000);
		Render2D.roundedBox(g, x, y, w, h, 12, 0xE64E8CD6, 0x40FFFFFF);
		Render2D.roundedRect(g, x + 1, y + 1, w - 2, h / 2, 10, 0x18FFFFFF);
		ZonedDateTime now = ZonedDateTime.now();
		String time = now.format(TIME_FMT);
		String date = now.format(DATE_FMT);
		drawScaled(g, Fonts.MEDIUM_BOLD, time, x + 14, y + 11, 1.65f, 0xFFFFFFFF);
		Fonts.SMALL.draw(g, date, x + 15, y + 49, 0xDDFFFFFF);
		drawWeather(g, mc, x + w - 42, y + 36);
	}

	private void drawUserCard(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int w, int h) {
		Render2D.shadow(g, x, y, w, h, 10, 5, 0x66000000);
		Render2D.roundedBox(g, x, y, w, h, 10, 0xEA0B0B12, 0x22FFFFFF);
		int fs = 28;
		int fx = x + 10;
		int fy = y + 8;
		boolean faceDrawn = false;
		try {
			Identifier skin = mc.player.getSkin().body().texturePath();
			if (skin != null) {
				Render2D.texRegion(g, skin, 64, 64, fx, fy, fs, fs, 8, 8, 8, 8, -1);
				faceDrawn = true;
			}
		} catch (Throwable ignored) {
		}
		if (!faceDrawn) {
			Render2D.roundedRect(g, fx, fy, fs, fs, 6, 0xFF2A2836);
			drawIconCentered(g, "player", fx + fs / 2f, fy + fs / 2f, 1.5f, 0xFFB9A5FF);
		}
		String name = mc.player.getName().getString();
		Fonts.BOLD.draw(g, Render2D.trim(Fonts.BOLD, name, w - 46 - 34), x + 46, y + 8, 0xFFFFFFFF);
		Fonts.SMALL.draw(g, "You", x + 46, y + 22, Render2D.withAlpha(0xC9D1E3, 0xA8));
		drawIconCentered(g, "player", x + w - 19, y + 22, 1.35f, Render2D.withAlpha(0xC9D1E3, 0x99));
		hit(x, y, w, h, () -> openClickGui(mc, ClickGuiScreen.Page.PLAYER));
	}

	// ------------------------------------------------------------------ right column

	private void drawRightColumn(GuiGraphicsExtractor g, Minecraft mc) {
		int x = 916;
		int w = 344;
		boolean singleplayer = isSingleplayer(mc);
		String serverName = serverName(mc, singleplayer);
		int online = 0;
		int ping = 0;
		if (!singleplayer && mc.getConnection() != null) {
			try {
				online = mc.getConnection().getOnlinePlayers().size();
			} catch (Throwable ignored) {
			}
			try {
				PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
				if (info != null) {
					ping = info.getLatency();
				}
			} catch (Throwable ignored) {
			}
		}
		boolean paused = singleplayer && !isPublished(mc);

		Render2D.roundedRect(g, x, 143, 7, 7, 2, 0xFFB9A5FF);
		Fonts.SMALL_BOLD.draw(g, singleplayer ? "SINGLEPLAYER" : "MULTIPLAYER", x + 12, 143, 0xFFB9A5FF);
		String trimmedName = Fonts.MEDIUM_BOLD.trim(serverName, Math.round(w / 1.72f));
		drawScaled(g, Fonts.MEDIUM_BOLD, trimmedName, x, 156, 1.72f, 0xFFFFFFFF);
		String stats = singleplayer ? "Local world  ·  0 ms" : (online + " online  ·  " + ping + " ms");
		Fonts.SMALL.draw(g, stats, x, 186, Render2D.withAlpha(0xC9D1E3, 0xB8));
		Render2D.roundedRect(g, x + 1, 207, 6, 6, 3, 0xFF5BD68A);
		String stateText = paused ? "Paused" : "Not paused";
		Fonts.BOLD.draw(g, stateText, x + 13, 205, 0xFFFFFFFF);
		int stW = Fonts.BOLD.width(stateText);
		Fonts.SMALL.draw(g, singleplayer ? "Singleplayer" : "Multiplayer", x + 13 + stW + 8, 207, Render2D.withAlpha(0xC9D1E3, 0x99));

		// Back to Game
		int by = 238;
		int bh = 44;
		boolean hovBack = inRect(vmx, vmy, x, by, w, bh);
		Render2D.shadow(g, x, by, w, bh, 8, 4, 0x55000000);
		int btnCol = Render2D.mix(hovBack ? 0xFFA58BFF : 0xFF8B6FF5, hovBack ? 0xFFBBA8FF : 0xFF9C82FF, 0.4f);
		Render2D.roundedBox(g, x, by, w, bh, 10, btnCol, Render2D.withAlpha(0xFFFFFFFF, hovBack ? 0x66 : 0x2E));
		String back = "Back to Game";
		float bs = 1.35f;
		int btw = Math.round(Fonts.MEDIUM_BOLD.width(back) * bs);
		drawScaled(g, Fonts.MEDIUM_BOLD, back, x + (w - btw) / 2f, by + 13, bs, 0xFF1B1029);
		hit(x, by, w, bh, this::closeToGame);

		// menu rows
		int rowY = 298;
		int rowH = 31;
		rowY = menuRow(g, "settings", "Options", x, rowY, w, rowH, () -> mc.gui.setScreen(new OptionsScreen(this, mc.options, true)));
		if (mc.player.connection != null) {
			rowY = menuRow(g, "star", "Advancements", x, rowY, w, rowH, () -> mc.gui.setScreen(new AdvancementsScreen(mc.player.connection.getAdvancements(), this)));
		}
		rowY = menuRow(g, "list", "Statistics", x, rowY, w, rowH, () -> mc.gui.setScreen(new StatsScreen(this, mc.player.getStats())));
		rowY = menuRow(g, "mods", "Mods", x, rowY, w, rowH, () -> mc.gui.setScreen(new ClickGuiScreen(ClickGuiScreen.Page.MODS)));
		rowY = menuRow(g, "configs", moreExpanded ? "Less" : "More", x, rowY, w, rowH, () -> moreExpanded = !moreExpanded);
		if (moreExpanded) {
			rowY = menuRow(g, "all", "Nova ClickGUI", x, rowY, w, rowH, () -> mc.gui.setScreen(new ClickGuiScreen(ClickGuiScreen.Page.ALL)));
			rowY = menuRow(g, "player", "Social Interactions", x, rowY, w, rowH, () -> mc.gui.setScreen(new SocialInteractionsScreen(this)));
		}

		// disconnect / save & quit
		int dy = Math.min(694 - 34, rowY + 12);
		boolean hovDisconnect = inRect(vmx, vmy, x, dy, w, 34);
		Render2D.roundedBox(g, x, dy, w, 34, 8, hovDisconnect ? 0x44E5484D : 0x22E5484D, Render2D.withAlpha(0xFFE5484D, hovDisconnect ? 0x99 : 0x55));
		drawIcon(g, "power", x + 10, dy + 11, 1.15f, 0xFFFF6B6B);
		Fonts.MEDIUM_BOLD.draw(g, singleplayer ? "Save & Quit to Title" : "Disconnect", x + 27, dy + 11, 0xFFFF7A7A);
		hit(x, dy, w, 34, () -> {
			try {
				mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
			} catch (Throwable t) {
				closeToGame();
			}
		});
	}

	private int menuRow(GuiGraphicsExtractor g, String icon, String label, int x, int y, int w, int h, Runnable action) {
		boolean hov = inRect(vmx, vmy, x - 4, y, w + 8, h);
		if (hov) {
			Render2D.roundedRect(g, x - 4, y + 1, w + 8, h - 2, 7, 0x16FFFFFF);
		}
		drawIcon(g, icon, x + 1, y + 8, 1.25f, hov ? 0xFFFFFFFF : 0xFFC3C8DA);
		Fonts.MEDIUM_BOLD.draw(g, label, x + 22, y + 9, hov ? 0xFFFFFFFF : 0xFFE8EBF8);
		hit(x - 4, y, w + 8, h, action);
		return y + h;
	}

	// ------------------------------------------------------------------ helpers

	private void hit(int x, int y, int w, int h, Runnable action) {
		if (w > 0 && h > 0) {
			hits.add(new Hit(x, y, w, h, action));
		}
	}

	private static boolean inRect(int px, int py, int x, int y, int w, int h) {
		return w > 0 && h > 0 && px >= x && px < x + w && py >= y && py < y + h;
	}

	private void updateVirtualFromScreen(double sx, double sy) {
		updateVirtual(this.width, this.height);
		vmx = (int) Math.round((sx - vOffX) / vScale);
		vmy = (int) Math.round((sy - vOffY) / vScale);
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
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		updateVirtualFromScreen(event.x(), event.y());
		if (event.button() == 0) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (inRect(vmx, vmy, h.x, h.y, h.w, h.h)) {
					try {
						NovaSounds.playClick();
						h.action.run();
					} catch (Throwable t) {
						NovaClient.LOGGER.error("[Nova] Pause screen action failed", t);
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			onClose();
			return true;
		}
		int key = event.key();
		if (key == GLFW.GLFW_KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		NovaSounds.playClose();
		closeToGame();
	}

	private static void openClickGui(Minecraft mc, ClickGuiScreen.Page page) {
		if (mc != null && mc.gui != null) {
			mc.gui.setScreen(new ClickGuiScreen(page));
		}
	}

	private static void drawScaled(GuiGraphicsExtractor g, NovaFont font, String s, float x, float y, float scale, int color) {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(x, y);
			pose.scale(scale, scale);
			font.draw(g, s, 0, 0, color);
		} finally {
			pose.popMatrix();
		}
	}

	/** Anti-aliased play/pause/prev/next icons from the 4-cell media_icons.png atlas. */
	private static void drawMediaIcon(GuiGraphicsExtractor g, int index, int cx, int cy, int size, int color) {
		int dx = cx - size / 2;
		int dy = cy - size / 2;
		Render2D.texRegion(g, MEDIA_ICONS, 256, 64, dx, dy, size, size, index * 64f, 0f, 64, 64, color);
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

	private static void drawIconCentered(GuiGraphicsExtractor g, String id, float cx, float cy, float scale, int color) {
		float size = Icons.SIZE * scale;
		drawIcon(g, id, cx - size / 2f, cy - size / 2f, scale, color);
	}

	private static void drawMusicNote(GuiGraphicsExtractor g, int cx, int cy, int color) {
		Render2D.roundedRect(g, cx - 10, cy + 4, 13, 9, 4, color);
		g.fill(cx, cy - 13, cx + 2, cy + 8, color);
		g.fill(cx + 2, cy - 13, cx + 5, cy - 9, color);
		g.fill(cx + 5, cy - 10, cx + 8, cy - 6, color);
		g.fill(cx + 8, cy - 7, cx + 10, cy - 3, color);
	}

	private static String formatTime(long ms) {
		long sec = Math.max(0L, ms / 1000L);
		long m = sec / 60L;
		long s = sec % 60L;
		long hr = m / 60L;
		if (hr > 0) {
			return String.format(Locale.ROOT, "%d:%02d:%02d", hr, m % 60L, s);
		}
		return String.format(Locale.ROOT, "%d:%02d", m, s);
	}

	private static void drawWeather(GuiGraphicsExtractor g, Minecraft mc, int cx, int cy) {
		boolean rain = false;
		try {
			rain = mc.level != null && mc.level.isRaining();
		} catch (Throwable ignored) {
		}
		int hour = LocalTime.now().getHour();
		if (rain) {
			Render2D.roundedRect(g, cx - 14, cy - 2, 13, 10, 5, 0xFFF4F7FF);
			Render2D.roundedRect(g, cx - 4, cy - 7, 15, 14, 7, 0xFFF4F7FF);
			Render2D.roundedRect(g, cx + 5, cy - 1, 12, 9, 5, 0xFFE8EEFF);
			for (int i = 0; i < 3; i++) {
				g.fill(cx - 10 + i * 8, cy + 12, cx - 8 + i * 8, cy + 19, 0xCCE3F2FF);
			}
		} else if (hour >= 6 && hour < 19) {
			Render2D.roundedRect(g, cx - 9, cy - 9, 18, 18, 9, 0xFFFFD866);
			int[] dx = {0, 8, 8, 0, -8, -8, 6, -6, 6, -6};
			for (int i = 0; i < 8; i++) {
				double ang = i * Math.PI / 4.0;
				int rx = cx + (int) Math.round(Math.cos(ang) * 14) - 1;
				int ry = cy + (int) Math.round(Math.sin(ang) * 14) - 1;
				Render2D.roundedRect(g, rx - 1, ry - 1, 3, 3, 1, 0xFFFFE28A);
			}
		} else {
			Render2D.roundedRect(g, cx - 10, cy - 10, 19, 19, 10, 0xFFF7F0C4);
			Render2D.roundedRect(g, cx - 3, cy - 13, 18, 18, 9, 0xFF5A96DC);
		}
	}

	private static String biomeName(Minecraft mc) {
		try {
			var key = mc.level.getBiome(mc.player.blockPosition()).unwrapKey();
			if (key.isPresent()) {
				String p = key.get().identifier().getPath().replace('_', ' ');
				if (!p.isEmpty()) {
					return Character.toUpperCase(p.charAt(0)) + p.substring(1);
				}
			}
		} catch (Throwable ignored) {
		}
		return "Unknown biome";
	}

	private static String dimensionName(Minecraft mc) {
		try {
			String p = mc.level.dimension().identifier().getPath().replace('_', ' ');
			if (p.startsWith("the ")) {
				p = p.substring(4);
			}
			if (!p.isEmpty()) {
				return Character.toUpperCase(p.charAt(0)) + p.substring(1);
			}
		} catch (Throwable ignored) {
		}
		return "World";
	}

	private static boolean isSingleplayer(Minecraft mc) {
		try {
			return mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null;
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean isPublished(Minecraft mc) {
		try {
			return mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished();
		} catch (Throwable t) {
			return false;
		}
	}

	private static String serverName(Minecraft mc, boolean singleplayer) {
		try {
			if (!singleplayer) {
				ServerData sd = mc.getCurrentServer();
				if (sd != null) {
					if (sd.name != null && !sd.name.isBlank()) {
						return sd.name;
					}
					if (sd.ip != null && !sd.ip.isBlank()) {
						return sd.ip;
					}
				}
				return "Multiplayer";
			}
			if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
				String n = mc.getSingleplayerServer().getWorldData().getLevelName();
				if (n != null && !n.isBlank()) {
					return n;
				}
			}
			return "Singleplayer";
		} catch (Throwable t) {
			return singleplayer ? "Singleplayer" : "Multiplayer";
		}
	}
}
