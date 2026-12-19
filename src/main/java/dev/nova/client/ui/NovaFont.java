package dev.nova.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nova.client.NovaClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Smooth anti-aliased bitmap font (Nunito / Crimson Text, SIL OFL).
 * Uses multiple baked atlas resolutions ("mips") and picks the best one for the
 * current physical pixel density (GUI scale + UI scale + pose transform), so text stays
 * crisp and smooth instead of blocky (heavy minification) or blurry (upscaling).
 * Coordinates are in local UI units; the cap top of a text line sits at y.
 */
public final class NovaFont {
	private static final class Glyph {
		final float advEm;
		final float offXEm;
		final float offYEm;
		final int w;
		final int h;
		final int u;
		final int v;

		Glyph(float advEm, float offXEm, float offYEm, int w, int h, int u, int v) {
			this.advEm = advEm;
			this.offXEm = offXEm;
			this.offYEm = offYEm;
			this.w = w;
			this.h = h;
			this.u = u;
			this.v = v;
		}
	}

	private static final class Mip {
		final float base;
		final float capEm;
		final Identifier texture;
		final int texW;
		final int texH;
		final Map<Integer, Glyph> glyphs;

		Mip(float base, float capEm, Identifier texture, int texW, int texH, Map<Integer, Glyph> glyphs) {
			this.base = base;
			this.capEm = capEm;
			this.texture = texture;
			this.texW = texW;
			this.texH = texH;
			this.glyphs = glyphs;
		}
	}

	private final String name;
	private final float size;
	private final List<Mip> mips = new ArrayList<>();
	private Mip primary;
	private final float capEm;
	private final float lineHeightEm;

