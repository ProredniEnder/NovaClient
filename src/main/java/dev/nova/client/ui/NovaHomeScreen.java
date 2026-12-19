package dev.nova.client.ui;

import dev.nova.client.NovaClient;
import dev.nova.client.config.UiChoices;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.ui.theme.ThemeManager;
import dev.nova.client.visual.NovaVisuals;
import dev.nova.client.visual.VisualTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Nova home screen (custom main menu). Replaces the vanilla TitleScreen when
 * "Custom Home" is enabled in Visuals. Uses the selected visual theme's background,
 * offers Singleplayer / Multiplayer / Nova Client / Options / Quit and a visual theme
 * switcher card, all drawn in a 1280x720 virtual canvas scaled to the window.
 */
public final class NovaHomeScreen extends Screen {
	private static final float VW = 1280.0f;
	private static final float VH = 720.0f;
	private static final Identifier EMBLEM = Identifier.fromNamespaceAndPath("nova", "textures/gui/loading_emblem.png");
	private static final int EMBLEM_TEX = 512;

	private record Hit(float x, float y, float w, float h, boolean enabled, Runnable action) {
		boolean contains(float px, float py) {
			return enabled && px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	private final List<Hit> hits = new ArrayList<>();
	private final Map<String, Float> hover = new HashMap<>();
	private final long openedAt = System.currentTimeMillis();
	private long lastFrameNs = 0L;
	private float dt = 1f / 60f;
	private float ox, oy, s = 1f;
	private long themeChangedAt = 0L;

	public NovaHomeScreen() {
		super(Component.literal("Nova Client"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	private void computeLayout() {
		s = Math.min(this.height / VH, this.width / VW);
		s = Math.max(0.35f, s);
		ox = (this.width - VW * s) * 0.5f;
		oy = (this.height - VH * s) * 0.5f;
	}

	private float hoverAnim(String key, boolean on) {
		float cur = hover.getOrDefault(key, 0f);
		float next = Ui.approach(cur, on ? 1f : 0f, dt, 18f);
		hover.put(key, next);
		return next;
	}

	// ------------------------------------------------------------------ background

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		VisualTheme vt = NovaVisuals.get();
		long now = System.currentTimeMillis();
		float tOpen = Ui.easeOutCubic(Math.min(1f, (now - openedAt) / 420f));
		float pan = (float) (0.5 + 0.10 * Math.sin(now / 24000.0));
		Render2D.texCover(g, vt.background, NovaVisuals.BG_W, NovaVisuals.BG_H, 0, 0, this.width, this.height, pan, 0.42f, -1);
		long since = now - themeChangedAt;
		if (themeChangedAt > 0 && since < 380L) {
			float f = 1.0f - since / 380.0f;
			Render2D.fill(g, 0, 0, this.width, this.height, Render2D.withAlpha(vt.accent, (int) (70 * f)));
		}
		// legibility overlays
		Render2D.gradientH(g, 0, 0, Math.round(this.width * 0.66f), this.height, 0xE6050614, 0x00050614);
		Render2D.gradientV(g, 0, Math.round(this.height * 0.60f), this.width, this.height - Math.round(this.height * 0.60f), 0x00000000, 0xC0050614);
		Render2D.gradientV(g, 0, 0, this.width, Math.round(this.height * 0.17f), 0x99050614, 0x00000000);
		if (vt.nightPrimary) {
			drawShootingStars(g, this.width, this.height, now);
		}
		if (tOpen < 1f) {
			Render2D.fill(g, 0, 0, this.width, this.height, Render2D.withAlpha(0xFF050614, (int) (255 * (1f - tOpen))));
		}
	}

	private static void drawShootingStars(GuiGraphicsExtractor g, int w, int h, long now) {
		for (int k = 0; k < 2; k++) {
			long period = 5600L + k * 2900L;
			long t = (now + k * 2600L) % period;
			float dur = 1150f;
			if (t > dur) {
				continue;
			}
			float p = t / dur;
			float sx = w * (0.34f + 0.22f * k) + p * w * 0.18f;
			float sy = h * (0.10f + 0.08f * k) + p * h * 0.13f;
			float len = h * 0.075f;
			float alpha = (float) Math.sin(Math.PI * p);
			int col = Render2D.withAlpha(0xFFFFFFFF, (int) (190 * alpha));
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(sx, sy);
			pose.rotate((float) Math.toRadians(30.0));
			Render2D.fill(g, (int) -len, -1, (int) len, 2, col);
			Render2D.fill(g, -3, -2, 6, 4, col);
			pose.popMatrix();
		}
	}

	// ------------------------------------------------------------------ UI

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long nowNs = System.nanoTime();
		dt = lastFrameNs == 0L ? 1f / 60f : Math.max(0.001f, Math.min(0.05f, (nowNs - lastFrameNs) / 1_000_000_000f));
		lastFrameNs = nowNs;
		computeLayout();
		Theme th = ThemeManager.get();
		float tOpen = Ui.easeOutCubic(Math.min(1f, (System.currentTimeMillis() - openedAt) / 380f));
		float vx = (mouseX - ox) / s;
		float vy = (mouseY - oy) / s;
		hits.clear();
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(ox, oy + (1f - tOpen) * 16f * s);
		pose.scale(s, s);
		try {
			drawUi(g, th, vx, vy);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Home render error: {}", t.toString());
		} finally {
			pose.popMatrix();
		}
	}

	private void drawUi(GuiGraphicsExtractor g, Theme th, float vx, float vy) {
		VisualTheme vt = NovaVisuals.get();
		int white = 0xFFFFFFFF;
		int muted = Render2D.mix(0xFFC4CCE4, white, 0.10f);
		int dim = Render2D.multiplyAlpha(muted, 0.74f);

		// ---- top bar
		Render2D.shadow(g, 64, 36, 40, 40, 7, 3, 0x66000000);
		Render2D.roundedBox(g, 64, 36, 40, 40, 10, Render2D.withAlpha(0xFF11152B, 0xEE), Render2D.withAlpha(white, 0x38));
		Render2D.tex(g, EMBLEM, EMBLEM_TEX, EMBLEM_TEX, 67, 39, 34, 34, -1);
		drawSpaced(g, Fonts.UI_LABEL, "NOVA CLIENT", 2.6f, 118, 47, white);
		int chipW = Math.round(spacedWidth(Fonts.UI_SMALL, "v" + NovaClient.VERSION, 1.0f)) + 22;
		Render2D.roundedBox(g, 288, 44, chipW, 22, 7, Render2D.withAlpha(vt.accent, 0x30), Render2D.withAlpha(vt.accent, 0x99));
		drawSpaced(g, Fonts.UI_SMALL, "v" + NovaClient.VERSION, 1.0f, 288 + 11, 50, Render2D.lighten(vt.accent, 0.35f));
		String topRight = "MINECRAFT 26.2  ·  FABRIC";
		float trW = spacedWidth(Fonts.UI_SMALL, topRight, 1.7f);
		drawSpaced(g, Fonts.UI_SMALL, topRight, 1.7f, VW - 64 - trW, 49, dim);

		// ---- headline block
		drawSpaced(g, Fonts.UI_SMALL, "PVP SUITE  ·  HUD  ·  SKYBOXES  ·  DONUTSMP TOOLS", 1.7f, 66, 148, Render2D.lighten(vt.accent, 0.32f));
		int nx = 62;
		Fonts.HERO_TITLE.draw(g, "Nova", nx + 2, 178 + 2, 0x70000000);
		Fonts.HERO_TITLE.draw(g, "Nova", nx, 178, white);
		int nw = Fonts.HERO_TITLE.width("Nova");
		Fonts.HERO_TITLE_LIGHT.draw(g, "Client", nx + nw + 14, 178 + 2, 0x70000000);
		Fonts.HERO_TITLE_LIGHT.draw(g, "Client", nx + nw + 14, 178, Render2D.mix(white, vt.accent, 0.45f));
		Fonts.UI_BODY.draw(g, "A cinematic PvP client for Minecraft 26.2 — " + ModuleManager.getModules().size() + " modules, base finders,", 66, 246, Render2D.multiplyAlpha(muted, 0.96f));
		Fonts.UI_BODY.draw(g, "DonutSMP tools, day & night skyboxes, custom home and loading screens.", 66, 266, Render2D.multiplyAlpha(muted, 0.96f));

		// ---- menu buttons
		boolean mpAllowed = this.minecraft != null && this.minecraft.allowsMultiplayer();
		float bx = 64, by = 310, bw = 316, bh = 48, gap = 10;
		drawButton(g, th, vt, "single", IconsId.HOME, "Singleplayer", "Load or create a world", bx, by, bw, bh, vx, vy, true, true, () -> {
			if (this.minecraft != null) {
				this.minecraft.gui.setScreen(UiChoices.novaSingleplayer() ? new NovaSingleplayerScreen(this) : new SelectWorldScreen(this));
			}
		});
		drawButton(g, th, vt, "multi", IconsId.COMBAT, "Multiplayer", "Join servers like DonutSMP", bx, by + (bh + gap), bw, bh, vx, vy, mpAllowed, false, () -> {
			if (this.minecraft == null) {
				return;
			}
			Screen next;
			if (this.minecraft.options.skipMultiplayerWarning) {
				next = UiChoices.novaMultiplayer() ? new NovaMultiplayerScreen(this) : new JoinMultiplayerScreen(this);
			} else {
				next = new SafetyScreen(this);
			}
			this.minecraft.gui.setScreen(next);
		});
		drawButton(g, th, vt, "client", IconsId.STAR, "Nova Client", "Modules, HUD, themes & visuals", bx, by + 2 * (bh + gap), bw, bh, vx, vy, true, false, () -> {
			if (this.minecraft != null) {
				this.minecraft.gui.setScreen(new ClickGuiScreen(ClickGuiScreen.Page.ALL));
			}
		});
		drawButton(g, th, vt, "options", IconsId.SLIDERS, "Options", "Video, sound, controls & language", bx, by + 3 * (bh + gap), bw, bh, vx, vy, true, false, () -> {
			if (this.minecraft != null) {
				this.minecraft.gui.setScreen(new OptionsScreen(this, this.minecraft.options, false));
			}
		});
		drawButton(g, th, vt, "quit", IconsId.POWER, "Quit Game", "Close Minecraft", bx, by + 4 * (bh + gap), bw, bh, vx, vy, true, false, () -> {
			if (this.minecraft != null) {
				this.minecraft.stop();
			}
		});

		// ---- visual theme card (right)
		drawVisualCard(g, th, vt, vx, vy);

		// ---- footer
		String left = "Nova Client " + NovaClient.VERSION + "  ·  " + ModuleManager.getModules().size() + " modules  ·  " + NovaVisuals.THEMES.size() + " visual themes";
		Fonts.UI_TINY.draw(g, left, 66, 692, dim);
		String right = "Not affiliated with Mojang or Microsoft";
		Fonts.UI_TINY.drawRight(g, right, Math.round(VW - 64), 692, dim);
	}

	private void drawVisualCard(GuiGraphicsExtractor g, Theme th, VisualTheme vt, float vx, float vy) {
		float cw = 376, ch = 284;
		float x = VW - 64 - cw, y = 238;
		int white = 0xFFFFFFFF;
		Render2D.shadow(g, Math.round(x), Math.round(y), Math.round(cw), Math.round(ch), 14, 6, 0x80000000);
		Render2D.roundedBox(g, Math.round(x), Math.round(y), Math.round(cw), Math.round(ch), 13, Render2D.withAlpha(0xFF0C1022, 0xE8), Render2D.withAlpha(white, 0x32));
		// header
		drawSpaced(g, Fonts.UI_SMALL, "VISUALS  " + vt.counter() + " / " + String.format("%02d", NovaVisuals.THEMES.size()), 1.6f, x + 18, y + 16, Render2D.lighten(vt.accent, 0.28f));
		int tagW = Math.round(spacedWidth(Fonts.UI_SMALL, vt.tag, 1.2f)) + 18;
		Render2D.roundedBox(g, Math.round(x + cw - 18 - tagW), Math.round(y + 12), tagW, 19, 6, Render2D.withAlpha(vt.accent, 0x30), Render2D.withAlpha(vt.accent, 0x99));
		drawSpaced(g, Fonts.UI_SMALL, vt.tag, 1.2f, x + cw - 18 - tagW + 9, y + 16, Render2D.lighten(vt.accent, 0.35f));
		// preview
		int px = Math.round(x + 18), py = Math.round(y + 42), pw = Math.round(cw - 36), ph = 116;
		Render2D.texCover(g, vt.background, NovaVisuals.BG_W, NovaVisuals.BG_H, px, py, pw, ph, 0.5f, 0.40f, -1);
		Render2D.gradientV(g, px, py + 58, pw, ph - 58, 0x00000000, 0xB0050614);
		Render2D.roundedBox(g, px, py, pw, ph, 9, 0x00000000, Render2D.withAlpha(white, 0x34));
		// name + description
		Fonts.UI_LABEL.draw(g, vt.name, Math.round(x + 18), Math.round(y + 168), white);
		List<String> desc = wrap(Fonts.UI_BODY, vt.description, Math.round(cw - 36));
		for (int i = 0; i < Math.min(2, desc.size()); i++) {
			Fonts.UI_BODY.draw(g, desc.get(i), Math.round(x + 18), Math.round(y + 190 + i * 18), Render2D.multiplyAlpha(0xFFC4CBE2, 0.92f));
		}
		// prev / next buttons
		float abY = y + 232;
		float abSize = 32;
		float nextX = x + cw - 18 - abSize;
		float prevX = nextX - 8 - abSize;
		boolean hovNext = vx >= nextX && vy >= abY && vx < nextX + abSize && vy < abY + abSize;
		boolean hovPrev = vx >= prevX && vy >= abY && vx < prevX + abSize && vy < abY + abSize;
		float hn = hoverAnim("vn", hovNext);
		float hp = hoverAnim("vp", hovPrev);
		drawArrowButton(g, nextX, abY, abSize, hn, true);
		drawArrowButton(g, prevX, abY, abSize, hp, false);
		hits.add(new Hit(nextX, abY, abSize, abSize, true, () -> {
			NovaVisuals.cycle(1);
			themeChangedAt = System.currentTimeMillis();
		}));
		hits.add(new Hit(prevX, abY, abSize, abSize, true, () -> {
			NovaVisuals.cycle(-1);
			themeChangedAt = System.currentTimeMillis();
		}));
		// status dots
		float stY = abY + 1;
		drawStatus(g, x + 18, stY, "Skybox", NovaVisuals.customSky(), vt.accent);
		drawStatus(g, x + 18, stY + 15, "Home", NovaVisuals.customHome(), vt.accent);
		drawStatus(g, x + 18, stY + 30, "Loading", NovaVisuals.customLoading(), vt.accent);

		// customize link (opens ClickGUI Visuals page)
		String link = "CUSTOMIZE";
		int lw = Math.round(spacedWidth(Fonts.UI_SMALL, link, 1.2f)) + 22;
		float lx = prevX - 16 - lw;
		boolean hovLink = vx >= lx && vy >= abY + 2 && vx < lx + lw && vy < abY + 30;
		float hl = hoverAnim("vlink", hovLink);
		Render2D.roundedBox(g, Math.round(lx), Math.round(abY + 2), lw, 28, 8, Render2D.mix(Render2D.withAlpha(th.panelAlt, 0x80), Render2D.withAlpha(vt.accent, 0x55), hl),
			Render2D.mix(Render2D.withAlpha(white, 0x26), Render2D.withAlpha(vt.accent, 0xB0), hl));
		drawSpaced(g, Fonts.UI_SMALL, link, 1.2f, lx + 11, abY + 9, Render2D.mix(0xFFD8DDF0, white, hl));
		hits.add(new Hit(lx, abY + 2, lw, 28, true, () -> {
			if (this.minecraft != null) {
				this.minecraft.gui.setScreen(new ClickGuiScreen(ClickGuiScreen.Page.VISUALS));
			}
		}));
	}

	private void drawArrowButton(GuiGraphicsExtractor g, float x, float y, float size, float hv, boolean right) {
		int fill = Render2D.mix(Render2D.withAlpha(0xFF161B33, 0xD8), Render2D.withAlpha(0xFF2E3760, 0xF0), hv);
		int border = Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x2C), Render2D.withAlpha(0xFFFFFFFF, 0x70), hv);
		Render2D.roundedBox(g, Math.round(x), Math.round(y), Math.round(size), Math.round(size), 9, fill, border);
		int cx = Math.round(x + size / 2f);
		int cy = Math.round(y + size / 2f);
		int col = Render2D.mix(0xFFB8C0DA, 0xFFFFFFFF, hv);
		drawTri(g, cx, cy, 5, col, right);
	}

