package dev.nova.launcher;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Opens the official Minecraft Launcher (packaged CEF app, window class MCLWindow) and presses
 * the big green PLAY button in the background — the user only has to click "Launch" in Nova
 * Launcher. Works without stealing focus: mouse messages are posted directly to the launcher's
 * Chromium render widget (they work even when the window is not the foreground window).
 *
 * The helper Win32 work is done by autoplay.ps1 (bundled in the jar), the button detection and
 * orchestration live here in Java.
 */
public final class McLauncherAuto {
	public interface StatusSink {
		void accept(String status, String kind);
	}

	public interface DoneSink {
		void accept(boolean ok, String message);
	}

	private static final Object LOCK = new Object();
	private static volatile boolean busy = false;

	private static final int PLAY_DESIGN_W = 226; // reference PLAY button bbox width (client px @1280x720)
	private static final int PLAY_DESIGN_H = 44;
	private static final double DROPDOWN_DX = -350.0 / PLAY_DESIGN_W;
	private static final double DROPDOWN_DY = 8.0 / PLAY_DESIGN_H;
	private static final double ITEM_DX = -346.0 / PLAY_DESIGN_W;
	private static final double ITEM_DY = 60.0 / PLAY_DESIGN_H;

	private McLauncherAuto() {
	}

	public static boolean isBusy() {
		return busy;
	}

	/** Launches the flow on a daemon thread. Callbacks are called from that thread. */
	public static void launch(String profileName, StatusSink status, DoneSink done) {
		synchronized (LOCK) {
			if (busy) {
				return;
			}
			busy = true;
		}
		Thread t = new Thread(() -> {
			boolean ok = false;
			String msg;
			try {
				String[] res = runFlow(profileName == null || profileName.isBlank() ? "fabric-loader-26.2" : profileName, status);
				ok = "ok".equals(res[0]);
				msg = res[1];
			} catch (Throwable t1) {
				msg = "Auto-Play failed: " + t1;
			} finally {
				synchronized (LOCK) {
					busy = false;
				}
			}
			try {
				if (done != null) {
					done.accept(ok, msg);
				}
			} catch (Throwable ignored) {
			}
		}, "Nova-Official-AutoPlay");
		t.setDaemon(true);
		t.start();
	}

	private static void status(StatusSink s, String text, String kind) {
		if (s != null) {
			try {
				s.accept(text, kind);
			} catch (Throwable ignored) {
			}
		}
	}

