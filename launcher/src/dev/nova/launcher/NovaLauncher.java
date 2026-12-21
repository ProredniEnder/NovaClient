package dev.nova.launcher;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Nova Launcher — namizna aplikacija (Java Swing, lastno risan GUI) v stilu Prestige/Kuro
 * launcherja: z enim klikom zažene Minecraft (dev runClient) ali odpre uradni launcher
 * s profilom fabric-loader-26.2, upravlja performance mode in prikazuje poti/status.
 */
public final class NovaLauncher extends JFrame {
	private static final int W = 1180;
	private static final int H = 744;

	private static final Color BG = new Color(0x07, 0x0A, 0x12);
	private static final Color BG_TOP = new Color(0x0C, 0x10, 0x20);
	private static final Color PANEL = new Color(0x0F, 0x13, 0x24);
	private static final Color PANEL_ALT = new Color(0x17, 0x1C, 0x33);
	private static final Color ACCENT = new Color(0x71, 0x61, 0xF5);
	private static final Color ACCENT_L = new Color(0xA3, 0x95, 0xFF);
	private static final Color ACCENT_D = new Color(0x53, 0x44, 0xD8);
	private static final Color TEXT = new Color(0xF4, 0xF6, 0xFF);
	private static final Color MUTED = new Color(0x8D, 0x94, 0xB0);
	private static final Color MUTED_2 = new Color(0xB6, 0xBD, 0xD8);
	private static final Color SUCCESS = new Color(0x3D, 0xDC, 0x97);
	private static final Color DANGER = new Color(0xFF, 0x5C, 0x7A);
	private static final Color WARN = new Color(0xFF, 0xB4, 0x54);

	private static final Font F_MED;
	private static final Font F_SEMI;
	private static final Font F_BOLD;
	private static final Font F_SERIF_I;
	private static final Font F_SERIF_BI;

	static {
		F_MED = loadFont("/fonts/Nunito-Medium.ttf", "SansSerif");
		F_SEMI = loadFont("/fonts/Nunito-SemiBold.ttf", "SansSerif");
		F_BOLD = loadFont("/fonts/Nunito-ExtraBold.ttf", "SansSerif");
		F_SERIF_I = loadFont("/fonts/CrimsonText-Italic.ttf", "Serif");
		F_SERIF_BI = loadFont("/fonts/CrimsonText-BoldItalic.ttf", "Serif");
	}

	private static Font loadFont(String res, String fallback) {
		try (InputStream in = NovaLauncher.class.getResourceAsStream(res)) {
			if (in != null) {
				return Font.createFont(Font.TRUETYPE_FONT, in);
			}
		} catch (Throwable ignored) {
		}
		return new Font(fallback, Font.PLAIN, 12);
	}

	private static Font f(Font base, float size) {
		return base.deriveFont(size);
	}

	// ------------------------------------------------------------------ stanje

	private record Hot(int x, int y, int w, int h, Runnable action, Runnable hoverTick) {
		boolean has(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	private record Feature(String title, String desc) {
	}

	private static final List<Feature> CLIENT_FEATURES = List.of(
		new Feature("33 modules", "BaseHunter, ESP, Auras, ClickGUI & more"),
		new Feature("8 visual themes", "Day + night skyboxes, home & loading"),
		new Feature("Smooth ClickGUI", "10 palettes, list / grid view"),
		new Feature("HUD Editor", "7 elements + adjustable UI scale"),
		new Feature("Modrinth installer", "9 curated performance mods"),
		new Feature("Profiles & keybinds", "auto-save, per-profile configs"));

	private static final List<Feature> PERF_FEATURES = List.of(
		new Feature("Sodium", "modern rendering engine — huge FPS boost"),
		new Feature("Lithium", "faster ticks, physics and AI"),
		new Feature("FerriteCore", "lower RAM usage, fewer GC pauses"),
		new Feature("ImmediatelyFast", "faster HUD, UI and entity rendering"),
		new Feature("EntityCulling", "skips invisible entities behind walls"),
		new Feature("MoreCulling + Krypton", "extra culling and faster networking"));

	private final BufferedImage hero;
	private final BufferedImage appIcon;
	private final Canvas canvas;
	private final Properties prefs;

	private int tab = 0; // 0 Home, 1 Mods, 2 Settings
	private int cardTab = 0; // 0 Client, 1 Performance
	private List<LauncherTasks.ModStatus> modStatuses = new ArrayList<>();
	private String kangetsuFile = null;
	private long modsLoadedAt = 0L;

	// animacije
	private final Map<String, Double> avals = new HashMap<>();
	private double dt = 1.0 / 60.0;
	private long lastNs = 0L;
	private double clock = 0.0;

	// mouse
	private double mx = -1;
	private double my = -1;
	private boolean dragging = false;
	private int dragOffX;
	private int dragOffY;
	private final List<Hot> hots = new ArrayList<>();

	// task / status
	private volatile boolean busy = false;
	private volatile String task = "";
	private volatile String status = "Ready — choose how to launch Minecraft.";
	private volatile String statusKind = "idle"; // idle | busy | ok | err
	private volatile String detail = "";
	private volatile boolean gameRunning = false;
	private boolean minimizedByUs = false;

	// nastavitve launcherja
	private boolean prefAutoInstall = true;
	private boolean prefAutoUpdate = true;
	private boolean prefMinimize = true;
	private boolean prefShowLog = true;
	private boolean prefAutoPlay = true;
	private volatile boolean pendingAutoPlay = false;
	private List<LauncherTasks.GameVersion> versions = new ArrayList<>();
	private int versionIndex = 0;

	public NovaLauncher() {
		super("Nova Launcher");
		setUndecorated(true);
		setSize(W, H);
		setLocationRelativeTo(null);
		setResizable(false);
		setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

		hero = loadImage("/assets/hero.png");
		appIcon = loadImage("/assets/icon.png");
		if (appIcon != null) {
			setIconImage(appIcon);
		}
		prefs = LauncherTasks.loadPrefs();
		prefAutoInstall = !"false".equalsIgnoreCase(prefs.getProperty("autoInstall", "true"));
		prefAutoUpdate = !"false".equalsIgnoreCase(prefs.getProperty("autoUpdate", "true"));
		prefMinimize = !"false".equalsIgnoreCase(prefs.getProperty("minimizeOnLaunch", "true"));
		prefShowLog = !"false".equalsIgnoreCase(prefs.getProperty("showLog", "true"));
		prefAutoPlay = !"false".equalsIgnoreCase(prefs.getProperty("autoPlay", "true"));
		reloadVersions(prefs.getProperty("selectedVersion", ""));
		reloadMods();

		canvas = new Canvas();
		setContentPane(canvas);
		canvas.addMouseListener(new MouseAdapter() {
			@Override
			public void mousePressed(MouseEvent e) {
				onPress(e);
			}

			@Override
			public void mouseReleased(MouseEvent e) {
				dragging = false;
			}
		});
		canvas.addMouseMotionListener(new MouseAdapter() {
			@Override
			public void mouseMoved(MouseEvent e) {
				mx = e.getX();
				my = e.getY();
				updateCursor();
				canvas.repaint();
			}

			@Override
			public void mouseDragged(MouseEvent e) {
				if (dragging) {
					setLocation(e.getXOnScreen() - dragOffX, e.getYOnScreen() - dragOffY);
				}
				mx = e.getX();
				my = e.getY();
				canvas.repaint();
			}
		});
		canvas.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseExited(MouseEvent e) {
				mx = -1;
				my = -1;
				canvas.repaint();
			}
		});
		addWindowListener(new WindowAdapter() {
			@Override
			public void windowOpened(WindowEvent e) {
				lastNs = System.nanoTime();
				new Timer(16, ev -> {
					long now = System.nanoTime();
					dt = Math.max(0.001, Math.min(0.05, (now - lastNs) / 1_000_000_000.0));
					lastNs = now;
					clock += dt;
					if (busy || !hots.isEmpty()) {
						canvas.repaint();
					}
				}).start();
				// First run on a friend's PC: install Fabric 26.2 + performance mods automatically.
				if (prefAutoInstall && !busy && !Boolean.getBoolean("nova.noAutosetup") && LauncherSetup.needsSetup()) {
					startSetup(false, false);
				} else if (prefAutoUpdate && !Boolean.getBoolean("nova.noAutoupdate")) {
					checkForUpdates(false);
				}
			}
		});
	}

	private static BufferedImage loadImage(String res) {
		try (InputStream in = NovaLauncher.class.getResourceAsStream(res)) {
			if (in != null) {
				return ImageIO.read(in);
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	private void reloadMods() {
		modStatuses = LauncherTasks.modStatuses();
		kangetsuFile = LauncherTasks.scanInstalledModIds().get(LauncherSetup.KANGETSU_ID);
		modsLoadedAt = System.currentTimeMillis();
	}

	private void savePrefs() {
		prefs.setProperty("autoInstall", String.valueOf(prefAutoInstall));
		prefs.setProperty("autoUpdate", String.valueOf(prefAutoUpdate));
		prefs.setProperty("minimizeOnLaunch", String.valueOf(prefMinimize));
		prefs.setProperty("showLog", String.valueOf(prefShowLog));
		prefs.setProperty("autoPlay", String.valueOf(prefAutoPlay));
		if (!versions.isEmpty()) {
			prefs.setProperty("selectedVersion", versions.get(Math.max(0, Math.min(versions.size() - 1, versionIndex))).id());
		}
		LauncherTasks.savePrefs(prefs);
	}

	private void reloadVersions(String wantedId) {
		versions = LauncherTasks.listGameVersions();
		versionIndex = 0;
		boolean found = false;
		for (int i = 0; i < versions.size(); i++) {
			if (versions.get(i).id().equalsIgnoreCase(wantedId)) {
				versionIndex = i;
				found = true;
				break;
			}
		}
		if (!found) {
			for (int i = 0; i < versions.size(); i++) {
				if (("p:" + LauncherTasks.NOVA_PROFILE_KEY).equalsIgnoreCase(versions.get(i).id())) {
					versionIndex = i;
					break;
				}
			}
		}
	}

	private LauncherTasks.GameVersion selectedVersion() {
		if (versions.isEmpty()) {
			return null;
		}
		versionIndex = Math.max(0, Math.min(versions.size() - 1, versionIndex));
		return versions.get(versionIndex);
	}

	private void cycleVersion(int dir) {
		if (versions.isEmpty()) {
			return;
		}
		versionIndex = Math.floorMod(versionIndex + dir, versions.size());
		LauncherTasks.GameVersion v = selectedVersion();
		savePrefs();
		statusKind = "idle";
		status = "Selected: " + v.label() + " (" + v.detail() + ").";
		detail = "";
		canvas.repaint();
	}

	// ------------------------------------------------------------------ barvni pomočniki

	private static Color al(Color c, int a) {
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
	}

	private static Color mix(Color a, Color b, double t) {
		double f = Math.max(0.0, Math.min(1.0, t));
		return new Color(
			(int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * f),
			(int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * f),
			(int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * f),
			(int) Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * f));
	}

	private double hv(String key, boolean hover, double speed) {
		double cur = avals.getOrDefault(key, 0.0);
		double next = cur + ((hover ? 1.0 : 0.0) - cur) * (1.0 - Math.exp(-speed * dt));
		if (Math.abs(next - (hover ? 1.0 : 0.0)) < 0.003) {
			next = hover ? 1.0 : 0.0;
		}
		avals.put(key, next);
		return next;
	}

	// ------------------------------------------------------------------ risalni pomočniki

	private static void rr(Graphics2D g, double x, double y, double w, double h, double r, Color c) {
		if (w <= 0 || h <= 0) {
			return;
		}
		g.setColor(c);
		double rad = Math.min(r, Math.min(w, h) / 2.0);
		g.fill(new RoundRectangle2D.Double(x, y, w, h, rad * 2, rad * 2));
	}

	private static void rrBox(Graphics2D g, double x, double y, double w, double h, double r, Color fill, Color border) {
		rr(g, x, y, w, h, r, fill);
		if (border != null && border.getAlpha() > 0) {
			g.setColor(border);
			g.setStroke(new BasicStroke(1f));
			double rad = Math.min(r, Math.min(w, h) / 2.0);
			g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, (rad - 0.5) * 2, (rad - 0.5) * 2));
		}
	}

