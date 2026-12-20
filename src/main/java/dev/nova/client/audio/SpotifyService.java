package dev.nova.client.audio;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.nova.client.NovaClient;
import dev.nova.client.config.ConfigManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Spotify integration for the Nova pause menu.
 *
 * <p>Uses the Windows System Media Transport Controls (SMTC) through a persistent PowerShell
 * bridge process ({@code assets/nova/scripts/spotify_bridge.ps1}, protocol: one command per line
 * on stdin, one JSON line per response on stdout). This keeps control latency low (~10-30 ms per
 * command once the bridge is warm) and polls the timeline every 450 ms while the pause screen is
 * open. No login, API key or Spotify Premium is required. Album art is looked up asynchronously
 * on Deezer's public search API and uploaded as a dynamic texture.</p>
 */
public final class SpotifyService {
	public static final Identifier ART_ID = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "spotify_art");

	private static final String USER_AGENT = "NovaClient/0.1.0-alpha (Minecraft 26.2)";
	private static final long POLL_INTERVAL_MS = 450L;
	private static final long BRIDGE_IDLE_MS = 12000L;
	private static final ExecutorService POLL_EXEC = Executors.newSingleThreadExecutor(r -> daemon(r, "Nova-Spotify-Poll"));
	private static final ExecutorService ACTION_EXEC = Executors.newSingleThreadExecutor(r -> daemon(r, "Nova-Spotify-Action"));
	private static final ExecutorService ART_EXEC = Executors.newSingleThreadExecutor(r -> daemon(r, "Nova-Spotify-Art"));
	private static final ExecutorService LYRICS_EXEC = Executors.newSingleThreadExecutor(r -> daemon(r, "Nova-Spotify-Lyrics"));
	private static final ScheduledExecutorService CLEANER = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "Nova-Spotify-Cleaner"));
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
	private static final AtomicBoolean pollInFlight = new AtomicBoolean(false);

	private static final Object bridgeLock = new Object();
	private static Process bridgeProcess;
	private static BufferedWriter bridgeIn;
	private static BlockingQueue<String> bridgeQueue = new LinkedBlockingQueue<>();
	private static long lastBridgeAttemptMs = 0L;

	private static volatile String scriptPath = null;
	private static volatile boolean available = false;
	private static volatile long lastRequestMs = 0L;
	private static volatile long lastPollStartMs = 0L;
	private static volatile long lastOkMs = 0L;
	private static String lastTrackKey = "";
	private static long artRequestToken = 0L;
	private static int artW = 1;
	private static int artH = 1;

	/** One synced lyric line (time in milliseconds from track start). */
	public record LyricLine(long timeMs, String text) {
	}

	private static final Pattern LRC_TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");
	private static final Pattern LRC_ENHANCED = Pattern.compile("<[^>]*>");
	private static final Pattern TITLE_SUFFIX = Pattern.compile("(?i)\\s*(?:-\\s*(?:slowed|reverb|sped up|nightcore|remix|version|edit).*|\\([^)]*(?:slowed|reverb|sped up|nightcore|remix)[^)]*\\)|\\[[^\\]]*(?:slowed|reverb|sped up|nightcore|remix)[^\\]]*\\])$");
	private static volatile List<LyricLine> lyrics = List.of();
	private static volatile int lyricsVersion = 0;
	private static String lyricsTrackKey = "";
	private static String lyricsRequestedKey = "";
	private static long lyricsRequestToken = 0L;

	// ---- published state (read by the pause screen render/tick thread)
	private static volatile boolean hasSession = false;
	private static volatile String title = "";
	private static volatile String artist = "";
	private static volatile String album = "";
	private static volatile String status = "";
	private static volatile boolean playing = false;
	private static volatile long positionMs = 0L;
	private static volatile long durationMs = 0L;
	private static volatile long sampledAtMs = 0L;
	private static volatile String error = null;
	private static volatile boolean artReady = false;
	private static volatile int artVersion = 0;
	private static volatile int albumColor = 0x9B7DFF;

	private SpotifyService() {
	}

	private static Thread daemon(Runnable r, String name) {
		Thread t = new Thread(r, name);
		t.setDaemon(true);
		return t;
	}

	/** Extracts the bundled PowerShell bridge into config/nova and starts the idle cleaner. */
	public static void init() {
		try {
			Path dir = ConfigManager.baseDir();
			Files.createDirectories(dir);
			Path out = dir.resolve("spotify_bridge.ps1");
			byte[] data;
			try (InputStream in = SpotifyService.class.getResourceAsStream("/assets/nova/scripts/spotify_bridge.ps1")) {
				if (in == null) {
					NovaClient.LOGGER.warn("[Nova] Spotify bridge script resource is missing");
					return;
				}
				data = in.readAllBytes();
			}
			boolean write = true;
			if (Files.exists(out)) {
				try {
					write = !Arrays.equals(Files.readAllBytes(out), data);
				} catch (Throwable ignored) {
				}
			}
			if (write) {
				Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
				Files.write(tmp, data);
				Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
			}
			scriptPath = out.toAbsolutePath().toString();
			available = true;
			CLEANER.scheduleAtFixedRate(SpotifyService::cleanupIdleBridge, 5L, 5L, TimeUnit.SECONDS);
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not prepare Spotify bridge: {}", t.toString());
			available = false;
		}
	}

	/** Stops the background PowerShell bridge (called when Minecraft shuts down). */
	public static void shutdown() {
		synchronized (bridgeLock) {
			killBridgeLocked();
		}
	}

	// ------------------------------------------------------------------ getters

	public static boolean isAvailable() {
		return available;
	}

	public static boolean hasSession() {
		return hasSession;
	}

	public static String title() {
		return title;
	}

	public static String artist() {
		return artist;
	}

	public static String album() {
		return album;
	}

	public static String status() {
		return status;
	}

	public static boolean isPlaying() {
		return playing;
	}

	public static long durationMs() {
		return durationMs;
	}

	public static long sampledAtMs() {
		return sampledAtMs;
	}

	public static long lastOkMs() {
		return lastOkMs;
	}

	public static String error() {
		return error;
	}

	public static boolean artReady() {
		return artReady;
	}

	public static int artWidth() {
		return artW;
	}

	public static int artHeight() {
		return artH;
	}

	public static int artVersion() {
		return artVersion;
	}

	/** Dominant accent colour of the current album art (0xRRGGBB), used by the Album colour lyric mode. */
	public static int albumColor() {
		return albumColor;
	}

	/** Clears cached lyrics and re-requests them for the current track ("Wrong lyrics?" button). */
	public static void reloadLyrics() {
		clearLyrics();
		requestRefresh();
		if (ConfigManager.spotifyFlyingLyrics) {
			ensureLyrics();
		}
	}

	/** Estimated playback position right now (interpolated between polls while playing). */
	public static long positionMs() {
		return estimatePosition();
	}

	private static long estimatePosition() {
		long pos = positionMs;
		boolean isPlaying = playing;
		long sampled = sampledAtMs;
		long dur = durationMs;
		if (isPlaying && dur > 0L) {
			pos += Math.max(0L, System.currentTimeMillis() - sampled);
		}
		if (pos < 0L) {
			pos = 0L;
		}
		if (dur > 0L && pos > dur) {
			pos = dur;
		}
		return pos;
	}

	public static boolean bridgeAlive() {
		return available && System.currentTimeMillis() - lastOkMs < 4500L;
	}

	/** Synced lyric lines for the current track (empty until fetched / when no synced lyrics exist). */
	public static List<LyricLine> lyrics() {
		return lyrics;
	}

	public static int lyricsVersion() {
		return lyricsVersion;
	}

	/**
	 * Keeps Spotify state (and lyrics) fresh in the background when the flying-lyrics effect is
	 * enabled, so words can appear in-game without the pause screen being open.
	 */
	public static void tickBackground() {
		if (!ConfigManager.spotifyFlyingLyrics) {
			return;
		}
		long now = System.currentTimeMillis();
		if (!hasSession && !spotifyProcessRunning(now)) {
			return;
		}
		long interval = !hasSession ? 4000L : (playing ? 450L : 1200L);
		if (now - lastRequestMs >= interval) {
			requestRefreshInternal(interval);
		}
		ensureLyrics();
	}

	private static volatile boolean spotifyProcFound = false;
	private static volatile long spotifyProcCheckedMs = 0L;

	private static boolean spotifyProcessRunning(long now) {
		if (now - spotifyProcCheckedMs < 5000L) {
			return spotifyProcFound;
		}
		spotifyProcCheckedMs = now;
		boolean found = false;
		try {
			found = ProcessHandle.allProcesses().anyMatch(ph -> {
				try {
					String cmd = ph.info().command().orElse("");
					return cmd.toLowerCase(Locale.ROOT).contains("spotify");
				} catch (Throwable t) {
					return false;
				}
			});
		} catch (Throwable ignored) {
		}
		spotifyProcFound = found;
		return found;
	}

	// ------------------------------------------------------------------ polling / controls

	/**
	 * Called every client tick while the pause screen is open. Keeps the bridge warm and starts a
	 * background state poll at most every 450 ms (only one poll can run at a time).
	 */
	public static void requestRefresh() {
		requestRefreshInternal(POLL_INTERVAL_MS);
	}

	private static void requestRefreshInternal(long minIntervalMs) {
		if (!available) {
			return;
		}
		long now = System.currentTimeMillis();
		lastRequestMs = now;
		if (now - lastPollStartMs < minIntervalMs) {
			return;
		}
		if (!pollInFlight.compareAndSet(false, true)) {
			return;
		}
		lastPollStartMs = now;
		POLL_EXEC.submit(() -> {
			try {
				JsonObject o = sendBridge("state", 9000L);
				applyState(o);
			} catch (Throwable t) {
				error = shortError(t);
			} finally {
				pollInFlight.set(false);
			}
		});
	}

	private static void applyState(JsonObject o) {
		boolean ok = o != null && o.has("ok") && o.get("ok").getAsBoolean();
		if (!ok) {
			error = o != null && o.has("error") && !o.get("error").isJsonNull() ? o.get("error").getAsString() : "Spotify bridge error";
			return;
		}
		error = null;
		lastOkMs = System.currentTimeMillis();
		boolean has = o.has("hasSession") && o.get("hasSession").getAsBoolean();
		if (!has) {
			hasSession = false;
			title = "";
			artist = "";
			album = "";
			status = "";
			playing = false;
			positionMs = 0L;
			durationMs = 0L;
			if (!lastTrackKey.isEmpty()) {
				lastTrackKey = "";
				artReady = false;
				artVersion++;
				clearLyrics();
			}
			return;
		}
		String newTitle = str(o, "title");
		String newArtist = str(o, "artist");
		String newAlbum = str(o, "album");
		String newStatus = str(o, "status");
		long newPos = Math.max(0L, getLong(o, "positionMs"));
		long newDur = Math.max(0L, getLong(o, "durationMs"));
		boolean newPlaying = "Playing".equalsIgnoreCase(newStatus);
		synchronized (SpotifyService.class) {
			title = newTitle;
			artist = newArtist;
			album = newAlbum;
			status = newStatus;
			playing = newPlaying;
			positionMs = newPos;
			durationMs = newDur;
			sampledAtMs = System.currentTimeMillis();
			hasSession = true;
		}
		String key = newTitle + "\u0001" + newArtist + "\u0001" + newAlbum;
		if (!key.equals(lastTrackKey)) {
			lastTrackKey = key;
			artReady = false;
			artVersion++;
			albumColor = 0x9B7DFF;
			clearLyrics();
			if (!newTitle.isBlank() || !newArtist.isBlank()) {
				requestArt(newTitle, newArtist);
			}
			if (ConfigManager.spotifyFlyingLyrics) {
				ensureLyrics();
			}
		}
	}

	// ------------------------------------------------------------------ synced lyrics (LRCLIB)

	private static void clearLyrics() {
		lyricsRequestToken++;
		lyrics = List.of();
		lyricsVersion++;
		lyricsTrackKey = "";
		lyricsRequestedKey = "";
	}

	private static String currentTrackKey() {
		return title + "\u0001" + artist + "\u0001" + album;
	}

	private static void ensureLyrics() {
		if (!ConfigManager.spotifyFlyingLyrics || !hasSession) {
			return;
		}
		String t = title;
		String a = artist;
		String al = album;
		if ((t == null || t.isBlank()) && (a == null || a.isBlank())) {
			return;
		}
		String key = t + "\u0001" + a + "\u0001" + al;
		if (key.equals(lyricsTrackKey) || key.equals(lyricsRequestedKey)) {
			return;
		}
		requestLyrics(t, a, al, durationMs);
	}

	private static void requestLyrics(String t, String a, String al, long durMs) {
		final long token = ++lyricsRequestToken;
		final String key = t + "\u0001" + a + "\u0001" + al;
		lyricsRequestedKey = key;
		lyrics = List.of();
		lyricsVersion++;
		LYRICS_EXEC.submit(() -> {
			List<LyricLine> fetched = List.of();
			try {
				fetched = fetchLyrics(t, a, al, durMs);
			} catch (Throwable ex) {
				NovaClient.LOGGER.info("[Nova] Spotify lyrics fetch failed for '{}': {}", t, ex.toString());
			}
			if (token != lyricsRequestToken) {
				return;
			}
			lyrics = fetched == null ? List.of() : List.copyOf(fetched);
			lyricsTrackKey = key;
			lyricsVersion++;
			NovaClient.LOGGER.info("[Nova] Spotify lyrics: {} synced line(s) for '{}' / '{}'", lyrics.size(), t, a);
		});
	}

	private static List<LyricLine> fetchLyrics(String trackTitle, String trackArtist, String trackAlbum, long durMs) {
		String artist = sanitize(trackArtist);
		String album = sanitize(trackAlbum);
		String durSec = durMs > 0L ? String.valueOf(Math.round(durMs / 1000.0)) : null;
		List<String> candidates = new ArrayList<>();
		String baseTitle = sanitize(trackTitle);
		if (!baseTitle.isBlank()) {
			candidates.add(baseTitle);
			String simplified = TITLE_SUFFIX.matcher(baseTitle).replaceFirst("").trim();
			if (!simplified.isBlank() && !simplified.equalsIgnoreCase(baseTitle) && simplified.length() >= 2) {
				candidates.add(simplified);
			}
		}
		// 1) exact /api/get lookups
		for (String title : candidates) {
			try {
				StringBuilder url = new StringBuilder("https://lrclib.net/api/get?track_name=").append(URLEncoder.encode(title, StandardCharsets.UTF_8));
				if (!artist.isBlank()) {
					url.append("&artist_name=").append(URLEncoder.encode(artist, StandardCharsets.UTF_8));
				}
				if (!album.isBlank()) {
					url.append("&album_name=").append(URLEncoder.encode(album, StandardCharsets.UTF_8));
				}
				if (durSec != null) {
					url.append("&duration=").append(durSec);
				}
				JsonObject o = httpJson(url.toString());
				List<LyricLine> parsed = parseSynced(o);
				if (!parsed.isEmpty()) {
					return parsed;
				}
			} catch (Throwable ignored) {
			}
		}
		// 2) search fallback
		for (String title : candidates) {
			try {
				StringBuilder url = new StringBuilder("https://lrclib.net/api/search?track_name=").append(URLEncoder.encode(title, StandardCharsets.UTF_8));
				if (!artist.isBlank()) {
					url.append("&artist_name=").append(URLEncoder.encode(artist, StandardCharsets.UTF_8));
				}
				String body = httpGetString(url.toString());
				JsonElement el = JsonParser.parseString(body);
				if (el == null || !el.isJsonArray()) {
					continue;
				}
				JsonArray results = el.getAsJsonArray();
				JsonObject best = null;
				long bestDiff = Long.MAX_VALUE;
				for (JsonElement e : results) {
					if (!e.isJsonObject()) {
						continue;
					}
					JsonObject o = e.getAsJsonObject();
					String synced = str(o, "syncedLyrics");
					if (synced == null || synced.isBlank()) {
						continue;
					}
					long diff = 0L;
					long rd = getLong(o, "duration");
					if (durMs > 0L && rd > 0L) {
						diff = Math.abs(rd * 1000L - durMs);
						if (diff > 12000L) {
							continue;
						}
					}
					if (best == null || diff < bestDiff) {
						best = o;
						bestDiff = diff;
					}
				}
				List<LyricLine> parsed = parseSynced(best);
				if (!parsed.isEmpty()) {
					return parsed;
				}
			} catch (Throwable ignored) {
			}
		}
		return List.of();
	}

	private static String httpGetString(String url) throws Exception {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
			.timeout(Duration.ofSeconds(8))
			.header("User-Agent", USER_AGENT)
			.header("Accept", "application/json")
			.GET()
			.build();
		HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
		if (resp.statusCode() != 200) {
			throw new IllegalStateException("HTTP " + resp.statusCode());
		}
		return resp.body();
	}

	private static JsonObject httpJson(String url) throws Exception {
		String body = httpGetString(url);
		JsonElement el = JsonParser.parseString(body);
		return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
	}

	private static List<LyricLine> parseSynced(JsonObject o) {
		if (o == null) {
			return List.of();
		}
		String synced = str(o, "syncedLyrics");
		if (synced == null || synced.isBlank()) {
			return List.of();
		}
		return parseLrc(synced);
	}

	/** Parses standard (and enhanced, tags stripped) LRC lyrics into sorted synced lines. */
	public static List<LyricLine> parseLrc(String raw) {
		List<LyricLine> out = new ArrayList<>();
		if (raw == null || raw.isBlank()) {
			return out;
		}
		for (String line : raw.split("\\r?\\n")) {
			if (line == null || line.isBlank()) {
				continue;
			}
			Matcher m = LRC_TIME.matcher(line);
			List<Long> times = new ArrayList<>();
			int lastEnd = 0;
			while (m.find()) {
				try {
					long min = Long.parseLong(m.group(1));
					long sec = Long.parseLong(m.group(2));
					String frac = m.group(3);
					long ms = 0L;
					if (frac != null && !frac.isEmpty()) {
						if (frac.length() == 1) {
							ms = Long.parseLong(frac) * 100L;
						} else if (frac.length() == 2) {
							ms = Long.parseLong(frac) * 10L;
						} else {
							ms = Long.parseLong(frac.substring(0, 3));
						}
					}
					times.add(min * 60000L + sec * 1000L + ms);
					lastEnd = m.end();
				} catch (Throwable ignored) {
				}
			}
			if (times.isEmpty()) {
				continue;
			}
			String text = LRC_ENHANCED.matcher(line.substring(lastEnd)).replaceAll("").trim();
			if (text.isEmpty()) {
				continue;
			}
			if (text.length() > 80) {
				text = text.substring(0, 80);
			}
			for (long t : times) {
				out.add(new LyricLine(Math.max(0L, t), text));
			}
		}
		out.sort(Comparator.comparingLong(LyricLine::timeMs));
		List<LyricLine> dedup = new ArrayList<>(out.size());
		LyricLine prev = null;
		for (LyricLine l : out) {
			if (prev != null && prev.timeMs() == l.timeMs() && prev.text().equals(l.text())) {
				continue;
			}
			dedup.add(l);
			prev = l;
		}
		return dedup;
	}

	/** Instantly flips the play/pause state locally (optimistic) so the button responds without delay. */
	public static void toggle() {
		synchronized (SpotifyService.class) {
			long pos = estimatePosition();
			long now = System.currentTimeMillis();
			positionMs = pos;
			sampledAtMs = now;
			playing = !playing;
			status = playing ? "Playing" : "Paused";
		}
		sendAction("toggle");
	}

	public static void next() {
		synchronized (SpotifyService.class) {
			positionMs = 0L;
			sampledAtMs = System.currentTimeMillis();
		}
		sendAction("next");
	}

	public static void previous() {
		synchronized (SpotifyService.class) {
			positionMs = 0L;
			sampledAtMs = System.currentTimeMillis();
		}
		sendAction("prev");
	}

	public static void connect() {
		sendAction("connect");
	}

	public static void play() {
		synchronized (SpotifyService.class) {
			playing = true;
			status = "Playing";
			sampledAtMs = System.currentTimeMillis();
		}
		sendAction("play");
	}

	public static void pause() {
		synchronized (SpotifyService.class) {
			positionMs = estimatePosition();
			playing = false;
			status = "Paused";
			sampledAtMs = System.currentTimeMillis();
		}
		sendAction("pause");
	}

	public static void seekTo(long ms) {
		if (!available || ms < 0L) {
			return;
		}
		synchronized (SpotifyService.class) {
			long dur = durationMs;
			positionMs = dur > 0L ? Math.min(ms, dur) : ms;
			sampledAtMs = System.currentTimeMillis();
		}
		sendAction("seek " + ms);
	}

	private static void sendAction(String action) {
		if (!available) {
			return;
		}
		ACTION_EXEC.submit(() -> {
			try {
				JsonObject o = sendBridge(action, 8000L);
				boolean ok = o != null && o.has("ok") && o.get("ok").getAsBoolean();
				if (!ok) {
					error = "Spotify action failed";
				}
			} catch (Throwable t) {
				error = shortError(t);
			} finally {
				lastPollStartMs = 0L;
				requestRefresh();
			}
		});
	}

	private static void cleanupIdleBridge() {
		try {
			if (System.currentTimeMillis() - lastRequestMs > BRIDGE_IDLE_MS) {
				synchronized (bridgeLock) {
					if (bridgeProcess != null) {
						killBridgeLocked();
					}
				}
			}
		} catch (Throwable ignored) {
		}
	}

	// ------------------------------------------------------------------ persistent PowerShell bridge

	private static boolean ensureBridgeLocked() {
		if (bridgeProcess != null && bridgeProcess.isAlive()) {
			return true;
		}
		if (!available || scriptPath == null) {
			return false;
		}
		long now = System.currentTimeMillis();
		if (now - lastBridgeAttemptMs < 1200L) {
			return false;
		}
		lastBridgeAttemptMs = now;
		killBridgeLocked();
		try {
			ProcessBuilder pb = new ProcessBuilder(
				"powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
				"-File", scriptPath, "-Action", "serve");
			pb.redirectError(ProcessBuilder.Redirect.DISCARD);
			Process p = pb.start();
			BufferedWriter w = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
			BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
			final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
			bridgeQueue = queue;
			Thread reader = new Thread(() -> {
				try {
					String line;
					while ((line = r.readLine()) != null) {
						queue.offer(line);
					}
				} catch (Throwable ignored) {
				} finally {
					queue.offer("__EOF__");
				}
			}, "Nova-Spotify-Bridge-Read");
			reader.setDaemon(true);
			reader.start();
			bridgeProcess = p;
			bridgeIn = w;
			return true;
		} catch (Throwable t) {
			error = shortError(t);
			killBridgeLocked();
			return false;
		}
	}

	private static void killBridgeLocked() {
		try {
			if (bridgeProcess != null) {
				bridgeProcess.destroyForcibly();
			}
		} catch (Throwable ignored) {
		}
		bridgeProcess = null;
		bridgeIn = null;
	}

	private static JsonObject sendBridge(String command, long timeoutMs) throws Exception {
		synchronized (bridgeLock) {
			if (!ensureBridgeLocked()) {
				throw new IllegalStateException(error != null ? error : "Spotify bridge unavailable");
			}
			try {
				bridgeIn.write(command);
				bridgeIn.newLine();
				bridgeIn.flush();
			} catch (Throwable t) {
				killBridgeLocked();
				throw new IllegalStateException("Spotify bridge write failed");
			}
			final BlockingQueue<String> queue = bridgeQueue;
			long deadline = System.currentTimeMillis() + timeoutMs;
			while (true) {
				long remain = deadline - System.currentTimeMillis();
				if (remain <= 0L) {
					killBridgeLocked();
					throw new IllegalStateException("Spotify bridge timed out");
				}
				String line = queue.poll(remain, TimeUnit.MILLISECONDS);
				if (line == null) {
					killBridgeLocked();
					throw new IllegalStateException("Spotify bridge timed out");
				}
				if ("__EOF__".equals(line)) {
					killBridgeLocked();
					throw new IllegalStateException("Spotify bridge closed");
				}
				int idx = line.indexOf('{');
				if (idx < 0) {
					continue;
				}
				try {
					JsonElement el = JsonParser.parseString(line.substring(idx));
					if (!el.isJsonObject()) {
						continue;
					}
					JsonObject o = el.getAsJsonObject();
					if (o.has("ready") && o.get("ready").getAsBoolean()) {
						continue; // bridge startup banner
					}
					return o;
				} catch (Throwable ignored) {
				}
			}
		}
	}

	// ------------------------------------------------------------------ album art (Deezer lookup)

	private static void requestArt(String trackTitle, String trackArtist) {
		final long token = ++artRequestToken;
		ART_EXEC.submit(() -> {
			try {
				if (token != artRequestToken) {
					return;
				}
				String coverUrl = lookupCover(trackTitle, trackArtist);
				if (coverUrl == null) {
					NovaClient.LOGGER.info("[Nova] Spotify art: no cover match for '{}' / '{}'", trackTitle, trackArtist);
					return;
				}
				if (token != artRequestToken) {
					return;
				}
				HttpRequest req = HttpRequest.newBuilder(URI.create(coverUrl))
					.timeout(Duration.ofSeconds(15))
					.header("User-Agent", USER_AGENT)
					.GET()
					.build();
				HttpResponse<byte[]> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
				if (resp.statusCode() != 200 || resp.body() == null || resp.body().length == 0) {
					NovaClient.LOGGER.info("[Nova] Spotify art: cover download HTTP {}", resp.statusCode());
					return;
				}
				if (token != artRequestToken) {
					return;
				}
				byte[] bytes = resp.body();
				boolean isPng = bytes.length > 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47;
				if (!isPng) {
					try (ByteArrayInputStream bin = new ByteArrayInputStream(bytes)) {
						BufferedImage bi = ImageIO.read(bin);
						if (bi == null) {
							NovaClient.LOGGER.info("[Nova] Spotify art: cover image could not be decoded ({} bytes)", bytes.length);
							return;
						}
						albumColor = dominantColor(bi);
						BufferedImage rounded = roundedArt(bi);
						ByteArrayOutputStream bos = new ByteArrayOutputStream();
						ImageIO.write(rounded, "png", bos);
						bytes = bos.toByteArray();
					}
				}
				final byte[] imageBytes = bytes;
				Minecraft mc = Minecraft.getInstance();
				if (mc == null) {
					return;
				}
				mc.execute(() -> {
					if (token != artRequestToken) {
						return;
					}
					try {
						NativeImage img = NativeImage.read(imageBytes);
						if (img == null) {
							return;
						}
						TextureManager tm = mc.getTextureManager();
						if (tm == null) {
							img.close();
							return;
						}
						artW = Math.max(1, img.getWidth());
						artH = Math.max(1, img.getHeight());
						DynamicTexture tex = new DynamicTexture(() -> "Nova Spotify Album Art", img);
						tm.register(ART_ID, tex);
						artReady = true;
						artVersion++;
					} catch (Throwable t) {
						artReady = false;
						NovaClient.LOGGER.warn("[Nova] Spotify art load failed: {}", t.toString());
					}
				});
			} catch (Throwable t) {
				NovaClient.LOGGER.warn("[Nova] Spotify art fetch failed: {}", t.toString());
			}
		});
	}

	/** Picks a vibrant, not-too-dark average colour from the album art for the Album colour lyric mode. */
	private static int dominantColor(BufferedImage img) {
		try {
			long sr = 0, sg = 0, sb = 0, wsum = 0;
			int w = img.getWidth(), h = img.getHeight();
			int step = Math.max(2, Math.min(w, h) / 40);
			for (int y = 0; y < h; y += step) {
				for (int x = 0; x < w; x += step) {
					int rgb = img.getRGB(x, y);
					int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
					int mx = Math.max(r, Math.max(g, b));
					int mn = Math.min(r, Math.min(g, b));
					int sat = mx - mn;
					int lum = (r * 30 + g * 59 + b * 11) / 100;
					if (lum < 30 || lum > 245) {
						continue;
					}
					long wgt = 12 + sat * 2;
					sr += (long) r * wgt; sg += (long) g * wgt; sb += (long) b * wgt; wsum += wgt;
				}
			}
			if (wsum < 100) {
				return 0x9B7DFF;
			}
			int r = (int) (sr / wsum), g = (int) (sg / wsum), b = (int) (sb / wsum);
			// lift very dark results a bit so the lyric text stays readable
			int mx = Math.max(r, Math.max(g, b));
			if (mx < 120) {
				float k = 120f / Math.max(1, mx);
				r = Math.min(255, Math.round(r * k));
				g = Math.min(255, Math.round(g * k));
				b = Math.min(255, Math.round(b * k));
			}
			return ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
		} catch (Throwable ignored) {
			return 0x9B7DFF;
		}
	}

	/** Rounds the cover corners with anti-aliasing and returns an ARGB image with transparent corners. */
	private static BufferedImage roundedArt(BufferedImage src) {
		int w = src.getWidth();
		int h = src.getHeight();
		double radius = Math.min(w, h) * 0.14;
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = out.createGraphics();
		try {
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g2.setClip(new RoundRectangle2D.Double(0.0, 0.0, w, h, radius * 2.0, radius * 2.0));
			g2.drawImage(src, 0, 0, null);
		} finally {
			g2.dispose();
		}
		return out;
	}

	private static String lookupCover(String trackTitle, String trackArtist) {
		try {
			String q = "track:\"" + sanitize(trackTitle) + "\" artist:\"" + sanitize(trackArtist) + "\"";
			String url = "https://api.deezer.com/search?q=" + URLEncoder.encode(q, StandardCharsets.UTF_8) + "&limit=1";
			HttpRequest req = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(10))
				.header("User-Agent", USER_AGENT)
				.header("Accept", "application/json")
				.GET()
				.build();
			HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
			if (resp.statusCode() != 200) {
				return null;
			}
			JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
			if (!root.has("data") || !root.get("data").isJsonArray()) {
				return null;
			}
			JsonArray data = root.getAsJsonArray("data");
			if (data.isEmpty() || !data.get(0).isJsonObject()) {
				return null;
			}
			JsonObject first = data.get(0).getAsJsonObject();
			if (!first.has("album") || !first.get("album").isJsonObject()) {
				return null;
			}
			JsonObject albumObj = first.getAsJsonObject("album");
			for (String key : new String[]{"cover_big", "cover_medium", "cover_xl", "cover"}) {
				if (albumObj.has(key) && albumObj.get(key).isJsonPrimitive()) {
					String u = albumObj.get(key).getAsString();
					if (u.startsWith("https://")) {
						return u;
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static String sanitize(String s) {
		if (s == null) {
			return "";
		}
		return s.replace("\"", " ").replace("\\", " ").trim();
	}

	private static String str(JsonObject o, String key) {
		try {
			if (o != null && o.has(key) && !o.get(key).isJsonNull()) {
				return o.get(key).getAsString();
			}
		} catch (Throwable ignored) {
		}
		return "";
	}

	private static long getLong(JsonObject o, String key) {
		try {
			if (o != null && o.has(key) && !o.get(key).isJsonNull()) {
				return o.get(key).getAsLong();
			}
		} catch (Throwable ignored) {
		}
		return 0L;
	}

	private static String shortError(Throwable t) {
		String m = t.getMessage();
		if (m == null || m.isBlank()) {
			m = t.getClass().getSimpleName();
		}
		return m.length() > 64 ? m.substring(0, 61) + "..." : m;
	}
}
