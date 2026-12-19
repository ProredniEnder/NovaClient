package dev.nova.client.ui;

import dev.nova.client.audio.SpotifyService;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.ui.theme.ThemeManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Spotify flying lyrics: while a track is playing, synced lyric words are released over time
 * and drift through the air as soft glowing text particles. Uses the synced lyrics fetched by
 * {@link SpotifyService} and can be disabled in Nova Settings (General -> Spotify Flying
 * Lyrics) or via the LYR button on the Spotify card in the Nova Pause menu.
 */
public final class SpotifyLyricsOverlay {
	private static final class Word {
		String text;
		double x, y;
		double vx, vy;
		long born;
		long life;
		float scale;
		float rot, vrot;
		double swayPhase, swayAmp, swayFreq;
		int color;
		float depth;
	}

	private static final List<Word> WORDS = new ArrayList<>();
	private static final int MAX_WORDS = 18;
	private static int lastLyricsVersion = -1;
	private static long lastLineKey = Long.MIN_VALUE;
	private static int spawnedInLine = 0;
	private static int spawnLane = 0;

	private SpotifyLyricsOverlay() {
	}

	public static void clear() {
		WORDS.clear();
		lastLyricsVersion = -1;
		lastLineKey = Long.MIN_VALUE;
		spawnedInLine = 0;
	}

	public static int activeWordCount() {
		return WORDS.size();
	}