	private static double tw(Graphics2D g, String s, Font fnt) {
		return g.getFontMetrics(fnt).stringWidth(s);
	}

	private static void text(Graphics2D g, String s, Font fnt, Color c, double x, double baseline) {
		g.setFont(fnt);
		g.setColor(c);
		g.drawString(s, (float) x, (float) baseline);
	}

	private static void textRight(Graphics2D g, String s, Font fnt, Color c, double rightX, double baseline) {
		text(g, s, fnt, c, rightX - tw(g, s, fnt), baseline);
	}

	private static void textCenter(Graphics2D g, String s, Font fnt, Color c, double cx, double baseline) {
		text(g, s, fnt, c, cx - tw(g, s, fnt) / 2.0, baseline);
	}

	private static void textTop(Graphics2D g, String s, Font fnt, Color c, double x, double top) {
		FontMetrics fm = g.getFontMetrics(fnt);
		text(g, s, fnt, c, x, top + fm.getAscent());
	}

	private static String trimToWidth(Graphics2D g, String s, Font fnt, double maxW) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		FontMetrics fm = g.getFontMetrics(fnt);
		if (fm.stringWidth(s) <= maxW) {
			return s;
		}
		String ell = "…";
		int ew = fm.stringWidth(ell);
		if (ew > maxW) {
			return "";
		}
		int end = s.length();
		while (end > 0 && fm.stringWidth(s.substring(0, end)) + ew > maxW) {
			end--;
		}
		return s.substring(0, end) + ell;
	}

	private static List<String> wrap(Graphics2D g, String s, Font fnt, double maxW) {
		List<String> lines = new ArrayList<>();
		FontMetrics fm = g.getFontMetrics(fnt);
		StringBuilder cur = new StringBuilder();
		for (String word : s.split(" ")) {
			String cand = cur.length() == 0 ? word : cur + " " + word;
			if (fm.stringWidth(cand) > maxW && cur.length() > 0) {
				lines.add(cur.toString());
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(cand);
			}
		}
		if (cur.length() > 0) {
			lines.add(cur.toString());
		}
		return lines;
	}

	private void hot(int x, int y, int w, int h, Runnable action) {
		hots.add(new Hot(x, y, w, h, action, null));
	}

	private boolean inside(double px, double py, double x, double y, double w, double h) {
		return px >= x && py >= y && px < x + w && py < y + h;
	}

	private void drawCheck(Graphics2D g, double cx, double cy, double size, Color c) {
		g.setColor(c);
		g.setStroke(new BasicStroke((float) Math.max(1.6, size * 0.15), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Path2D p = new Path2D.Double();
		p.moveTo(cx - size * 0.36, cy + size * 0.02);
		p.lineTo(cx - size * 0.08, cy + size * 0.30);
		p.lineTo(cx + size * 0.40, cy - size * 0.30);
		g.draw(p);
	}

	private void drawSpinner(Graphics2D g, double cx, double cy, double r, Color color) {
		g.setColor(al(color, 50));
		g.setStroke(new BasicStroke((float) Math.max(2.0, r * 0.32), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
		g.setColor(color);
		double a0 = Math.toRadians((clock * 360.0) % 360.0);
		g.draw(new java.awt.geom.Arc2D.Double(cx - r, cy - r, r * 2, r * 2, -Math.toDegrees(a0), 100, java.awt.geom.Arc2D.OPEN));
	}

	// ------------------------------------------------------------------ vstopna točka

	public static void main(String[] args) {
		String shotDir = System.getProperty("nova.shot.dir");
		if (shotDir != null) {
			runShots(shotDir);
			return;
		}
		if (System.getProperty("nova.test.autoplay") != null) {
			McLauncherAuto.testMain();
			System.exit(0);
			return;
		}
		if (System.getProperty("nova.test.install") != null) {
			NovaLauncher l = new NovaLauncher();
			l.updateMods();
			long t0 = System.currentTimeMillis();
			while (l.busy && System.currentTimeMillis() - t0 < 180000) {
				try {
					Thread.sleep(250);
				} catch (InterruptedException ignored) {
				}
			}
			System.out.println("LAUNCHER_TEST busy=" + l.busy + " kind=" + l.statusKind + " status=" + l.status + " mods=" + l.modStatuses.size());
			System.exit(0);
			return;
		}
		if (System.getProperty("nova.test.update") != null) {
			LauncherUpdater.selfTest();
			System.exit(0);
			return;
		}
		String setupShot = System.getProperty("nova.setup.shot");
		if (setupShot != null) {
			SetupWizard.renderShot(setupShot);
			return;
		}
		boolean forceSetup = Boolean.getBoolean("nova.setup");
		if (args != null) {
			for (String a : args) {
				if ("--setup".equalsIgnoreCase(a) || "-setup".equalsIgnoreCase(a)) {
					forceSetup = true;
				}
			}
		}
		if (!Boolean.getBoolean("nova.noAutoupdate") && LauncherUpdater.applyPendingLauncherUpdate(forceSetup)) {
			System.exit(0);
			return;
		}
		Properties prefs = LauncherTasks.loadPrefs();
		boolean setupDone = "true".equalsIgnoreCase(prefs.getProperty("setupDone", "false"));
		if (forceSetup || !setupDone) {
			SetupWizard.open(true);
			return;
		}
		launchMainWindow();
	}

	public static void launchMainWindow() {
		SwingUtilities.invokeLater(() -> {
			try {
				new NovaLauncher().setVisible(true);
			} catch (Throwable t) {
				t.printStackTrace();
			}
		});
	}

	/** Diagnostični način: izriše vse zavihke v PNG brez prikaza okna (-Dnova.shot.dir=...). */
	private static void runShots(String dir) {
		try {
			Path out = java.nio.file.Paths.get(dir);
			Files.createDirectories(out);
			NovaLauncher l = new NovaLauncher();
			l.tab = 0;
			l.cardTab = 0;
			l.mx = 134;
			l.my = 408; // hover na gumbu Launch
			for (int i = 0; i < 16; i++) {
				l.renderOffscreen();
			}
			ImageIO.write(l.renderOffscreen(), "png", out.resolve("launcher_home.png").toFile());
			l.cardTab = 1;
			l.mx = -1;
			l.my = -1;
			for (int i = 0; i < 16; i++) {
				l.renderOffscreen();
			}
			ImageIO.write(l.renderOffscreen(), "png", out.resolve("launcher_home_perf.png").toFile());
			l.tab = 1;
			for (int i = 0; i < 4; i++) {
				l.renderOffscreen();
			}
			ImageIO.write(l.renderOffscreen(), "png", out.resolve("launcher_mods.png").toFile());
			l.tab = 2;
			for (int i = 0; i < 4; i++) {
				l.renderOffscreen();
			}
			ImageIO.write(l.renderOffscreen(), "png", out.resolve("launcher_settings.png").toFile());
		} catch (Throwable t) {
			t.printStackTrace();
		}
		System.exit(0);
	}

	/** Izrise celotno okno launcherja v sliko (brez prikaza na zaslonu). */
	public BufferedImage renderOffscreen() {
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		try {
			applyHints(g);
			hots.clear();
			renderUi(g);
		} finally {
			g.dispose();
		}
		return img;
	}

	private static void applyHints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
	}

	// ------------------------------------------------------------------ platno

	private final class Canvas extends JPanel {
		private BufferedImage buffer;

		Canvas() {
			setPreferredSize(new java.awt.Dimension(W, H));
			setBackground(BG);
			setDoubleBuffered(true);
		}

		@Override
		protected void paintComponent(Graphics gr) {
			super.paintComponent(gr);
			Graphics2D out = (Graphics2D) gr.create();
			try {
				// HiDPI: izrisi UI v medpomnilnik v fizicnih pikah (npr. 1.25x / 1.5x), da so pisave in oblike ostri
				double sc = 1.0;
				try {
					if (getGraphicsConfiguration() != null) {
						sc = getGraphicsConfiguration().getDefaultTransform().getScaleX();
					}
				} catch (Throwable ignored) {
				}
				sc = Math.max(1.0, Math.min(3.0, sc));
				int cw = Math.max(1, getWidth());
				int ch = Math.max(1, getHeight());
				int bw = (int) Math.round(cw * sc);
				int bh = (int) Math.round(ch * sc);
				if (buffer == null || buffer.getWidth() != bw || buffer.getHeight() != bh) {
					buffer = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB);
				}
				Graphics2D g = buffer.createGraphics();
				try {
					applyHints(g);
					g.scale(buffer.getWidth() / (double) W, buffer.getHeight() / (double) H);
					hots.clear();
					renderUi(g);
				} finally {
					g.dispose();
				}
				out.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				out.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
				out.drawImage(buffer, 0, 0, cw, ch, null);
			} catch (Throwable t) {
				// ce risanje odpove, zapisi stack trace in narisi vsaj sporočilo
				try {
					java.io.StringWriter sw = new java.io.StringWriter();
					t.printStackTrace(new java.io.PrintWriter(sw));
					Files.writeString(LauncherTasks.launcherDir().resolve("launcher-error.log"), sw.toString());
				} catch (Throwable ignored) {
				}
				out.setColor(Color.RED);
				out.drawString("UI error: " + t, 20, 20);
			} finally {
				out.dispose();
			}
		}
	}

	private void renderUi(Graphics2D g) {
		// ozadje
		g.setPaint(new GradientPaint(0, 0, BG_TOP, 0, H, BG));
		g.fillRect(0, 0, W, H);
		// nezna vijolicna sijaja v ozadju
		g.setPaint(new RadialGradientPaint(new Point2D.Double(120, -40), 520f, new float[]{0f, 1f},
			new Color[]{al(ACCENT, 46), al(ACCENT, 0)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.fillRect(0, 0, W, 520);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(W - 80, H + 60), 460f, new float[]{0f, 1f},
			new Color[]{new Color(76, 141, 255, 26), new Color(76, 141, 255, 0)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.fillRect(0, 300, W, H - 300);
		// obroba okna
		g.setColor(new Color(255, 255, 255, 26));
		g.drawRect(0, 0, W - 1, H - 1);

		drawTitleBar(g);
		switch (tab) {
			case 0 -> drawHome(g);
			case 1 -> drawMods(g);
			default -> drawSettings(g);
		}
		drawStatusBar(g);
	}

	// ------------------------------------------------------------------ title bar

	private void drawTitleBar(Graphics2D g) {
		// Nova app icon (new nova-star emblem) + tabs
		if (appIcon != null) {
			java.awt.Shape oldClip = g.getClip();
			java.awt.geom.RoundRectangle2D clip = new java.awt.geom.RoundRectangle2D.Double(20, 11, 22, 22, 7, 7);
			g.setClip(clip);
			g.drawImage(appIcon, 20, 11, 22, 22, null);
			g.setClip(oldClip);
		}
		String[] names = {"Home", "Mods", "Settings"};
		double x = 51;
		Font tf = f(F_SEMI, 12.5f);
		for (int i = 0; i < names.length; i++) {
			final int idx = i;
			double w = tw(g, names[i], tf) + 28;
			boolean active = tab == i;
			boolean hov = inside(mx, my, x, 9, w, 26);
			double v = hv("tab:" + i, hov, 18);
			if (active) {
				rrBox(g, x, 9, w, 26, 9, mix(al(ACCENT, 70), PANEL_ALT, 0.35), al(ACCENT_L, 150));
			} else if (v > 0.01) {
				rr(g, x, 9, w, 26, 9, al(Color.WHITE, (int) (14 * v)));
			}
			textCenter(g, names[i], tf, active ? TEXT : mix(MUTED, TEXT, 0.75 * v), x + w / 2.0, 26.5);
			hot((int) x, 9, (int) w, 26, () -> {
				if (tab != idx) {
					tab = idx;
					canvas.repaint();
				}
				if (idx == 1) {
					reloadMods();
				}
			});
			x += w + 4;
		}

		// verzijski chip + okenski gumbi
		textRight(g, "Nova Client  v0.1.0-alpha", f(F_SEMI, 10.5f), al(MUTED, 210), W - 84, 26);
		// minimize
		boolean hovMin = inside(mx, my, W - 70, 9, 30, 26);
		if (hovMin) {
			rr(g, W - 70, 9, 30, 26, 8, al(Color.WHITE, 16));
		}
		g.setColor(hovMin ? TEXT : MUTED);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new java.awt.geom.Line2D.Double(W - 61, 22, W - 49, 22));
		hot(W - 70, 9, 30, 26, () -> setExtendedState(getExtendedState() | JFrame.ICONIFIED));
		// close
		boolean hovClose = inside(mx, my, W - 38, 9, 30, 26);
		if (hovClose) {
			rr(g, W - 38, 9, 30, 26, 8, al(DANGER, 60));
		}
		g.setColor(hovClose ? TEXT : MUTED);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new java.awt.geom.Line2D.Double(W - 29, 18, W - 19, 28));
		g.draw(new java.awt.geom.Line2D.Double(W - 19, 18, W - 29, 28));
		hot(W - 38, 9, 30, 26, this::closeLauncher);
	}

	private void closeLauncher() {
		dispose();
		System.exit(0);
	}

	// ------------------------------------------------------------------ HOME

	private void drawHome(Graphics2D g) {
		final int hx = 20;
		final int hy = 56;
		final int hw = 1140;
		final int hh = 409;

		// hero slika (zaobljeno)
		Shape oldClip = g.getClip();
		g.setClip(new RoundRectangle2D.Double(hx, hy, hw, hh, 32, 32));
		if (hero != null) {
			g.drawImage(hero, hx, hy, hw, hh, null);
		} else {
			g.setPaint(new GradientPaint(hx, hy, new Color(0x12, 0x16, 0x30), hx + hw, hy + hh, new Color(0x2A, 0x1F, 0x5C)));
			g.fillRect(hx, hy, hw, hh);
		}
		// spodnja zatemnitev za besedilo
		g.setPaint(new GradientPaint(0, hy + 150, al(BG, 0), 0, hy + hh, al(BG, 210)));
		g.fillRect(hx, hy + 150, hw, hh - 150);
		g.setClip(oldClip);
		g.setColor(new Color(255, 255, 255, 30));
		g.setStroke(new BasicStroke(1f));
		g.draw(new RoundRectangle2D.Double(hx + 0.5, hy + 0.5, hw - 1, hh - 1, 31, 31));

		// badge
		Font badgeF = f(F_BOLD, 9.8f);
		String badge = "NOVA CLIENT  •  MINECRAFT 26.2  •  FABRIC";
		double bw = tw(g, badge, badgeF) + 24;
		rrBox(g, hx + 26, hy + 22, bw, 22, 11, al(ACCENT, 64), al(ACCENT_L, 150));
		textCenter(g, badge, badgeF, new Color(0xE3, 0xDE, 0xFF), hx + 26 + bw / 2.0, hy + 37);

		// naslov (italic serif) s senco
		Font titleF = f(F_SERIF_BI, 54f);
		text(g, "Nova Client", titleF, new Color(0, 0, 0, 150), hx + 28, hy + 265);
		text(g, "Nova Client", titleF, TEXT, hx + 26, hy + 262);

		// podnaslov (2 vrstici)
		Font subF = f(F_SEMI, 13.2f);
		List<String> sub = wrap(g, "Lightweight PvP & DonutSMP client with base hunting, FPS Boost and a smooth, modern UI — everything in one place.", subF, 540);
		double sy = hy + 278;
		for (int i = 0; i < Math.min(2, sub.size()); i++) {
			text(g, sub.get(i), subF, new Color(0xD5, 0xDA, 0xEE), hx + 27, sy + i * 18.5);
		}

		// gumbi (Launch = online: posodobi mode in odpre uradni Minecraft launcher)
		double btnY = hy + 330;
		boolean busyNow = busy;
		LauncherTasks.GameVersion selVer = selectedVersion();
		drawPrimaryButton(g, hx + 26, btnY, 178, 46, "launch", busyNow ? "Working..." : "Launch",
			f(F_BOLD, 15.5f), busyNow ? null : this::launchSmart, !busyNow);
		// Official launcher
		drawGlassButton(g, hx + 214, btnY, 178, 46, "official", "Official Launcher", f(F_SEMI, 13.2f),
			busyNow ? null : () -> officialFlow(false));
		// chips
		double cx = hx + 404;
		cx = drawChip(g, cx, btnY + 11, "v0.1.0-alpha", SUCCESS, null);
		cx = drawChip(g, cx, btnY + 11, "33 modules", ACCENT_L, null);
		drawChip(g, cx, btnY + 11, "Fabric 26.2", WARN, null);

		// ---- izbira verzije / profila Minecrafta (npr. Fabric 26.2, 1.21.11, 26.4.1 ...)
		drawVersionSelector(g, hx + 26, btnY + 56, 648, 30, selVer, busyNow);

		// ---- plavajoca kartica "Supported Versions"
		drawSupportedCard(g, 742, 296, 392, 340);

		// ---- hitri gumbi (tiles)
		int ty = 486;
		int tileH = 104;
		int tileW = 168;
		int gap = 12;
		boolean dev = LauncherTasks.isDevProject();
		drawTile(g, 20, ty, tileW, tileH, "tile:mods", "folder", "Mods folder", ".minecraft\\mods", () -> LauncherTasks.openPath(LauncherTasks.modsDir()));
		drawTile(g, 20 + (tileW + gap), ty, tileW, tileH, "tile:shots", "image", "Screenshots", dev ? "run\\screenshots" : "profile screenshots", () -> LauncherTasks.openPath(LauncherTasks.screenshotsDir()));
		drawTile(g, 20 + 2 * (tileW + gap), ty, tileW, tileH, "tile:cfg", "sliders", "Config", dev ? "run\\config\\nova" : "profile config\\nova", () -> LauncherTasks.openPath(LauncherTasks.configDir()));
		drawTile(g, 20 + 3 * (tileW + gap), ty, tileW, tileH, "tile:proj", "cube", dev ? "Project" : "Launcher", dev ? "build.gradle + src" : "NovaLauncher.jar", () -> LauncherTasks.openPath(LauncherTasks.projectDir()));

		// ---- namigi za tipke
		double khY = 604;
		double khX = 20;
		khX = drawKeyHint(g, khX, khY, "Right Shift", "ClickGUI") + 8;
		khX = drawKeyHint(g, khX, khY, "Left Alt", "HUD Editor") + 8;
		drawKeyHint(g, khX, khY, "/nova bases", "BaseHunter list");
	}

	private void drawVersionSelector(Graphics2D g, double x, double y, double w, double h, LauncherTasks.GameVersion v, boolean disabled) {
		rrBox(g, x, y, w, h, 10, al(PANEL, 225), new Color(255, 255, 255, 32));
		Font lf = f(F_BOLD, 9.0f);
		text(g, "MINECRAFT VERSION", lf, al(MUTED, 230), x + 13, y + 19.0);
		String label = v == null ? "No versions found" : v.label();
		String detail = v == null ? "" : v.detail();
		Font vf = f(F_BOLD, 12.2f);
		Font df = f(F_SEMI, 9.9f);
		double tx = x + 142;
		double maxW = w - 142 - 72;
		String lbl = trimToWidth(g, label, vf, maxW * 0.55);
		double lw = tw(g, lbl, vf);
		text(g, lbl, vf, v != null && v.supported() ? TEXT : new Color(0xF2, 0xD2, 0xB4), tx, y + 19.6);
		String det = trimToWidth(g, detail, df, Math.max(16, maxW - lw - 6));
		text(g, det, df, v != null && v.supported() ? new Color(0x9A, 0xE6, 0xC4) : al(MUTED, 235), tx + lw + 7, y + 19.0);
		double bw = 25, bh = 20;
		double nextX = x + w - 11 - bw;
		double prevX = nextX - 5 - bw;
		double by = y + (h - bh) / 2.0;
		drawMiniArrow(g, prevX, by, bw, bh, "ver:prev", false, disabled || versions.isEmpty());
		drawMiniArrow(g, nextX, by, bw, bh, "ver:next", true, disabled || versions.isEmpty());
		if (!disabled && !versions.isEmpty()) {
			hot((int) prevX, (int) by, (int) bw, (int) bh, () -> cycleVersion(-1));
			hot((int) nextX, (int) by, (int) bw, (int) bh, () -> cycleVersion(1));
		}
	}

	private void drawMiniArrow(Graphics2D g, double x, double y, double w, double h, String key, boolean right, boolean disabled) {
		boolean hov = !disabled && inside(mx, my, x, y, w, h);
		double v = hv(key, hov, 18);
		rrBox(g, x, y, w, h, 7, mix(al(PANEL_ALT, 220), al(ACCENT, 120), v), new Color(255, 255, 255, (int) (26 + 50 * v)));
		Color c = disabled ? al(MUTED, 140) : mix(MUTED, Color.WHITE, 0.4 + 0.5 * v);
		g.setColor(c);
		g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		double cx = x + w / 2.0, cy = y + h / 2.0;
		double d = right ? 1 : -1;
		g.draw(new java.awt.geom.Line2D.Double(cx - 2.5 * d, cy - 4.2, cx + 2.5 * d, cy));
		g.draw(new java.awt.geom.Line2D.Double(cx + 2.5 * d, cy, cx - 2.5 * d, cy + 4.2));
	}

	private double drawChip(Graphics2D g, double x, double y, String label, Color dot, Runnable action) {
		Font cf = f(F_SEMI, 10.6f);
		double w = tw(g, label, cf) + 30;
		rrBox(g, x, y, w, 24, 12, al(new Color(0x10, 0x14, 0x28), 205), new Color(255, 255, 255, 34));
		g.setColor(dot);
		g.fill(new Ellipse2D.Double(x + 11, y + 9, 6, 6));
		text(g, label, cf, new Color(0xDD, 0xE1, 0xF2), x + 21, y + 16.3);
		if (action != null) {
			hot((int) x, (int) y, (int) w, 24, action);
		}
		return x + w + 7;
	}

	private double drawKeyHint(Graphics2D g, double x, double y, String key, String label) {
		Font kf = f(F_BOLD, 10.2f);
		Font lf = f(F_SEMI, 10.6f);
		double kw = tw(g, key, kf) + 16;
		double lw = tw(g, label, lf);
		double total = kw + 7 + lw;
		rrBox(g, x, y, total + 20, 26, 13, al(PANEL, 200), new Color(255, 255, 255, 22));
		rr(g, x + 8, y + 5, kw, 16, 5, al(ACCENT, 60));
		textCenter(g, key, kf, new Color(0xE3, 0xDE, 0xFF), x + 8 + kw / 2.0, y + 16.5);
		textTop(g, label, lf, MUTED_2, x + 8 + kw + 7, y + 6.5);
		return x + total + 20;
	}

	private void drawPrimaryButton(Graphics2D g, double x, double y, double w, double h, String key, String label, Font fnt, Runnable action, boolean arrow) {
		boolean enabled = action != null;
		boolean hov = enabled && inside(mx, my, x, y, w, h);
		double v = hv(key, hov, 16);
		if (enabled) {
			// sij okoli gumba
			rr(g, x - 6, y - 2, w + 12, h + 14, 18, al(ACCENT, (int) (18 + 34 * v)));
		}
		Color c1 = enabled ? mix(ACCENT_L, new Color(0xBB, 0xB0, 0xFF), v * 0.5) : new Color(0x4A, 0x45, 0x70);
		Color c2 = enabled ? mix(ACCENT, ACCENT_L, v * 0.35) : new Color(0x3A, 0x36, 0x5C);
		g.setPaint(new GradientPaint((float) x, (float) y, c1, (float) (x + w), (float) (y + h), c2));
		g.fill(new RoundRectangle2D.Double(x, y, w, h, 24, 24));
		g.setColor(new Color(255, 255, 255, enabled ? 50 : 20));
		g.setStroke(new BasicStroke(1f));
		g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, 23, 23));
		Color fg = enabled ? Color.WHITE : new Color(0xC9, 0xC4, 0xE8);
		double labelW = tw(g, label, fnt);
		double arrowW = arrow ? 20 : 0;
		double startX = x + w / 2.0 - (labelW + arrowW) / 2.0;
		double baseline = y + h / 2.0 + 5.5;
		text(g, label, fnt, fg, startX, baseline);
		if (arrow) {
			double ax = startX + labelW + 9 + v * 3.0;
			double ay = y + h / 2.0;
			g.setColor(fg);
			g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(new java.awt.geom.Line2D.Double(ax, ay, ax + 11, ay));
			Path2D head = new Path2D.Double();
			head.moveTo(ax + 6, ay - 5);
			head.lineTo(ax + 11.5, ay);
			head.lineTo(ax + 6, ay + 5);
			g.draw(head);
		}
		if (enabled) {
			hot((int) x, (int) y, (int) w, (int) h, action);
		}
	}

	private void drawGlassButton(Graphics2D g, double x, double y, double w, double h, String key, String label, Font fnt, Runnable action) {
		boolean enabled = action != null;
		boolean hov = enabled && inside(mx, my, x, y, w, h);
		double v = hv(key, hov, 16);
		Color fill = mix(al(new Color(0x10, 0x14, 0x28), 215), al(new Color(0x22, 0x20, 0x50), 235), v);
		Color border = mix(new Color(255, 255, 255, 42), al(ACCENT_L, 190), v);
		rrBox(g, x, y, w, h, 12, fill, border);
		textCenter(g, label, fnt, enabled ? mix(new Color(0xE6, 0xE9, 0xF7), Color.WHITE, v) : al(MUTED, 170), x + w / 2.0, y + h / 2.0 + 4.8);
		if (enabled) {
			hot((int) x, (int) y, (int) w, (int) h, action);
		}
	}

	private void drawSupportedCard(Graphics2D g, int x, int y, int w, int h) {
		// senca
		rr(g, x - 12, y + 10, w + 24, h + 10, 26, new Color(0, 0, 0, 90));
		rr(g, x - 6, y + 5, w + 12, h + 4, 20, new Color(0, 0, 0, 70));
		rrBox(g, x, y, w, h, 16, al(new Color(0x0E, 0x12, 0x23), 240), new Color(255, 255, 255, 40));

		textTop(g, "Supported Versions", f(F_BOLD, 14.6f), TEXT, x + 18, y + 16);
		// chip 26.2
		Font chipF = f(F_BOLD, 11f);
		double cw = tw(g, "26.2", chipF) + 18;
		rrBox(g, x + w - 18 - cw, y + 15, cw, 21, 10, al(ACCENT, 66), al(ACCENT_L, 160));
		textCenter(g, "26.2", chipF, new Color(0xE6, 0xE1, 0xFF), x + w - 18 - cw / 2.0, y + 29.5);

		// tabs: Client / Performance
		String[] tabs = {"Client", "Performance"};
		double tx = x + 18;
		double tyy = y + 44;
		Font tabF = f(F_BOLD, 11.2f);
		for (int i = 0; i < tabs.length; i++) {
			final int idx = i;
			double twd = tw(g, tabs[i], tabF) + 26;
			boolean active = cardTab == i;
			boolean hov = inside(mx, my, tx, tyy, twd, 24);
			double v = hv("cardtab:" + i, hov, 16);
			if (active) {
				g.setPaint(new GradientPaint((float) tx, (float) tyy, ACCENT_L, (float) (tx + twd), (float) (tyy + 24), ACCENT));
				g.fill(new RoundRectangle2D.Double(tx, tyy, twd, 24, 24, 24));
			} else {
				rrBox(g, tx, tyy, twd, 24, 12, al(Color.WHITE, (int) (8 + 8 * v)), new Color(255, 255, 255, (int) (34 + 40 * v)));
			}
			textCenter(g, tabs[i], tabF, active ? Color.WHITE : mix(MUTED, TEXT, 0.8 * v), tx + twd / 2.0, tyy + 16.3);
			hot((int) tx, (int) tyy, (int) twd, 24, () -> cardTab = idx);
			tx += twd + 6;
		}
		g.setColor(new Color(255, 255, 255, 24));
		g.fillRect(x + 18, y + 80, w - 36, 1);

		// seznam
		List<Feature> feats = cardTab == 0 ? CLIENT_FEATURES : PERF_FEATURES;
		double fy = y + 96;
		Font ft = f(F_BOLD, 11.4f);
		Font fd = f(F_MED, 10.8f);
		for (Feature ft0 : feats) {
			rrBox(g, x + 18, fy - 2, 16, 16, 5, al(ACCENT, 60), al(ACCENT_L, 110));
			drawCheck(g, x + 26, fy + 6, 12, ACCENT_L);
			text(g, ft0.title(), ft, TEXT, x + 42, fy + 10.5);
			double titleW = tw(g, ft0.title(), ft);
			double descMax = w - 18 - (x + 42 + titleW + 8);
			if (descMax > 20) {
				text(g, trimToWidth(g, ft0.desc(), fd, descMax), fd, MUTED, x + 42 + titleW + 8, fy + 10.5);
			}
			fy += 30;
		}
		g.setColor(new Color(255, 255, 255, 20));
		g.fillRect(x + 18, y + h - 42, w - 36, 1);
		LauncherSetup.Choices sc = LauncherSetup.loadChoices();
		String perfSummary = sc.maxPerformance()
			? "9 perf mods · Max Performance (PvP)"
			: (sc.optimized() ? "9 performance mods" : "Vanilla mode (no perf mods)");
		text(g, "Fabric 26.2  •  Fabric API 0.161.2  •  " + perfSummary, f(F_SEMI, 10.3f), al(MUTED, 225), x + 18, y + h - 20);
	}

	private void drawTile(Graphics2D g, int x, int y, int w, int h, String key, String icon, String title, String caption, Runnable action) {
		boolean hov = inside(mx, my, x, y, w, h);
		double v = hv(key, hov, 16);
		Color fill = mix(al(new Color(0x11, 0x15, 0x28), 238), al(new Color(0x18, 0x1D, 0x38), 245), v);
		Color border = mix(new Color(255, 255, 255, 24), al(ACCENT_L, 170), v);
		rr(g, x, y + 1, w, h, 14, new Color(0, 0, 0, (int) (50 + 30 * v)));
		rrBox(g, x, y, w, h, 14, fill, border);
		// ikona v krogcku
		rr(g, x + 14, y + 14, 34, 34, 11, al(mix(ACCENT, ACCENT_L, v), 54));
		drawGlyphIcon(g, icon, x + 31, y + 31, 16, mix(ACCENT_L, Color.WHITE, 0.35 + 0.3 * v));
		textTop(g, title, f(F_BOLD, 12.6f), TEXT, x + 14, y + 54);
		textTop(g, trimToWidth(g, caption, f(F_SEMI, 10.2f), w - 28), f(F_SEMI, 10.2f), MUTED, x + 14, y + 72);
		hot(x, y, w, h, action);
	}

	private void drawGlyphIcon(Graphics2D g, String kind, double cx, double cy, double s, Color c) {
		g.setColor(c);
		g.setStroke(new BasicStroke((float) Math.max(1.6, s * 0.12), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		double h = s / 2.0;
		switch (kind) {
			case "folder" -> {
				Path2D p = new Path2D.Double();
				p.moveTo(cx - h, cy + h * 0.75);
				p.lineTo(cx - h, cy - h * 0.55);
				p.lineTo(cx - h * 0.2, cy - h * 0.55);
				p.lineTo(cx, cy - h * 0.85);
				p.lineTo(cx + h * 0.55, cy - h * 0.85);
				p.lineTo(cx + h * 0.78, cy - h * 0.55);
				p.lineTo(cx + h, cy - h * 0.55);
				p.lineTo(cx + h, cy + h * 0.75);
				p.closePath();
				g.draw(p);
			}
			case "image" -> {
				g.draw(new RoundRectangle2D.Double(cx - h, cy - h * 0.8, s, s * 0.82, 4, 4));
				g.fill(new Ellipse2D.Double(cx - h * 0.45, cy - h * 0.35, h * 0.4, h * 0.4));
				Path2D p = new Path2D.Double();
				p.moveTo(cx - h * 0.85, cy + h * 0.55);
				p.lineTo(cx - h * 0.15, cy - h * 0.05);
				p.lineTo(cx + h * 0.2, cy + h * 0.3);
				p.lineTo(cx + h * 0.45, cy + h * 0.05);
				p.lineTo(cx + h * 0.85, cy + h * 0.55);
				g.draw(p);
			}
			case "sliders" -> {
				double[] ys = {cy - h * 0.6, cy, cy + h * 0.6};
				double[] kx = {cx + h * 0.25, cx - h * 0.35, cx + h * 0.45};
				for (int i = 0; i < 3; i++) {
					g.draw(new java.awt.geom.Line2D.Double(cx - h, ys[i], cx + h, ys[i]));
					g.setColor(PANEL);
					g.fill(new Ellipse2D.Double(kx[i] - 3.2, ys[i] - 3.2, 6.4, 6.4));
					g.setColor(c);
					g.fill(new Ellipse2D.Double(kx[i] - 2.6, ys[i] - 2.6, 5.2, 5.2));
				}
			}
			default -> {
				// cube
				Path2D top = new Path2D.Double();
				top.moveTo(cx, cy - h);
				top.lineTo(cx + h * 0.9, cy - h * 0.45);
				top.lineTo(cx, cy + h * 0.1);
				top.lineTo(cx - h * 0.9, cy - h * 0.45);
				top.closePath();
				g.draw(top);
				g.draw(new java.awt.geom.Line2D.Double(cx - h * 0.9, cy - h * 0.45, cx - h * 0.9, cy + h * 0.55));
				g.draw(new java.awt.geom.Line2D.Double(cx + h * 0.9, cy - h * 0.45, cx + h * 0.9, cy + h * 0.55));
				g.draw(new java.awt.geom.Line2D.Double(cx, cy + h * 0.1, cx, cy + h));
				g.draw(new java.awt.geom.Line2D.Double(cx - h * 0.9, cy + h * 0.55, cx, cy + h));
				g.draw(new java.awt.geom.Line2D.Double(cx + h * 0.9, cy + h * 0.55, cx, cy + h));
			}
		}
	}

	// ------------------------------------------------------------------ MODS tab

	private void drawSectionTitle(Graphics2D g, String title, String subtitle) {
		textTop(g, title, f(F_SERIF_BI, 34f), TEXT, 22, 58);
		textTop(g, subtitle, f(F_SEMI, 12.2f), MUTED, 25, 104);
	}

	private void drawMods(Graphics2D g) {
		LauncherSetup.Choices setupChoices = LauncherSetup.loadChoices();
		drawSectionTitle(g, "Mods", setupChoices.maxPerformance()
			? "Max Performance (PvP) — 9 curated perf mods + aggressive FPS Boost / minimal graphics. Optional Kangetsu Lyrics below."
			: (setupChoices.optimized()
				? "9 curated performance mods + optional Kangetsu Lyrics (Spotify) — SHA-1 verified into your Fabric 26.2 profile."
				: "Vanilla mode — performance mods are skipped. Optional Kangetsu Lyrics can still be toggled below."));
		drawActionButton(g, 990, 68, 170, 38, "mods:install", "Install / Update all", f(F_BOLD, 12.4f), true, busy ? null : this::updateMods);
		drawActionButton(g, 826, 68, 152, 38, "mods:folder", "Open mods folder", f(F_SEMI, 12f), false, () -> LauncherTasks.openPath(LauncherTasks.profileGameDir().resolve("mods")));

		int x0 = 20;
		int y0 = 132;
		int gap = 14;
		int cardW = 370;
		int cardH = 126;
		int gapY = 10;
		List<LauncherTasks.ModStatus> list = modStatuses;
		for (int i = 0; i < list.size() && i < 9; i++) {
			LauncherTasks.ModStatus st = list.get(i);
			int col = i % 3;
			int row = i / 3;
			int x = x0 + col * (cardW + gap);
			int y = y0 + row * (cardH + gapY);
			drawModCard(g, st, x, y, cardW, cardH);
		}
		// dodatne kartice (Nova jar, Fabric API, hitri install)
		String novaJar = LauncherTasks.findModFile("nova-client-");
		String fapiJar = LauncherTasks.findModFile("fabric-api-");
		drawExtraModCard(g, 20, y0 + 3 * (cardH + gapY), cardW, cardH, "modx:nova", "Nova Client",
			"nova-client-0.1.0-alpha.jar — this client with modules, HUD, ClickGUI and Donut tools.", novaJar);
		drawExtraModCard(g, 20 + cardW + gap, y0 + 3 * (cardH + gapY), cardW, cardH, "modx:fapi", "Fabric API",
			"Required Fabric API for Minecraft 26.2 — installed automatically by auto setup.", fapiJar);
		drawKangetsuCard(g, 20 + 2 * (cardW + gap), y0 + 3 * (cardH + gapY), cardW, cardH, setupChoices.kangetsuLyrics());
	}

	private void drawModCard(Graphics2D g, LauncherTasks.ModStatus st, int x, int y, int w, int h) {
		LauncherTasks.CuratedMod m = st.mod();
		boolean hov = inside(mx, my, x, y, w, h);
		double v = hv("mod:" + m.slug(), hov, 16);
		Color fill = mix(al(new Color(0x0F, 0x13, 0x24), 238), al(new Color(0x15, 0x1A, 0x31), 245), v);
		Color border = mix(new Color(255, 255, 255, 26), al(ACCENT_L, 160), v);
		rrBox(g, x, y, w, h, 14, fill, border);

		Font nameF = f(F_BOLD, 14.6f);
		Font verF = f(F_MED, 10.6f);
		textTop(g, m.name(), nameF, TEXT, x + 16, y + 12);
		double nameW = tw(g, m.name(), nameF);
		String ver = m.version();
		if (ver != null && !ver.isEmpty()) {
			String vl = Character.isDigit(ver.charAt(0)) ? "v" + ver : ver;
			textTop(g, trimToWidth(g, vl, verF, w - 140 - nameW), verF, al(MUTED, 205), x + 16 + nameW + 8, y + 16);
		}
		// status pill
		Font pf = f(F_BOLD, 10.2f);
		String pl = st.installed() ? "Installed" : "Missing";
		Color pc = st.installed() ? SUCCESS : WARN;
		double pw = tw(g, pl, pf) + 20;
		rrBox(g, x + w - 14 - pw, y + 11, pw, 20, 10, al(pc, 34), al(pc, 125));
		textCenter(g, pl, pf, pc, x + w - 14 - pw / 2.0, y + 24.8);

		// opis (do 3 vrstice)
		Font descF = f(F_MED, 11.3f);
		List<String> lines = wrap(g, m.description(), descF, w - 32);
		double ly = y + 42;
		for (int i = 0; i < Math.min(3, lines.size()); i++) {
			text(g, lines.get(i), descF, MUTED_2, x + 16, ly + i * 16.6);
		}

		// noga kartice
		double fy = y + h - 20;
		g.setColor(al(st.installed() ? SUCCESS : WARN, 215));
		g.fill(new Ellipse2D.Double(x + 16, fy - 5, 6, 6));
		String foot = st.installed() ? st.file() : "Not installed yet — use Install / Update all";
		textTop(g, trimToWidth(g, foot, f(F_SEMI, 10.1f), w - 52), f(F_SEMI, 10.1f), al(MUTED, 220), x + 28, fy - 8.5);
	}

	private void drawExtraModCard(Graphics2D g, int x, int y, int w, int h, String key, String name, String desc, String file) {
		boolean installed = file != null;
		boolean hov = inside(mx, my, x, y, w, h);
		double v = hv(key, hov, 16);
		Color fill = mix(al(new Color(0x0F, 0x13, 0x24), 238), al(new Color(0x15, 0x1A, 0x31), 245), v);
		Color border = mix(new Color(255, 255, 255, 26), al(ACCENT_L, 160), v);
		rrBox(g, x, y, w, h, 14, fill, border);
		Font nameF = f(F_BOLD, 14.6f);
		textTop(g, name, nameF, TEXT, x + 16, y + 12);
		Font pf = f(F_BOLD, 10.2f);
		String pl = installed ? "Installed" : "Missing";
		Color pc = installed ? SUCCESS : WARN;
		double pw = tw(g, pl, pf) + 20;
		rrBox(g, x + w - 14 - pw, y + 11, pw, 20, 10, al(pc, 34), al(pc, 125));
		textCenter(g, pl, pf, pc, x + w - 14 - pw / 2.0, y + 24.8);
		Font descF = f(F_MED, 11.3f);
		List<String> lines = wrap(g, desc, descF, w - 32);
		double ly = y + 42;
		for (int i = 0; i < Math.min(3, lines.size()); i++) {
			text(g, lines.get(i), descF, MUTED_2, x + 16, ly + i * 16.6);
		}
		double fy = y + h - 20;
		g.setColor(al(installed ? SUCCESS : WARN, 215));
		g.fill(new Ellipse2D.Double(x + 16, fy - 5, 6, 6));
		String foot = installed ? file : "Not installed — use Install / Update all";
		textTop(g, trimToWidth(g, foot, f(F_SEMI, 10.1f), w - 52), f(F_SEMI, 10.1f), al(MUTED, 220), x + 28, fy - 8.5);
	}

	private void drawKangetsuCard(Graphics2D g, int x, int y, int w, int h, boolean selected) {
		boolean installed = kangetsuFile != null;
		boolean pending = selected && !installed;
		double v = hv("modx:kangetsu", inside(mx, my, x, y, w, h), 16);
		g.setPaint(new LinearGradientPaint(x, y, x + w, y + h, new float[]{0f, 1f},
			new Color[]{mix(al(new Color(0x1A, 0x1E, 0x3C), 250), al(new Color(0x22, 0x26, 0x4E), 250), v),
				mix(al(new Color(0x2B, 0x24, 0x66), 250), al(new Color(0x3B, 0x30, 0x88), 250), v)}));
		g.fill(new RoundRectangle2D.Double(x, y, w, h, 28, 28));
		rrBox(g, x, y, w, h, 14, new Color(0, 0, 0, 0), al(ACCENT_L, 120));
		Font nameF = f(F_BOLD, 14.6f);
		textTop(g, "Kangetsu Lyrics", nameF, Color.WHITE, x + 16, y + 12);
		// status pill
		Font pf = f(F_BOLD, 10.2f);
		String pl = installed ? "Installed" : (pending ? "Selected" : "Optional");
		Color pc = installed ? SUCCESS : (pending ? WARN : ACCENT_L);
		double pw = tw(g, pl, pf) + 20;
		rrBox(g, x + w - 14 - pw, y + 11, pw, 20, 10, al(pc, 34), al(pc, 125));
		textCenter(g, pl, pf, pc, x + w - 14 - pw / 2.0, y + 24.8);
		Font descF = f(F_MED, 11.2f);
		List<String> lines = wrap(g, "Optional Spotify lyrics mod (third-party, ARR). Official CurseForge download, SHA-1 verified — not bundled with Nova.", descF, w - 32);
		double ly = y + 42;
		for (int i = 0; i < Math.min(3, lines.size()); i++) {
			text(g, lines.get(i), descF, new Color(0xD9, 0xD5, 0xF6), x + 16, ly + i * 16.2);
		}
		double fy = y + h - 20;
		g.setColor(al(installed ? SUCCESS : (pending ? WARN : MUTED), 215));
		g.fill(new Ellipse2D.Double(x + 16, fy - 5, 6, 6));
		String foot = installed ? kangetsuFile : (pending ? "Selected — download pending" : "Not selected");
		textTop(g, trimToWidth(g, foot, f(F_SEMI, 10.1f), w - 150), f(F_SEMI, 10.1f), al(MUTED_2, 230), x + 28, fy - 8.5);
		Runnable action = busy ? null : () -> {
			if (installed || pending) {
				LauncherSetup.setKangetsuLyrics(false);
				prefs.setProperty("kangetsuLyrics", "false");
				if (installed) {
					updateMods();
				} else {
					statusKind = "idle";
					status = "Kangetsu Lyrics disabled.";
					detail = "";
					canvas.repaint();
				}
			} else {
				LauncherSetup.setKangetsuLyrics(true);
				prefs.setProperty("kangetsuLyrics", "true");
				updateMods();
			}
		};
		String btn = busy ? "Working…" : (installed ? "Remove" : (pending ? "Cancel" : "Install"));
		drawActionButton(g, x + w - 112, y + h - 38, 96, 28, "modx:kangetsu:btn", btn,
			f(F_BOLD, 11.4f), !installed && !pending, action);
	}

	private void drawActionButton(Graphics2D g, double x, double y, double w, double h, String key, String label, Font fnt, boolean primary, Runnable action) {
		boolean enabled = action != null;
		boolean hov = enabled && inside(mx, my, x, y, w, h);
		double v = hv(key, hov, 16);
		if (primary) {
			if (enabled) {
				rr(g, x - 4, y - 2, w + 8, h + 8, 14, al(ACCENT, (int) (14 + 26 * v)));
			}
			Color c1 = enabled ? mix(ACCENT_L, new Color(0xBB, 0xB0, 0xFF), v * 0.5) : new Color(0x4A, 0x45, 0x70);
			Color c2 = enabled ? mix(ACCENT, ACCENT_L, v * 0.35) : new Color(0x3A, 0x36, 0x5C);
			g.setPaint(new GradientPaint((float) x, (float) y, c1, (float) (x + w), (float) (y + h), c2));
			g.fill(new RoundRectangle2D.Double(x, y, w, h, 16, 16));
			g.setColor(new Color(255, 255, 255, enabled ? 50 : 20));
			g.setStroke(new BasicStroke(1f));
			g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, 15, 15));
			textCenter(g, label, fnt, enabled ? Color.WHITE : new Color(0xC9, 0xC4, 0xE8), x + w / 2.0, y + h / 2.0 + 4.6);
		} else {
			rrBox(g, x, y, w, h, 10, mix(al(new Color(0x12, 0x16, 0x2B), 235), al(new Color(0x1E, 0x22, 0x44), 245), v),
				mix(new Color(255, 255, 255, 36), al(ACCENT_L, 170), v));
			textCenter(g, label, fnt, enabled ? mix(MUTED_2, Color.WHITE, v) : al(MUTED, 160), x + w / 2.0, y + h / 2.0 + 4.6);
		}
		if (enabled) {
			hot((int) x, (int) y, (int) w, (int) h, action);
		}
	}

	// ------------------------------------------------------------------ SETTINGS tab

	private void drawSettings(Graphics2D g) {
		drawSectionTitle(g, "Launcher settings", "Behaviour of the launcher, paths on this computer and info about the installed client.");

		// --- General card
		int lx = 20;
		int ly = 136;
		int lw = 560;
		int lh = 356;
		rrBox(g, lx, ly, lw, lh, 14, al(new Color(0x0F, 0x13, 0x24), 238), new Color(255, 255, 255, 26));
		textTop(g, "General", f(F_BOLD, 14.4f), TEXT, lx + 20, ly + 18);
		g.setColor(new Color(255, 255, 255, 22));
		g.fillRect(lx + 20, ly + 44, lw - 40, 1);
		drawToggleRow(g, lx + 20, ly + 48, lw - 40, "opt:autoinstall", "Automatically install Fabric 26.2 + performance mods",
			"Auto setup: Fabric 26.2 profile, Nova jar, Fabric API and 9 SHA-1 verified FPS mods.", prefAutoInstall, () -> {
				prefAutoInstall = !prefAutoInstall;
				savePrefs();
			});
		drawToggleRow(g, lx + 20, ly + 100, lw - 40, "opt:autoupdate", "Auto-update Nova Client from GitHub releases",
			"Checks the latest release on start/Launch, verifies SHA-256 and installs the newest Nova jar.", prefAutoUpdate, () -> {
				prefAutoUpdate = !prefAutoUpdate;
				savePrefs();
			});
		drawToggleRow(g, lx + 20, ly + 152, lw - 40, "opt:autoplay", "Auto-press Play in the official launcher",
			"Launch opens the official launcher in the background, selects the Fabric 26.2 profile and presses PLAY for you.", prefAutoPlay, () -> {
				prefAutoPlay = !prefAutoPlay;
				savePrefs();
			});
		drawToggleRow(g, lx + 20, ly + 204, lw - 40, "opt:minimize", "Minimise launcher while Minecraft starts",
			"Slides out of the way after clicking Launch and comes back when the game closes.", prefMinimize, () -> {
				prefMinimize = !prefMinimize;
				savePrefs();
			});
		drawToggleRow(g, lx + 20, ly + 256, lw - 40, "opt:log", "Show setup output in the status bar",
			"Live progress lines while installing Fabric, performance mods or starting the dev client.", prefShowLog, () -> {
				prefShowLog = !prefShowLog;
				savePrefs();
			});
		textTop(g, "Settings are stored in launcher.properties (launcher folder).", f(F_SEMI, 10.4f), al(MUTED, 200), lx + 20, ly + lh - 28);

		// --- Paths card
		int rx = 596;
		int rw = 564;
		rrBox(g, rx, ly, rw, lh, 14, al(new Color(0x0F, 0x13, 0x24), 238), new Color(255, 255, 255, 26));
		textTop(g, "Paths", f(F_BOLD, 14.4f), TEXT, rx + 20, ly + 18);
		g.setColor(new Color(255, 255, 255, 22));
		g.fillRect(rx + 20, ly + 44, rw - 40, 1);
		drawPathRow(g, rx + 20, ly + 58, rw - 40, "path:project", LauncherTasks.isDevProject() ? "Project folder" : "Launcher folder", LauncherTasks.projectDir().toString(), LauncherTasks.projectDir());
		drawPathRow(g, rx + 20, ly + 106, rw - 40, "path:mc", ".minecraft", LauncherTasks.mcDir().toString(), LauncherTasks.mcDir());
		drawPathRow(g, rx + 20, ly + 154, rw - 40, "path:mods", "Profile mods", LauncherTasks.profileGameDir().resolve("mods").toString(), LauncherTasks.profileGameDir().resolve("mods"));
		drawPathRow(g, rx + 20, ly + 202, rw - 40, "path:config", "Nova config", LauncherTasks.configDir().toString(), LauncherTasks.configDir());
		drawPathRow(g, rx + 20, ly + 250, rw - 40, "path:shots", "Screenshots", LauncherTasks.screenshotsDir().toString(), LauncherTasks.screenshotsDir());

		// --- About card
		int ax = 20;
		int ay = 508;
		int aw = 1140;
		int ah = 140;
		rrBox(g, ax, ay, aw, ah, 14, al(new Color(0x0F, 0x13, 0x24), 238), new Color(255, 255, 255, 26));
		textTop(g, "About", f(F_BOLD, 14.4f), TEXT, ax + 20, ay + 14);
		g.setColor(new Color(255, 255, 255, 22));
		g.fillRect(ax + 20, ay + 36, aw - 40, 1);
		textTop(g, "Nova Client  0.1.0-alpha   •   Minecraft 26.2   •   Fabric Loader auto-installed", f(F_BOLD, 12.6f), TEXT, ax + 20, ay + 44);
		textTop(g, "Launch prepares Fabric 26.2, the latest Nova jar + performance mods and presses Play. Auto-updates from GitHub releases (SHA-256 verified).", f(F_MED, 10.8f), MUTED_2, ax + 20, ay + 64);

		boolean profileOk = LauncherTasks.officialProfileExists();
		boolean jarOk = LauncherTasks.clientJarInstalled();
		double cx = ax + 20;
		cx = drawChip(g, cx, ay + 82, "Fabric profile: " + (profileOk ? "found" : "not found"), profileOk ? SUCCESS : WARN, null);
		cx = drawChip(g, cx, ay + 82, "Nova jar in mods: " + (jarOk ? "installed" : "missing"), jarOk ? SUCCESS : WARN, null);
		drawChip(g, cx, ay + 82, "Mods folder: " + LauncherTasks.modsDir(), ACCENT_L, () -> LauncherTasks.openPath(LauncherTasks.modsDir()));

		boolean devMode = LauncherTasks.isDevProject();
		drawActionButton(g, ax + 20, ay + 108, 168, 24, "about:proj", devMode ? "Open project folder" : "Open launcher folder", f(F_SEMI, 11.2f), false, () -> LauncherTasks.openPath(LauncherTasks.projectDir()));
		drawActionButton(g, ax + 200, ay + 108, 124, 24, "about:readme", "Open README", f(F_SEMI, 11.2f), false, () -> LauncherTasks.openFile(LauncherTasks.projectDir().resolve(devMode ? "README.md" : "README.txt")));
		drawActionButton(g, ax + 336, ay + 108, 168, 24, "about:official", "Open official launcher", f(F_SEMI, 11.2f), false, () -> {
			boolean ok = LauncherTasks.openOfficialLauncher();
			statusKind = ok ? "ok" : "err";
			status = ok ? "Official launcher opened — click Play on profile 'fabric-loader-26.2'." : "Official Minecraft Launcher not found.";
			detail = "";
		});
		drawActionButton(g, ax + 522, ay + 108, 156, 24, "about:setup", "Run Setup Wizard", f(F_SEMI, 11.2f), false, () -> {
			dispose();
			SetupWizard.open(true);
		});
		drawActionButton(g, ax + 686, ay + 108, 168, 24, "about:update", "Check for updates", f(F_SEMI, 11.2f), false, () -> checkForUpdates(true));
	}

	private void drawToggleRow(Graphics2D g, double x, double y, double w, String key, String title, String desc, boolean value, Runnable onToggle) {
		boolean hov = inside(mx, my, x, y, w, 56);
		double v = hv(key + ":h", hov, 16);
		if (v > 0.01) {
			rr(g, x - 8, y, w + 16, 54, 10, al(Color.WHITE, (int) (10 * v)));
		}
		textTop(g, title, f(F_BOLD, 12.4f), mix(MUTED_2, Color.WHITE, 0.35 + 0.65 * v), x, y + 3);
		textTop(g, trimToWidth(g, desc, f(F_MED, 10.8f), w - 66), f(F_MED, 10.8f), al(MUTED, 230), x, y + 20);
		drawSwitch(g, x + w - 44, y + 12, key + ":s", value, hov);
		hot((int) (x - 8), (int) y, (int) (w + 16), 54, onToggle);
	}

	private void drawSwitch(Graphics2D g, double x, double y, String key, boolean on, boolean rowHover) {
		double w = 42;
		double h = 22;
		double p = hv(key, on, 18);
		boolean hov = rowHover || inside(mx, my, x, y, w, h);
		double v = hv(key + ":hover", hov, 18);
		Color offT = mix(new Color(0x25, 0x2B, 0x48), new Color(0x33, 0x3A, 0x5E), v);
		Color onT = mix(ACCENT, ACCENT_L, v * 0.6);
		rr(g, x, y, w, h, h / 2, mix(offT, onT, p));
		double knob = 16;
		double kx = x + 3 + (w - knob - 6) * p;
		rr(g, kx, y + 3 + 1, knob, knob, knob / 2, new Color(0, 0, 0, 60));
		rr(g, kx, y + 3, knob, knob, knob / 2, mix(new Color(0xD9, 0xDD, 0xEE), Color.WHITE, p));
	}

	private void drawPathRow(Graphics2D g, double x, double y, double w, String key, String label, String path, Path target) {
		boolean hov = inside(mx, my, x, y + 14, 54, 24);
		double v = hv(key + ":btn", hov, 16);
		textTop(g, label, f(F_BOLD, 11.6f), MUTED_2, x, y);
		textTop(g, trimToWidth(g, path, f(F_MED, 10.6f), w - 70), f(F_MED, 10.6f), al(MUTED, 205), x, y + 19);
		rrBox(g, x + w - 54, y + 12, 54, 24, 8, mix(al(new Color(0x16, 0x1A, 0x30), 235), al(ACCENT, 70), v), mix(new Color(255, 255, 255, 30), al(ACCENT_L, 170), v));
		textCenter(g, "Open", f(F_BOLD, 10.6f), mix(MUTED_2, Color.WHITE, v), x + w - 27, y + 28.2);
		hot((int) (x + w - 54), (int) (y + 12), 54, 24, () -> LauncherTasks.openPath(target));
	}

	// ------------------------------------------------------------------ STATUS BAR

	private void drawStatusBar(Graphics2D g) {
		int sx = 20;
		int sy = 694;
		int sw = 1140;
		int sh = 36;
		rrBox(g, sx, sy, sw, sh, 11, al(new Color(0x0D, 0x11, 0x1F), 242), new Color(255, 255, 255, 28));
		if (busy) {
			drawSpinner(g, sx + 19, sy + sh / 2.0, 6.5, ACCENT_L);
		} else {
			Color dot = switch (statusKind) {
				case "ok" -> SUCCESS;
				case "err" -> DANGER;
				default -> MUTED;
			};
			g.setColor(al(dot, 70));
			g.fill(new Ellipse2D.Double(sx + 12, sy + sh / 2.0 - 7, 14, 14));
			g.setColor(dot);
			g.fill(new Ellipse2D.Double(sx + 15.5, sy + sh / 2.0 - 3.5, 7, 7));
		}
		String full = status;
		if (prefShowLog && detail != null && !detail.isEmpty()) {
			full = status + "   ·   " + detail;
		}
		Font sf = f(F_SEMI, 11.5f);
		Color sc = switch (statusKind) {
			case "ok" -> new Color(0xD9, 0xF8, 0xEA);
			case "err" -> new Color(0xFF, 0xD9, 0xE0);
			default -> new Color(0xE8, 0xEB, 0xF8);
		};
		text(g, trimToWidth(g, full, sf, sw - 330), sf, sc, sx + 34, sy + sh / 2.0 + 4.2);
		textRight(g, "Nova Client 0.1.0-alpha  •  MC 26.2  •  Fabric", f(F_SEMI, 10.4f), al(MUTED, 205), sx + sw - 16, sy + sh / 2.0 + 3.8);
	}

	// ------------------------------------------------------------------ akcije / taski

	private static String shorten(String s, int max) {
		String t = s.replace('\t', ' ').trim();
		return t.length() <= max ? t : t.substring(0, max - 1) + "…";
	}

	private void launchDev() {
		if (busy) {
			return;
		}
		busy = true;
		gameRunning = true;
		task = "runClient";
		statusKind = "busy";
		detail = "";
		status = "Launching Minecraft (dev, offline)… first start can take ~1 min.";
		if (prefMinimize) {
			Timer t = new Timer(2800, e -> {
				if (busy && "runClient".equals(task) && isShowing() && (getExtendedState() & JFrame.ICONIFIED) == 0) {
					minimizedByUs = true;
					setExtendedState(getExtendedState() | JFrame.ICONIFIED);
				}
			});
			t.setRepeats(false);
			t.start();
		}
		LauncherTasks.runGradle("runClient",
			line -> SwingUtilities.invokeLater(() -> onGradleLine("runClient", line)),
			code -> SwingUtilities.invokeLater(() -> onGradleExit("runClient", code)));
	}

	private void launchSmart() {
		if (busy) {
			return;
		}
		LauncherTasks.GameVersion v = selectedVersion();
		if (v == null) {
			officialFlow(true);
			return;
		}
		if (v.supported()) {
			// Fabric 26.2: installClient posodobi mode (tudi v gameDir profila), nato odpre uradni launcher
			// v ozadju in sam klikne PLAY na izbranem profilu.
			officialFlow(true);
			return;
		}
		if (v.fabric()) {
			statusKind = "err";
			status = "Nova Client needs Fabric 26.2 — select a Fabric 26.2 profile (npr. fabric-loader-26.2).";
			detail = "";
			canvas.repaint();
			return;
		}
		boolean ok = LauncherTasks.openOfficialLauncher();
		statusKind = ok ? "ok" : "err";
		status = ok ? "Official launcher opened — choose '" + v.label() + "' in the launcher and press Play."
			: "Official Minecraft Launcher not found on this computer.";
		detail = "";
		canvas.repaint();
	}

	private void officialFlow(boolean autoPlay) {
		if (busy) {
			return;
		}
		pendingAutoPlay = autoPlay && prefAutoPlay;
		if (!prefAutoInstall) {
			openOfficialAfterInstall();
			return;
		}
		startSetup(true, autoPlay);
	}

	/**
	 * Direct automatic setup (no Gradle/JDK needed): Fabric 26.2 profile + Nova jar + Fabric API
	 * + 9 curated performance mods, then optionally opens the official launcher.
	 */
	private void startSetup(boolean officialAfter, boolean autoPlay) {
		if (busy) {
			return;
		}
		pendingAutoPlay = officialAfter && autoPlay && prefAutoPlay;
		busy = true;
		task = "setup";
		statusKind = "busy";
		detail = "";
		status = officialAfter ? "Preparing Fabric 26.2 + performance mods…" : "Setting up Fabric 26.2 + performance mods…";
		canvas.repaint();
		Thread t = new Thread(() -> {
			try {
				LauncherSetup.Result res = LauncherSetup.installAll(msg -> SwingUtilities.invokeLater(() -> {
					statusKind = "busy";
					status = msg;
					detail = "";
					canvas.repaint();
				}));
				SwingUtilities.invokeLater(() -> onSetupDone(res, null, officialAfter));
			} catch (Throwable ex) {
				String m = ex.getMessage();
				if (m == null || m.isBlank()) {
					m = ex.toString();
				}
				String err = m;
				SwingUtilities.invokeLater(() -> onSetupDone(null, err, officialAfter));
			}
		}, "Nova-AutoSetup");
		t.setDaemon(true);
		t.start();
	}

	private void onSetupDone(LauncherSetup.Result res, String err, boolean officialAfter) {
		busy = false;
		detail = "";
		if (err != null) {
			pendingAutoPlay = false;
			statusKind = "err";
			status = "Setup failed: " + shorten(err, 110);
			canvas.repaint();
			return;
		}
		reloadVersions(versions.isEmpty() ? "" : ("p:" + LauncherTasks.NOVA_PROFILE_KEY));
		reloadMods();
		statusKind = "ok";
		int perfMods = res == null ? 0 : res.mods();
		boolean kangetsu = LauncherSetup.loadChoices().kangetsuLyrics();
		String extra = kangetsu ? " + Kangetsu Lyrics" : "";
		status = perfMods > 0
			? "Ready — Fabric 26.2, Nova, Fabric API" + extra + " and " + perfMods + " performance mods installed."
			: "Ready — Fabric 26.2, Nova, Fabric API" + extra + " installed (Vanilla mode, no performance mods).";
		canvas.repaint();
		if (officialAfter) {
			openOfficialAfterInstall();
		}
	}

	private void openOfficialAfterInstall() {
		LauncherTasks.GameVersion v = selectedVersion();
		String prof = v != null && v.profile() != null ? v.profile() : LauncherTasks.NOVA_PROFILE_KEY;
		boolean auto = pendingAutoPlay && prefAutoPlay;
		pendingAutoPlay = false;
		detail = "";
		if (auto) {
			statusKind = "busy";
			status = "Opening the official launcher and pressing Play on '" + prof + "'…";
			canvas.repaint();
			McLauncherAuto.launch(prof,
				(text, kind) -> SwingUtilities.invokeLater(() -> {
					statusKind = kind;
					status = text;
					detail = "";
					canvas.repaint();
				}),
				(success, message) -> SwingUtilities.invokeLater(() -> {
					statusKind = success ? "ok" : "err";
					status = message;
					detail = "";
					if (success && prefMinimize && isShowing() && (getExtendedState() & JFrame.ICONIFIED) == 0) {
						minimizedByUs = true;
						setExtendedState(getExtendedState() | JFrame.ICONIFIED);
					}
					canvas.repaint();
				}));
			return;
		}
		boolean ok = LauncherTasks.openOfficialLauncher();
		if (ok) {
			statusKind = "ok";
			status = "Official launcher opened — click Play on profile '" + prof + "' (Nova mods are installed).";
		} else {
			statusKind = "err";
			status = "Official Minecraft Launcher not found on this computer.";
		}
	}

	private void updateMods() {
		if (busy) {
			return;
		}
		startSetup(false, false);
	}

	/**
	 * Checks GitHub Releases for a newer Nova Client jar (SHA-256 verified) and installs it
	 * automatically; also stages a newer NovaLauncher.jar for the next start. When
	 * {@code manual} is false (automatic startup check) an up-to-date or offline result leaves
	 * the current status bar untouched.
	 */
	private void checkForUpdates(boolean manual) {
		if (busy) {
			return;
		}
		final String prevStatus = status;
		final String prevKind = statusKind;
		final String prevDetail = detail;
		busy = true;
		task = "update";
		statusKind = "busy";
		detail = "";
		status = "Checking GitHub for Nova Client updates...";
		canvas.repaint();
		Thread t = new Thread(() -> {
			String newStatus = null;
			String newKind = "ok";
			try {
				LauncherUpdater.ReleaseInfo info = LauncherUpdater.fetchLatest(manual);
				if (info == null) {
					throw new IOException("No GitHub release found");
				}
				boolean modUpdated = false;
				boolean modBlocked = false;
				if (info.novaJar() != null) {
					if (LauncherSetup.isMinecraftRunning()) {
						if (!LauncherUpdater.isNovaJarUpToDate(info)) {
							modBlocked = true;
						}
					} else {
						LauncherUpdater.UpdateOutcome out = LauncherUpdater.updateNovaJar(info, msg -> SwingUtilities.invokeLater(() -> {
							if ("busy".equals(statusKind)) {
								status = msg;
								detail = "";
								canvas.repaint();
							}
						}));
						modUpdated = out.updated();
					}
				}
				boolean launcherStaged = false;
				try {
					launcherStaged = LauncherUpdater.stageLauncherUpdate(info, msg -> SwingUtilities.invokeLater(() -> {
						if ("busy".equals(statusKind)) {
							status = msg;
							detail = "";
							canvas.repaint();
						}
					}));
				} catch (Throwable ignored) {
				}
				if (modBlocked) {
					newKind = "err";
					newStatus = "Update " + info.tag() + " available - close Minecraft, then click Install / Update all.";
				} else if (modUpdated) {
					newKind = "ok";
					newStatus = "Nova Client updated to " + info.tag() + " - restart Minecraft to apply.";
				} else if (manual) {
					newKind = "ok";
					newStatus = "Nova Client is up to date (" + info.tag() + ").";
				}
				if (launcherStaged) {
					if (newStatus == null) {
						newKind = "ok";
						newStatus = "Nova Client is up to date (" + info.tag() + "). Nova Launcher update ready - restart the launcher to apply.";
					} else {
						newStatus += " Launcher update applies on next start.";
					}
				}
			} catch (Throwable ex) {
				if (manual) {
					String m = ex.getMessage();
					if (m == null || m.isBlank()) {
						m = ex.toString();
					}
					newKind = "err";
					newStatus = "Update check failed: " + shorten(m, 100);
				}
			}
			final String fs = newStatus;
			final String fk = newKind;
			SwingUtilities.invokeLater(() -> {
				busy = false;
				task = "";
				if (fs != null) {
					statusKind = fk;
					status = fs;
					detail = "";
					reloadMods();
				} else {
					statusKind = prevKind;
					status = prevStatus;
					detail = prevDetail;
				}
				canvas.repaint();
			});
		}, "Nova-Update-Check");
		t.setDaemon(true);
		t.start();
	}

	private void onGradleLine(String t, String line) {
		if (line == null) {
			return;
		}
		String s = line.trim();
		if (s.isEmpty()) {
			return;
		}
		if ("runClient".equals(t)) {
			if (s.contains("Sound engine started")) {
				statusKind = "ok";
				status = "Minecraft is running (dev, offline) — close the game to return here.";
				detail = "";
				return;
			}
			if (s.contains("BUILD FAILED") || s.startsWith("FAILURE:")) {
				statusKind = "err";
				status = "Launch failed — check the detail next to it or run start.bat manually.";
			}
			if (prefShowLog && !statusKind.equals("ok")) {
				detail = shorten(s, 95);
			}
		} else {
			if (s.contains("BUILD SUCCESSFUL")) {
				statusKind = "ok";
				status = "Mods updated — Nova + Fabric API + 9 FPS mods are in .minecraft\\mods.";
				detail = "";
			} else if (s.contains("BUILD FAILED") || s.startsWith("FAILURE:")) {
				statusKind = "err";
				status = "Install failed — see detail or run install.bat manually.";
			}
			if (prefShowLog && !s.contains("BUILD SUCCESSFUL")) {
				detail = shorten(s, 95);
			}
		}
	}

	private void onGradleExit(String t, int code) {
		if ("runClient".equals(t)) {
			busy = false;
			gameRunning = false;
			detail = "";
			if ("ok".equals(statusKind)) {
				status = "Minecraft closed.";
				statusKind = "idle";
			} else if (code == 0) {
				status = "Launch finished.";
				statusKind = "idle";
			} else {
				status = "Launch failed (exit code " + code + ").";
				statusKind = "err";
			}
			if (minimizedByUs) {
				minimizedByUs = false;
				setExtendedState(getExtendedState() & ~JFrame.ICONIFIED);
				toFront();
			}
			return;
		}
		// installClient (navadni ali pred official)
		busy = false;
		detail = "";
		reloadMods();
		if (code == 0) {
			statusKind = "ok";
			status = "Mods updated — Nova + Fabric API + 9 FPS mods are in .minecraft\\mods.";
			if ("install-official".equals(t)) {
				openOfficialAfterInstall();
			}
		} else {
			statusKind = "err";
			status = "installClient failed (exit code " + code + ").";
		}
	}

	// ------------------------------------------------------------------ input

	private void onPress(MouseEvent e) {
		if (e.getButton() != MouseEvent.BUTTON1) {
			return;
		}
		mx = e.getX();
		my = e.getY();
		for (int i = hots.size() - 1; i >= 0; i--) {
			Hot h = hots.get(i);
			if (h.has(mx, my)) {
				try {
					h.action().run();
				} catch (Throwable ignored) {
				}
				canvas.repaint();
				return;
			}
		}
		if (my < 46) {
			dragging = true;
			dragOffX = e.getXOnScreen() - getX();
			dragOffY = e.getYOnScreen() - getY();
		}
	}

	private void updateCursor() {
		for (int i = hots.size() - 1; i >= 0; i--) {
			if (hots.get(i).has(mx, my)) {
				canvas.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				return;
			}
		}
		canvas.setCursor(Cursor.getDefaultCursor());
	}

	// ------------------------------------------------------------------ zagon

	public static void run() {
		SwingUtilities.invokeLater(() -> {
			NovaLauncher l = new NovaLauncher();
			l.setVisible(true);
		});
	}
}
