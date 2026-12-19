package dev.nova.client.ui;

import dev.nova.client.NovaClient;
import dev.nova.client.render.Render2D;
import dev.nova.client.visual.NovaVisuals;
import dev.nova.client.visual.VisualTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.WeakHashMap;

/**
 * Custom Nova loading screen drawn over world / server loading screens
 * (LevelLoadingScreen and ConnectScreen): theme background art, glowing Nova emblem,
 * orbit ring, spaced NOVA title, progress line and "LOADING — xx%" caption.
 */
public final class NovaLoadingOverlay {
	private static final float VW = 1280.0f;
	private static final float VH = 720.0f;
	private static final Identifier EMBLEM = Identifier.fromNamespaceAndPath("nova", "textures/gui/loading_emblem.png");
	private static final Identifier RING = Identifier.fromNamespaceAndPath("nova", "textures/gui/loading_ring.png");
	private static final WeakHashMap<Screen, Long> STARTED = new WeakHashMap<>();

	private NovaLoadingOverlay() {
	}

	/** Draws the full-screen loading overlay. realProgress &lt; 0 means "unknown" (animated). */
	public static void render(GuiGraphicsExtractor g, Screen screen, float realProgress) {
		if (!NovaVisuals.customLoading() || screen == null) {
			return;
		}
		int width = screen.width;
		int height = screen.height;
		if (width <= 0 || height <= 0) {
			return;
		}
		long now = System.currentTimeMillis();
		long start = STARTED.computeIfAbsent(screen, k -> now);
		float elapsed = Math.max(0f, (now - start) / 1000f);
		VisualTheme vt = NovaVisuals.get();
		try {
			// ---------------- background (screen coordinates)
			float pan = (float) (0.5 + 0.08 * Math.sin(elapsed * 0.16 + 0.6));
			float zoom = 1.0f + 0.04f * Ui.easeOutCubic(Math.min(1f, elapsed / 4.5f));
			int bw = Math.round(width * zoom) + 2;
			int bh = Math.round(height * zoom) + 2;
			int bx = -(bw - width) / 2;
			int by = -(bh - height) / 2;
			Render2D.texCover(g, vt.background, NovaVisuals.BG_W, NovaVisuals.BG_H, bx, by, bw, bh, pan, 0.42f, -1);
			// cinematic darkening + vignette
			Render2D.fill(g, 0, 0, width, height, 0x4A050614);
			Render2D.gradientV(g, 0, 0, width, Math.round(height * 0.30f), 0xB0050614, 0x00050614);
			Render2D.gradientV(g, 0, Math.round(height * 0.58f), width, height - Math.round(height * 0.58f), 0x00050614, 0xCC050614);
			Render2D.gradientH(g, 0, 0, Math.round(width * 0.22f), height, 0xA0050614, 0x00050614);
			Render2D.gradientH(g, Math.round(width * 0.78f), 0, width - Math.round(width * 0.78f), height, 0x00050614, 0xA0050614);
			if (vt.nightPrimary) {
				drawShootingStars(g, width, height, now);
			}
			// fade in
			float fade = Ui.easeOutCubic(Math.min(1f, elapsed / 0.5f));
			if (fade < 0.995f) {
				Render2D.fill(g, 0, 0, width, height, Render2D.withAlpha(0xFF050614, (int) (255 * (1f - fade))));
			}

			// ---------------- virtual 1280x720 canvas
			float s = Math.max(0.35f, Math.min(height / VH, width / VW));
			float ox = (width - VW * s) * 0.5f;
			float oy = (height - VH * s) * 0.5f;
			float ease = Ui.easeOutCubic(Math.min(1f, elapsed / 0.8f));
			float progress = progress(realProgress, elapsed);
			int pct = Math.max(1, Math.min(100, Math.round(progress * 100.0f)));

			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(ox, oy + (1f - ease) * 10f * s);
			pose.scale(s, s);
			try {
				int white = 0xFFF4F7FF;
				// top-left visual label
				drawSpaced(g, Fonts.UI_TINY, "VISUAL  " + vt.counter() + " / " + String.format("%02d", NovaVisuals.THEMES.size()) + "  ·  " + vt.name.toUpperCase(Locale.ROOT),
					1.7f, 64, 36, Render2D.withAlpha(0xFFFFFFFF, 0xA8));

				// emblem (bobbing, glow is baked into the texture)
				float bob = (float) Math.sin(now / 950.0) * 5.0f;
				int emSize = 174;
				int emX = Math.round(VW * 0.5f - emSize * 0.5f);
				int emY = Math.round(158 + bob);
				Render2D.tex(g, EMBLEM, 512, 512, emX, emY, emSize, emSize, -1);

				// orbit ring under the emblem
				int rw = 460;
				int rh = Math.round(rw * 260.0f / 900.0f);
				int rx = Math.round((VW - rw) * 0.5f);
				int ry = Math.round(emY + emSize - 46 + (float) Math.sin(now / 950.0 + 0.5) * 2.0f);
				Render2D.tex(g, RING, 900, 260, rx, ry, rw, rh, -1);

				// spaced title
				float capY = ry + rh - 10;
				float spacing = 20.0f;
				String title = "NOVA";
				float tw = spacedWidth(Fonts.HERO_BOLD, title, spacing);
				drawSpaced(g, Fonts.HERO_BOLD, title, spacing + 1.0f, (VW - tw) * 0.5f + 1.0f, capY + 2.0f, 0x90000000);
				drawSpaced(g, Fonts.HERO_BOLD, title, spacing, (VW - tw) * 0.5f, capY, white);

				// progress line (fades in from center with progress)
				float lineY = capY + 52;
				int lineW = 236;
				int half = lineW / 2;
				int cx = Math.round(VW * 0.5f);
				Render2D.gradientH(g, cx - half, Math.round(lineY), half, 1, 0x00FFFFFF, 0xCCFFFFFF);
				Render2D.gradientH(g, cx, Math.round(lineY), half, 1, 0xCCFFFFFF, 0x00FFFFFF);
				// bright progress segment
				int progW = Math.round(half * Math.max(0.05f, progress));
				Render2D.gradientH(g, cx, Math.round(lineY) - 1, progW, 2, 0xFFFFFFFF, Render2D.withAlpha(Render2D.lighten(vt.accent, 0.3f), 0x00));
				// small tick + diamond star on the line
				Render2D.fill(g, cx, Math.round(lineY) - 3, 1, 7, 0xFFFFFFFF);
				Render2D.roundedRect(g, cx + half - 26, Math.round(lineY) - 2, 5, 5, 2, 0xFFFFFFFF);
				Render2D.roundedRect(g, cx - half + 22, Math.round(lineY) - 1, 3, 3, 1, 0xCCFFFFFF);

				// caption: LOADING — 92%
				String caption = "LOADING  —  " + pct + "%";
				float cw = spacedWidth(Fonts.UI_SMALL, caption, 2.2f);
				drawSpaced(g, Fonts.UI_SMALL, caption, 2.2f, (VW - cw) * 0.5f, lineY + 17, 0xFFDCE7FF);

				// bottom corners
				drawSpaced(g, Fonts.UI_TINY, "NOVA CLIENT  " + NovaClient.VERSION.toUpperCase(Locale.ROOT), 1.4f, 64, 688, 0xA6C8D2EC);
				String right = "MINECRAFT 26.2  ·  FABRIC";
				float rw2 = spacedWidth(Fonts.UI_TINY, right, 1.4f);
				drawSpaced(g, Fonts.UI_TINY, right, 1.4f, VW - 64 - rw2, 688, 0xA6C8D2EC);
			} finally {
				pose.popMatrix();
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Loading overlay failed: {}", t.toString());
		}
	}

	private static float progress(float realProgress, float elapsed) {
		float pseudo = 0.05f + 0.94f * (1.0f - (float) Math.exp(-elapsed / 2.4f));
		pseudo += (float) Math.sin(elapsed * 1.9f) * 0.004f * (1f - pseudo);
		pseudo = Math.max(0.02f, Math.min(0.985f, pseudo));
		if (realProgress >= 0f && !Float.isNaN(realProgress)) {
			float floor = Math.min(0.30f, pseudo * 0.5f);
			return Math.max(floor, Math.min(0.995f, realProgress));
		}
		return pseudo;
	}

	private static void drawShootingStars(GuiGraphicsExtractor g, int w, int h, long now) {
		for (int k = 0; k < 2; k++) {
			long period = 5800L + k * 3100L;
			long t = (now + k * 2700L) % period;
			float dur = 1200f;
			if (t > dur) {
				continue;
			}
			float p = t / dur;
			float sx = w * (0.36f + 0.24f * k) + p * w * 0.16f;
			float sy = h * (0.08f + 0.07f * k) + p * h * 0.12f;
			float len = h * 0.07f;
			float alpha = (float) Math.sin(Math.PI * p);
			int col = Render2D.withAlpha(0xFFFFFFFF, (int) (150 * alpha));
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(sx, sy);
			pose.rotate((float) Math.toRadians(28.0));
			Render2D.fill(g, (int) -len, -1, (int) len, 2, col);
			Render2D.fill(g, -3, -2, 6, 4, col);
			pose.popMatrix();
		}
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
}
