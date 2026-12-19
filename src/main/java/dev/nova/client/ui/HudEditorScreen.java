package dev.nova.client.ui;

import dev.nova.client.NovaClient;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.hud.HudElement;
import dev.nova.client.hud.HudManager;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.ui.theme.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** HUD editor (Left Alt): vlečenje elementov, snap na sredino, vklop/izklop — kompaktna različica. */
public final class HudEditorScreen extends Screen {
	private static final int ROW_H = 19;
	private static final int RESET_H = 16;
	private final List<HudElement> elements = HudManager.getElements();
	private HudElement dragging = null;
	private int dragOffsetX = 0;
	private int dragOffsetY = 0;

	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;
	private int resetX;
	private int resetY;
	private int resetW;

	public HudEditorScreen() {
		super(Component.literal("HUD Editor"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (ConfigManager.menuBlur) {
			try {
				graphics.blurBeforeThisStratum();
			} catch (Throwable ignored) {
			}
		}
		graphics.fill(0, 0, this.width, this.height, 0xCC060811);
		Render2D.gradientV(graphics, 0, 0, this.width, this.height, 0x22000000, 0x66000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		try {
			draw(g, mouseX, mouseY);
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] HUD editor render error", t);
		}
		try {
			NotificationManager.render(g, font);
		} catch (Throwable ignored) {
		}
	}

	private void draw(GuiGraphicsExtractor g, int mx, int my) {
		Theme th = ThemeManager.get();

		// Mreža za lažje poravnavanje
		for (int x = 0; x < width; x += 20) {
			Render2D.fill(g, x, 0, 1, height, 0x14FFFFFF);
		}
		for (int y = 0; y < height; y += 20) {
			Render2D.fill(g, 0, y, width, 1, 0x14FFFFFF);
		}

		// Vodiči med vlečenjem
		if (dragging != null) {
			Render2D.fill(g, width / 2, 0, 1, height, Render2D.withAlpha(th.accent, 0x99));
			Render2D.fill(g, 0, height / 2, width, 1, Render2D.withAlpha(th.accent, 0x99));
		}

		// HUD predogled (osveži tudi bounds elementov)
		HudManager.renderAll(g, font);

		// Obrobe in oznake elementov
		for (HudElement el : elements) {
			if (!el.isEnabled() || el.getLastW() <= 0 || el.getLastH() <= 0) {
				continue;
			}
			int x = el.getLastX();
			int y = el.getLastY();
			int w = el.getLastW();
			int h = el.getLastH();
			boolean active = el == dragging;
			boolean hov = inRect(mx, my, x - 2, y - 2, w + 4, h + 4);
			int outlineColor = active || hov ? th.accent : Render2D.withAlpha(th.accent, 0x77);
			drawOutline(g, x - 2, y - 2, w + 4, h + 4, outlineColor);
			if (active || hov) {
				Render2D.roundedRect(g, x - 4, y - 4, 4, 4, 1, th.accent);
				Render2D.roundedRect(g, x + w, y - 4, 4, 4, 1, th.accent);
				Render2D.roundedRect(g, x - 4, y + h, 4, 4, 1, th.accent);
				Render2D.roundedRect(g, x + w, y + h, 4, 4, 1, th.accent);
			}
			String label = el.getName();
			int lw = Render2D.width(label) + 8;
			int lx = Math.max(2, Math.min(x, width - lw - 2));
			int ly = y - 11 >= 2 ? y - 11 : y + h + 3;
			Render2D.roundedRect(g, lx, ly, lw, 10, 3, active || hov ? th.accent : Render2D.withAlpha(th.panelAlt, 0xE6));
			Render2D.text(g, font, label, lx + 4, ly + 1, active || hov ? 0xFFFFFFFF : Render2D.multiplyAlpha(th.muted, 0.95f));
		}

		// Zgornji namig
		String tip = "Drag HUD elements to move them   •   Left Alt / Esc to close";
		int tw = Render2D.width(tip) + 20;
		int tx = (width - tw) / 2;
		Render2D.roundedBox(g, tx, 6, tw, 16, 8, Render2D.withAlpha(th.panel, 0xD8), Render2D.withAlpha(0xFFFFFFFF, 0x2C));
		Render2D.textCentered(g, font, tip, width / 2, 10, Render2D.multiplyAlpha(th.text, 0.92f));

		// Stranski panel (spodaj desno)
		int n = elements.size();
		panelW = Math.min(156, Math.max(132, width - 20));
		panelH = 24 + n * ROW_H + 6 + RESET_H + 6 + 9 + 8;
		panelX = width - panelW - 8;
		panelY = height - panelH - 8;
		Render2D.roundedRect(g, panelX + 1, panelY + 3, panelW, panelH, 9, 0x44000000);
		Render2D.roundedBox(g, panelX, panelY, panelW, panelH, 9, Render2D.withAlpha(th.panel, 0xF4), Render2D.withAlpha(0xFFFFFFFF, 0x2C));
		Render2D.roundedRect(g, panelX + 8, panelY + 8, 2, 8, 1, th.accent);
		Render2D.textBold(g, font, "HUD Editor", panelX + 15, panelY + 8, th.text);

		int ry = panelY + 24;
		for (HudElement el : elements) {
			boolean hovRow = inRect(mx, my, panelX + 5, ry, panelW - 10, ROW_H - 1);
			if (hovRow) {
				Render2D.roundedRect(g, panelX + 5, ry, panelW - 10, ROW_H - 1, 4, 0x12FFFFFF);
			}
			Render2D.text(g, font, Render2D.trim(font, el.getName(), panelW - 44), panelX + 10, ry + 5,
				el.isEnabled() ? th.text : Render2D.multiplyAlpha(th.muted, 0.85f));
			int sw = 18;
			int sh = 9;
			int sx = panelX + panelW - 10 - sw;
			int sy = ry + (ROW_H - 1 - sh) / 2;
			Ui.switchControl(g, sx, sy, sw, sh, el.isEnabled(), hovRow, th);
			ry += ROW_H;
		}
		ry += 4;
		resetX = panelX + 8;
		resetY = ry;
		resetW = panelW - 16;
		boolean hovReset = inRect(mx, my, resetX, resetY, resetW, RESET_H);
		Ui.button(g, font, resetX, resetY, resetW, RESET_H, "Reset positions", Render2D.withAlpha(th.track, 0xAA),
			Render2D.withAlpha(Render2D.lighten(th.track, 0.12f), 0xDD), hovReset ? 0xFFFFFFFF : Render2D.multiplyAlpha(th.text, 0.9f),
			hovReset ? th.accent : Render2D.withAlpha(0xFFFFFFFF, 0x2C), hovReset, 4);
		ry += RESET_H + 6;
		Render2D.text(g, font, "Snaps to pixels & center", panelX + 9, ry, Render2D.multiplyAlpha(th.muted, 0.75f));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (event.button() != 0) {
			return true;
		}
		if (inRect(mx, my, panelX, panelY, panelW, panelH)) {
			int ry = panelY + 24;
			for (HudElement el : elements) {
				if (inRect(mx, my, panelX + 5, ry, panelW - 10, ROW_H - 1)) {
					el.setEnabled(!el.isEnabled());
					ConfigManager.markDirty();
					return true;
				}
				ry += ROW_H;
			}
			if (inRect(mx, my, resetX, resetY, resetW, RESET_H)) {
				HudManager.resetAll();
				ConfigManager.markDirty();
				NotificationManager.info("HUD", "Positions reset");
			}
			return true;
		}
		for (int i = elements.size() - 1; i >= 0; i--) {
			HudElement el = elements.get(i);
			if (!el.isEnabled() || el.getLastW() <= 0) {
				continue;
			}
			if (inRect(mx, my, el.getLastX() - 2, el.getLastY() - 2, el.getLastW() + 4, el.getLastH() + 4)) {
				dragging = el;
				dragOffsetX = (int) Math.round(mx) - el.getLastX();
				dragOffsetY = (int) Math.round(my) - el.getLastY();
				return true;
			}
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging != null && event.button() == 0) {
			moveDragged(event.x(), event.y());
		}
		return true;
	}

	private void moveDragged(double mx, double my) {
		if (dragging == null) {
			return;
		}
		int w = dragging.getLastW();
		int h = dragging.getLastH();
		int left = (int) Math.round(mx) - dragOffsetX;
		int top = (int) Math.round(my) - dragOffsetY;
		left = Math.max(4, Math.min(Math.max(4, width - w - 4), left));
		top = Math.max(4, Math.min(Math.max(4, height - h - 4), top));
		if (Math.abs(left + w / 2 - width / 2) <= 6) {
			left = width / 2 - w / 2;
		}
		if (Math.abs(top + h / 2 - height / 2) <= 6) {
			top = height / 2 - h / 2;
		}
		float nx = dragging.getAnchor() == HudElement.Anchor.LEFT
			? left / (float) Math.max(1, width)
			: (left + w) / (float) Math.max(1, width);
		float ny = top / (float) Math.max(1, height);
		dragging.setNormPosition(nx, ny);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null && event.button() == 0) {
			dragging = null;
			ConfigManager.markDirty();
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape() || NovaClient.isHudEditorKey(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		ConfigManager.markDirty();
		ConfigManager.saveNow();
		super.onClose();
	}

	private static void drawOutline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + 1, color);
		g.fill(x, y + h - 1, x + w, y + h, color);
		g.fill(x, y + 1, x + 1, y + h - 1, color);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
	}

	private static boolean inRect(double px, double py, int x, int y, int w, int h) {
		return w > 0 && h > 0 && px >= x && px < x + w && py >= y && py < y + h;
	}
}
