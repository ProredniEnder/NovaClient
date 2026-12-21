package dev.nova.launcher;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * First-run setup wizard shown before the Nova Launcher (and via the "Nova Client Setup"
 * shortcut): lets the user choose Optimized vs Vanilla performance mode and Nova vs Vanilla
 * screens for the main menu, multiplayer and singleplayer, then installs everything.
 */
public final class SetupWizard extends JFrame {
	private static final int W = 940;
	private static final int H = 720;

	private static final Color BG = new Color(0x07, 0x0A, 0x12);
	private static final Color BG_TOP = new Color(0x0C, 0x10, 0x20);
	private static final Color PANEL = new Color(0x0F, 0x13, 0x24);
	private static final Color PANEL_ALT = new Color(0x17, 0x1C, 0x33);
	private static final Color ACCENT = new Color(0x71, 0x61, 0xF5);
	private static final Color ACCENT_L = new Color(0xA3, 0x95, 0xFF);
	private static final Color TEXT = new Color(0xF4, 0xF6, 0xFF);
	private static final Color MUTED = new Color(0x8D, 0x94, 0xB0);
	private static final Color MUTED_2 = new Color(0xB6, 0xBD, 0xD8);
	private static final Color SUCCESS = new Color(0x3D, 0xDC, 0x97);
	private static final Color DANGER = new Color(0xFF, 0x5C, 0x7A);
	private static final Color WARN = new Color(0xFF, 0xB4, 0x54);

	private static final Font F_MED;
	private static final Font F_SEMI;
	private static final Font F_BOLD;
	private static final Font F_SERIF_BI;

	static {
		F_MED = loadFont("/fonts/Nunito-Medium.ttf", "SansSerif");
		F_SEMI = loadFont("/fonts/Nunito-SemiBold.ttf", "SansSerif");
		F_BOLD = loadFont("/fonts/Nunito-ExtraBold.ttf", "SansSerif");
		F_SERIF_BI = loadFont("/fonts/CrimsonText-BoldItalic.ttf", "Serif");
	}