	private static void drawTri(GuiGraphicsExtractor g, int cx, int cy, int size, int color, boolean right) {
		for (int i = -size; i <= size; i++) {
			int len = size - Math.abs(i);
			int x0 = right ? cx - size / 2 : cx + size / 2 - len;
			Render2D.fill(g, x0, cy + i, len + 1, 1, color);
		}
	}

	private void drawStatus(GuiGraphicsExtractor g, float x, float y, String label, boolean on, int accent) {
		int dot = on ? Render2D.lighten(accent, 0.25f) : 0xFF4A5168;
		Render2D.roundedRect(g, Math.round(x), Math.round(y + 3), 7, 7, 3, dot);
		Fonts.UI_TINY.draw(g, label + (on ? " on" : " off"), Math.round(x + 13), Math.round(y), on ? 0xFFC8CEE4 : 0xFF6F7790);
	}

	private void drawButton(GuiGraphicsExtractor g, Theme th, VisualTheme vt, String key, String icon, String label, String desc,
							float x, float y, float w, float h, float vx, float vy, boolean enabled, boolean primary, Runnable action) {
		boolean hov = enabled && vx >= x && vy >= y && vx < x + w && vy < y + h;
		float hv = hoverAnim("btn:" + key, hov);
		int fill, border, textCol, subCol, iconCol;
		if (primary) {
			int base = Render2D.mix(th.accent, vt.accent, 0.25f);
			fill = Render2D.mix(Render2D.darken(base, 0.06f), Render2D.lighten(base, 0.14f), hv);
			border = Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x40), Render2D.withAlpha(0xFFFFFFFF, 0x90), hv);
			textCol = 0xFFFFFFFF;
			subCol = Render2D.withAlpha(0xFFFFFFFF, 0xCC);
			iconCol = 0xFFFFFFFF;
		} else {
			fill = Render2D.mix(Render2D.withAlpha(0xFF0E1226, 0xCC), Render2D.withAlpha(0xFF1E2544, 0xE8), hv);
			border = Render2D.mix(Render2D.withAlpha(0xFFFFFFFF, 0x26), Render2D.withAlpha(0xFFFFFFFF, 0x66), hv);
			textCol = enabled ? 0xFFF2F4FF : 0xFF7E849C;
			subCol = enabled ? Render2D.withAlpha(0xFFC0C7DF, 0xCC) : 0xFF666C82;
			iconCol = enabled ? Render2D.mix(Render2D.lighten(vt.accent, 0.2f), 0xFFFFFFFF, hv * 0.5f) : 0xFF6F7590;
		}
		Render2D.shadow(g, Math.round(x), Math.round(y), Math.round(w), Math.round(h), 8, 3, primary ? 0x70000000 : 0x50000000);
		Render2D.roundedBox(g, Math.round(x), Math.round(y), Math.round(w), Math.round(h), 11, fill, border);
		if (primary) {
			Render2D.roundedRect(g, Math.round(x + 1), Math.round(y + 1), Math.round(w - 2), Math.round(h * 0.42f), 10, Render2D.withAlpha(0xFFFFFFFF, 0x12));
		}
		// icon tile
		int ix = Math.round(x + 12), iy = Math.round(y + (h - 26) / 2f);
		Render2D.roundedRect(g, ix, iy, 26, 26, 7, primary ? Render2D.withAlpha(0xFFFFFFFF, 0x28) : Render2D.withAlpha(0xFFFFFFFF, 0x10));
		Icons.draw(g, icon, ix + 8, iy + 8, iconCol);
		Fonts.UI_LABEL.draw(g, label, Math.round(x + 48), Math.round(y + 11), textCol);
		Fonts.UI_TINY.draw(g, desc, Math.round(x + 48), Math.round(y + 30), subCol);
		Icons.draw(g, "chevron_right", Math.round(x + w - 26), Math.round(y + (h - 9) / 2f), Render2D.withAlpha(primary ? 0xFFFFFFFF : 0xFF8C93AE, 0xB0));
		if (enabled) {
			hits.add(new Hit(x, y, w, h, true, action));
		}
	}

	// ------------------------------------------------------------------ text helpers

	private static final class IconsId {
		static final String HOME = "home";
		static final String COMBAT = "combat";
		static final String STAR = "star";
		static final String SLIDERS = "settings";
		static final String POWER = "power";
	}

	private static float spacedWidth(NovaFont f, String s, float spacing) {
		float w = 0f;
		for (int i = 0; i < s.length(); i++) {
			w += f.width(String.valueOf(s.charAt(i))) + spacing;
		}
		return Math.max(0f, w - spacing);
	}

	private static void drawSpaced(GuiGraphicsExtractor g, NovaFont f, String s, float spacing, float x, float y, int color) {
		float pen = x;
		for (int i = 0; i < s.length(); i++) {
			String ch = String.valueOf(s.charAt(i));
			f.draw(g, ch, Math.round(pen), Math.round(y), color);
			pen += f.width(ch) + spacing;
		}
	}

	private static List<String> wrap(NovaFont f, String text, int maxWidth) {
		List<String> lines = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = cur.length() == 0 ? word : cur + " " + word;
			if (f.width(test) > maxWidth && cur.length() > 0) {
				lines.add(cur.toString());
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(test);
			}
		}
		if (cur.length() > 0) {
			lines.add(cur.toString());
		}
		return lines;
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			computeLayout();
			float vx = (float) ((event.x() - ox) / s);
			float vy = (float) ((event.y() - oy) / s);
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(vx, vy)) {
					try {
						h.action.run();
					} catch (Throwable t) {
						NovaClient.LOGGER.warn("[Nova] Home action failed: {}", t.toString());
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
			if (this.minecraft != null) {
				this.minecraft.gui.setScreen(UiChoices.novaSingleplayer() ? new NovaSingleplayerScreen(this) : new SelectWorldScreen(this));
			}
			return true;
		}
		return super.keyPressed(event);
	}
}