	public NovaFont(String name, float size) {
		this.name = name;
		this.size = size;
		float cap = 31f / 44f;
		try (var in = NovaFont.class.getResourceAsStream("/assets/nova/fonts/" + name + ".json")) {
			if (in != null) {
				JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				if (root.has("mips")) {
					for (var el : root.getAsJsonArray("mips")) {
						JsonObject m = el.getAsJsonObject();
						float base = m.get("base").getAsFloat();
						int tw = m.get("atlasWidth").getAsInt();
						int th = m.get("atlasHeight").getAsInt();
						String tex = m.has("texture") ? m.get("texture").getAsString() : name;
						Map<Integer, Glyph> glyphs = parseGlyphs(m.getAsJsonObject("glyphs"), base);
						Identifier id = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "textures/gui/" + tex + ".png");
						float mc = m.has("capHeight") ? m.get("capHeight").getAsFloat() / base : 0.70f;
						mips.add(new Mip(base, mc, id, tw, th, glyphs));
					}
				} else if (root.has("glyphs")) {
					// legacy single-atlas format
					float base = root.get("base").getAsFloat();
					int tw = root.get("atlasWidth").getAsInt();
					int th = root.get("atlasHeight").getAsInt();
					Map<Integer, Glyph> glyphs = parseGlyphs(root.getAsJsonObject("glyphs"), base);
					Identifier id = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "textures/gui/" + name + ".png");
					float mc = root.has("capHeight") ? root.get("capHeight").getAsFloat() / base : 0.70f;
					mips.add(new Mip(base, mc, id, tw, th, glyphs));
				}
				if (!mips.isEmpty()) {
					mips.sort(Comparator.comparingDouble(a -> a.base));
					primary = mips.get(mips.size() - 1);
					cap = primary.capEm;
				}
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] Could not load font {}: {}", name, t.toString());
		}
		this.capEm = cap > 0.1f ? cap : 0.7f;
		this.lineHeightEm = 1.05f;
	}

	private static Map<Integer, Glyph> parseGlyphs(JsonObject glyphsObj, float base) {
		Map<Integer, Glyph> map = new HashMap<>();
		for (Map.Entry<String, com.google.gson.JsonElement> e : glyphsObj.entrySet()) {
			String key = e.getKey();
			if (key.isEmpty()) {
				continue;
			}
			int cp = key.codePointAt(0);
			JsonArray a = e.getValue().getAsJsonArray();
			map.put(cp, new Glyph(
				a.get(0).getAsFloat() / base,
				a.get(1).getAsFloat() / base,
				a.get(2).getAsFloat() / base,
				a.get(3).getAsInt(),
				a.get(4).getAsInt(),
				a.get(5).getAsInt(),
				a.get(6).getAsInt()));
		}
		return map;
	}

	public String getName() {
		return name;
	}

	public float size() {
		return size;
	}

	public int height() {
		return Math.max(1, Math.round(capEm * size));
	}

	public int lineHeight() {
		return Math.max(1, Math.round(lineHeightEm * size));
	}

	private float advanceOf(int cp) {
		if (primary != null) {
			Glyph g = primary.glyphs.get(cp);
			if (g != null) {
				return g.advEm * size;
			}
		}
		return size * 0.34f;
	}

	public int width(String s) {
		if (s == null || s.isEmpty()) {
			return 0;
		}
		float pen = 0f;
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			pen += advanceOf(cp);
		}
		return Math.round(pen);
	}

	/** Picks the atlas resolution closest to the physical pixel density (slightly oversampled). */
	private Mip pickMip(float emPhysical) {
		if (mips.size() == 1 || emPhysical <= 0.01f) {
			return primary != null ? primary : (mips.isEmpty() ? null : mips.get(0));
		}
		float target = emPhysical * 1.35f;
		Mip best = mips.get(0);
		float bestDist = Float.MAX_VALUE;
		for (Mip m : mips) {
			float d = Math.abs((float) Math.log(m.base / target));
			if (d < bestDist) {
				bestDist = d;
				best = m;
			}
		}
		return best;
	}

	/**
	 * Draws text with sub-pixel glyph positioning using the best-fitting atlas mip for the
	 * current pose + GUI scale.
	 */
	public void draw(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		if (s == null || s.isEmpty() || ((color >>> 24) & 0xFF) == 0 || mips.isEmpty()) {
			return;
		}
		// effective physical pixels per local font unit
		float poseScale = 1.0f;
		try {
			poseScale = Math.abs(g.pose().m11);
		} catch (Throwable ignored) {
		}
		if (poseScale < 0.02f) {
			poseScale = 1.0f;
		}
		float physPerGui = 1.0f;
		try {
			var win = Minecraft.getInstance().getWindow();
			if (win != null && win.getGuiScaledWidth() > 0) {
				physPerGui = win.getWidth() / (float) win.getGuiScaledWidth();
			}
		} catch (Throwable ignored) {
		}
		Mip mip = pickMip(size * poseScale * physPerGui);
		if (mip == null) {
			return;
		}
		float pen = x;
		int baseY = y + height();
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == '\n' || cp == '\r') {
				continue;
			}
			float adv = advanceOf(cp);
			Mip gm = mip;
			Glyph gl = gm.glyphs.get(cp);
			if (gl == null) {
				gm = primary;
				gl = gm.glyphs.get(cp);
				if (gl == null) {
					pen += adv;
					continue;
				}
			}
			if (gl.w > 0 && gl.h > 0) {
				float unit = size / gm.base;
				float fx = pen + gl.offXEm * size;
				float fy = baseY + gl.offYEm * size;
				float fw = gl.w * unit;
				float fh = gl.h * unit;
				int dw = Math.max(1, Math.round(fw));
				int dh = Math.max(1, Math.round(fh));
				org.joml.Matrix3x2fStack pose = g.pose();
				pose.pushMatrix();
				try {
					pose.translate(fx, fy);
					pose.scale(fw / dw, fh / dh);
					g.blit(RenderPipelines.GUI_TEXTURED, gm.texture, 0, 0, (float) gl.u, (float) gl.v, dw, dh,
						gl.w, gl.h, gm.texW, gm.texH, color);
				} finally {
					pose.popMatrix();
				}
			}
			pen += adv;
		}
	}

	public void drawRight(GuiGraphicsExtractor g, String s, int rightX, int y, int color) {
		if (s == null || s.isEmpty()) {
			return;
		}
		draw(g, s, rightX - width(s), y, color);
	}

	public void drawCentered(GuiGraphicsExtractor g, String s, int centerX, int y, int color) {
		if (s == null || s.isEmpty()) {
			return;
		}
		draw(g, s, centerX - width(s) / 2, y, color);
	}

	/** Skrajša besedilo tako, da se prilega maxWidth (doda "..."). */
	public String trim(String s, int maxWidth) {
		if (s == null || s.isEmpty() || maxWidth <= 0) {
			return "";
		}
		if (width(s) <= maxWidth) {
			return s;
		}
		String ellipsis = "...";
		int ew = width(ellipsis);
		if (ew > maxWidth) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		float used = 0f;
		float budget = maxWidth - ew;
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			float cw = advanceOf(cp);
			if (used + cw > budget) {
				break;
			}
			sb.appendCodePoint(cp);
			used += cw;
		}
		return sb + ellipsis;
	}
}
