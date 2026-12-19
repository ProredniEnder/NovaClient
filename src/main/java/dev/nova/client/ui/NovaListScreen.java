package dev.nova.client.ui;

import dev.nova.client.NovaClient;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.ui.theme.ThemeManager;
import dev.nova.client.visual.NovaVisuals;
import dev.nova.client.visual.VisualTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared Nova-styled list screen used by the custom Multiplayer (server list) and
 * Singleplayer (world list) screens. Draws on a 1280x720 virtual canvas scaled to the
 * window, with smooth hover/scroll animations, custom text fields, buttons and modals.
 */
public abstract class NovaListScreen extends Screen {
	protected static final float VW = 1280.0f;
	protected static final float VH = 720.0f;
	protected static final Identifier EMBLEM = Identifier.fromNamespaceAndPath("nova", "textures/gui/loading_emblem.png");
	protected static final Identifier MEDIA_ICONS = Identifier.fromNamespaceAndPath("nova", "textures/gui/media_icons.png");

	protected static final float LIST_X = 64f;
	protected static final float LIST_Y = 202f;
	protected static final float LIST_W = 1152f;
	protected static final float LIST_H = 464f;
	protected static final float LIST_PAD = 12f;
	protected static final float CARD_GAP = 10f;
	protected static final float CARD_H = 84f;
	protected static final float CARD_X = LIST_X + 14f;
	protected static final float CARD_W = LIST_W - 30f;

	protected static final float SEARCH_X = 880f;
	protected static final float SEARCH_Y = 148f;
	protected static final float SEARCH_W = 336f;
	protected static final float SEARCH_H = 34f;

	public static final int STYLE_GLASS = 0;
	public static final int STYLE_PRIMARY = 1;
	public static final int STYLE_DANGER = 2;

	protected static final int WHITE = 0xFFFFFFFF;
	protected static final int MUTED = 0xFFB6BDD8;
	protected static final int DIM = 0xFF8D94B0;

	protected static final class Hit {
		final float x, y, w, h;
		final Runnable action;

		Hit(float x, float y, float w, float h, Runnable action) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.action = action;
		}

		boolean has(float px, float py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	protected static final class Field {
		final String label;
		final String hint;
		final int maxLen;
		final StringBuilder value = new StringBuilder();

		Field(String label, String hint, int maxLen, String initial) {
			this.label = label;
			this.hint = hint;
			this.maxLen = maxLen;
			if (initial != null) {
				value.append(initial);
			}
		}

		String get() {
			return value.toString();
		}
	}

	protected final Screen parent;
	protected final List<Hit> hits = new ArrayList<>();
	protected final List<Hit> modalHits = new ArrayList<>();
	protected final Map<String, Float> hover = new HashMap<>();
	protected final long openedAt = System.currentTimeMillis();
	protected long lastFrameNs = 0L;
	protected float dt = 1f / 60f;
	protected float ox, oy, s = 1f;
	protected float vmx = -9999f, vmy = -9999f;
	protected float scroll = 0f, scrollTarget = 0f, maxScroll = 0f;
	protected boolean searchFocused = false;
	protected String searchQuery = "";
	protected boolean modalOpen = false;
	protected String modalTitle = "";
	protected String modalSubtitle = "";
	protected String modalSubmitLabel = "Save";
	protected String modalError = null;
	protected List<Field> modalFields = new ArrayList<>();
	protected int modalFocus = 0;
	protected Runnable modalOnSubmit = null;
	protected boolean modalDanger = false;

	protected NovaListScreen(Screen parent, String titleText) {
		super(Component.literal(titleText));
		this.parent = parent;
	}

	// ------------------------------------------------------------------ hooks

	protected abstract String screenTitle();

	protected abstract String screenSubtitle();

	protected abstract String searchHint();

	protected abstract String footerHints();

	protected abstract String countLabel();

	protected abstract void drawHeaderActions(GuiGraphicsExtractor g, Theme th);

	protected abstract void drawCards(GuiGraphicsExtractor g, Theme th);

	protected abstract void onSearchChanged();

	protected void onEnterKey() {
	}

	protected void onArrowKey(int dir) {
	}

	protected void onRefreshKey() {
	}

	protected void onScreenTick() {
	}

	// ------------------------------------------------------------------ screen basics

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void onClose() {
		if (modalOpen) {
			closeModal();
			return;
		}
		if (parent != null && this.minecraft != null) {
			this.minecraft.gui.setScreen(parent);
		} else {
			super.onClose();
		}
	}

	@Override
	public void tick() {
		super.tick();
		try {
			onScreenTick();
		} catch (Throwable ignored) {
		}
	}

	protected void computeLayout() {
		s = Math.min(this.width / VW, this.height / VH);
		s = Math.max(0.3f, s);
		ox = (this.width - VW * s) * 0.5f;
		oy = (this.height - VH * s) * 0.5f;
	}

	protected float hover(String key, boolean on) {
		float cur = hover.getOrDefault(key, 0f);
		float next = Ui.approach(cur, on ? 1f : 0f, dt, 18f);
		hover.put(key, next);
		return next;
	}

	protected static boolean inRect(float px, float py, float x, float y, float w, float h) {
		return px >= x && py >= y && px < x + w && py < y + h;
	}

	protected void addHit(float x, float y, float w, float h, Runnable action) {
		hits.add(new Hit(x, y, w, h, action));
	}

	protected void addModalHit(float x, float y, float w, float h, Runnable action) {
		modalHits.add(new Hit(x, y, w, h, action));
	}

	// ------------------------------------------------------------------ background

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		try {
			VisualTheme vt = NovaVisuals.get();
			Render2D.texCover(g, vt.background, NovaVisuals.BG_W, NovaVisuals.BG_H, 0, 0, this.width, this.height, 0.5f, 0.42f, -1);
		} catch (Throwable t) {
			Render2D.fill(g, 0, 0, this.width, this.height, 0xFF070A16);
		}
		Render2D.gradientH(g, 0, 0, Math.round(this.width * 0.70f), this.height, 0xE6060714, 0x00060714);
		Render2D.gradientV(g, 0, Math.round(this.height * 0.55f), this.width, this.height - Math.round(this.height * 0.55f), 0x00000000, 0xCC050614);
		Render2D.gradientV(g, 0, 0, this.width, Math.round(this.height * 0.17f), 0x99050614, 0x00000000);
	}

