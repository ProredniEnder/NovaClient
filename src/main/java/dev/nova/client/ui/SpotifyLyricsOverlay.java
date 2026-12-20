package dev.nova.client.ui;

import dev.nova.client.audio.SpotifyService;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.render.Render2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Nova Lyrics Studio world renderer (inspired by 3D world-lyrics mods, original implementation):
 * the current synced lyric line is projected onto a camera-facing plane in the world
 * {@link ConfigManager#lyricsDistance} blocks in front of the player. Words are laid out in 3D
 * with perspective scaling, karaoke highlighting (upcoming words are soft white, sung words are
 * coloured, the current word pulses with glow and sparkles) and several styles (Straight ahead,
 * In the clouds, Deep 3D), colour modes (Chroma rainbow, Gradient, Album colour, Solid), glow,
 * chromatic split, sparkles, an optional world "Now Playing" board, next-line preview and
 * battle word bursts when attacking.
 */
public final class SpotifyLyricsOverlay {
	/** Default distance (blocks) in front of the player where the lyric plane floats. */
	public static final double SPAWN_DISTANCE_BLOCKS = 8.0;
	private static final int PINK = 0xFFFF5FA2;
	private static final int PURPLE = 0xFF9B7CFF;

	private static final class LWord {
		String text;
		double offR, offU, offF;
		float sizeMul, phase, tilt, hueOff;
	}

	private static final class Layout {
		final List<LWord> words = new ArrayList<>();
		int rows = 1;
		double rowHeight = 0.5;
		double topU, bottomU;
	}

	private static final class BurstWord {
		String text;
		double x, y, z, vx, vy, vz;
		long born, life;
		float hue;
		float scale;
	}

	private static final List<BurstWord> BURSTS = new ArrayList<>();
	private static final int MAX_BURSTS = 16;

	// demo / test mode (used by the Studio "Test lyrics in world" button and the self-test)
	private static String[] demoWords = null;
	private static long demoStartMs = 0L;
	private static long demoUntilMs = 0L;
	private static long demoLineKey = 0L;
	private static final String[] DEMO_NEXT = {"next", "line", "preview", "floats", "up", "with", "the", "music"};

	private static long lastLineKey = Long.MIN_VALUE;
	private static long lineChangedMs = 0L;
	private static long lastBurstMs = 0L;
	private static boolean wasSwinging = false;
	private static int activeWordCount = 0;
	private static int lastLayoutRows = 1;
	private static double lastRowHeight = 0.5;
	private static double lastBaseU = 0.0;
	private static boolean demoActive = false;

	private SpotifyLyricsOverlay() {
	}

	public static void clear() {
		BURSTS.clear();
		demoWords = null;
		demoActive = false;
		demoUntilMs = 0L;
		lastLineKey = Long.MIN_VALUE;
		lineChangedMs = 0L;
		wasSwinging = false;
		activeWordCount = 0;
	}

	public static int activeWordCount() {
		return activeWordCount;
	}

	/** Test/preview hook: shows the given words as the current demo lyric line for ~6.5 seconds. */
	public static int debugSpawn(Minecraft mc, String... words) {
		clear();
		if (mc == null || mc.player == null || words == null) {
			return 0;
		}
		List<String> tokens = tokenize(String.join(" ", words));
		if (tokens.isEmpty()) {
			return 0;
		}
		long now = System.currentTimeMillis();
		demoWords = tokens.toArray(new String[0]);
		demoLineKey = 0x51D3D3L ^ now;
		demoStartMs = now;
		demoUntilMs = now + 6500L;
		demoActive = true;
		lastLineKey = Long.MIN_VALUE;
		lineChangedMs = now;
		return demoWords.length;
	}

	/** Test/debug summary of the active world lyrics state. */
	public static String debugSummary(Minecraft mc) {
		int n = activeWordCount();
		String anchor = "?";
		double d = ConfigManager.lyricsDistance;
		if (mc != null && mc.player != null) {
			Vec3 eye = mc.player.getEyePosition();
			Vec3 look = mc.player.getLookAngle();
			Vec3 target = eye.add(look.scale(d));
			anchor = String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", target.x, target.y, target.z);
		}
		return String.format(Locale.ROOT,
			"words=%d active=%d distance=%.1f blocks spawnAhead=%s style=%s colour=%s glow=%s chroma=true effects(glow=%s,chromatic=%s,sparkles=%s,next=%s,board=%s)",
			n, n, d, anchor, ConfigManager.lyricsStyle, ConfigManager.lyricsColorMode,
			ConfigManager.lyricsGlow, ConfigManager.lyricsGlow, ConfigManager.lyricsChromatic,
			ConfigManager.lyricsSparkles, ConfigManager.lyricsShowNext, ConfigManager.lyricsWorldBoard);
	}

	// ------------------------------------------------------------------ render

	public static void render(GuiGraphicsExtractor g, Font font) {
		if (!ConfigManager.spotifyFlyingLyrics) {
			clear();
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.player == null || mc.level == null || mc.gameRenderer == null) {
			return;
		}
		EspOverlay.View v = EspOverlay.begin(g, mc);
		if (v == null || v.gw < 80 || v.gh < 80) {
			return;
		}
		float us = v.us;
		if (us < 0.1f || us > 4f) {
			us = 1f;
		}
		long now = System.currentTimeMillis();
		try {
			renderWorld(g, mc, v, us, now);
		} catch (Throwable ignored) {
		}
	}

	private static final class LineInfo {
		List<String> tokens;
		List<String> nextTokens;
		long posInLine;
		long spanMs;
		long lineKey;
		long lineChangedMs;
		String rawText;
		String nextRawText;
	}

	private static List<String> tokenize(String text) {
		List<String> out = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return out;
		}
		String[] raw = text.trim().split("\\s+");
		for (String w : raw) {
			String clean = w.replaceAll("^[\\p{Punct}♪♫]+|[\\p{Punct}♪♫]+$", "");
			if (clean.isEmpty()) {
				continue;
			}
			if (clean.length() > 24) {
				clean = clean.substring(0, 24);
			}
			out.add(clean);
		}
		return out;
	}

	private static LineInfo resolveLine(long now) {
		// 1) demo / preview line
		if (demoWords != null && now < demoUntilMs) {
			LineInfo li = new LineInfo();
			li.tokens = new ArrayList<>();
			for (String w : demoWords) {
				li.tokens.add(w);
			}
			li.nextTokens = tokenize(String.join(" ", DEMO_NEXT));
			li.nextRawText = String.join(" ", DEMO_NEXT);
			li.rawText = String.join(" ", demoWords);
			long dur = Math.max(1L, demoUntilMs - demoStartMs);
			li.posInLine = now - demoStartMs;
			li.spanMs = Math.min(2800L, Math.max(900L, (long) (dur * 0.48)));
			li.lineKey = demoLineKey;
			li.lineChangedMs = demoStartMs;
			demoActive = true;
			return li;
		}
		if (demoWords != null && now >= demoUntilMs) {
			demoWords = null;
			demoActive = false;
		}
		// 2) live Spotify lyrics
		List<SpotifyService.LyricLine> lines = SpotifyService.lyrics();
		if (!SpotifyService.hasSession() || lines == null || lines.isEmpty()) {
			return null;
		}
		long pos = SpotifyService.positionMs();
		int idx = -1;
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).timeMs() <= pos) {
				idx = i;
			} else {
				break;
			}
		}
		if (idx < 0) {
			if (pos >= lines.get(0).timeMs() - 1500L) {
				idx = 0;
			} else {
				return null;
			}
		}
		SpotifyService.LyricLine line = lines.get(idx);
		List<String> tokens = tokenize(line.text());
		if (tokens.isEmpty()) {
			return null;
		}
		long nextStart = idx + 1 < lines.size() ? lines.get(idx + 1).timeMs() : line.timeMs() + 8000L;
		long lineEnd = Math.min(nextStart, line.timeMs() + 8000L);
		if (lineEnd <= line.timeMs()) {
			lineEnd = line.timeMs() + 2500L;
		}
		LineInfo li = new LineInfo();
		li.tokens = tokens;
		li.rawText = line.text();
		li.posInLine = Math.max(0L, pos - line.timeMs());
		li.spanMs = Math.max(600L, Math.min(8000L, lineEnd - line.timeMs()));
		li.lineKey = ((long) idx << 32) ^ (line.timeMs() * 31L + line.text().hashCode());
		if (idx + 1 < lines.size()) {
			li.nextTokens = tokenize(lines.get(idx + 1).text());
			li.nextRawText = lines.get(idx + 1).text();
		}
		return li;
	}

	private static void renderWorld(GuiGraphicsExtractor g, Minecraft mc, EspOverlay.View v, float us, long now) {
		double D = ConfigManager.lyricsDistance;
		if (D < 4.0) D = 4.0;
		if (D > 16.0) D = 16.0;
		String style = ConfigManager.lyricsStyle == null ? "STRAIGHT" : ConfigManager.lyricsStyle;
		double spread = ConfigManager.lyricsSpread;
		if (spread < 0.6) spread = 0.6;
		if (spread > 1.6) spread = 1.6;
		float fh = Math.max(1, Fonts.MEDIUM_BOLD.height());
		float S0 = (0.050f * v.gh / fh) * (float) ConfigManager.lyricsSize * us;
		if ("DEEP3D".equals(style)) {
			S0 *= 1.06f;
		}
		double pxPerBlockH = (v.gw / 2.0) / (D * v.tanHalf * v.aspect);
		double pxPerBlockV = (v.gh / 2.0) / (D * v.tanHalf);
		if (pxPerBlockH < 0.01) pxPerBlockH = 0.01;
		if (pxPerBlockV < 0.01) pxPerBlockV = 0.01;

		LineInfo info = resolveLine(now);
		activeWordCount = info == null ? 0 : info.tokens.size();
		boolean haveLine = info != null;
		if (haveLine) {
			if (info.lineKey != lastLineKey) {
				lastLineKey = info.lineKey;
				lineChangedMs = now;
			}
			renderLine(g, mc, v, us, now, info, D, S0, pxPerBlockH, pxPerBlockV, spread, style);
		} else {
			lastLineKey = Long.MIN_VALUE;
		}

		// world "Now Playing" board
		if (haveLine && ConfigManager.lyricsWorldBoard && SpotifyService.hasSession()) {
			renderWorldBoard(g, mc, v, us, now, D, style);
		}

		// battle word bursts when attacking
		updateAndRenderBursts(g, mc, v, us, now, D, S0, info);
	}

	private static Layout buildLayout(List<String> tokens, float fontScale, double maxWidthBlocks, double spread,
									  double baseCenterU, long seed, boolean preview, double pxPerBlockH, double pxPerBlockV) {
		Layout out = new Layout();
		if (tokens == null || tokens.isEmpty()) {
			return out;
		}
		Random rnd = new Random(seed);
		float spaceW = Fonts.MEDIUM_BOLD.width(" ") * fontScale / (float) pxPerBlockH;
		double spaceBlocks = Math.max(0.28, spaceW * 1.3 + 0.14 * spread);
		double maxW = Math.max(6.0, maxWidthBlocks * spread);
		List<List<String>> rows = new ArrayList<>();
		List<List<Double>> rowWidths = new ArrayList<>();
		List<String> cur = new ArrayList<>();
		List<Double> curW = new ArrayList<>();
		double cw = 0;
		for (String tok : tokens) {
			double w = Math.max(0.25, Fonts.MEDIUM_BOLD.width(tok) * fontScale / (float) pxPerBlockH);
			double add = cur.isEmpty() ? w : spaceBlocks + w;
			if (!cur.isEmpty() && cw + add > maxW) {
				rows.add(cur);
				rowWidths.add(curW);
				cur = new ArrayList<>();
				curW = new ArrayList<>();
				cw = 0;
				add = w;
			}
			cur.add(tok);
			curW.add(w);
			cw += add;
		}
		if (!cur.isEmpty()) {
			rows.add(cur);
			rowWidths.add(curW);
		}
		int nRows = rows.size();
		double rowH = (Fonts.MEDIUM_BOLD.height() * fontScale * 1.72) / pxPerBlockV + 0.06;
		if (preview) {
			rowH *= 0.95;
		}
		out.rows = nRows;
		out.rowHeight = rowH;
		for (int r = 0; r < nRows; r++) {
			List<String> rw = rows.get(r);
			List<Double> ww = rowWidths.get(r);
			double rowW = 0;
			for (int i = 0; i < ww.size(); i++) {
				rowW += ww.get(i) + (i > 0 ? spaceBlocks : 0);
			}
			double x = -rowW / 2.0;
			for (int i = 0; i < rw.size(); i++) {
				double w = ww.get(i);
				LWord lw = new LWord();
				lw.text = rw.get(i);
				double offR = x + w / 2.0 + (rnd.nextDouble() - 0.5) * 0.10;
				x += w + spaceBlocks;
				double rowU = baseCenterU + ((nRows - 1) / 2.0 - r) * rowH;
				double jitterU = (rnd.nextDouble() - 0.5) * rowH * (preview ? 0.10 : 0.22);
				double offF;
				if ("DEEP3D".equals(ConfigManager.lyricsStyle) && !preview) {
					offF = 0.15 + rnd.nextDouble() * 2.9;
				} else if ("CLOUDS".equals(ConfigManager.lyricsStyle) && !preview) {
					offF = (rnd.nextDouble() - 0.35) * 1.5;
				} else {
					offF = (rnd.nextDouble() - 0.5) * 0.7;
				}
				lw.offR = offR;
				lw.offU = rowU + jitterU;
				lw.offF = offF;
				lw.sizeMul = preview ? (0.95f + rnd.nextFloat() * 0.08f) : (0.95f + rnd.nextFloat() * 0.12f);
				lw.phase = rnd.nextFloat() * 6.2832f;
				lw.tilt = (rnd.nextFloat() - 0.5f) * (preview ? 0.04f : 0.11f);
				lw.hueOff = rnd.nextFloat();
				out.words.add(lw);
			}
		}
		out.topU = baseCenterU + ((nRows - 1) / 2.0) * rowH;
		out.bottomU = baseCenterU - ((nRows - 1) / 2.0) * rowH;
		return out;
	}

	private static void renderLine(GuiGraphicsExtractor g, Minecraft mc, EspOverlay.View v, float us, long now, LineInfo info,
								   double D, float S0, double pxPerBlockH, double pxPerBlockV, double spread, String style) {
		double baseStyleU;
		double riseSpeed;
		if ("CLOUDS".equals(style)) {
			baseStyleU = 0.35;
			riseSpeed = 0.42;
		} else if ("DEEP3D".equals(style)) {
			baseStyleU = 0.0;
			riseSpeed = 0.10;
		} else {
			baseStyleU = 0.0;
			riseSpeed = 0.13;
		}
		double baseU = ConfigManager.lyricsHeight + baseStyleU;
		double maxWidthBlocks = Math.min(2.0 * D * v.tanHalf * v.aspect * 0.76, 15.0);
		long seed = info.lineKey * 31L + 0x9E3779B97F4A7C15L;
		Layout layout = buildLayout(info.tokens, S0, maxWidthBlocks, spread, baseU, seed, false, pxPerBlockH, pxPerBlockV);
		lastLayoutRows = layout.rows;
		lastRowHeight = layout.rowHeight;
		lastBaseU = baseU;

		double lineAgeMs = Math.max(0L, now - lineChangedMs);
		float lineIn = (float) Math.min(1.0, (lineAgeMs + 1L) / 320.0);
		// fade out slightly when the line is over but the next line hasn't started yet
		float staleFade = 1f;
		if (info.posInLine > info.spanMs + 900L) {
			staleFade = (float) Math.max(0.0, Math.min(1.0, 1.0 - (info.posInLine - info.spanMs - 900L) / 700.0));
		}
		float lineAlpha = lineIn * staleFade;
		double lineAgeSec = Math.min(12.0, lineAgeMs / 1000.0);
		float timeSec = (now % 3600000L) / 1000f;

		int n = layout.words.size();
		if (n == 0) {
			return;
		}
		int[] due = new int[n];
		int sungCount = 0;
		for (int i = 0; i < n; i++) {
			long dueAt = (info.spanMs * i) / Math.max(1, n);
			due[i] = (info.posInLine >= dueAt) ? 1 : 0;
			if (due[i] == 1) {
				sungCount = i + 1;
			}
		}
		int currentIdx = sungCount - 1;
		// when playback is between words, the most recent word is the current one
		if (currentIdx < 0 && info.posInLine > 0) {
			currentIdx = 0;
		}

		// remember camera basis for bursts & board helpers
		Vec3 cam = v.cam;
		double fx = v.fx, fy = v.fy, fz = v.fz;
		double rx = v.rx, ry = v.ry, rz = v.rz;
		double ux = v.ux, uy = v.uy, uz = v.uz;

		for (int i = 0; i < n; i++) {
			LWord lw = layout.words.get(i);
			boolean isSung = due[i] == 1;
			boolean isCurrent = i == currentIdx;
			long msSinceDue = isCurrent ? Math.max(0L, info.posInLine - (info.spanMs * i) / Math.max(1, n)) : 9999L;
			double approach = 1.0;
			if ("DEEP3D".equals(style)) {
				approach = Math.max(0.2, 1.0 - 0.30 * lineAgeSec * ConfigManager.lyricsRise);
			}
			double depth = D + (isCurrent ? Math.min(lw.offF, 0.6) : lw.offF * approach);
			double bobSpeed = 1.9 + lw.hueOff * 0.8;
			double bob = Math.sin(timeSec * bobSpeed + lw.phase) * (isCurrent ? 0.075 : 0.045) * ConfigManager.lyricsSway;
			double sway = Math.sin(timeSec * (1.15 + lw.hueOff * 0.5) + lw.phase * 1.7) * 0.085 * ConfigManager.lyricsSway;
			double rise = riseSpeed * ConfigManager.lyricsRise * lineAgeSec * (isCurrent ? 1.15 : 1.0);
			double upOff = lw.offU + bob + rise + (isCurrent && ConfigManager.lyricsImpact ? Math.exp(-msSinceDue / 140.0) * 0.10 : 0.0);
			double lat = lw.offR + sway;
			double wx = cam.x + fx * depth + rx * lat + ux * upOff;
			double wy = cam.y + fy * depth + ry * lat + uy * upOff;
			double wz = cam.z + fz * depth + rz * lat + uz * upOff;

			if (!ConfigManager.lyricsThroughWalls) {
				try {
					HitResult hit = mc.level.clip(new ClipContext(cam, new Vec3(wx, wy, wz), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
					if (hit != null && hit.getType() != HitResult.Type.MISS) {
						continue;
					}
				} catch (Throwable ignored) {
				}
			}
			double[] p = EspOverlay.project(v, wx, wy, wz);
			if (p == null || p[2] < 0.5) {
				continue;
			}
			if (p[0] < -320 || p[0] > v.gw + 320 || p[1] < -220 || p[1] > v.gh + 220) {
				continue;
			}
			double persp = ConfigManager.lyricsPerspective ? (D / p[2]) : 1.0;
			persp = Math.max(0.35, Math.min(2.8, persp));
			float stateScale = isCurrent ? 1.15f : (isSung ? 1.0f : 0.86f);
			float pop = 0.72f + 0.28f * Math.min(1f, (float) (lineAgeMs + lw.hueOff * 120f) / 320f);
			float flash = 0f;
			if (isCurrent && ConfigManager.lyricsImpact) {
				flash = (float) Math.exp(-msSinceDue / 170.0);
				stateScale *= 1.0f + 0.10f * flash;
			}
			float scale = S0 * lw.sizeMul * (float) persp * stateScale * pop;
			float wordAlpha = lineAlpha * (isSung ? 1.0f : 0.62f);
			drawWord(g, lw.text, (float) p[0], (float) p[1], scale, wordAlpha, lw.hueOff, lw.tilt + (float) Math.sin(timeSec * 0.7 + lw.phase) * 0.025f,
				timeSec, isSung, isCurrent, flash, i, n, false);
			if (isCurrent && ConfigManager.lyricsSparkles && lineAlpha > 0.4f) {
				drawSparkles(g, (float) p[0], (float) p[1], scale, timeSec, lw.phase, lineAlpha, 1.0f);
			}
		}

		// next line preview below the current line (smaller, faded)
		if (ConfigManager.lyricsShowNext && info.nextTokens != null && !info.nextTokens.isEmpty()) {
			float pScale = S0 * 0.62f;
			double pBaseU = layout.bottomU - layout.rowHeight * 1.55 - 0.18;
			Layout preview = buildLayout(info.nextTokens, pScale, maxWidthBlocks, spread, pBaseU, seed ^ 0x77AA55L, true, pxPerBlockH, pxPerBlockV);
			for (int i = 0; i < preview.words.size(); i++) {
				LWord lw = preview.words.get(i);
				double rise = riseSpeed * 0.55 * ConfigManager.lyricsRise * lineAgeSec;
				double depth = D + lw.offF;
				double lat = lw.offR + Math.sin(timeSec * 1.1 + lw.phase) * 0.05 * ConfigManager.lyricsSway;
				double upOff = lw.offU + rise + Math.sin(timeSec * 1.5 + lw.phase) * 0.035 * ConfigManager.lyricsSway;
				double wx = cam.x + fx * depth + rx * lat + ux * upOff;
				double wy = cam.y + fy * depth + ry * lat + uy * upOff;
				double wz = cam.z + fz * depth + rz * lat + uz * upOff;
				double[] p = EspOverlay.project(v, wx, wy, wz);
				if (p == null || p[2] < 0.5) {
					continue;
				}
				double persp = ConfigManager.lyricsPerspective ? (D / p[2]) : 1.0;
				persp = Math.max(0.35, Math.min(2.8, persp));
				float sc = pScale * lw.sizeMul * (float) persp;
				drawWord(g, lw.text, (float) p[0], (float) p[1], sc, lineAlpha * 0.52f, lw.hueOff, lw.tilt,
					timeSec, false, false, 0f, i, preview.words.size(), true);
			}
		}
	}

	private static void renderWorldBoard(GuiGraphicsExtractor g, Minecraft mc, EspOverlay.View v, float us, long now,
										 double D, String style) {
		String title = SpotifyService.title();
		String artist = SpotifyService.artist();
		if (title == null || title.isBlank()) {
			return;
		}
		if (artist == null) {
			artist = "";
		}
		long pos = SpotifyService.positionMs();
		long dur = SpotifyService.durationMs();
		double rowsOffset = ((lastLayoutRows - 1) / 2.0) * lastRowHeight;
		double boardUp = lastBaseU + rowsOffset + lastRowHeight * 1.15 + 0.82;
		double wx = v.cam.x + v.fx * D + v.ux * boardUp;
		double wy = v.cam.y + v.fy * D + v.uy * boardUp;
		double wz = v.cam.z + v.fz * D + v.uz * boardUp;
		double[] p = EspOverlay.project(v, wx, wy, wz);
		if (p == null || p[2] < 0.5) {
			return;
		}
		double persp = Math.max(0.4, Math.min(2.4, D / p[2]));
		float bs = (float) ((v.gw * 0.34f / 430f) * us * persp);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate((float) p[0], (float) p[1]);
			pose.scale(bs, bs);
			int W = 430, H = 54;
			int x = -W / 2, y = -H / 2;
			Render2D.shadow(g, x, y, W, H, 12, 5, 0x90000000);
			Render2D.roundedBox(g, x, y, W, H, 16, 0xEA0C0B16, Render2D.withAlpha(PINK, 0x72));
			// album art or placeholder
			int ax = x + 10, ay = y + 10, as = 34;
			boolean art = false;
			if (SpotifyService.artReady()) {
				try {
					Render2D.roundedRect(g, ax - 1, ay - 1, as + 2, as + 2, 10, 0x30FFFFFF);
					Render2D.texCover(g, SpotifyService.ART_ID, SpotifyService.artWidth(), SpotifyService.artHeight(), ax, ay, as, as, 0.5f, 0.5f, -1);
					art = true;
				} catch (Throwable ignored) {
				}
			}
			if (!art) {
				Render2D.roundedRect(g, ax, ay, as, as, 9, 0xFF2A1F3D);
				Render2D.roundedRect(g, ax + as / 2 - 7, ay + as / 2 + 2, 9, 6, 3, PINK);
				g.fill(ax + as / 2 - 1, ay + as / 2 - 9, ax + as / 2 + 1, ay + as / 2 + 6, PINK);
				g.fill(ax + as / 2, ay + as / 2 - 10, ax + as / 2 + 6, ay + as / 2 - 8, PINK);
			}
			String tr = title + (artist.isBlank() ? "" : "  ·  " + artist);
			Fonts.BOLD.draw(g, Render2D.trim(Fonts.BOLD, tr, W - 54 - 96), x + 54, y + 10, 0xFFFFFFFF);
			String time = formatTime(pos) + " / " + formatTime(dur);
			Fonts.SMALL.drawRight(g, time, x + W - 14, y + 12, Render2D.withAlpha(0xE8EBF8, 0xAA));
			int barX = x + 54, barW = W - 54 - 14, barY = y + H - 13;
			Render2D.roundedRect(g, barX, barY, barW, 4, 2, 0x30FFFFFF);
			float ratio = dur > 0L ? Math.max(0f, Math.min(1f, pos / (float) dur)) : 0f;
			int fw = Math.round(barW * ratio);
			if (fw > 0) {
				Render2D.roundedRect(g, barX, barY, fw, 4, 2, PINK);
			}
			Render2D.roundedRect(g, barX + fw - 3, barY - 2, 7, 8, 3, 0xFFFFFFFF);
			// small "LYRICS" status dot
			Render2D.roundedRect(g, x + 54, y + H - 5, 3, 3, 1, SpotifyService.isPlaying() ? 0xFF4ADE80 : 0xFFFFC46B);
			Fonts.SMALL.draw(g, SpotifyService.isPlaying() ? "LIVE" : "PAUSED", x + 61, y + H - 8, Render2D.withAlpha(PINK, 0xCC));
		} finally {
			pose.popMatrix();
		}
	}

	private static String formatTime(long ms) {
		if (ms < 0L) {
			ms = 0L;
		}
		long s = ms / 1000L;
		return (s / 60L) + ":" + String.format(Locale.ROOT, "%02d", s % 60L);
	}

	// ------------------------------------------------------------------ word drawing

	private static void drawWord(GuiGraphicsExtractor g, String text, float sx, float sy, float scale, float alpha,
								 float hueOff, float tilt, float timeSec, boolean sung, boolean current, float flash,
								 int wordIndex, int wordCount, boolean preview) {
		if (text == null || text.isEmpty() || alpha <= 0.01f) {
			return;
		}
		var f = Fonts.MEDIUM_BOLD;
		int totalW = f.width(text);
		float x0 = -totalW / 2f;
		float y0 = -f.height() / 2f;
		int a = (int) Math.max(0, Math.min(255, 255 * alpha));
		if (a <= 2) {
			return;
		}
		int modeHash = colorModeIndex();
		float hueBase = hueOff * 0.55f + (wordIndex / (float) Math.max(1, wordCount)) * 0.35f;
		int avgCol = averageColor(modeHash, hueBase, hueOff, timeSec, sung, current);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(sx, sy);
			pose.rotate(tilt);
			pose.scale(scale, scale);

			// --- glow halo (soft coloured offsets)
			if (ConfigManager.lyricsGlow && !preview) {
				float dyn = ConfigManager.lyricsDynamicGlow ? (0.78f + 0.22f * (float) Math.sin(timeSec * 3.8f + hueOff * 6.0f)) : 1.0f;
				float boost = (current ? 1.35f : (sung ? 1.0f : 0.55f)) * (1f + flash * 0.8f);
				int ga = (int) Math.min(210, (current ? 78 : (sung ? 48 : 26)) * dyn * boost * alpha);
				if (ga > 4) {
					int glowCol = Render2D.withAlpha(avgCol, ga);
					float r = 2.0f + (current ? 1.5f : 0.0f) + flash * 1.5f;
					for (int k = 0; k < 4; k++) {
						float ox = k == 0 ? r : (k == 1 ? -r : 0f);
						float oy = k == 2 ? r : (k == 3 ? -r : 0f);
						drawTextColored(g, text, Math.round(x0 + ox), Math.round(y0 + oy), glowCol);
					}
					if (current) {
						for (int k = 0; k < 4; k++) {
							float ox = (k == 0 || k == 2) ? r * 0.72f : -r * 0.72f;
							float oy = (k < 2) ? r * 0.72f : -r * 0.72f;
							drawTextColored(g, text, Math.round(x0 + ox), Math.round(y0 + oy), glowCol);
						}
					}
				}
			}

			// --- chromatic split (red left / cyan right)
			if (ConfigManager.lyricsChromatic && !preview && (sung || current)) {
				float dx = (0.9f + (current ? 0.55f : 0.15f) + 0.25f * (float) Math.sin(timeSec * 5.0f + hueOff * 4f));
				if (ConfigManager.lyricsDynamicGlow) {
					dx *= (1f + flash * 0.8f);
				}
				int ca = (int) Math.min(180, (current ? 105 : 62) * alpha);
				drawTextColored(g, text, Math.round(x0 - dx), Math.round(y0), Render2D.withAlpha(0xFF3B5C, ca));
				drawTextColored(g, text, Math.round(x0 + dx), Math.round(y0), Render2D.withAlpha(0x37E6FF, ca));
			}

			// --- dark outline for readability against bright skies
			int oa = (int) Math.min(235, (sung ? 215 : 130) * alpha);
			int outline = Render2D.withAlpha(0x05040B, oa);
			drawTextColored(g, text, Math.round(x0) + 1, Math.round(y0), outline);
			drawTextColored(g, text, Math.round(x0) - 1, Math.round(y0), outline);
			drawTextColored(g, text, Math.round(x0), Math.round(y0) + 1, outline);
			drawTextColored(g, text, Math.round(x0), Math.round(y0) - 1, outline);
			drawTextColored(g, text, Math.round(x0), Math.round(y0) + 2, outline);

			// --- main rainbow / gradient text (per-character)
			int mainA = a;
			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				if (c == ' ') {
					continue;
				}
				int cx = Math.round(x0) + f.width(text.substring(0, i));
				int rgb = charColor(modeHash, i, text.length(), hueBase, hueOff, timeSec, sung, current, wordIndex);
				if (!sung && !current) {
					rgb = Render2D.mix(rgb, 0xFFFFFF, preview ? 0.55f : 0.42f);
				}
				f.draw(g, String.valueOf(c), cx, Math.round(y0), Render2D.withAlpha(rgb, mainA));
			}
		} finally {
			pose.popMatrix();
		}
	}

	private static void drawTextColored(GuiGraphicsExtractor g, String text, int x, int y, int color) {
		var f = Fonts.MEDIUM_BOLD;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == ' ') {
				continue;
			}
			int cx = x + f.width(text.substring(0, i));
			f.draw(g, String.valueOf(c), cx, y, color);
		}
	}

	private static int colorModeIndex() {
		String m = ConfigManager.lyricsColorMode;
		if ("GRADIENT".equalsIgnoreCase(m)) return 1;
		if ("ALBUM".equalsIgnoreCase(m)) return 2;
		if ("SOLID".equalsIgnoreCase(m)) return 3;
		return 0;
	}

	private static int charColor(int mode, int ci, int len, float hueBase, float hueOff, float timeSec, boolean sung, boolean current, int wordIndex) {
		float t = len <= 1 ? 0.5f : ci / (float) (len - 1);
		int c1 = ConfigManager.lyricsColor1 & 0xFFFFFF;
		int c2 = ConfigManager.lyricsColor2 & 0xFFFFFF;
		switch (mode) {
			case 1: { // gradient
				float g = (float) (0.5 + 0.5 * Math.sin(timeSec * 0.5 + hueOff * 3.0));
				int rgb = lerpColor(c1, c2, Math.max(0f, Math.min(1f, t * 0.82f + 0.09f * g)));
				return current ? Render2D.lighten(rgb | 0xFF000000, 0.18f) : rgb;
			}
			case 2: { // album colour
				int base = SpotifyService.albumColor() & 0xFFFFFF;
				if (base == (0x9B7DFF & 0xFFFFFF) && c1 != (0x9B7DFF & 0xFFFFFF)) {
					base = c1;
				}
				int rgb = lerpColor(base, c2, t * 0.35f + 0.08f * (float) Math.sin(timeSec * 0.8 + hueOff * 4f));
				return current ? Render2D.lighten(rgb | 0xFF000000, 0.16f) : rgb;
			}
			case 3: { // solid
				int base = c1;
				return current ? Render2D.lighten(base | 0xFF000000, 0.25f) : base;
			}
			default: { // chroma / rainbow
				float hue = hueOff * 0.55f + hueBase + t * 0.34f + wordIndex * 0.035f + timeSec * 0.13f;
				float sat = sung || current ? 0.86f : 0.42f;
				return hsvToRgb(hue, sat, 1.0f);
			}
		}
	}

	private static int averageColor(int mode, float hueBase, float hueOff, float timeSec, boolean sung, boolean current) {
		if (mode == 0) {
			return hsvToRgb(hueOff * 0.55f + hueBase + timeSec * 0.13f + 0.15f, 0.80f, 1.0f);
		}
		return charColor(mode, 0, 2, hueBase, hueOff, timeSec, sung, current, 0);
	}

	private static int lerpColor(int c1, int c2, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int r = (int) Math.round(((c1 >> 16) & 0xFF) + (((c2 >> 16) & 0xFF) - ((c1 >> 16) & 0xFF)) * t);
		int g = (int) Math.round(((c1 >> 8) & 0xFF) + (((c2 >> 8) & 0xFF) - ((c1 >> 8) & 0xFF)) * t);
		int b = (int) Math.round((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * t);
		return ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
	}

	private static int hsvToRgb(float h, float s, float v) {
		h = h - (float) Math.floor(h);
		float hh = h * 6.0f;
		int i = (int) Math.floor(hh) % 6;
		float f = hh - (float) Math.floor(hh);
		float p = v * (1.0f - s);
		float q = v * (1.0f - s * f);
		float t = v * (1.0f - s * (1.0f - f));
		float r, g, b;
		switch (i) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
		}
		return (Math.round(r * 255f) << 16) | (Math.round(g * 255f) << 8) | Math.round(b * 255f);
	}

	// ------------------------------------------------------------------ sparkles

	private static void drawSparkles(GuiGraphicsExtractor g, float cx, float cy, float wordScale, float timeSec, float seed, float alpha, float intensity) {
		int count = 5;
		int[] cols = {0xFFFFFFFF, PINK, 0xFF7FE7FF, 0xFFFFE07A, 0xFFC8B6FF};
		Matrix3x2fStack pose = g.pose();
		float baseW = Math.max(60f, 70f * (wordScale / 1.3f));
		for (int i = 0; i < count; i++) {
			float ph = seed * 13.7f + i * 1.93f;
			float ang = ph + timeSec * (0.6f + 0.17f * i) * (i % 2 == 0 ? 1f : -1f);
			float rad = baseW * (0.55f + 0.35f * ((i * 37) % 100) / 100f);
			float sx = cx + (float) Math.cos(ang) * rad;
			float sy = cy + (float) Math.sin(ang * 1.3f + ph) * baseW * 0.42f - 6f - (float) ((timeSec * (8f + i * 2f) + i * 9f) % 26f);
			float tw = 0.55f + 0.45f * (float) Math.sin(timeSec * (3.2f + i * 0.55f) + ph);
			int a = (int) Math.min(255, 220 * alpha * intensity * tw);
			if (a < 10) {
				continue;
			}
			int col = Render2D.withAlpha(cols[i % cols.length], a);
			float size = 2.2f + (i % 3) * 0.9f + tw * 1.4f;
			pose.pushMatrix();
			try {
				pose.translate(sx, sy);
				pose.rotate(timeSec * 1.4f + ph);
				// 4-point star made of two thin diamonds
				g.fill((int) -size, (int) -0.8f, (int) size + 1, (int) 0.8f + 1, col);
				g.fill((int) -0.8f, (int) -size, (int) 0.8f + 1, (int) size + 1, col);
				g.fill((int) (-size * 0.55f), (int) (-size * 0.55f), (int) (size * 0.55f), (int) (size * 0.55f), Render2D.withAlpha(cols[i % cols.length], a / 3));
			} finally {
				pose.popMatrix();
			}
		}
	}

	// ------------------------------------------------------------------ battle word bursts

	private static void updateAndRenderBursts(GuiGraphicsExtractor g, Minecraft mc, EspOverlay.View v, float us, long now,
											  double D, float S0, LineInfo info) {
		boolean swinging = mc.player != null && mc.player.swinging;
		if (ConfigManager.lyricsBattleWords && swinging && !wasSwinging && now - lastBurstMs > 140L) {
			lastBurstMs = now;
			spawnBurst(v, D, info);
		}
		wasSwinging = swinging;
		if (BURSTS.isEmpty()) {
			return;
		}
		float timeSec = (now % 3600000L) / 1000f;
		Iterator<BurstWord> it = BURSTS.iterator();
		while (it.hasNext()) {
			BurstWord b = it.next();
			long age = now - b.born;
			if (age < 0 || age > b.life) {
				it.remove();
			}
		}
		for (BurstWord b : BURSTS) {
			double t = (now - b.born) / 1000.0;
			double wx = b.x + b.vx * t;
			double wy = b.y + b.vy * t;
			double wz = b.z + b.vz * t;
			double[] p = EspOverlay.project(v, wx, wy, wz);
			if (p == null || p[2] < 0.5) {
				continue;
			}
			float in = (float) Math.min(1.0, (now - b.born + 1L) / 140.0);
			float out = (float) Math.min(1.0, Math.max(0.0, (b.life - (now - b.born)) / 380.0));
			float alpha = Math.max(0f, Math.min(1f, Math.min(in, out)));
			double persp = ConfigManager.lyricsPerspective ? (D / p[2]) : 1.0;
			persp = Math.max(0.4, Math.min(2.6, persp));
			drawWord(g, b.text, (float) p[0], (float) p[1], S0 * b.scale * (float) persp, alpha, b.hue, (float) Math.sin(timeSec * 3 + b.hue * 9f) * 0.16f,
				timeSec, true, true, 0.55f, 0, 1, false);
		}
	}

	private static void spawnBurst(EspOverlay.View v, double D, LineInfo info) {
		ThreadLocalRandom rnd = ThreadLocalRandom.current();
		List<String> tokens = (info != null && info.tokens != null && !info.tokens.isEmpty()) ? info.tokens : null;
		for (int k = 0; k < 2; k++) {
			BurstWord b = new BurstWord();
			if (tokens != null) {
				b.text = tokens.get(rnd.nextInt(tokens.size()));
			} else {
				b.text = k == 0 ? "NOVA" : "LYRICS";
			}
			double depth = D * (0.62 + rnd.nextDouble() * 0.25);
			double lat = (rnd.nextDouble() - 0.5) * 2.6;
			double up = (rnd.nextDouble() - 0.5) * 1.4;
			b.x = v.cam.x + v.fx * depth + v.rx * lat + v.ux * up;
			b.y = v.cam.y + v.fy * depth + v.ry * lat + v.uy * up;
			b.z = v.cam.z + v.fz * depth + v.rz * lat + v.uz * up;
			double vr = (rnd.nextDouble() - 0.5) * 3.2;
			double vu = 0.7 + rnd.nextDouble() * 1.3;
			double vf = (rnd.nextDouble() - 0.5) * 1.2;
			b.vx = v.rx * vr + v.ux * vu + v.fx * vf;
			b.vy = v.ry * vr + v.uy * vu + v.fy * vf;
			b.vz = v.rz * vr + v.uz * vu + v.fz * vf;
			b.born = System.currentTimeMillis();
			b.life = 950L + rnd.nextInt(550);
			b.hue = rnd.nextFloat();
			b.scale = 1.15f + rnd.nextFloat() * 0.45f;
			BURSTS.add(b);
		}
		while (BURSTS.size() > MAX_BURSTS) {
			BURSTS.remove(0);
		}
	}
}