	public static void render(GuiGraphicsExtractor g, Font font) {
		if (!ConfigManager.spotifyFlyingLyrics) {
			clear();
			return;
		}
		long now = System.currentTimeMillis();
		int gw = g.guiWidth();
		int gh = g.guiHeight();
		if (gw < 80 || gh < 80) {
			return;
		}
		float us = ConfigManager.uiScale;
		if (us < 0.1f || us > 4f) {
			us = 1f;
		}
		List<SpotifyService.LyricLine> lines = SpotifyService.lyrics();
		int version = SpotifyService.lyricsVersion();
		if (version != lastLyricsVersion) {
			lastLyricsVersion = version;
			lastLineKey = Long.MIN_VALUE;
			spawnedInLine = 0;
		}
		if (SpotifyService.hasSession() && SpotifyService.isPlaying() && lines != null && !lines.isEmpty()) {
			long pos = SpotifyService.positionMs();
			int idx = -1;
			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).timeMs() <= pos) {
					idx = i;
				} else {
					break;
				}
			}
			if (idx >= 0) {
				SpotifyService.LyricLine line = lines.get(idx);
				long nextStart = idx + 1 < lines.size() ? lines.get(idx + 1).timeMs() : line.timeMs() + 8000L;
				long maxEnd = line.timeMs() + 8000L;
				long lineEnd = Math.min(nextStart, maxEnd);
				if (lineEnd <= line.timeMs()) {
					lineEnd = line.timeMs() + 2500L;
				}
				boolean stillNear = pos < lineEnd + 1500L;
				if (stillNear) {
					long lineKey = ((long) idx << 32) ^ (line.timeMs() * 31L + line.text().hashCode());
					if (lineKey != lastLineKey) {
						lastLineKey = lineKey;
						spawnedInLine = 0;
					}
					String[] rawWords = line.text().trim().split("\\s+");
					List<String> tokens = new ArrayList<>(rawWords.length);
					for (String w : rawWords) {
						String clean = w.replaceAll("^[\\p{Punct}♪♫]+|[\\p{Punct}♪♫]+$", "");
						if (!clean.isEmpty() && clean.length() <= 28) {
							tokens.add(clean);
						}
					}
					int n = tokens.size();
					if (n > 0) {
						long span = Math.max(600L, lineEnd - line.timeMs());
						int due = 0;
						for (int i = 0; i < n; i++) {
							long dueAt = line.timeMs() + (span * i) / n;
							if (dueAt <= pos) {
								due = i + 1;
							} else {
								break;
							}
						}
						// after seeking into the middle of a line, don't dump all skipped words at once
						if (due - spawnedInLine > 2) {
							spawnedInLine = due - 1;
						}
						int spawnedNow = 0;
						while (spawnedInLine < due && spawnedNow < 2) {
							spawnWord(tokens.get(spawnedInLine), spawnedInLine, gw, gh, us, now);
							spawnedInLine++;
							spawnedNow++;
						}
					}
				}
			}
		}
		// render + animate particles (wall-clock based, independent of ticks)
		Theme th = ThemeManager.get();
		Iterator<Word> it = WORDS.iterator();
		while (it.hasNext()) {
			Word w = it.next();
			long age = now - w.born;
			if (age < 0 || age > w.life) {
				it.remove();
			}
		}
		if (WORDS.isEmpty()) {
			return;
		}
		int[] palette = {
			Render2D.lighten(th.accent, 0.35f),
			0xFFFFFFFF,
			Render2D.mix(Render2D.lighten(th.accent, 0.15f), 0xFFB9E6FF, 0.35f),
			0xFFE9E4FF
		};
		Matrix3x2fStack pose = g.pose();
		for (Word w : WORDS) {
			double t = (now - w.born) / 1000.0;
			double x = w.x + w.vx * t + Math.sin(w.swayPhase + t * w.swayFreq) * w.swayAmp;
			double y = w.y + w.vy * t - 3.2 * t * t;
			float in = (float) Math.min(1.0, (now - w.born + 1L) / 240.0);
			float out = (float) Math.min(1.0, Math.max(0.0, (w.life - (now - w.born)) / 650.0));
			float alpha = Math.max(0f, Math.min(1f, Math.min(in, out)));
			if (alpha <= 0.01f) {
				continue;
			}
			int col = palette[Math.floorMod(w.color, palette.length)];
			int mainCol = Render2D.withAlpha(col, (int) (255 * alpha));
			int shadowCol = Render2D.withAlpha(0xFF05060E, (int) (185 * alpha));
			int glowCol = Render2D.withAlpha(Render2D.lighten(th.accent, 0.25f), (int) (80 * alpha));
			pose.pushMatrix();
			try {
				pose.translate((float) x, (float) y);
				pose.rotate(w.rot + w.vrot * (float) t);
				pose.scale(w.scale, w.scale);
				// soft accent glow + readable dark shadow behind the word
				Fonts.MEDIUM_BOLD.drawCentered(g, w.text, 0, -Fonts.MEDIUM_BOLD.height() / 2 - 1, glowCol);
				Fonts.MEDIUM_BOLD.drawCentered(g, w.text, 1, -Fonts.MEDIUM_BOLD.height() / 2 + 1, shadowCol);
				Fonts.MEDIUM_BOLD.drawCentered(g, w.text, 0, -Fonts.MEDIUM_BOLD.height() / 2, mainCol);
			} finally {
				pose.popMatrix();
			}
		}
	}

	private static void spawnWord(String text, int indexInLine, int gw, int gh, float us, long now) {
		ThreadLocalRandom rnd = ThreadLocalRandom.current();
		Word w = new Word();
		w.text = text;
		// lanes spread the words vertically so they do not stack on top of each other
		int lane = spawnLane++ % 6;
		double laneY = 0.22 + lane * 0.085;
		w.x = gw * (0.12 + 0.76 * rnd.nextDouble());
		w.y = gh * (laneY + (rnd.nextDouble() - 0.5) * 0.035);
		w.vx = (rnd.nextDouble() - 0.5) * 34.0;
		w.vy = -10.0 - rnd.nextDouble() * 18.0;
		w.born = now;
		w.life = 2900L + rnd.nextInt(1300);
		w.scale = (1.15f + rnd.nextFloat() * 0.55f) * us;
		w.rot = (rnd.nextFloat() - 0.5f) * 0.22f;
		w.vrot = (rnd.nextFloat() - 0.5f) * 0.22f;
		w.swayPhase = rnd.nextDouble() * Math.PI * 2.0;
		w.swayAmp = 7.0 + rnd.nextDouble() * 12.0;
		w.swayFreq = 0.8 + rnd.nextDouble() * 0.9;
		w.color = indexInLine + spawnLane;
		WORDS.add(w);
		while (WORDS.size() > MAX_WORDS) {
			WORDS.remove(0);
		}
	}
}
