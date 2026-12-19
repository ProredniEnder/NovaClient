package dev.nova.client.render;

import dev.nova.client.ui.Fonts;
import dev.nova.client.ui.NovaFont;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/**
 * 2D drawing helperji na vrhu vanilla GuiGraphicsExtractor (26.2 "extract" render pipeline).
 * Zaobljeni pravokotniki so anti-aliased 9-slice teksture, besedilo pa gladka Inter pisava.
 * Vse barve so ARGB int.
 */
public final class Render2D {
	private static final Identifier TEX_ROUND_XS = tex("round_xs");
	private static final Identifier TEX_ROUND_SM = tex("round_sm");
	private static final Identifier TEX_ROUND_LG = tex("round_lg");
	private static final Identifier TEX_SHADOW = tex("shadow");
	private static final int SIZE_XS = 24;
	private static final int SLICE_XS = 6;
	private static final int SIZE_SM = 48;
	private static final int SLICE_SM = 12;
	private static final int SIZE_LG = 96;
	private static final int SLICE_LG = 24;
	private static final int SIZE_SHADOW = 192;
	private static final int SLICE_SHADOW = 64;

	private Render2D() {
	}

	private static Identifier tex(String name) {
		return Identifier.fromNamespaceAndPath("nova", "textures/gui/" + name + ".png");
	}

	// ------------------------------------------------------------------ barve