	// ------------------------------------------------------------------ render

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		long nowNs = System.nanoTime();
		dt = lastFrameNs == 0L ? 1f / 60f : Math.max(0.001f, Math.min(0.05f, (nowNs - lastFrameNs) / 1_000_000_000f));
		lastFrameNs = nowNs;
		computeLayout();
		vmx = (float) ((mouseX - ox) / s);
		vmy = (float) ((mouseY - oy) / s);
		hits.clear();
		modalHits.clear();
		Theme th = ThemeManager.get();
		float tOpen = Ui.easeOutCubic(Math.min(1f, (System.currentTimeMillis() - openedAt) / 320f));
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(ox, oy + (1f - tOpen) * 14f * s);
			pose.scale(s, s);
			drawHeader(g, th);
			drawListPanel(g, th);
			drawFooter(g, th);
			if (modalOpen) {
				drawModal(g, th);
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] List screen render error", t);
		} finally {
			pose.popMatrix();
		}
	}

	protected void drawHeader(GuiGraphicsExtractor g, Theme th) {
		VisualTheme vt = NovaVisuals.get();
		int accent = vt != null ? vt.accent : th.accent;

		// top bar
		Render2D.shadow(g, 64, 26, 40, 40, 7, 3, 0x66000000);
		Render2D.roundedBox(g, 64, 26, 40, 40, 10, 0xEE11152B, 0x38FFFFFF);
		Render2D.tex(g, EMBLEM, 512, 512, 67, 29, 34, 34, -1);
		drawSpaced(g, Fonts.UI_SMALL, "NOVA CLIENT", 2.4f, 116, 36, WHITE);
		int chipW = Math.round(spacedWidth(Fonts.UI_SMALL, "v" + NovaClient.VERSION, 1.0f)) + 20;
		Render2D.roundedBox(g, 282, 33, chipW, 22, 7, Render2D.withAlpha(accent, 0x30), Render2D.withAlpha(accent, 0x99));
		drawSpaced(g, Fonts.UI_SMALL, "v" + NovaClient.VERSION, 1.0f, 292, 39, Render2D.lighten(accent, 0.35f));
		String topRight = "MINECRAFT 26.2  \u2022  FABRIC";
		float trW = spacedWidth(Fonts.UI_SMALL, topRight, 1.6f);
		drawSpaced(g, Fonts.UI_SMALL, topRight, 1.6f, VW - 64 - trW, 38, DIM);

		// headline
		Fonts.HERO_TITLE.draw(g, screenTitle(), 62, 88, 0x70000000);
		Fonts.HERO_TITLE.draw(g, screenTitle(), 60, 86, WHITE);
		Fonts.UI_BODY.draw(g, screenSubtitle(), 64, 152, Render2D.multiplyAlpha(MUTED, 0.96f));

		// header action buttons (drawn by subclass)
		drawHeaderActions(g, th);

		// search field
		drawSearchField(g, th);
	}

	protected void drawSearchField(GuiGraphicsExtractor g, Theme th) {
		boolean hov = inRect(vmx, vmy, SEARCH_X, SEARCH_Y, SEARCH_W, SEARCH_H);
		boolean focus = searchFocused || hov;
		float hv = hover("search", hov);
		int fill = Render2D.mix(0xD90C1022, 0xEE141A33, hv);
		int border = searchFocused ? Render2D.withAlpha(th.accent, 0xFF)
			: Render2D.mix(0x2EFFFFFF, 0x60FFFFFF, hv);
		Render2D.roundedBox(g, Math.round(SEARCH_X), Math.round(SEARCH_Y), Math.round(SEARCH_W), Math.round(SEARCH_H), 10, fill, border);
		int iconCol = searchFocused ? Render2D.lighten(th.accent, 0.25f) : Render2D.multiplyAlpha(MUTED, 0.85f);
		Icons.draw(g, "search", Math.round(SEARCH_X + 12), Math.round(SEARCH_Y + 12), iconCol);
		int tx = Math.round(SEARCH_X + 31);
		int ty = Math.round(SEARCH_Y + 10);
		int maxW = Math.round(SEARCH_W - 46);
		if (searchQuery.isEmpty()) {
			Fonts.UI_SMALL.draw(g, Fonts.UI_SMALL.trim(searchHint(), maxW), tx, ty,
				Render2D.multiplyAlpha(MUTED, searchFocused ? 0.62f : 0.82f));
			if (searchFocused && (System.currentTimeMillis() / 530L) % 2L == 0L) {
				Render2D.fill(g, tx, ty + 1, 1, 12, Render2D.withAlpha(th.accent, 0xEE));
			}
		} else {
			String shown = Fonts.UI_SMALL.trim(searchQuery, maxW);
			Fonts.UI_SMALL.draw(g, shown, tx, ty, WHITE);
			if (searchFocused && (System.currentTimeMillis() / 530L) % 2L == 0L) {
				Render2D.fill(g, tx + Fonts.UI_SMALL.width(shown) + 2, ty + 1, 1, 12, Render2D.withAlpha(th.accent, 0xEE));
			}
		}
		if (!searchQuery.isEmpty()) {
			// small clear hit area
			addHit(SEARCH_X + SEARCH_W - 30, SEARCH_Y + 6, 24, 22, () -> {
				searchQuery = "";
				searchFocused = true;
				onSearchChanged();
			});
		}
	}

	protected void drawListPanel(GuiGraphicsExtractor g, Theme th) {
		Render2D.shadow(g, Math.round(LIST_X), Math.round(LIST_Y), Math.round(LIST_W), Math.round(LIST_H), 12, 7, 0x66000000);
		Render2D.roundedBox(g, Math.round(LIST_X), Math.round(LIST_Y), Math.round(LIST_W), Math.round(LIST_H), 16,
			Render2D.withAlpha(0xFF0C1020, 0xEE), 0x28FFFFFF);
		Render2D.gradientV(g, Math.round(LIST_X + 2), Math.round(LIST_Y + 2), Math.round(LIST_W - 4), 46,
			Render2D.withAlpha(th.accent, 0x16), 0x00000000);
		g.enableScissor(Math.round(LIST_X), Math.round(LIST_Y), Math.round(LIST_X + LIST_W), Math.round(LIST_Y + LIST_H));
		try {
			drawCards(g, th);
		} finally {
			g.disableScissor();
		}
		drawScrollbar(g, th);
	}

	protected void drawScrollbar(GuiGraphicsExtractor g, Theme th) {
		if (maxScroll <= 1f) {
			return;
		}
		float x = LIST_X + LIST_W - 8f;
		float y = LIST_Y + 12f;
		float h = LIST_H - 24f;
		Render2D.roundedRect(g, Math.round(x), Math.round(y), 3, Math.round(h), 1, 0x22FFFFFF);
		float visible = LIST_H - LIST_PAD * 2f;
		float thumbH = Math.max(28f, h * (visible / (visible + maxScroll)));
		float ratio = maxScroll <= 0f ? 0f : Math.max(0f, Math.min(1f, scroll / maxScroll));
		int ty = Math.round(y + (h - thumbH) * ratio);
		Render2D.roundedRect(g, Math.round(x), ty, 3, Math.round(thumbH), 1, Render2D.withAlpha(Render2D.lighten(th.accent, 0.2f), 0xDD));
	}

	protected void drawFooter(GuiGraphicsExtractor g, Theme th) {
		int col = Render2D.multiplyAlpha(MUTED, 0.72f);
		Fonts.UI_TINY.draw(g, footerHints(), 66, 684, col);
		String count = countLabel();
		int cw = Fonts.UI_TINY.width(count);
		Render2D.roundedBox(g, Math.round(VW - 64 - cw - 22), 676, cw + 22, 24, 8,
			Render2D.withAlpha(0xFF11152B, 0xE6), 0x2CFFFFFF);
		Render2D.roundedRect(g, Math.round(VW - 64 - cw - 14), 684, 6, 6, 3, Render2D.lighten(th.accent, 0.25f));
		Fonts.UI_TINY.draw(g, count, Math.round(VW - 64 - cw - 3), 683, 0xFFE8EBF8);
	}

	// ------------------------------------------------------------------ shared drawing helpers

	protected float updateScroll(float contentHeight) {
		float visible = LIST_H - LIST_PAD * 2f;
		maxScroll = Math.max(0f, contentHeight - visible);
		scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget));
		scroll = Ui.approach(scroll, scrollTarget, dt, 16f);
		if (Math.abs(scrollTarget - scroll) < 0.3f) {
			scroll = scrollTarget;
		}
		return scroll;
	}

	protected int cardY(int index) {
		return Math.round(LIST_Y + LIST_PAD + index * (CARD_H + CARD_GAP) - scroll);
	}

	protected float drawCardFrame(GuiGraphicsExtractor g, Theme th, String key, int x, int y, int w, int h, boolean selected, Runnable onSelect) {
		boolean hov = inRect(vmx, vmy, x, y, w, h);
		float hv = hover(key, hov);
		int fill = Render2D.mix(Render2D.withAlpha(0xFF10152A, 0xE6), Render2D.withAlpha(0xFF171D38, 0xF2), hv);
		if (selected) {
			fill = Render2D.withAlpha(Render2D.mix(th.panelAlt, th.accent, 0.10f), 0xF2);
		}
		int border = selected ? Render2D.withAlpha(Render2D.lighten(th.accent, 0.1f), 0xC8)
			: Render2D.mix(0x24FFFFFF, 0x4AFFFFFF, hv);
		if (selected) {
			Render2D.roundedBox(g, x - 4, y - 2, w + 8, h + 8, 14, Render2D.withAlpha(th.accent, (int) (0x10 + 0x12 * hv)), 0x00000000);
			Render2D.roundedRect(g, x + 1, y + 14, 3, h - 28, 1, Render2D.withAlpha(Render2D.lighten(th.accent, 0.15f), 0xEE));
		}
		Render2D.roundedBox(g, x, y, w, h, 12, fill, border);
		if (onSelect != null) {
			addHit(x, y, w, h, onSelect);
		}
		return hv;
	}

	protected void drawButton(GuiGraphicsExtractor g, Theme th, String key, float x, float y, float w, float h, String label,
							  NovaFont font, int style, boolean enabled, Runnable action) {
		boolean hov = enabled && inRect(vmx, vmy, x, y, w, h);
		float hv = hover(key, hov);
		int fill, border, fg;
		if (style == STYLE_PRIMARY) {
			int a = Render2D.lighten(th.accent, 0.10f + 0.10f * hv);
			int b = Render2D.mix(th.accent, 0xFFFFFFFF, 0.10f * hv);
			fill = Render2D.mix(a, b, 0.5f);
			border = Render2D.withAlpha(0xFFFFFFFF, (int) (0x42 + 0x38 * hv));
			fg = WHITE;
		} else if (style == STYLE_DANGER) {
			fill = Render2D.mix(Render2D.withAlpha(0xFF4A1A2A, 0xD8), Render2D.withAlpha(0xFF6A2238, 0xEE), hv);
			border = Render2D.withAlpha(0xFFFF6F8E, (int) (0x88 + 0x50 * hv));
			fg = 0xFFFFD6DE;
		} else {
			fill = Render2D.mix(Render2D.withAlpha(0xFF12172D, 0xD8), Render2D.withAlpha(0xFF1D2442, 0xEE), hv);
			border = Render2D.mix(0x2EFFFFFF, 0x5CFFFFFF, hv);
			fg = 0xFFF2F5FF;
		}
		if (!enabled) {
			fill = 0x99101426;
			border = 0x20FFFFFF;
			fg = 0xFF737A92;
		}
		if (style == STYLE_PRIMARY && enabled) {
			Render2D.roundedBox(g, Math.round(x - 3), Math.round(y - 2), Math.round(w + 6), Math.round(h + 6), 12,
				Render2D.withAlpha(th.accent, (int) (0x16 + 0x1E * hv)), 0x00000000);
		}
		Render2D.roundedBox(g, Math.round(x), Math.round(y), Math.round(w), Math.round(h), 9, fill, border);
		if (style == STYLE_PRIMARY && enabled) {
			Render2D.roundedRect(g, Math.round(x + 1), Math.round(y + 1), Math.round(w - 2), Math.round(h * 0.42f), 8, 0x14FFFFFF);
		}
		font.drawCentered(g, label, Math.round(x + w / 2f), Math.round(y + (h - font.height()) / 2f) - 1, fg);
		if (enabled && action != null) {
			addHit(x, y, w, h, action);
		}
	}

	protected int drawChip(GuiGraphicsExtractor g, float x, float y, String label, int color, int bgAlpha) {
		int w = Fonts.UI_TINY.width(label) + 20;
		Render2D.roundedBox(g, Math.round(x), Math.round(y), w, 21, 8, Render2D.withAlpha(color, bgAlpha), Render2D.withAlpha(color, 0x88));
		Render2D.roundedRect(g, Math.round(x + 8), Math.round(y + 8), 5, 5, 2, color);
		Fonts.UI_TINY.draw(g, label, Math.round(x + 16), Math.round(y + 4), Render2D.lighten(color, 0.35f));
		return w;
	}

	protected void drawEmptyState(GuiGraphicsExtractor g, Theme th, String title, String subtitle, String buttonLabel, Runnable action) {
		float cx = VW / 2f;
		float cy = LIST_Y + LIST_H / 2f - 26f;
		Render2D.roundedRect(g, Math.round(cx - 28), Math.round(cy - 78), 56, 56, 15, Render2D.withAlpha(th.accent, 0x26));
		Render2D.roundedBox(g, Math.round(cx - 28), Math.round(cy - 78), 56, 56, 15, 0x14FFFFFF, Render2D.withAlpha(th.accent, 0x88));
		Icons.draw(g, "search", Math.round(cx - 8), Math.round(cy - 58), Render2D.lighten(th.accent, 0.25f));
		Fonts.HERO_BOLD.drawCentered(g, title, Math.round(cx), Math.round(cy + 2), WHITE);
		Fonts.UI_BODY.drawCentered(g, subtitle, Math.round(cx), Math.round(cy + 40), Render2D.multiplyAlpha(MUTED, 0.9f));
		if (buttonLabel != null && action != null) {
			float bw = 190f;
			drawButton(g, th, "empty:btn", cx - bw / 2f, cy + 76, bw, 38, buttonLabel, Fonts.UI_SMALL, STYLE_PRIMARY, true, action);
		}
	}

	protected void drawMonogram(GuiGraphicsExtractor g, float x, float y, float size, String text, int seed, int accent) {
		int hue = Math.abs(seed * 2654435761L == 0 ? seed : (int) ((seed * 2654435761L) >>> 16)) & 0xFFFFFF;
		int col = Render2D.mix(accent, 0xFF000000 | hue, 0.35f);
		int col2 = Render2D.darken(col, 0.35f);
		int ix = Math.round(x), iy = Math.round(y), is = Math.round(size);
		Render2D.roundedRect(g, ix, iy, is, is, 12, col2);
		Render2D.roundedRect(g, ix + 1, iy + 1, is - 2, is - 2, 11, col);
		Render2D.gradientV(g, ix + 2, iy + 2, is - 4, Math.round(is * 0.42f), 0x30FFFFFF, 0x00FFFFFF);
		String letter = text == null || text.isBlank() ? "?" : text.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
		Fonts.HERO_BOLD.drawCentered(g, letter, ix + is / 2, iy + is / 2 - 17, 0xF2FFFFFF);
	}

	protected static void drawMagnifier(GuiGraphicsExtractor g, float cx, float cy, int color) {
		Render2D.roundedBox(g, Math.round(cx - 5), Math.round(cy - 5), 9, 9, 4, 0x00000000, color);
		Render2D.fill(g, Math.round(cx + 2), Math.round(cy + 2), 5, 2, color);
	}

	protected static float spacedWidth(NovaFont f, String text, float spacing) {
		float w = 0f;
		for (int i = 0; i < text.length(); i++) {
			w += f.width(String.valueOf(text.charAt(i))) + spacing;
		}
		return Math.max(0f, w - spacing);
	}

	protected static void drawSpaced(GuiGraphicsExtractor g, NovaFont f, String text, float spacing, float x, float y, int color) {
		float pen = x;
		for (int i = 0; i < text.length(); i++) {
			String ch = String.valueOf(text.charAt(i));
			f.draw(g, ch, Math.round(pen), Math.round(y), color);
			pen += f.width(ch) + spacing;
		}
	}

	protected static List<String> wrap(NovaFont f, String text, float maxWidth, int maxLines) {
		List<String> lines = new ArrayList<>();
		if (text == null) {
			return lines;
		}
		String clean = text.replace('\n', ' ').trim();
		if (clean.isEmpty()) {
			return lines;
		}
		StringBuilder cur = new StringBuilder();
		for (String word : clean.split("\\s+")) {
			String test = cur.length() == 0 ? word : cur + " " + word;
			if (f.width(test) > maxWidth && cur.length() > 0) {
				lines.add(cur.toString());
				if (lines.size() >= maxLines) {
					return lines;
				}
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(test);
			}
		}
		if (cur.length() > 0 && lines.size() < maxLines) {
			lines.add(cur.toString());
		}
		return lines;
	}

	// ------------------------------------------------------------------ modal

	protected static Field field(String label, String hint, int maxLen, String initial) {
		return new Field(label, hint, maxLen, initial);
	}

	protected void openModal(String title, String subtitle, String submitLabel, boolean danger, Runnable onSubmit, Field... fields) {
		this.modalOpen = true;
		this.modalTitle = title == null ? "" : title;
		this.modalSubtitle = subtitle == null ? "" : subtitle;
		this.modalSubmitLabel = submitLabel == null ? "Save" : submitLabel;
		this.modalDanger = danger;
		this.modalOnSubmit = onSubmit;
		this.modalError = null;
		this.modalFields = new ArrayList<>(List.of(fields));
		this.modalFocus = 0;
		this.searchFocused = false;
		this.modalHits.clear();
	}

	protected void closeModal() {
		modalOpen = false;
		modalError = null;
		modalFields = new ArrayList<>();
		modalOnSubmit = null;
		modalFocus = 0;
		modalHits.clear();
	}

	protected void setModalError(String error) {
		this.modalError = error;
	}

	protected Field focusedField() {
		if (modalFocus < 0 || modalFocus >= modalFields.size()) {
			return null;
		}
		return modalFields.get(modalFocus);
	}

	protected String fieldValue(int index) {
		return index >= 0 && index < modalFields.size() ? modalFields.get(index).get().trim() : "";
	}

	protected void submitModal() {
		modalError = null;
		if (modalOnSubmit != null) {
			try {
				modalOnSubmit.run();
			} catch (Throwable t) {
				modalError = t.getMessage() == null ? t.toString() : t.getMessage();
			}
		}
	}

	protected void drawModal(GuiGraphicsExtractor g, Theme th) {
		Render2D.fill(g, 0, 0, Math.round(VW), Math.round(VH), 0xB8050614);
		float w = 540f;
		int fields = modalFields.size();
		float contentH = 96f + fields * 68f + (modalError != null ? 24f : 0f) + 60f;
		float h = Math.max(210f, contentH);
		float x = (VW - w) / 2f;
		float y = (VH - h) / 2f;
		Render2D.shadow(g, Math.round(x), Math.round(y), Math.round(w), Math.round(h), 16, 8, 0x99000000);
		Render2D.roundedBox(g, Math.round(x), Math.round(y), Math.round(w), Math.round(h), 16,
			Render2D.withAlpha(0xFF0D1124, 0xFA), Render2D.withAlpha(th.accent, modalDanger ? 0x66 : 0xAA));
		if (modalDanger) {
			Render2D.roundedBox(g, Math.round(x), Math.round(y), Math.round(w), Math.round(h), 16,
				0x00000000, 0x66FF6F8E);
		}
		Render2D.gradientV(g, Math.round(x + 2), Math.round(y + 2), Math.round(w - 4), 64,
			Render2D.withAlpha(modalDanger ? 0xFF6A2238 : th.accent, 0x24), 0x00000000);
		Fonts.HERO_BOLD.draw(g, modalTitle, Math.round(x + 26), Math.round(y + 20), WHITE);
		Fonts.UI_TINY.draw(g, Fonts.UI_TINY.trim(modalSubtitle, Math.round(w - 52)), Math.round(x + 28), Math.round(y + 58), Render2D.multiplyAlpha(MUTED, 0.88f));

		float fy = y + 92f;
		for (int i = 0; i < fields; i++) {
			Field f = modalFields.get(i);
			boolean focused = i == modalFocus;
			Render2D.roundedBox(g, Math.round(x + 26), Math.round(fy), Math.round(w - 52), 46, 10, 0x00000000, 0x00000000);
			Fonts.UI_SMALL.draw(g, f.label, Math.round(x + 28), Math.round(fy), focused ? 0xFFEDE9FF : Render2D.multiplyAlpha(MUTED, 0.9f));
			float bx = x + 26f, by = fy + 19f, bw = w - 52f, bh = 34f;
			boolean hovered = inRect(vmx, vmy, bx, by, bw, bh);
			Render2D.roundedBox(g, Math.round(bx), Math.round(by), Math.round(bw), Math.round(bh), 9,
				focused ? 0xF012182F : 0xE60B0F1E,
				focused ? Render2D.withAlpha(th.accent, 0xEE) : Render2D.mix(0x2AFFFFFF, 0x50FFFFFF, hovered ? 1f : 0f));
			int tx = Math.round(bx + 12);
			int ty = Math.round(by + 10);
			int maxW = Math.round(bw - 24);
			String val = f.get();
			if (val.isEmpty()) {
				Fonts.UI_SMALL.draw(g, Fonts.UI_SMALL.trim(f.hint, maxW), tx, ty, Render2D.multiplyAlpha(MUTED, 0.55f));
			} else {
				String shown = Fonts.UI_SMALL.trim(val, maxW);
				Fonts.UI_SMALL.draw(g, shown, tx, ty, WHITE);
				if (focused && (System.currentTimeMillis() / 530L) % 2L == 0L) {
					Render2D.fill(g, tx + Fonts.UI_SMALL.width(shown) + 2, ty + 1, 1, 12, Render2D.withAlpha(th.accent, 0xEE));
				}
			}
			if (focused && val.isEmpty() && (System.currentTimeMillis() / 530L) % 2L == 0L) {
				Render2D.fill(g, tx, ty + 1, 1, 12, Render2D.withAlpha(th.accent, 0xEE));
			}
			final int idx = i;
			addModalHit(bx, by, bw, bh, () -> modalFocus = idx);
			fy += 68f;
		}
		if (modalError != null) {
			Fonts.UI_SMALL.draw(g, Fonts.UI_SMALL.trim(modalError, Math.round(w - 52)), Math.round(x + 28), Math.round(fy + 2), 0xFFFF9FB2);
			fy += 24f;
		}
		float btnY = y + h - 50f;
		float submitW = modalDanger ? 156f : 146f;
		float cancelW = 112f;
		float submitX = x + w - 26f - submitW;
		float cancelX = submitX - 10f - cancelW;
		drawButton(g, th, "modal:cancel", cancelX, btnY, cancelW, 34, "Cancel", Fonts.UI_SMALL, STYLE_GLASS, true, this::closeModal);
		drawButton(g, th, "modal:submit", submitX, btnY, submitW, 34, modalSubmitLabel, Fonts.UI_SMALL,
			modalDanger ? STYLE_DANGER : STYLE_PRIMARY, true, this::submitModal);
		// drawButton registers into main hits; modal clicks must use modalHits only
		hits.clear();
		addModalHit(cancelX, btnY, cancelW, 34, this::closeModal);
		addModalHit(submitX, btnY, submitW, 34, this::submitModal);
	}

	// ------------------------------------------------------------------ input

	private boolean inSearch(float vx, float vy) {
		return inRect(vx, vy, SEARCH_X, SEARCH_Y, SEARCH_W, SEARCH_H);
	}

	private void appendChar(StringBuilder sb, int maxLen, String s) {
		for (int i = 0; i < s.length() && sb.length() < maxLen; i++) {
			char c = s.charAt(i);
			if (c >= 32 && c != 127) {
				sb.append(c);
			}
		}
	}

	/** SelfTest helper: clicks at virtual 1280x720 canvas coordinates. */
	public void selftestClickVirtual(float vx, float vy) {
		computeLayout();
		mouseClicked(new MouseButtonEvent(ox + vx * s, oy + vy * s, new MouseButtonInfo(0, 0)), false);
	}

	public boolean selftestModalOpen() {
		return modalOpen;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		computeLayout();
		float vx = (float) ((event.x() - ox) / s);
		float vy = (float) ((event.y() - oy) / s);
		vmx = vx;
		vmy = vy;
		if (modalOpen) {
			if (event.button() == 0) {
				for (int i = modalHits.size() - 1; i >= 0; i--) {
					Hit h = modalHits.get(i);
					if (h.has(vx, vy)) {
						try {
							h.action.run();
						} catch (Throwable t) {
							NovaClient.LOGGER.warn("[Nova] Modal action failed: {}", t.toString());
						}
						return true;
					}
				}
			}
			return true;
		}
		if (event.button() == 0 && inSearch(vx, vy)) {
			searchFocused = true;
			return true;
		}
		if (searchFocused) {
			searchFocused = false;
		}
		if (event.button() == 0) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.has(vx, vy)) {
					try {
						h.action.run();
					} catch (Throwable t) {
						NovaClient.LOGGER.warn("[Nova] List action failed: {}", t.toString());
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		computeLayout();
		float vx = (float) ((x - ox) / s);
		float vy = (float) ((y - oy) / s);
		if (!modalOpen && inRect(vx, vy, LIST_X, LIST_Y, LIST_W, LIST_H)) {
			scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget - (float) scrollY * 54f));
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (modalOpen) {
			if (event.isEscape()) {
				closeModal();
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_TAB || event.key() == GLFW.GLFW_KEY_DOWN) {
				if (!modalFields.isEmpty()) {
					modalFocus = (modalFocus + 1) % modalFields.size();
				}
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_UP) {
				if (!modalFields.isEmpty()) {
					modalFocus = (modalFocus - 1 + modalFields.size()) % modalFields.size();
				}
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
				submitModal();
				return true;
			}
			Field f = focusedField();
			if (f != null) {
				if (event.key() == GLFW.GLFW_KEY_BACKSPACE) {
					if (f.value.length() > 0) {
						f.value.deleteCharAt(f.value.length() - 1);
					}
					return true;
				}
				if (event.key() == GLFW.GLFW_KEY_DELETE) {
					f.value.setLength(0);
					return true;
				}
				if (event.isPaste() && this.minecraft != null) {
					appendChar(f.value, f.maxLen, this.minecraft.keyboardHandler.getClipboard());
					return true;
				}
			}
			return true;
		}
		if (searchFocused) {
			if (event.isEscape()) {
				searchFocused = false;
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
				searchFocused = false;
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_BACKSPACE) {
				if (!searchQuery.isEmpty()) {
					searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
					onSearchChanged();
				}
				return true;
			}
			if (event.key() == GLFW.GLFW_KEY_DELETE) {
				if (!searchQuery.isEmpty()) {
					searchQuery = "";
					onSearchChanged();
				}
				return true;
			}
			if (event.isPaste() && this.minecraft != null) {
				StringBuilder sb = new StringBuilder(searchQuery);
				appendChar(sb, 40, this.minecraft.keyboardHandler.getClipboard());
				searchQuery = sb.toString();
				onSearchChanged();
				return true;
			}
			return true;
		}
		if (event.isEscape()) {
			onClose();
			return true;
		}
		if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
			onEnterKey();
			return true;
		}
		if (event.key() == GLFW.GLFW_KEY_UP) {
			onArrowKey(-1);
			return true;
		}
		if (event.key() == GLFW.GLFW_KEY_DOWN) {
			onArrowKey(1);
			return true;
		}
		if (event.key() == GLFW.GLFW_KEY_F5) {
			onRefreshKey();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (modalOpen) {
			Field f = focusedField();
			if (f != null) {
				appendChar(f.value, f.maxLen, event.codepointAsString());
			}
			return true;
		}
		if (searchFocused) {
			StringBuilder sb = new StringBuilder(searchQuery);
			appendChar(sb, 40, event.codepointAsString());
			searchQuery = sb.toString();
			onSearchChanged();
			return true;
		}
		return super.charTyped(event);
	}
}