	private static String[] runFlow(String profileName, StatusSink status) throws Exception {
		status(status, "Opening the official Minecraft Launcher\u2026", "busy");
		long hwnd = findWindow();
		if (hwnd == 0) {
			// cold start: make our profile the most recently used one so the launcher preselects it
			LauncherTasks.touchProfileLastUsed(profileName);
			if (!LauncherTasks.openOfficialLauncher()) {
				return new String[]{"err", "Official Minecraft Launcher not found on this computer."};
			}
			long deadline = System.currentTimeMillis() + 45000;
			while (System.currentTimeMillis() < deadline) {
				Thread.sleep(600);
				hwnd = findWindow();
				if (hwnd != 0) {
					break;
				}
			}
		}
		if (hwnd == 0) {
			return new String[]{"err", "Official launcher window did not appear (is it updating or signed out?)."};
		}

		// wait until the CEF render widget exists
		String prep = "";
		long readyDeadline = System.currentTimeMillis() + 20000;
		while (System.currentTimeMillis() < readyDeadline) {
			prep = runPs("prepare", hwnd, 0, 0);
			if (prep.contains("PREPARE=ok")) {
				break;
			}
			if (prep.contains("PREPARE=none")) {
				hwnd = findWindow();
				if (hwnd == 0) {
					Thread.sleep(600);
					continue;
				}
			}
			Thread.sleep(600);
		}
		if (!prep.contains("PREPARE=ok")) {
			return new String[]{"err", "Official launcher window is not ready to click Play (still starting?)."};
		}
		Thread.sleep(1300);

		// 1) navigate to Java Edition > Play (top-left sidebar item + top tab)
		status(status, "Official launcher ready \u2014 opening Java Edition \u25b8 Play\u2026", "busy");
		click(hwnd, 88, 158);
		Thread.sleep(650);
		click(hwnd, 223, 60);
		Thread.sleep(1300);

		Shot shot = null;
		int[] btn = null;
		long deadline = System.currentTimeMillis() + 25000;
		int tries = 0;
		while (System.currentTimeMillis() < deadline) {
			shot = shot(hwnd);
			if (shot != null) {
				btn = findPlayButton(shot.image);
			}
			if (btn != null) {
				break;
			}
			tries++;
			if (tries % 4 == 0) {
				click(hwnd, 88, 158);
				Thread.sleep(500);
				click(hwnd, 223, 60);
				Thread.sleep(1000);
			} else {
				Thread.sleep(700);
			}
		}
		if (btn == null || shot == null) {
			return new String[]{"err", "Play button not found in the official launcher \u2014 open it once and press Play manually."};
		}
		int[] play = shot.toClient(btn);

		// 2) profile dropdown -> first entry (most recently used = the profile prepared for launch)
		status(status, "Selecting profile '" + profileName + "'\u2026", "busy");
		click(hwnd, play[0] + (int) Math.round(DROPDOWN_DX * btn[2]), play[1] + (int) Math.round(DROPDOWN_DY * btn[3]));
		Thread.sleep(800);
		click(hwnd, play[0] + (int) Math.round(ITEM_DX * btn[2]), play[1] + (int) Math.round(ITEM_DY * btn[3]));
		Thread.sleep(900);
		Shot s2 = shot(hwnd);
		int[] b2 = s2 == null ? null : findPlayButton(s2.image);
		if (b2 != null) {
			shot = s2;
			play = s2.toClient(b2);
		}

		// 3) press Play and wait for the game process
		Set<Long> before = javaPids();
		status(status, "Pressing Play on '" + profileName + "'\u2026", "busy");
		click(hwnd, play[0], play[1]);
		long t0 = System.currentTimeMillis();
		boolean clickedAgain = false;
		long gameWait = System.currentTimeMillis() + 70000;
		while (System.currentTimeMillis() < gameWait) {
			Thread.sleep(700);
			if (newJavaProcess(before)) {
				return new String[]{"ok", "Minecraft is starting \u2014 official launcher pressed Play on '" + profileName + "'."};
			}
			if (!clickedAgain && System.currentTimeMillis() - t0 >= 9000) {
				clickedAgain = true;
				Shot s3 = shot(hwnd);
				int[] b3 = s3 == null ? null : findPlayButton(s3.image);
				if (b3 != null) {
					int[] p3 = s3.toClient(b3);
					click(hwnd, p3[0], p3[1]);
				}
			}
		}
		return new String[]{"err", "Pressed Play, but Minecraft did not start \u2014 check the official launcher."};
	}

	// ------------------------------------------------------------------ window helpers (autoplay.ps1)

	private static Path scriptFile() throws Exception {
		Path dir = Path.of(System.getProperty("java.io.tmpdir"), "nova-launcher");
		Files.createDirectories(dir);
		Path f = dir.resolve("autoplay.ps1");
		try (InputStream in = McLauncherAuto.class.getResourceAsStream("/autoplay.ps1")) {
			if (in == null) {
				throw new IllegalStateException("autoplay.ps1 resource missing");
			}
			byte[] bytes = in.readAllBytes();
			if (!Files.exists(f) || Files.size(f) != bytes.length) {
				Files.write(f, bytes);
			}
		}
		return f;
	}

	private static String runPs(String action, long hwnd, int x, int y) throws Exception {
		return runPs(action, hwnd, x, y, null);
	}

