package dev.nova.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nova.client.NovaClient;
import dev.nova.client.audio.NovaSounds;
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
 *  - left column: Scene check (dimension/biome/chunk), Performance (FPS/frame time/RAM),
 *    Clock &amp; weather, user card;
 *  - centre: 3D player model + name pill;
 *  - right column: server info, Back to Game, Options, Advancements, Statistics, Mods, More,
 *    Disconnect.
 */
public final class NovaPauseScreen extends Screen {
	private static final int VW = 1280;
	private static final int VH = 720;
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
		if (cfg.sceneCard()) {
			drawSceneCard(g, mc, 18, 282, 264, 70);
		}
		if (cfg.perfCard()) {
			drawPerfCard(g, mc, 18, 364, 264, 52);
		}
		if (cfg.clockCard()) {
			drawClockCard(g, mc, 18, 428, 264, 72);
		}
		if (cfg.userCard()) {
			drawUserCard(g, mc, 18, 512, 264, 44);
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