	private static Font loadFont(String res, String fallback) {
		try (InputStream in = SetupWizard.class.getResourceAsStream(res)) {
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

	private record Hot(int x, int y, int w, int h, Runnable action) {
		boolean has(double px, double py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	private final BufferedImage appIcon;
	private final Canvas canvas;
	private final boolean openLauncherAfter;

	private String performanceMode = "optimized";
	private boolean uiMain;
	private boolean uiMulti;
	private boolean uiSingle;
	private boolean kangetsu;

	private int state = 0; // 0 config, 1 installing, 2 done, 3 error
	private String progressMsg = "Preparing setup...";
	private String lastLog = "";
	private String errorMsg = "";
	private LauncherSetup.Result result;
	private Thread worker;
	private Timer autoOpenTimer;

	private final Map<String, Double> avals = new HashMap<>();
	private final List<Hot> hots = new ArrayList<>();
	private double mx = -1, my = -1;
	private double dt = 1.0 / 60.0;
	private long lastNs = 0L;
	private double clock = 0.0;
	private boolean dragging = false;
	private int dragOffX, dragOffY;

	public SetupWizard(boolean openLauncherAfter) {
		super("Nova Client Setup");
		this.openLauncherAfter = openLauncherAfter;
		setUndecorated(true);
		setSize(W, H);
		setLocationRelativeTo(null);
		setResizable(false);
		setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		appIcon = loadImage("/assets/icon.png");
		if (appIcon != null) {
			setIconImage(appIcon);
		}
		LauncherSetup.Choices c = LauncherSetup.loadChoices();
		performanceMode = c.performanceMode();
		uiMain = c.novaMainMenu();
		uiMulti = c.novaMultiplayer();
		uiSingle = c.novaSingleplayer();
		kangetsu = c.kangetsuLyrics();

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

			@Override
			public void mouseExited(MouseEvent e) {
				mx = -1;
				my = -1;
				canvas.repaint();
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
		addWindowListener(new WindowAdapter() {
			@Override
			public void windowOpened(WindowEvent e) {
				lastNs = System.nanoTime();
				new Timer(16, ev -> {
					long now = System.nanoTime();
					dt = Math.max(0.001, Math.min(0.05, (now - lastNs) / 1_000_000_000.0));
					lastNs = now;
					clock += dt;
					if (state == 1 || !hots.isEmpty() || state != 0) {
						canvas.repaint();
					}
				}).start();
			}
		});
	}

	public static void open(boolean openLauncherAfter) {
		SwingUtilities.invokeLater(() -> {
			try {
				SetupWizard w = new SetupWizard(openLauncherAfter);
				w.setVisible(true);
				w.toFront();
				w.requestFocus();
			} catch (Throwable t) {
				NovaLauncher.launchMainWindow();
			}
		});
	}

	private static BufferedImage loadImage(String res) {
		try (InputStream in = SetupWizard.class.getResourceAsStream(res)) {
			if (in != null) {
				return ImageIO.read(in);
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	// ------------------------------------------------------------------ support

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

	private double hv(String key, boolean hover) {
		double cur = avals.getOrDefault(key, 0.0);
		double next = cur + ((hover ? 1.0 : 0.0) - cur) * (1.0 - Math.exp(-16.0 * dt));
		if (Math.abs(next - (hover ? 1.0 : 0.0)) < 0.003) {
			next = hover ? 1.0 : 0.0;
		}
		avals.put(key, next);
		return next;
	}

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
			g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, Math.max(0, rad - 0.5) * 2, Math.max(0, rad - 0.5) * 2));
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
		text(g, s, fnt, c, x, top + g.getFontMetrics(fnt).getAscent());
	}

	private static String trimToWidth(Graphics2D g, String s, Font fnt, double maxW) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		FontMetrics fm = g.getFontMetrics(fnt);
		if (fm.stringWidth(s) <= maxW) {
			return s;
		}
		String ell = "...";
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

	private static void drawSpinner(Graphics2D g, double cx, double cy, double r, Color color) {
		g.setColor(al(color, 50));
		g.setStroke(new BasicStroke((float) Math.max(2.0, r * 0.34), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
		g.setColor(color);
		double a0 = Math.toRadians((System.currentTimeMillis() / 2.4) % 360.0);
		g.draw(new java.awt.geom.Arc2D.Double(cx - r, cy - r, r * 2, r * 2, -Math.toDegrees(a0), 100, java.awt.geom.Arc2D.OPEN));
	}

	private void hot(int x, int y, int w, int h, Runnable action) {
		hots.add(new Hot(x, y, w, h, action));
	}

	private boolean inside(double px, double py, double x, double y, double w, double h) {
		return px >= x && py >= y && px < x + w && py < y + h;
	}

	// ------------------------------------------------------------------ canvas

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
				out.setColor(Color.RED);
				out.drawString("UI error: " + t, 20, 20);
			} finally {
				out.dispose();
			}
		}
	}

	private static void applyHints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
	}

	private BufferedImage renderOffscreen() {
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

	// ------------------------------------------------------------------ UI

	private void renderUi(Graphics2D g) {
		g.setPaint(new GradientPaint(0, 0, BG_TOP, 0, H, BG));
		g.fillRect(0, 0, W, H);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(110, -30), 520f, new float[]{0f, 1f},
			new Color[]{al(ACCENT, 52), al(ACCENT, 0)}, java.awt.MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.fillRect(0, 0, W, 520);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(W - 60, H + 40), 440f, new float[]{0f, 1f},
			new Color[]{new Color(76, 141, 255, 30), new Color(76, 141, 255, 0)}, java.awt.MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.fillRect(0, 280, W, H - 280);
		g.setColor(new Color(255, 255, 255, 26));
		g.drawRect(0, 0, W - 1, H - 1);

		drawTitleBar(g);
		drawHeader(g);
		drawPerformanceSection(g);
		drawInterfaceSection(g);
		drawOptionalSection(g);
		if (state == 0 || state == 3) {
			drawInfoAndButtons(g);
		} else if (state == 1) {
			drawInstalling(g);
		} else if (state == 2) {
			drawDone(g);
		}
		if (state == 1) {
			// dim the choice cards while installing
			g.setColor(new Color(0x07, 0x0A, 0x12, 110));
			g.fillRect(0, 46, W, 528);
		}
	}

	private void drawTitleBar(Graphics2D g) {
		if (appIcon != null) {
			Shape old = g.getClip();
			g.setClip(new RoundRectangle2D.Double(20, 12, 22, 22, 7, 7));
			g.drawImage(appIcon, 20, 12, 22, 22, null);
			g.setClip(old);
		}
		textTop(g, "NOVA CLIENT SETUP", f(F_BOLD, 10.2f), new Color(0xD9, 0xDD, 0xEE), 52, 16);
		double cw = tw(g, "Nova Client 0.1.0-alpha", f(F_SEMI, 10.2f)) + 20;
		rr(g, W - 74 - cw, 11, cw, 22, 8, al(ACCENT, 40));
		textCenter(g, "Nova Client 0.1.0-alpha", f(F_SEMI, 10.2f), ACCENT_L, W - 74 - cw / 2.0, 26);
		boolean hovClose = inside(mx, my, W - 40, 9, 30, 26);
		if (hovClose) {
			rr(g, W - 40, 9, 30, 26, 8, al(DANGER, 60));
		}
		g.setColor(hovClose ? TEXT : MUTED);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new java.awt.geom.Line2D.Double(W - 30, 18, W - 20, 28));
		g.draw(new java.awt.geom.Line2D.Double(W - 20, 18, W - 30, 28));
		hot(W - 40, 9, 30, 26, () -> {
			if (state != 1) {
				dispose();
				System.exit(0);
			}
		});
	}

	private void drawHeader(Graphics2D g) {
		text(g, "Set up Nova Client", f(F_SERIF_BI, 38f), TEXT, 48, 88);
		Font sf = f(F_SEMI, 11.8f);
		textTop(g, trimToWidth(g, "Choose performance mode, Nova or vanilla screens and the optional lyrics mod — everything installs automatically.", sf, 840), sf, MUTED_2, 50, 108);
	}

	private String sectionLabelFont(Graphics2D g, String label, double x, double y) {
		textTop(g, label, f(F_BOLD, 9.2f), al(ACCENT_L, 230), x, y);
		return label;
	}

	private void drawPerformanceSection(Graphics2D g) {
		sectionLabelFont(g, "PERFORMANCE MODE", 50, 146);
		drawPerformanceCard(g, 48, 164, 270, 104, "max", "max", "Max Performance", "PVP",
			"9 perf mods + aggressive FPS Boost: 12 chunks, minimal graphics and lightweight Distant Horizons for fights.");
		drawPerformanceCard(g, 334, 164, 270, 104, "opt", "optimized", "Optimized", "RECOMMENDED",
			"9 performance mods + FPS Boost. Great FPS with normal visuals.");
		drawPerformanceCard(g, 620, 164, 270, 104, "van", "vanilla", "Vanilla", null,
			"No performance mods and no FPS Boost. Vanilla-style visuals and gameplay.");
	}

	private void drawPerformanceCard(Graphics2D g, int x, int y, int w, int h, String key, String value, String title, String badge, String desc) {
		boolean selected = value.equals(performanceMode);
		boolean hov = state != 1 && inside(mx, my, x, y, w, h);
		double v = hv(key, hov);
		Color fill = mix(al(PANEL_ALT, 230), al(mix(PANEL_ALT, ACCENT, 0.16), 242), v);
		if (selected) {
			fill = al(mix(PANEL_ALT, ACCENT, 0.14), 246);
		}
		Color border = selected ? al(ACCENT_L, 210) : mix(new Color(255, 255, 255, 30), new Color(255, 255, 255, 80), v);
		rrBox(g, x, y, w, h, 14, fill, border);
		if (selected) {
			rr(g, x - 3, y - 2, w + 6, h + 6, 17, al(ACCENT, 18));
			rrBox(g, x, y, w, h, 14, fill, border);
		}
		// radio
		double cx = x + 24, cy = y + 24;
		g.setColor(selected ? ACCENT_L : MUTED);
		g.setStroke(new BasicStroke(1.8f));
		g.draw(new Ellipse2D.Double(cx - 7, cy - 7, 14, 14));
		if (selected) {
			g.setColor(ACCENT_L);
			g.fill(new Ellipse2D.Double(cx - 3.4, cy - 3.4, 6.8, 6.8));
		}
		textTop(g, title, f(F_BOLD, 15f), selected ? TEXT : mix(MUTED_2, TEXT, v), x + 42, y + 14);
		if (badge != null) {
			Font bf = f(F_BOLD, 8.4f);
			double bw = tw(g, badge, bf) + 18;
			rrBox(g, x + w - 16 - bw, y + 14, bw, 19, 7, al(SUCCESS, 34), al(SUCCESS, 120));
			textCenter(g, badge, bf, new Color(0xB8, 0xF5, 0xDA), x + w - 16 - bw / 2.0, y + 27.2);
		}
		Font df = f(F_MED, 10.8f);
		List<String> lines = wrap(g, desc, df, w - 40);
		double dy = y + 46;
		for (int i = 0; i < Math.min(3, lines.size()); i++) {
			textTop(g, lines.get(i), df, selected ? new Color(0xD5, 0xDA, 0xEE) : MUTED, x + 22, dy + i * 15.5);
		}
		if (state != 1) {
			hot(x, y, w, h, () -> {
				performanceMode = value;
				canvas.repaint();
			});
		}
	}

	private void drawInterfaceSection(Graphics2D g) {
		sectionLabelFont(g, "GAME INTERFACE — CHOOSE NOVA OR VANILLA FOR EACH SCREEN", 50, 284);
		drawUiRow(g, 48, 302, "ui:main", "Main Menu", "Nova custom home screen with themed background and quick navigation instead of the vanilla title screen.", uiMain, true);
		drawUiRow(g, 48, 362, "ui:multi", "Multiplayer", "Nova server cards with live ping, player count, MOTD, search and custom add / edit / direct-connect dialogs.", uiMulti, false);
		drawUiRow(g, 48, 422, "ui:single", "Singleplayer", "Nova world cards with world icons, game mode, last played time, search and quick play / edit / delete actions.", uiSingle, false);
	}

	private void drawUiRow(Graphics2D g, int x, int y, String key, String title, String desc, boolean nova, boolean isMain) {
		int w = 844, h = 54;
		boolean hov = state != 1 && inside(mx, my, x, y, w, h);
		double v = hv(key + ":h", hov);
		rrBox(g, x, y, w, h, 12, mix(al(PANEL, 238), al(PANEL_ALT, 246), v),
			mix(new Color(255, 255, 255, 28), al(ACCENT_L, 140), v));
		// icon tile
		int ix = x + 14, iy = y + 9;
		rr(g, ix, iy, 36, 36, 10, al(nova ? ACCENT : MUTED, 48));
		drawRowIcon(g, isMain ? "home" : key.contains("multi") ? "multi" : "world", ix + 18, iy + 18, mix(nova ? ACCENT_L : MUTED, Color.WHITE, 0.3 + 0.4 * v));
		textTop(g, title, f(F_BOLD, 13.4f), TEXT, x + 62, y + 7);
		textTop(g, trimToWidth(g, desc, f(F_MED, 10.3f), 520), f(F_MED, 10.3f), al(MUTED, 235), x + 62, y + 26);

		// segmented control (Nova | Vanilla)
		int sw = 178, sh = 30, sx = x + w - 16 - sw, sy = y + (h - sh) / 2;
		rrBox(g, sx, sy, sw, sh, 10, al(new Color(0x0B, 0x0E, 0x1D), 230), new Color(255, 255, 255, 34));
		int half = sw / 2;
		// Nova half
		boolean hovN = state != 1 && inside(mx, my, sx, sy, half, sh);
		boolean hovV = state != 1 && inside(mx, my, sx + half, sy, half, sh);
		double vn = state == 1 ? 0.0 : hv(key + ":n", hovN);
		double vv = state == 1 ? 0.0 : hv(key + ":v", hovV);
		if (nova) {
			g.setPaint(new GradientPaint(sx, sy, ACCENT_L, sx + half, sy + sh, ACCENT));
			g.fill(new RoundRectangle2D.Double(sx + 2, sy + 2, half - 2, sh - 4, 16, 16));
		} else if (vn > 0.02) {
			rr(g, sx + 2, sy + 2, half - 2, sh - 4, 8, al(Color.WHITE, (int) (14 * vn)));
		}
		if (!nova) {
			g.setPaint(new GradientPaint(sx + half, sy, new Color(0x4A, 0x55, 0x7A), sx + sw, sy + sh, new Color(0x34, 0x3C, 0x5C)));
			g.fill(new RoundRectangle2D.Double(sx + half, sy + 2, half - 2, sh - 4, 16, 16));
		} else if (vv > 0.02) {
			rr(g, sx + half, sy + 2, half - 2, sh - 4, 8, al(Color.WHITE, (int) (14 * vv)));
		}
		Font sf = f(F_BOLD, 10.8f);
		textCenter(g, "Nova", sf, nova ? Color.WHITE : mix(MUTED, TEXT, 0.4 * vn), sx + half / 2.0, sy + 19.5);
		textCenter(g, "Vanilla", sf, !nova ? Color.WHITE : mix(MUTED, TEXT, 0.4 * vv), sx + half + half / 2.0, sy + 19.5);
		if (state != 1) {
			hot(x, y, w, h, () -> {
				if (isMain) {
					uiMain = !uiMain;
				} else if (key.contains("multi")) {
					uiMulti = !uiMulti;
				} else {
					uiSingle = !uiSingle;
				}
				canvas.repaint();
			});
			hot(sx, sy, half, sh, () -> {
				if (isMain) {
					uiMain = true;
				} else if (key.contains("multi")) {
					uiMulti = true;
				} else {
					uiSingle = true;
				}
				canvas.repaint();
			});
			hot(sx + half, sy, half, sh, () -> {
				if (isMain) {
					uiMain = false;
				} else if (key.contains("multi")) {
					uiMulti = false;
				} else {
					uiSingle = false;
				}
				canvas.repaint();
			});
		}
	}

	private void drawOptionalSection(Graphics2D g) {
		sectionLabelFont(g, "OPTIONAL MOD — SPOTIFY LYRICS", 50, 494);
		drawOptionalRow(g, 48, 512, 844, 58);
	}

	private void drawOptionalRow(Graphics2D g, int x, int y, int w, int h) {
		boolean hov = state != 1 && inside(mx, my, x, y, w, h);
		double v = hv("opt:kangetsu", hov);
		rrBox(g, x, y, w, h, 12, mix(al(PANEL, 238), al(PANEL_ALT, 246), v),
			mix(new Color(255, 255, 255, 28), al(ACCENT_L, 140), v));
		int ix = x + 14, iy = y + 11;
		rr(g, ix, iy, 36, 36, 10, al(kangetsu ? ACCENT : MUTED, 48));
		drawRowIcon(g, "music", ix + 18, iy + 18, mix(kangetsu ? ACCENT_L : MUTED, Color.WHITE, 0.3 + 0.4 * v));
		Font tf = f(F_BOLD, 13.4f);
		textTop(g, "Kangetsu Lyrics", tf, TEXT, x + 62, y + 8);
		double titleW = tw(g, "Kangetsu Lyrics", tf);
		Font bf = f(F_BOLD, 8.2f);
		double bw = tw(g, "OPTIONAL", bf) + 16;
		rrBox(g, x + 62 + titleW + 10, y + 10, bw, 18, 6, al(ACCENT, 34), al(ACCENT_L, 115));
		textCenter(g, "OPTIONAL", bf, ACCENT_L, x + 62 + titleW + 10 + bw / 2.0, y + 22.4);
		String desc = "Third-party Spotify lyrics mod by Kangetsu (ARR). Official CurseForge download, SHA-1 verified — not bundled with Nova.";
		textTop(g, trimToWidth(g, desc, f(F_MED, 10.3f), w - 62 - 100), f(F_MED, 10.3f), al(MUTED, 235), x + 62, y + 28);

		// toggle switch
		int sw = 46, sh = 26, sx = x + w - 16 - sw, sy = y + (h - sh) / 2;
		rrBox(g, sx, sy, sw, sh, 13, al(kangetsu ? ACCENT : new Color(0x2A, 0x30, 0x4A), 235),
			al(kangetsu ? ACCENT_L : Color.WHITE, kangetsu ? 150 : 45));
		double kx = kangetsu ? sx + sw - 13 : sx + 13;
		g.setColor(kangetsu ? Color.WHITE : new Color(0xB6, 0xBD, 0xD8));
		g.fill(new Ellipse2D.Double(kx - 9, sy + sh / 2.0 - 9, 18, 18));
		textRight(g, kangetsu ? "ON" : "OFF", f(F_BOLD, 9.6f), kangetsu ? ACCENT_L : MUTED, sx - 10, sy + 17.5);
		if (state != 1) {
			Runnable toggle = () -> {
				kangetsu = !kangetsu;
				canvas.repaint();
			};
			hot(x, y, w, h, toggle);
			hot(sx, sy, sw, sh, toggle);
		}
	}

	private void drawRowIcon(Graphics2D g, String kind, double cx, double cy, Color c) {
		g.setColor(c);
		g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		double h = 8;
		switch (kind) {
			case "home" -> {
				Path2D p = new Path2D.Double();
				p.moveTo(cx - h, cy + 1);
				p.lineTo(cx, cy - h);
				p.lineTo(cx + h, cy + 1);
				p.lineTo(cx + h * 0.7, cy + 1);
				p.lineTo(cx + h * 0.7, cy + h);
				p.lineTo(cx - h * 0.7, cy + h);
				p.lineTo(cx - h * 0.7, cy + 1);
				p.closePath();
				g.draw(p);
			}
			case "multi" -> {
				g.draw(new Ellipse2D.Double(cx - h, cy - h, 16, 16));
				g.draw(new java.awt.geom.Line2D.Double(cx - 4.5, cy + 0.5, cx + 4.5, cy + 0.5));
				g.draw(new java.awt.geom.Line2D.Double(cx, cy - 4, cx, cy + 5));
			}
			case "music" -> {
				g.fill(new Ellipse2D.Double(cx - 8, cy + 1, 8, 6));
				g.fill(new Ellipse2D.Double(cx + 1, cy - 2, 8, 6));
				g.draw(new java.awt.geom.Line2D.Double(cx - 1, cy + 4, cx - 1, cy - 8));
				g.draw(new java.awt.geom.Line2D.Double(cx + 8, cy + 1, cx + 8, cy - 10));
				g.draw(new java.awt.geom.Line2D.Double(cx - 1, cy - 8, cx + 8, cy - 10));
				g.draw(new java.awt.geom.Line2D.Double(cx - 1, cy - 4, cx + 8, cy - 6));
			}
			default -> {
				g.draw(new RoundRectangle2D.Double(cx - h, cy - h + 1, 16, 14, 4, 4));
				g.draw(new java.awt.geom.Line2D.Double(cx - 4, cy - 1, cx + 4, cy - 1));
				g.draw(new java.awt.geom.Line2D.Double(cx - 4, cy + 3, cx + 1, cy + 3));
			}
		}
	}

	private void drawInfoAndButtons(Graphics2D g) {
		int x = 48, y = 582, w = 844, h = 54;
		rrBox(g, x, y, w, h, 12, al(new Color(0x0C, 0x10, 0x21), 235), new Color(255, 255, 255, 24));
		Font f1 = f(F_BOLD, 11.2f);
		Font f2 = f(F_MED, 10.3f);
		String l1 = "Auto setup installs Fabric 26.2, Nova Client, Fabric API and your optional choices into Minecraft (no Java or Fabric installer needed).";
		String perfLine = "max".equals(performanceMode)
			? "Max Performance (PvP): 9 perf mods + aggressive FPS Boost + minimal graphics"
			: ("optimized".equals(performanceMode)
				? "Optimized: + 9 performance mods and FPS Boost"
				: "Vanilla mode: no performance mods and no FPS Boost");
		String l2 = perfLine
			+ " · Kangetsu Lyrics: " + (kangetsu ? "included (official download)" : "skipped") + ".";
		textTop(g, trimToWidth(g, l1, f1, w - 36), f1, new Color(0xE2, 0xE5, 0xF5), x + 16, y + 7);
		if (state == 3) {
			Font ef = f(F_BOLD, 10.6f);
			textTop(g, trimToWidth(g, "Setup failed: " + errorMsg, ef, w - 36), ef, new Color(0xFF, 0x9F, 0xB2), x + 16, y + 27);
		} else {
			textTop(g, trimToWidth(g, l2, f2, w - 36), f2, !"vanilla".equals(performanceMode) ? new Color(0x9A, 0xE6, 0xC4) : new Color(0xF2, 0xD2, 0xB4), x + 16, y + 27);
		}

		// secondary button: reset recommended
		drawButton(g, "reset", 48, 654, 190, 42, "Use recommended", f(F_SEMI, 12.2f), 0, true, () -> {
			performanceMode = "optimized";
			uiMain = true;
			uiMulti = true;
			uiSingle = true;
			kangetsu = true;
			canvas.repaint();
		});
		if (state == 3) {
			drawButton(g, "openany", 578, 654, 138, 42, "Open Launcher", f(F_SEMI, 11.6f), 0, true, this::openLauncherAnyway);
			drawButton(g, "retry", 726, 654, 166, 42, "Retry Setup", f(F_BOLD, 12.6f), 1, true, this::startInstall);
		} else {
			drawButton(g, "install", 652, 654, 240, 42, "Install & Continue", f(F_BOLD, 13.4f), 1, true, this::startInstall);
		}
	}

	private void drawInstalling(Graphics2D g) {
		int x = 48, y = 574, w = 844, h = 124;
		rrBox(g, x, y, w, h, 14, al(new Color(0x0C, 0x10, 0x21), 250), al(ACCENT_L, 150));
		drawSpinner(g, x + 34, y + 34, 10, ACCENT_L);
		textTop(g, "Installing Nova Client...", f(F_BOLD, 15f), TEXT, x + 60, y + 15);
		textTop(g, trimToWidth(g, progressMsg, f(F_SEMI, 11.2f), w - 90), f(F_SEMI, 11.2f), MUTED_2, x + 60, y + 38);
		// indeterminate progress bar
		int bx = x + 26, by = y + 72, bw = w - 52, bh = 6;
		rr(g, bx, by, bw, bh, 3, al(Color.WHITE, 22));
		int seg = 150;
		double t = (System.currentTimeMillis() % 1500L) / 1500.0;
		int px = bx + (int) Math.round((bw + seg) * t) - seg;
		int x1 = Math.max(bx, px);
		int x2 = Math.min(bx + bw, px + seg);
		if (x2 > x1) {
			g.setPaint(new GradientPaint(x1, 0, al(ACCENT, 40), (x1 + x2) / 2f, 0, ACCENT_L));
			g.fill(new RoundRectangle2D.Double(x1, by, x2 - x1, bh, 6, 6));
		}
		textTop(g, trimToWidth(g, lastLog == null ? "" : lastLog, f(F_MED, 10.4f), w - 90), f(F_MED, 10.4f), al(MUTED, 220), x + 60, y + 91);
		textRight(g, "Do not close this window", f(F_SEMI, 10.2f), al(WARN, 215), x + w - 24, y + 101);
	}

	private void drawDone(Graphics2D g) {
		int x = 48, y = 574, w = 844, h = 124;
		rrBox(g, x, y, w, h, 14, al(new Color(0x0C, 0x10, 0x21), 250), al(SUCCESS, 160));
		rr(g, x + 22, y + 22, 28, 28, 9, al(SUCCESS, 40));
		drawCheck(g, x + 36, y + 36, 16, SUCCESS);
		textTop(g, "You're all set!", f(F_BOLD, 16f), TEXT, x + 64, y + 16);
		int mods = result == null ? 0 : result.mods();
		String ready = "Fabric 26.2, Nova Client and Fabric API" + (mods > 0 ? " + " + mods + " performance mods" : " (Vanilla mode, no performance mods)")
			+ " + Kangetsu Lyrics: " + (kangetsu ? "included" : "skipped") + ".";
		textTop(g, trimToWidth(g, ready, f(F_SEMI, 11.2f), w - 90), f(F_SEMI, 11.2f), MUTED_2, x + 64, y + 42);
		String screens = "Interface: Main Menu " + (uiMain ? "Nova" : "Vanilla") + " • Multiplayer " + (uiMulti ? "Nova" : "Vanilla") + " • Singleplayer " + (uiSingle ? "Nova" : "Vanilla");
		textTop(g, screens, f(F_MED, 10.6f), al(ACCENT_L, 235), x + 64, y + 63);
		textTop(g, "Opening Nova Launcher...", f(F_MED, 10.6f), al(MUTED, 225), x + 64, y + 85);
		drawButton(g, "opennow", 650, y + 74, 176, 34, "Open Now", f(F_BOLD, 12f), 1, true, this::openMainLauncher);
	}

	private void drawCheck(Graphics2D g, double cx, double cy, double size, Color c) {
		g.setColor(c);
		g.setStroke(new BasicStroke((float) Math.max(1.8, size * 0.15), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Path2D p = new Path2D.Double();
		p.moveTo(cx - size * 0.36, cy + size * 0.02);
		p.lineTo(cx - size * 0.08, cy + size * 0.30);
		p.lineTo(cx + size * 0.40, cy - size * 0.30);
		g.draw(p);
	}

	private void drawButton(Graphics2D g, String key, int x, int y, int w, int h, String label, Font fnt, int style, boolean enabled, Runnable action) {
		boolean hov = enabled && inside(mx, my, x, y, w, h);
		double v = hv("btn:" + key, hov);
		if (style == 1) {
			if (enabled) {
				rr(g, x - 5, y - 2, w + 10, h + 8, 16, al(ACCENT, (int) (16 + 30 * v)));
			}
			Color c1 = enabled ? mix(ACCENT_L, new Color(0xBB, 0xB0, 0xFF), v * 0.5) : new Color(0x4A, 0x45, 0x70);
			Color c2 = enabled ? mix(ACCENT, ACCENT_L, v * 0.35) : new Color(0x3A, 0x36, 0x5C);
			g.setPaint(new GradientPaint(x, y, c1, x + w, y + h, c2));
			g.fill(new RoundRectangle2D.Double(x, y, w, h, 16, 16));
			g.setColor(new Color(255, 255, 255, enabled ? 50 : 20));
			g.setStroke(new BasicStroke(1f));
			g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, 15, 15));
		} else {
			rrBox(g, x, y, w, h, 10, mix(al(new Color(0x11, 0x15, 0x2B), 230), al(new Color(0x1E, 0x22, 0x44), 242), v),
				mix(new Color(255, 255, 255, 38), al(ACCENT_L, 170), v));
		}
		Color fg = style == 1 ? (enabled ? Color.WHITE : new Color(0xC9, 0xC4, 0xE8)) : mix(MUTED_2, Color.WHITE, v);
		textCenter(g, label, fnt, fg, x + w / 2.0, y + h / 2.0 + 4.8);
		if (enabled) {
			hot(x, y, w, h, action);
		}
	}

	// ------------------------------------------------------------------ actions

	private void startInstall() {
		if (state == 1) {
			return;
		}
		LauncherSetup.saveChoices(performanceMode, uiMain, uiMulti, uiSingle, kangetsu);
		state = 1;
		errorMsg = "";
		progressMsg = "Preparing setup...";
		lastLog = "";
		canvas.repaint();
		worker = new Thread(() -> {
			try {
				LauncherSetup.Result res = LauncherSetup.installAll(msg -> SwingUtilities.invokeLater(() -> {
					progressMsg = msg;
					lastLog = msg;
					canvas.repaint();
				}));
				SwingUtilities.invokeLater(() -> onSuccess(res));
			} catch (Throwable t) {
				String m = t.getMessage();
				if (m == null || m.isBlank()) {
					m = t.toString();
				}
				String err = m;
				SwingUtilities.invokeLater(() -> onError(err));
			}
		}, "Nova-SetupWizard");
		worker.setDaemon(true);
		worker.start();
	}

	private void onSuccess(LauncherSetup.Result res) {
		this.result = res;
		state = 2;
		Properties p = LauncherTasks.loadPrefs();
		p.setProperty("setupDone", "true");
		LauncherTasks.savePrefs(p);
		canvas.repaint();
		if (openLauncherAfter) {
			if (autoOpenTimer != null) {
				autoOpenTimer.stop();
			}
			autoOpenTimer = new Timer(1100, e -> openMainLauncher());
			autoOpenTimer.setRepeats(false);
			autoOpenTimer.start();
		}
	}

	private void onError(String err) {
		errorMsg = err;
		state = 3;
		canvas.repaint();
	}

	private void markDoneAndOpen() {
		Properties p = LauncherTasks.loadPrefs();
		p.setProperty("setupDone", "true");
		LauncherTasks.savePrefs(p);
		openMainLauncher();
	}

	private void openLauncherAnyway() {
		markDoneAndOpen();
	}

	private void openMainLauncher() {
		if (autoOpenTimer != null) {
			autoOpenTimer.stop();
			autoOpenTimer = null;
		}
		if (state == 2 || state == 3) {
			Properties p = LauncherTasks.loadPrefs();
			if (state == 2) {
				p.setProperty("setupDone", "true");
				LauncherTasks.savePrefs(p);
			}
		}
		dispose();
		NovaLauncher.launchMainWindow();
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
					h.action.run();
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

	/** Diagnostic screenshot hook: -Dnova.setup.shot=path (optional -Dnova.setup.state=config|installing|done|error). */
	public static void renderShot(String file) {
		try {
			SetupWizard w = new SetupWizard(false);
			String st = System.getProperty("nova.setup.state", "config");
			if ("installing".equalsIgnoreCase(st)) {
				w.state = 1;
				w.progressMsg = "Downloading Sodium (4/10)...";
				w.lastLog = "Checking Fabric 26.2 profile...";
			} else if ("done".equalsIgnoreCase(st)) {
				w.state = 2;
				w.result = new LauncherSetup.Result("fabric-loader-0.20.1-26.2", "", 9, 10, 10);
			} else if ("error".equalsIgnoreCase(st)) {
				w.state = 3;
				w.errorMsg = "Minecraft is running - close the game before updating mods.";
			}
			Path out = java.nio.file.Paths.get(file);
			if (out.getParent() != null) {
				Files.createDirectories(out.getParent());
			}
			ImageIO.write(w.renderOffscreen(), "png", out.toFile());
			w.dispose();
		} catch (Throwable t) {
			t.printStackTrace();
		}
		System.exit(0);
	}
}