	private static String runPs(String action, long hwnd, int x, int y, String outFile) throws Exception {
		Path script = scriptFile();
		List<String> cmd = new ArrayList<>();
		cmd.add("powershell.exe");
		cmd.add("-NoProfile");
		cmd.add("-ExecutionPolicy");
		cmd.add("Bypass");
		cmd.add("-File");
		cmd.add(script.toString());
		cmd.add("-Action");
		cmd.add(action);
		cmd.add("-Hwnd");
		cmd.add(String.valueOf(hwnd));
		if ("click".equals(action)) {
			cmd.add("-X");
			cmd.add(String.valueOf(x));
			cmd.add("-Y");
			cmd.add(String.valueOf(y));
		}
		if ("shot".equals(action) && outFile != null) {
			cmd.add("-Out");
			cmd.add(outFile);
		}
		ProcessBuilder pb = new ProcessBuilder(cmd);
		pb.redirectErrorStream(true);
		Process p = pb.start();
		StringBuilder sb = new StringBuilder();
		try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = br.readLine()) != null) {
				if (!line.isBlank()) {
					sb.append(line.trim()).append('\n');
				}
			}
		}
		if (!p.waitFor(20, TimeUnit.SECONDS)) {
			p.destroyForcibly();
		}
		return sb.toString();
	}

	private static long findWindow() {
		try {
			String out = runPs("find", 0, 0, 0, null);
			for (String line : out.split("\\R")) {
				if (line.startsWith("HWND=")) {
					try {
						return Long.parseLong(line.substring(5).trim());
					} catch (Throwable ignored) {
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return 0;
	}

	private static boolean click(long hwnd, int x, int y) {
		try {
			String out = runPs("click", hwnd, x, y, null);
			return out.contains("CLICK=ok");
		} catch (Throwable t) {
			return false;
		}
	}

	private static final class Shot {
		final BufferedImage image;
		final int offX;
		final int offY;

		Shot(BufferedImage image, int offX, int offY) {
			this.image = image;
			this.offX = offX;
			this.offY = offY;
		}

		int[] toClient(int[] box) {
			return new int[]{box[0] - offX, box[1] - offY, box[2], box[3]};
		}
	}

	private static Shot shot(long hwnd) {
		try {
			Path tmp = Files.createTempFile("nova-mcl-shot", ".png");
			try {
				String out = runPs("shot", hwnd, 0, 0, tmp.toString());
				if (!out.contains("SHOT=ok") || !Files.isRegularFile(tmp)) {
					return null;
				}
				int offX = 0;
				int offY = 0;
				for (String line : out.split("\\R")) {
					int i = line.indexOf("OFFSET=");
					if (i >= 0) {
						String v = line.substring(i + 7).split(" ")[0];
						String[] parts = v.split(",");
						if (parts.length == 2) {
							offX = Integer.parseInt(parts[0].trim());
							offY = Integer.parseInt(parts[1].trim());
						}
					}
				}
				BufferedImage img = ImageIO.read(tmp.toFile());
				if (img == null) {
					return null;
				}
				return new Shot(img, offX, offY);
			} finally {
				try {
					Files.deleteIfExists(tmp);
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable t) {
			return null;
		}
	}

	// ------------------------------------------------------------------ green PLAY button detection

	/**
	 * Finds the big green PLAY button of the Play tab: the largest connected region of Minecraft
	 * button green (#72EF4E) in the lower part of the window. Returns {centerX, centerY, width, height}
	 * in screenshot coordinates, or null.
	 */
	static int[] findPlayButton(BufferedImage img) {
		int w = img.getWidth();
		int h = img.getHeight();
		if (w < 400 || h < 300) {
			return null;
		}
		int yStart = (int) (h * 0.55);
		boolean[] mask = new boolean[w * h];
		int[] pixels = img.getRGB(0, 0, w, h, null, 0, w);
		for (int y = yStart; y < h; y++) {
			int row = y * w;
			for (int x = 0; x < w; x++) {
				int rgb = pixels[row + x];
				int r = (rgb >> 16) & 0xFF;
				int g = (rgb >> 8) & 0xFF;
				int b = rgb & 0xFF;
				// classic Minecraft green (#3C8526, current launcher UI) or the brighter green
				// (#72EF4E) used by older launcher builds
				boolean classicGreen = Math.abs(r - 60) <= 22 && Math.abs(g - 133) <= 26 && Math.abs(b - 38) <= 24;
				boolean brightGreen = Math.abs(r - 114) <= 20 && Math.abs(g - 239) <= 20 && Math.abs(b - 78) <= 30;
				if (classicGreen || brightGreen) {
					mask[row + x] = true;
				}
			}
		}
		boolean[] seen = new boolean[w * h];
		int[] stack = new int[w * h];
		int[] best = null; // {area, minX, minY, maxX, maxY}
		for (int y = yStart; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int idx = y * w + x;
				if (!mask[idx] || seen[idx]) {
					continue;
				}
				int sp = 0;
				stack[sp++] = idx;
				seen[idx] = true;
				int area = 0;
				int minX = x, maxX = x, minY = y, maxY = y;
				while (sp > 0) {
					int cur = stack[--sp];
					int cy = cur / w;
					int cx = cur - cy * w;
					area++;
					if (cx < minX) minX = cx;
					if (cx > maxX) maxX = cx;
					if (cy < minY) minY = cy;
					if (cy > maxY) maxY = cy;
					if (cx > 0) {
						int n = cur - 1;
						if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n; }
					}
					if (cx < w - 1) {
						int n = cur + 1;
						if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n; }
					}
					if (cy > yStart) {
						int n = cur - w;
						if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n; }
					}
					if (cy < h - 1) {
						int n = cur + w;
						if (mask[n] && !seen[n]) { seen[n] = true; stack[sp++] = n; }
					}
				}
				int bw = maxX - minX + 1;
				int bh = maxY - minY + 1;
				// the PLAY button is a wide, fairly flat pill; filter out tiny icons and thin borders
				if (area < 1500 || bw < 120 || bw > 520 || bh < 24 || bh > 120) {
					continue;
				}
				if (bw < bh * 2) {
					continue;
				}
				if (best == null || area > best[0]) {
					best = new int[]{area, minX, minY, maxX, maxY};
				}
			}
		}
		if (best == null) {
			return null;
		}
		int cx = (best[1] + best[3]) / 2;
		int cy = (best[2] + best[4]) / 2;
		return new int[]{cx, cy, best[3] - best[1] + 1, best[4] - best[2] + 1};
	}

	// ------------------------------------------------------------------ game process detection

	private static Set<Long> javaPids() {
		Set<Long> out = new HashSet<>();
		try {
			ProcessHandle.allProcesses().forEach(ph -> {
				try {
					long pid = ph.pid();
					if (pid == ProcessHandle.current().pid()) {
						return;
					}
					String cmd = ph.info().command().orElse("").toLowerCase(Locale.ROOT);
					if (cmd.endsWith("javaw.exe") || cmd.endsWith("java.exe") || cmd.endsWith("/java") || cmd.endsWith("/javaw")) {
						out.add(pid);
					}
				} catch (Throwable ignored) {
				}
			});
		} catch (Throwable ignored) {
		}
		return out;
	}

	private static boolean newJavaProcess(Set<Long> before) {
		Set<Long> now = javaPids();
		for (long pid : now) {
			if (!before.contains(pid)) {
				return true;
			}
		}
		return false;
	}

	/** Test hook: -Dnova.test.autoplay=true runs the flow once and prints the result. */
	public static void testMain() {
		String prof = System.getProperty("nova.test.autoplay.profile", "fabric-loader-26.2");
		long t0 = System.currentTimeMillis();
		final Object monitor = new Object();
		final boolean[] done = {false};
		final boolean[] ok = {false};
		final String[] msg = {""};
		launch(prof, (s, kind) -> System.out.println("AUTOPLAY [" + kind + "] " + s),
			(success, message) -> {
				synchronized (monitor) {
					ok[0] = success;
					msg[0] = message;
					done[0] = true;
					monitor.notifyAll();
				}
			});
		synchronized (monitor) {
			long deadline = System.currentTimeMillis() + 180000;
			while (!done[0] && System.currentTimeMillis() < deadline) {
				try {
					monitor.wait(500);
				} catch (InterruptedException ignored) {
				}
			}
		}
		System.out.println("AUTOPLAY_RESULT ok=" + ok[0] + " elapsedMs=" + (System.currentTimeMillis() - t0) + " msg=" + msg[0]);
	}
}
