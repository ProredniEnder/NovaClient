package dev.nova.client.ui;

import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Skupni mali UI gradniki (animiran toggle, gumb) in pomočniki za animacije. */
public final class Ui {
	private Ui() {
	}

	/** Eksponentni približek ciljni vrednosti (neodvisen od FPS). */
	public static float approach(float current, float target, float dt, float speed) {
		if (dt <= 0f) {
			dt = 1f / 60f;
		}
		float next = current + (target - current) * (1f - (float) Math.exp(-speed * Math.max(0f, Math.min(0.1f, dt))));
		if (Math.abs(target - next) < 0.001f) {
			return target;
		}
		return next;
	}

	public static float easeOutCubic(float t) {
		float f = Math.max(0f, Math.min(1f, t));
		float inv = 1f - f;
		return 1f - inv * inv * inv;
	}

	/** Statičen toggle (on = true/false). */
	public static void switchControl(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, boolean hover, Theme th) {
		switchControl(g, x, y, w, h, on ? 1f : 0f, hover, th);
	}

	/** Animiran toggle: progress 0 = off, 1 = on. */
	public static void switchControl(GuiGraphicsExtractor g, int x, int y, int w, int h, float progress, boolean hover, Theme th) {
		float p = Math.max(0f, Math.min(1f, progress));
		int offBg = Render2D.lighten(th.track, hover ? 0.10f : 0.02f);
		int onBg = Render2D.lighten(th.accent, hover ? 0.14f : 0.04f);
		int bg = Render2D.mix(offBg, onBg, p);
		int radius = h / 2;
		Render2D.roundedRect(g, x, y, w, h, radius, bg);
		int knob = h - 3;
		float travel = w - knob - 3;
		int kx = x + 1 + Math.round(travel * p);
		int ky = y + 1;
		Render2D.roundedRect(g, kx, ky + 1, knob, knob, knob / 2, 0x33000000);
		int knobColor = Render2D.mix(0xFFC9CEDF, 0xFFFFFFFF, p);
		Render2D.roundedRect(g, kx, ky, knob, knob, knob / 2, knobColor);
	}

	public static void button(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String label,
							  int bg, int bgHover, int fg, int border, boolean hover) {
		button(g, font, x, y, w, h, label, bg, bgHover, fg, border, hover, 5);
	}

	public static void button(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String label,
							  int bg, int bgHover, int fg, int border, boolean hover, int radius) {
		Render2D.roundedBox(g, x, y, w, h, radius, hover ? bgHover : bg, border);
		Render2D.textCentered(g, font, label, x + w / 2, y + (h - 8) / 2, fg);
	}
}