	public static int withAlpha(int argb, int alpha) {
		return (argb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
	}

	public static int alpha(int argb) {
		return (argb >>> 24) & 0xFF;
	}

	public static int multiplyAlpha(int argb, float factor) {
		int a = (int) (alpha(argb) * Math.max(0.0f, Math.min(1.0f, factor)));
		return withAlpha(argb, a);
	}

	public static int mix(int a, int b, float t) {
		float f = Math.max(0.0f, Math.min(1.0f, t));
		int aa = alpha(a) + (int) ((alpha(b) - alpha(a)) * f);
		int rr = ((a >> 16) & 0xFF) + (int) ((((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * f);
		int gg = ((a >> 8) & 0xFF) + (int) ((((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * f);
		int bb = (a & 0xFF) + (int) (((b & 0xFF) - (a & 0xFF)) * f);
		return (aa << 24) | (rr << 16) | (gg << 8) | bb;
	}

	public static int lighten(int argb, float amount) {
		return mix(argb, withAlpha(0xFFFFFFFF, alpha(argb)), amount);
	}

	public static int darken(int argb, float amount) {
		return mix(argb, withAlpha(0xFF000000, alpha(argb)), amount);
	}

	public static String hex(int argb) {
		return String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF);
	}

	// ------------------------------------------------------------------ oblike

	public static void fill(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		if (w > 0 && h > 0 && ((color >>> 24) & 0xFF) != 0) {
			g.fill(x, y, x + w, y + h, color);
		}
	}

	private static void slice(GuiGraphicsExtractor g, Identifier tex, int texSize, int dx, int dy, int u, int v,
							  int dw, int dh, int sw, int sh, int color) {
		if (dw <= 0 || dh <= 0) {
			return;
		}
		g.blit(RenderPipelines.GUI_TEXTURED, tex, dx, dy, (float) u, (float) v, dw, dh, sw, sh, texSize, texSize, color);
	}

	/** Anti-aliased 9-slice: robovi se raztegnejo, vogali ostanejo ostri in gladki. */
	private static void nineSlice(GuiGraphicsExtractor g, Identifier tex, int texSize, int srcSlice, int destSlice,
								  int x, int y, int w, int h, int color) {
		if (w <= 0 || h <= 0 || ((color >>> 24) & 0xFF) == 0) {
			return;
		}
		if (w < 2 || h < 2) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		int d = Math.max(1, Math.min(destSlice, Math.min(w, h) / 2));
		int srcMid = texSize - 2 * srcSlice;
		int midW = w - 2 * d;
		int midH = h - 2 * d;
		int xR = x + w - d;
		int yB = y + h - d;
		int uR = texSize - srcSlice;
		int vB = texSize - srcSlice;
		// vogali
		slice(g, tex, texSize, x, y, 0, 0, d, d, srcSlice, srcSlice, color);
		slice(g, tex, texSize, xR, y, uR, 0, d, d, srcSlice, srcSlice, color);
		slice(g, tex, texSize, x, yB, 0, vB, d, d, srcSlice, srcSlice, color);
		slice(g, tex, texSize, xR, yB, uR, vB, d, d, srcSlice, srcSlice, color);
		// vodoravni robovi
		if (midW > 0) {
			slice(g, tex, texSize, x + d, y, srcSlice, 0, midW, d, srcMid, srcSlice, color);
			slice(g, tex, texSize, x + d, yB, srcSlice, vB, midW, d, srcMid, srcSlice, color);
		}
		// navpicni robovi
		if (midH > 0) {
			slice(g, tex, texSize, x, y + d, 0, srcSlice, d, midH, srcSlice, srcMid, color);
			slice(g, tex, texSize, xR, y + d, uR, srcSlice, d, midH, srcSlice, srcMid, color);
		}
		// sredina
		if (midW > 0 && midH > 0) {
			slice(g, tex, texSize, x + d, y + d, srcSlice, srcSlice, midW, midH, srcMid, srcMid, color);
		}
	}

	/** Zaobljen pravokotnik z anti-aliased robovi (9-slice teksture). */
	public static void roundedRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
		if (w <= 0 || h <= 0) {
			return;
		}
		int rr = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
		if (rr <= 0) {
			fill(g, x, y, w, h, color);
			return;
		}
		if (rr <= SLICE_XS) {
			nineSlice(g, TEX_ROUND_XS, SIZE_XS, SLICE_XS, rr, x, y, w, h, color);
		} else if (rr <= SLICE_SM) {
			nineSlice(g, TEX_ROUND_SM, SIZE_SM, SLICE_SM, rr, x, y, w, h, color);
		} else {
			nineSlice(g, TEX_ROUND_LG, SIZE_LG, SLICE_LG, Math.min(rr, SLICE_LG), x, y, w, h, color);
		}
	}

	/** Zaobljen pravokotnik z 1px obrobo (gladki vogali). */
	public static void roundedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int fill, int border) {
		if (w <= 0 || h <= 0) {
			return;
		}
		roundedRect(g, x, y, w, h, radius, border);
		if (w > 2 && h > 2) {
			roundedRect(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, radius - 1), fill);
		}
	}

	/** Mehka senca pod elementom (9-slice blur tekstura). spread = koliko px sega senca navzven. */
	public static void shadow(GuiGraphicsExtractor g, int x, int y, int w, int h, int spread, int yOff, int argb) {
		if (w <= 0 || h <= 0 || ((argb >>> 24) & 0xFF) == 0) {
			return;
		}
		int s = Math.max(2, spread);
		nineSlice(g, TEX_SHADOW, SIZE_SHADOW, SLICE_SHADOW, s, x - s, y - s + yOff, w + s * 2, h + s * 2, argb);
	}

	public static void gradientV(GuiGraphicsExtractor g, int x, int y, int w, int h, int top, int bottom) {
		if (w > 0 && h > 0) {
			g.fillGradient(x, y, x + w, y + h, top, bottom);
		}
	}

	/** Horizontal gradient (left -> right), built from 1px strips. */
	public static void gradientH(GuiGraphicsExtractor g, int x, int y, int w, int h, int left, int right) {
		if (w <= 0 || h <= 0) {
			return;
		}
		for (int i = 0; i < w; i++) {
			int col = mix(left, right, w <= 1 ? 0f : i / (float) (w - 1));
			g.fill(x + i, y, x + i + 1, y + h, col);
		}
	}

	public static float clamp01(float v) {
		return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
	}

	// ------------------------------------------------------------------ textures

	/** Draws a region (in texture pixels) of a GUI texture into a destination rectangle. */
	public static void texRegion(GuiGraphicsExtractor g, Identifier tex, int texW, int texH, int dx, int dy, int dw, int dh,
								 float u, float v, int sw, int sh, int color) {
		if (dw <= 0 || dh <= 0 || sw <= 0 || sh <= 0 || ((color >>> 24) & 0xFF) == 0) {
			return;
		}
		g.blit(RenderPipelines.GUI_TEXTURED, tex, dx, dy, u, v, dw, dh, sw, sh, texW, texH, color);
	}

	/** Draws a whole texture stretched into the destination rectangle. */
	public static void tex(GuiGraphicsExtractor g, Identifier tex, int texW, int texH, int dx, int dy, int dw, int dh, int color) {
		texRegion(g, tex, texW, texH, dx, dy, dw, dh, 0f, 0f, texW, texH, color);
	}

	/** Draws a texture "cover"-cropped into the destination rectangle (keeps aspect, crops overflow). */
	public static void texCover(GuiGraphicsExtractor g, Identifier tex, int texW, int texH, int dx, int dy, int dw, int dh,
								float focusX, float focusY, int color) {
		if (dw <= 0 || dh <= 0) {
			return;
		}
		float dstAspect = dw / (float) dh;
		float srcAspect = texW / (float) texH;
		float sw, sh;
		if (srcAspect > dstAspect) {
			sh = texH;
			sw = texH * dstAspect;
		} else {
			sw = texW;
			sh = texW / dstAspect;
		}
		float u = (texW - sw) * clamp01(focusX);
		float v = (texH - sh) * clamp01(focusY);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, dx, dy, u, v, dw, dh, Math.round(sw), Math.round(sh), texW, texH, color);
	}

	/** Majhen trikotnik, obrnjen desno (collapsed chevron). */
	public static void arrowRight(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		int x0 = cx - size / 2;
		for (int i = -size; i <= size; i++) {
			int len = size - Math.abs(i) + 1;
			g.fill(x0, cy + i, x0 + len, cy + i + 1, color);
		}
	}

	/** Majhen trikotnik, obrnjen navzdol (expanded chevron). */
	public static void arrowDown(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		int y0 = cy - size / 2;
		for (int i = 0; i <= size; i++) {
			int half = size - i;
			g.fill(cx - half, y0 + i, cx + half + 1, y0 + i + 1, color);
		}
	}

	// ------------------------------------------------------------------ besedilo (gladka Inter pisava)

	/** Navadno besedilo (Inter Regular 9px). */
	public static int text(GuiGraphicsExtractor g, Font ignored, String s, int x, int y, int color) {
		Fonts.BODY.draw(g, s, x, y, color);
		return Fonts.BODY.width(s);
	}

	public static int text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		Fonts.BODY.draw(g, s, x, y, color);
		return Fonts.BODY.width(s);
	}

	public static int textFont(GuiGraphicsExtractor g, NovaFont font, String s, int x, int y, int color) {
		font.draw(g, s, x, y, color);
		return font.width(s);
	}

	/** Širina besedila v osnovni pisavi (Inter Regular 9px). */
	public static int width(String s) {
		return Fonts.BODY.width(s);
	}

	/** Širina poudarjenega besedila (Inter SemiBold 9px). */
	public static int widthBold(String s) {
		return Fonts.BOLD.width(s);
	}

	/** Drobno besedilo (Inter Regular 7.2px). */
	public static int textSmall(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		Fonts.SMALL.draw(g, s, x, y, color);
		return Fonts.SMALL.width(s);
	}

	/** Poudarjeno besedilo (Inter SemiBold 9px). */
	public static int textBold(GuiGraphicsExtractor g, Font ignored, String s, int x, int y, int color) {
		Fonts.BOLD.draw(g, s, x, y, color);
		return Fonts.BOLD.width(s);
	}

	public static int textBold(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		Fonts.BOLD.draw(g, s, x, y, color);
		return Fonts.BOLD.width(s);
	}

	public static void textRight(GuiGraphicsExtractor g, Font ignored, String s, int rightX, int y, int color) {
		Fonts.BODY.drawRight(g, s, rightX, y, color);
	}

	public static void textRight(GuiGraphicsExtractor g, String s, int rightX, int y, int color) {
		Fonts.BODY.drawRight(g, s, rightX, y, color);
	}

	public static void textCentered(GuiGraphicsExtractor g, Font ignored, String s, int centerX, int y, int color) {
		Fonts.BODY.drawCentered(g, s, centerX, y, color);
	}

	public static void textCentered(GuiGraphicsExtractor g, String s, int centerX, int y, int color) {
		Fonts.BODY.drawCentered(g, s, centerX, y, color);
	}

	public static void textBoldCentered(GuiGraphicsExtractor g, Font ignored, String s, int centerX, int y, int color) {
		Fonts.BOLD.drawCentered(g, s, centerX, y, color);
	}

	public static void textBoldCentered(GuiGraphicsExtractor g, String s, int centerX, int y, int color) {
		Fonts.BOLD.drawCentered(g, s, centerX, y, color);
	}

	public static void textBoldRight(GuiGraphicsExtractor g, String s, int rightX, int y, int color) {
		Fonts.BOLD.drawRight(g, s, rightX, y, color);
	}

	/** Skrajša besedilo (Inter Regular) tako, da se prilega maxWidth (doda "..."). */
	public static String trim(Font ignored, String s, int maxWidth) {
		return Fonts.BODY.trim(s, maxWidth);
	}

	public static String trim(NovaFont font, String s, int maxWidth) {
		return font.trim(s, maxWidth);
	}

	public static String trim(String s, int maxWidth) {
		return Fonts.BODY.trim(s, maxWidth);
	}
}
