package dev.nova.client.ui;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.module.impl.donut.BaseHunterModule;
import dev.nova.client.module.impl.donut.SusChunksModule;
import dev.nova.client.render.Render2D;
import dev.nova.client.world.BaseStore;
import dev.nova.client.world.SusChunk;
import dev.nova.client.world.SusChunkStore;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2fStack;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * World overlay for Base Finding:
 *  - 3D boxes around suspicious chunks / BaseHunter bases,
 *  - a detailed "focus panel" (top-center) for the flagged chunk you are looking at:
 *    chance-ring (percent / score), base label, distance + direction, coordinates and
 *    the point breakdown,
 *  - a compact anchored card for the nearest finding and an edge arrow when it is off-screen,
 *  - a pill above the hotbar.
 * Respects the global UI Scale.
 */
public final class SusChunkOverlay {
	private static final int[][] EDGES = {
		{0, 1}, {1, 3}, {3, 2}, {2, 0},
		{4, 5}, {5, 7}, {7, 6}, {6, 4},
		{0, 4}, {1, 5}, {2, 6}, {3, 7}
	};
	/** BaseHunter findings use a blue/cyan colour so they are distinguishable from Sus Chunks. */
	private static final int BASE_COLOR = 0xFF66C7FF;
	private static final double MAX_BOX_DIST = 256.0;
	/** Category colours: machines, storage, built blocks, light, farms. */
	private static final int[] CAT_COLORS = {0xFFFF7A93, 0xFF7FD1FF, 0xFFFFC46B, 0xFFFFE07A, 0xFF8BE8A8};
	private static final String[] CAT_SHORT = {"machines", "storage", "built", "light", "farms"};

	private static final class Nearest {
		SusChunk sus;
		BaseStore.BaseEntry base;
		double x;
		double z;
		double minY;
		double maxY;
		double dist;
		String where = "";

		int chunkX() {
			return sus != null ? sus.chunkX : base.chunkX;
		}

		int chunkZ() {
			return sus != null ? sus.chunkZ : base.chunkZ;
		}

		int color() {
			return sus != null ? SusChunk.colorFor(sus.percent) : BASE_COLOR;
		}

		String pillTitle() {
			return sus != null ? "Base " + sus.percent + "%" : "Base " + base.score;
		}
	}

	private SusChunkOverlay() {
	}

	private static Nearest fromSus(SusChunk c, double px, double pz) {
		Nearest n = new Nearest();
		n.sus = c;
		n.x = c.x;
		n.z = c.z;
		n.minY = c.minY;
		n.maxY = c.maxY;
		n.dist = Math.hypot(c.x - px, c.z - pz);
		return n;
	}

	private static Nearest fromBase(BaseStore.BaseEntry b, double px, double pz) {
		Nearest n = new Nearest();
		n.base = b;
		n.x = b.x;
		n.z = b.z;
		n.minY = b.minY;
		n.maxY = b.maxY;
		n.dist = Math.hypot(b.x - px, b.z - pz);
		return n;
	}

	private static boolean sameFinding(Nearest a, Nearest b) {
		return a != null && b != null && (a.sus != null) == (b.sus != null) && a.chunkX() == b.chunkX() && a.chunkZ() == b.chunkZ();
	}

	public static void render(GuiGraphicsExtractor g, Font font) {
		boolean susOn = SusChunksModule.isActive();
		boolean baseOn = BaseHunterModule.isActive();
		if (!susOn && !baseOn) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.gameRenderer == null) {
			return;
		}
		String dim = BaseStore.currentDimension();
		List<SusChunk> sus = susOn ? SusChunkStore.snapshot(dim) : List.of();
		Set<Long> susKeys = new HashSet<>();
		for (SusChunk c : sus) {
			susKeys.add(SusChunkStore.key(c.chunkX, c.chunkZ));
		}
		List<BaseStore.BaseEntry> bases = new ArrayList<>();
		if (baseOn) {
			// Only nearby bases (same 512m limit as Base Radar); old saved bases thousands of blocks away
			// must never be shown as a card / pill / arrow while the player is somewhere else.
			for (BaseStore.BaseEntry b : BaseStore.nearby(dim, mc.player.getX(), mc.player.getZ(), BaseStore.MAX_NEARBY_DISTANCE)) {
				if (susKeys.contains(SusChunkStore.key(b.chunkX, b.chunkZ))) {
					continue;
				}
				bases.add(b);
			}
		}
		if (sus.isEmpty() && bases.isEmpty()) {
			return;
		}
		float us = ConfigManager.uiScale;
		if (us < 0.1f) {
			us = 1f;
		}
		int gw = g.guiWidth();
		int gh = g.guiHeight();
		Camera cam = mc.gameRenderer.mainCamera();
		Vec3 cp = cam.position();
		Vector3fc fw = cam.forwardVector();
		Vector3fc upv = cam.upVector();
		Vector3fc lf = cam.leftVector();
		double fx = fw.x(), fy = fw.y(), fz = fw.z();
		double ux = upv.x(), uy = upv.y(), uz = upv.z();
		double rx = -lf.x(), ry = -lf.y(), rz = -lf.z();
		float fov = 70f;
		try {
			fov = cam.getFov();
		} catch (Throwable ignored) {
		}
		if (fov < 10f || fov > 150f) {
			fov = 70f;
		}
		double tanHalf = Math.tan(Math.toRadians(fov) * 0.5);
		double aspect = gw / (double) Math.max(1, gh);
		double px = mc.player.getX();
		double pz = mc.player.getZ();

		Nearest target = null;
		for (SusChunk c : sus) {
			double d = Math.hypot(c.x - px, c.z - pz);
			if (target == null || d < target.dist) {
				target = fromSus(c, px, pz);
			}
		}
		for (BaseStore.BaseEntry b : bases) {
			double d = Math.hypot(b.x - px, b.z - pz);
			if (target == null || d < target.dist) {
				target = fromBase(b, px, pz);
			}
		}

		// which flagged chunk is the player looking at? (ray vs. the chunk column)
		Nearest focus = raycastFinding(sus, bases, cp, fx, fy, fz, px, pz);

		if (susOn && SusChunksModule.showBoxes()) {
			for (SusChunk c : sus) {
				if (Math.hypot(c.x - px, c.z - pz) > MAX_BOX_DIST) {
					continue;
				}
				boolean hl = focus != null && focus.sus == c;
				drawBox(g, c.chunkX, c.chunkZ, c.minY, c.maxY, SusChunk.colorFor(c.percent), hl, cp,
					rx, ry, rz, ux, uy, uz, fx, fy, fz, tanHalf, aspect, gw, gh, us);
			}
		}
		if (baseOn) {
			for (BaseStore.BaseEntry b : bases) {
				if (Math.hypot(b.x - px, b.z - pz) > MAX_BOX_DIST) {
					continue;
				}
				boolean hl = focus != null && focus.base == b;
				drawBox(g, b.chunkX, b.chunkZ, b.minY, b.maxY, BASE_COLOR, hl, cp,
					rx, ry, rz, ux, uy, uz, fx, fy, fz, tanHalf, aspect, gw, gh, us);
			}
		}

		// compact info for the chunk under the crosshair (BaseHunter chip is deliberately tiny)
		if (focus != null) {
			focus.where = BaseStore.formatDistance(focus.dist) + " " + BaseStore.compass(focus.x - px, focus.z - pz);
			if (focus.base != null) {
				drawBaseFocusChip(g, focus, gw, gh, us);
			} else {
				drawFocusPanel(g, focus, gw, gh, us);
			}
		}

		if (target == null) {
			return;
		}
		target.where = BaseStore.formatDistance(target.dist) + " " + BaseStore.compass(target.x - px, target.z - pz);
		boolean focused = sameFinding(target, focus);
		boolean wantCard = target.sus != null ? SusChunksModule.showCard() : true;
		boolean wantPill = target.sus != null ? SusChunksModule.showPill() : true;
		double yMid = (Math.max(target.minY - 1, -64) + Math.min(target.maxY + 1, 120)) * 0.5;

		// camera-space vector to the target (for card anchoring + off-screen arrow)
		double tx = target.x - cp.x;
		double ty = yMid - cp.y;
		double tz = target.z - cp.z;
		double vx = tx * rx + ty * ry + tz * rz;
		double vy = tx * ux + ty * uy + tz * uz;
		double vz = tx * fx + ty * fy + tz * fz;
		double[] p = project(target.x, yMid, target.z, cp, rx, ry, rz, ux, uy, uz, fx, fy, fz, tanHalf, aspect, gw, gh);
		boolean onScreen = p != null && p[0] > -50 && p[0] < gw + 50 && p[1] > -50 && p[1] < gh + 50;

		if (onScreen) {
			if (wantCard && !focused) {
				if (target.sus != null) {
					drawCard(g, target.sus, target.where, p[0], p[1], gw, gh, us);
				} else {
					drawBaseCard(g, target.base, target.where, p[0], p[1], gw, gh, us);
				}
			}
		} else if (!focused) {
			drawOffscreenArrow(g, vx, vy, vz, target.pillTitle() + " · " + target.where, target.color(), gw, gh, us);
		}
		if (wantPill) {
			if (target.sus != null) {
				drawPill(g, target.sus, target.where, gw, gh, us);
			} else {
				drawBasePill(g, target.base, target.where, gw, gh, us);
			}
		}
	}

	// ------------------------------------------------------------------ look-at ray

	private static Nearest raycastFinding(List<SusChunk> sus, List<BaseStore.BaseEntry> bases, Vec3 o,
											double dx, double dy, double dz, double px, double pz) {
		Nearest best = null;
		double bestT = MAX_BOX_DIST;
		for (SusChunk c : sus) {
			double t = rayColumn(o, dx, dy, dz, c.chunkX, c.chunkZ, c.minY, c.maxY);
			if (t >= 0 && t < bestT) {
				bestT = t;
				best = fromSus(c, px, pz);
			}
		}
		for (BaseStore.BaseEntry b : bases) {
			double t = rayColumn(o, dx, dy, dz, b.chunkX, b.chunkZ, b.minY, b.maxY);
			if (t >= 0 && t < bestT) {
				bestT = t;
				best = fromBase(b, px, pz);
			}
		}
		return best;
	}

	/**
	 * Ray vs. chunk column: 16x16 horizontal bounds, vertical from -64 up to maxY+40 (so looking at
	 * the ground above an underground base counts as looking at that chunk, but looking at the sky
	 * does not). Returns the hit distance in blocks, or -1.
	 */
	private static double rayColumn(Vec3 o, double dx, double dy, double dz, int chunkX, int chunkZ, double minY, double maxY) {
		double x0 = chunkX << 4;
		double z0 = chunkZ << 4;
		double x1 = x0 + 16.0;
		double z1 = z0 + 16.0;
		double y0 = -64.0;
		double y1 = Math.min(319.0, Math.max(maxY + 40.0, 96.0));
		double t = rayBox(o, dx, dy, dz, x0, y0, z0, x1, y1, z1);
		if (t < 0) {
			return -1;
		}
		if (t <= 0.001) {
			// camera is inside the chunk column: count it only when looking down or straight at the base box
			double tc = rayBox(o, dx, dy, dz, x0, Math.max(-64.0, minY - 2.0), z0, x1, Math.min(319.0, maxY + 4.0), z1);
			if (tc < 0 && dy > -0.08) {
				return -1;
			}
		}
		return t;
	}

	private static double rayBox(Vec3 o, double dx, double dy, double dz,
									double x0, double y0, double z0, double x1, double y1, double z1) {
		double tmin = 0.0;
		double tmax = Double.MAX_VALUE;
		double[] r = slab(o.x, dx, x0, x1, tmin, tmax);
		if (r == null) return -1;
		tmin = r[0]; tmax = r[1];
		r = slab(o.y, dy, y0, y1, tmin, tmax);
		if (r == null) return -1;
		tmin = r[0]; tmax = r[1];
		r = slab(o.z, dz, z0, z1, tmin, tmax);
		if (r == null) return -1;
		tmin = r[0]; tmax = r[1];
		if (tmax < 0) return -1;
		return Math.max(0.0, tmin);
	}

	private static double[] slab(double o, double d, double lo, double hi, double tmin, double tmax) {
		if (Math.abs(d) < 1.0E-9) {
			if (o < lo || o > hi) return null;
			return new double[]{tmin, tmax};
		}
		double t1 = (lo - o) / d;
		double t2 = (hi - o) / d;
		if (t1 > t2) {
			double tmp = t1; t1 = t2; t2 = tmp;
		}
		tmin = Math.max(tmin, t1);
		tmax = Math.min(tmax, t2);
		if (tmin > tmax) return null;
		return new double[]{tmin, tmax};
	}

	// ------------------------------------------------------------------ focus panel (look-at UI)

	/** Tiny top-center BaseHunter chip: score + distance/direction + coordinates, nothing else. */
	private static void drawBaseFocusChip(GuiGraphicsExtractor g, Nearest f, int gw, int gh, float us) {
		BaseStore.BaseEntry b = f.base;
		int W = 140;
		int H = 23;
		float ws = W * us;
		int px = (int) Math.round((gw - ws) / 2.0);
		if (px < 6) px = 6;
		int py = Math.round(5 * us);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(px, py);
			pose.scale(us, us);
			Render2D.shadow(g, 0, 0, W, H, 5, 2, 0x80000000);
			Render2D.roundedBox(g, 0, 0, W, H, 5, 0xEE0C1020, Render2D.withAlpha(BASE_COLOR, 0x90));
			Render2D.roundedRect(g, 5, 5, 2, H - 10, 1, BASE_COLOR);
			Fonts.SMALL_BOLD.draw(g, "BASEHUNTER " + b.score, 11, 4, Render2D.lighten(BASE_COLOR, 0.25f));
			Fonts.SMALL_BOLD.drawRight(g, f.where, W - 6, 4, 0xFFFFFFFF);
			String coords = "X " + b.x + "  Y " + b.minY + ".." + b.maxY + "  Z " + b.z;
			Fonts.SMALL.draw(g, Fonts.SMALL.trim(coords, W - 18), 11, 13, Render2D.withAlpha(0xC9D1E3, 0xB8));
		} finally {
			pose.popMatrix();
		}
	}

	private static void drawFocusPanel(GuiGraphicsExtractor g, Nearest f, int gw, int gh, float us) {
		int W = 252;
		int H = 86;
		float ws = W * us;
		int px = (int) Math.round((gw - ws) / 2.0);
		if (px < 6) px = 6;
		int py = Math.round(12 * us);
		int color = f.color();
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(px, py);
			pose.scale(us, us);
			Render2D.shadow(g, 0, 0, W, H, 10, 4, 0xA0000000);
			Render2D.roundedBox(g, 0, 0, W, H, 10, 0xF20C1020, Render2D.withAlpha(color, 0xB8));
			Render2D.roundedRect(g, 12, 0, 46, 2, 1, Render2D.withAlpha(color, 0xEE));

			// ring with the chance / score
			int ringCx = 40;
			int ringCy = 44;
			int pct = f.sus != null ? f.sus.percent : Math.max(0, Math.min(100, Math.round(f.base.score * 100f / 40f)));
			drawRing(g, ringCx, ringCy, 22, 4, pct, color);
			if (f.sus != null) {
				Fonts.LABEL.drawCentered(g, f.sus.percent + "%", ringCx, ringCy - 9, 0xFFFFFFFF);
				Fonts.SMALL_BOLD.drawCentered(g, "BASE", ringCx, ringCy + 4, Render2D.withAlpha(0xC9D1E3, 0xB8));
			} else {
				Fonts.LABEL.drawCentered(g, String.valueOf(f.base.score), ringCx, ringCy - 9, 0xFFFFFFFF);
				Fonts.SMALL_BOLD.drawCentered(g, "SCORE", ringCx, ringCy + 4, Render2D.withAlpha(0xC9D1E3, 0xB8));
			}

			int rx = 74;
			int rw = W - rx - 12;
			if (f.sus != null) {
				SusChunk c = f.sus;
				Fonts.SMALL_BOLD.draw(g, "SUSPICIOUS CHUNK", rx, 10, Render2D.lighten(color, 0.25f));
				String label = c.label;
				int lw = Fonts.SMALL_BOLD.width(label) + 14;
				int lx = W - 12 - lw;
				Render2D.roundedRect(g, lx, 7, lw, 12, 6, Render2D.withAlpha(color, 0x33));
				Fonts.SMALL_BOLD.drawCentered(g, label, lx + lw / 2, 9, Render2D.lighten(color, 0.35f));
				// distance + chunk coords
				Fonts.BOLD.draw(g, f.where, rx, 24, 0xFFFFFFFF);
				Fonts.SMALL.drawRight(g, "Chunk " + c.chunkX + ", " + c.chunkZ, W - 12, 26, Render2D.withAlpha(0xC9D1E3, 0xAA));
				String coords = "X " + c.x + "   Y " + c.minY + " .. " + c.maxY + "   Z " + c.z;
				Fonts.SMALL.draw(g, coords, rx, 37, Render2D.withAlpha(0xC9D1E3, 0xB8));
				Render2D.fill(g, rx, 48, rw, 1, Render2D.withAlpha(0xFFFFFF, 0x16));
				// breakdown (2 columns)
				List<int[]> bd = c.breakdown();
				int colW = rw / 2;
				int shown = Math.min(4, bd.size());
				for (int i = 0; i < shown; i++) {
					int[] e = bd.get(i);
					int col = i % 2;
					int row = i / 2;
					int x = rx + col * colW;
					int y = 54 + row * 13;
					int catCol = CAT_COLORS[e[0] % CAT_COLORS.length];
					Render2D.roundedRect(g, x, y + 3, 4, 4, 2, catCol);
					String pts = "+" + e[1];
					Fonts.SMALL_BOLD.draw(g, pts, x + 8, y + 1, 0xFFFFFFFF);
					Fonts.SMALL.draw(g, CAT_SHORT[e[0] % CAT_SHORT.length], x + 8 + Fonts.SMALL_BOLD.width(pts) + 4, y + 1, Render2D.withAlpha(0xC9D1E3, 0xCC));
					Fonts.SMALL_BOLD.drawRight(g, String.valueOf(e[2]), x + colW - 8, y + 1, Render2D.withAlpha(0xE8EBF8, 0xE0));
				}
				if (bd.isEmpty()) {
					Fonts.SMALL.draw(g, "No block breakdown available.", rx, 56, Render2D.withAlpha(0xC9D1E3, 0xB0));
				}
			} else {
				BaseStore.BaseEntry b = f.base;
				Fonts.SMALL_BOLD.draw(g, "BASEHUNTER", rx, 10, Render2D.lighten(BASE_COLOR, 0.25f));
				String label = "Base";
				int lw = Fonts.SMALL_BOLD.width(label) + 14;
				int lx = W - 12 - lw;
				Render2D.roundedRect(g, lx, 7, lw, 12, 6, Render2D.withAlpha(BASE_COLOR, 0x33));
				Fonts.SMALL_BOLD.drawCentered(g, label, lx + lw / 2, 9, Render2D.lighten(BASE_COLOR, 0x35f));
				Fonts.BOLD.draw(g, f.where, rx, 24, 0xFFFFFFFF);
				Fonts.SMALL.drawRight(g, "Chunk " + b.chunkX + ", " + b.chunkZ, W - 12, 26, Render2D.withAlpha(0xC9D1E3, 0xAA));
				String coords = "X " + b.x + "   Y " + b.minY + " .. " + b.maxY + "   Z " + b.z;
				Fonts.SMALL.draw(g, coords, rx, 37, Render2D.withAlpha(0xC9D1E3, 0xB8));
				Render2D.fill(g, rx, 48, rw, 1, Render2D.withAlpha(0xFFFFFF, 0x16));
				String sig = b.signals == null || b.signals.isBlank() ? "Base potential flagged" : b.signals;
				List<String> lines = wrapComma(sig, rw - 2, 2);
				for (int i = 0; i < lines.size(); i++) {
					Fonts.BOLD.draw(g, lines.get(i), rx, 54 + i * 12, 0xFFFFFFFF);
				}
				Render2D.roundedRect(g, rx, 76 - 2, 4, 4, 2, BASE_COLOR);
				Fonts.SMALL_BOLD.draw(g, "score " + b.score + " / 40", rx + 8, 74, BASE_COLOR);
			}
		} finally {
			pose.popMatrix();
		}
	}

	private static void drawRing(GuiGraphicsExtractor g, int cx, int cy, int r, int thickness, int pct, int color) {
		pct = Math.max(0, Math.min(100, pct));
		int segs = 56;
		int active = Math.round(segs * pct / 100f);
		double segLen = Math.max(2.0, Math.ceil(2 * Math.PI * r / segs) + 1);
		int len = (int) segLen;
		int gap = 1;
		Matrix3x2fStack pose = g.pose();
		for (int i = 0; i < segs; i++) {
			double a = -Math.PI / 2 + (i + 0.5) * (2 * Math.PI / segs);
			float sx = (float) (cx + Math.cos(a) * r);
			float sy = (float) (cy + Math.sin(a) * r);
			pose.pushMatrix();
			try {
				pose.translate(sx, sy);
				pose.rotate((float) (a + Math.PI / 2));
				if (i < active) {
					int col = Render2D.withAlpha(color, 0xFF);
					g.fill(-len / 2, -thickness / 2, len - gap, thickness, col);
					g.fill(-len / 2, -thickness / 2, len - gap, 1, Render2D.withAlpha(Render2D.lighten(color, 0.5f), 0x90));
				} else {
					g.fill(-len / 2, -thickness / 2, len - gap, thickness, Render2D.withAlpha(0xFFFFFF, 0x20));
				}
			} finally {
				pose.popMatrix();
			}
		}
	}

	private static List<String> wrapComma(String s, int maxWidth, int maxLines) {
		List<String> out = new ArrayList<>();
		if (s == null || s.isBlank()) {
			return out;
		}
		String[] parts = s.split(", ");
		String cur = "";
		for (int i = 0; i < parts.length; i++) {
			String p = parts[i];
			String cand = cur.isEmpty() ? p : cur + ", " + p;
			if (cur.isEmpty() || Fonts.BOLD.width(cand) <= maxWidth) {
				cur = cand;
			} else {
				out.add(cur);
				cur = p;
				if (out.size() == maxLines - 1) {
					StringBuilder rest = new StringBuilder(cur);
					for (int j = i + 1; j < parts.length; j++) {
						rest.append(", ").append(parts[j]);
					}
					cur = rest.toString();
					break;
				}
			}
		}
		if (!cur.isEmpty() && out.size() < maxLines) {
			out.add(cur);
		}
		for (int i = 0; i < out.size(); i++) {
			out.set(i, Fonts.BOLD.trim(out.get(i), maxWidth));
		}
		return out;
	}

	// ------------------------------------------------------------------ projection / boxes

	private static double[] project(double wx, double wy, double wz, Vec3 cp,
									double rx, double ry, double rz, double ux, double uy, double uz,
									double fx, double fy, double fz, double tanHalf, double aspect, int gw, int gh) {
		double dx = wx - cp.x;
		double dy = wy - cp.y;
		double dz = wz - cp.z;
		double vx = dx * rx + dy * ry + dz * rz;
		double vy = dx * ux + dy * uy + dz * uz;
		double vz = dx * fx + dy * fy + dz * fz;
		if (vz <= 0.1) {
			return null;
		}
		double ndcX = vx / (vz * tanHalf * aspect);
		double ndcY = vy / (vz * tanHalf);
		return new double[]{(ndcX * 0.5 + 0.5) * gw, (0.5 - ndcY * 0.5) * gh, vz};
	}

	private static void drawBox(GuiGraphicsExtractor g, int chunkX, int chunkZ, double minY, double maxY, int baseColor, boolean highlight, Vec3 cp,
								double rx, double ry, double rz, double ux, double uy, double uz,
								double fx, double fy, double fz, double tanHalf, double aspect, int gw, int gh, float us) {
		double x0 = chunkX << 4;
		double x1 = x0 + 16.0;
		double z0 = chunkZ << 4;
		double z1 = z0 + 16.0;
		double y0 = Math.max(-64.0, Math.min(minY, maxY) - 2.0);
		double y1 = Math.max(Math.max(minY, maxY) + 2.0, y0 + 6.0);
		y1 = Math.min(y1, 120.0);
		if (y1 - y0 < 2.0) {
			y1 = y0 + 6.0;
		}
		double[][] sc = new double[8][];
		for (int i = 0; i < 8; i++) {
			double wx = (i & 1) == 0 ? x0 : x1;
			double wz = (i & 2) == 0 ? z0 : z1;
			double wy = (i & 4) == 0 ? y0 : y1;
			sc[i] = project(wx, wy, wz, cp, rx, ry, rz, ux, uy, uz, fx, fy, fz, tanHalf, aspect, gw, gh);
		}
		int core = Render2D.withAlpha(Render2D.lighten(baseColor, highlight ? 0.4f : 0.25f), highlight ? 255 : 220);
		int glow = Render2D.withAlpha(baseColor, highlight ? 92 : 64);
		for (int[] e : EDGES) {
			double[] a = sc[e[0]];
			double[] b = sc[e[1]];
			if (a == null || b == null) {
				continue;
			}
			drawLine(g, a[0], a[1], b[0], b[1], glow, core, gw, gh, us, highlight ? 1.8f : 1.0f);
		}
	}

	private static void drawLine(GuiGraphicsExtractor g, double x1, double y1, double x2, double y2,
									int glowColor, int coreColor, int gw, int gh, float us, float widthMul) {
		if (Math.max(x1, x2) < -24 || Math.min(x1, x2) > gw + 24 || Math.max(y1, y2) < -24 || Math.min(y1, y2) > gh + 24) {
			return;
		}
		double dx = x2 - x1;
		double dy = y2 - y1;
		double len = Math.sqrt(dx * dx + dy * dy);
		if (len < 0.75 || len > 4000.0) {
			return;
		}
		float ang = (float) Math.atan2(dy, dx);
		int ilen = (int) Math.ceil(len);
		int coreH = Math.max(1, Math.round(us * widthMul));
		int glowH = Math.max(coreH + 2, Math.round(5.5f * us * widthMul));
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate((float) x1, (float) y1);
			pose.rotate(ang);
			int gh0 = glowH / 2;
			int ch0 = coreH / 2;
			g.fill(0, -gh0, ilen, glowH - gh0, glowColor);
			g.fill(0, -ch0, ilen, coreH - ch0, coreColor);
		} finally {
			pose.popMatrix();
		}
	}

	/** Edge-of-screen badge with an arrow pointing towards an off-screen finding (behind or outside the view). */
	private static void drawOffscreenArrow(GuiGraphicsExtractor g, double vx, double vy, double vz, String label, int color,
											int gw, int gh, float us) {
		double dxs;
		double dys;
		if (vz > 0.1) {
			dxs = vx;
			dys = -vy;
		} else {
			dxs = vx >= 0 ? 1.0 : -1.0;
			dys = 0.55;
		}
		double len = Math.hypot(dxs, dys);
		if (len < 1.0E-4) {
			dxs = 1.0;
			dys = 0.0;
			len = 1.0;
		}
		dxs /= len;
		dys /= len;
		double cxs = gw * 0.5;
		double cys = gh * 0.5;
		double margin = 28.0;
		double halfW = Math.max(20.0, cxs - margin);
		double halfH = Math.max(20.0, cys - margin);
		double t = Math.min(halfW / Math.max(1.0E-4, Math.abs(dxs)), halfH / Math.max(1.0E-4, Math.abs(dys)));
		double ax = Math.max(20.0, Math.min(gw - 20.0, cxs + dxs * t));
		double ay = Math.max(20.0, Math.min(gh - 20.0, cys + dys * t));
		float ang = (float) Math.atan2(dys, dxs);

		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate((float) Math.round(ax), (float) Math.round(ay));
			pose.scale(us, us);
			Render2D.shadow(g, -8, -8, 16, 16, 4, 1, 0x55000000);
			Render2D.roundedBox(g, -8, -8, 16, 16, 8, Render2D.withAlpha(0x0D1120, 0xE0), Render2D.withAlpha(color, 0xB8));
			pose.pushMatrix();
			try {
				pose.rotate(ang);
				int arrow = Render2D.withAlpha(Render2D.lighten(color, 0.35f), 0xFF);
				g.fill(-4, -1, 7, 2, arrow);
				for (int s = -1; s <= 1; s += 2) {
					pose.pushMatrix();
					try {
						pose.translate(3, 0);
						pose.rotate((float) (Math.PI + s * 0.65));
						g.fill(0, -1, 4, 2, arrow);
					} finally {
						pose.popMatrix();
					}
				}
			} finally {
				pose.popMatrix();
			}
		} finally {
			pose.popMatrix();
		}
		int tw = Fonts.SMALL.width(label);
		int tx = (int) Math.round(Math.max(4, Math.min(gw - tw - 4, ax - tw / 2.0)));
		int ty = (int) Math.round(ay > gh * 0.5 ? ay - 8 * us - 10 : ay + 8 * us + 3);
		Fonts.SMALL.draw(g, label, tx, ty, Render2D.withAlpha(color, 0xFF));
	}

	private static int panelFill() {
		return 0xEE0D1120;
	}

	// ------------------------------------------------------------------ nearest (anchored) card

	private static void drawCard(GuiGraphicsExtractor g, SusChunk c, String where, double anchorX, double anchorY,
								 int gw, int gh, float us) {
		List<int[]> bd = c.breakdown();
		int lines = Math.min(3, bd.size());
		int cw = 146;
		int ch = 40 + lines * 12 + 2;
		float cws = cw * us;
		float chs = ch * us;
		int cx = (int) Math.round(Math.max(6.0, Math.min(gw - cws - 6.0, anchorX - cws / 2.0)));
		int cy = (int) Math.round(Math.max(6.0, Math.min(gh - chs - 6.0, anchorY + 12.0 * us)));
		int col = SusChunk.colorFor(c.percent);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(cx, cy);
			pose.scale(us, us);
			Render2D.shadow(g, 0, 0, cw, ch, 8, 3, 0x99000000);
			Render2D.roundedBox(g, 0, 0, cw, ch, 7, panelFill(), Render2D.withAlpha(col, 0x66));
			Render2D.roundedRect(g, 6, 6, 3, 9, 1, col);
			Fonts.BOLD.draw(g, Fonts.BOLD.trim(c.label, cw - 62), 13, 6, 0xFFFFFFFF);
			Fonts.BOLD.drawRight(g, c.percent + "%", cw - 8, 6, Render2D.lighten(col, 0.15f));
			Fonts.BODY.draw(g, where, 8, 18, Render2D.withAlpha(0xC9D1E3, 0xCC));
			int by = 30;
			int barW = cw - 16;
			Render2D.roundedRect(g, 8, by, barW, 3, 1, 0x40FFFFFF);
			int fw = Math.max(2, Math.round(barW * (c.percent / 100f)));
			Render2D.roundedRect(g, 8, by, fw, 3, 1, col);
			int ly = 38;
			for (int i = 0; i < lines; i++) {
				int[] e = bd.get(i);
				int catCol = CAT_COLORS[e[0] % CAT_COLORS.length];
				Render2D.roundedRect(g, 8, ly + 3, 4, 4, 2, catCol);
				String pts = "+" + e[1];
				Fonts.BOLD.draw(g, pts, 16, ly, 0xFFFFFFFF);
				String label = SusChunk.NAMES[e[0]];
				int labelX = 16 + Fonts.BOLD.width(pts) + 5;
				Fonts.BOLD.draw(g, label, labelX, ly, Render2D.withAlpha(0xC9D1E3, 0xDD));
				Fonts.BOLD.drawRight(g, String.valueOf(e[2]), cw - 8, ly, 0xFFFFFFFF);
				ly += 12;
			}
		} finally {
			pose.popMatrix();
		}
	}

	private static void drawBaseCard(GuiGraphicsExtractor g, BaseStore.BaseEntry b, String where, double anchorX, double anchorY,
									 int gw, int gh, float us) {
		int cw = 96;
		int ch = 25;
		float cws = cw * us;
		float chs = ch * us;
		int cx = (int) Math.round(Math.max(6.0, Math.min(gw - cws - 6.0, anchorX - cws / 2.0)));
		int cy = (int) Math.round(Math.max(6.0, Math.min(gh - chs - 6.0, anchorY + 9.0 * us)));
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(cx, cy);
			pose.scale(us, us);
			Render2D.shadow(g, 0, 0, cw, ch, 5, 2, 0x80000000);
			Render2D.roundedBox(g, 0, 0, cw, ch, 5, panelFill(), Render2D.withAlpha(BASE_COLOR, 0x70));
			Render2D.roundedRect(g, 5, 5, 2, 6, 1, BASE_COLOR);
			Fonts.SMALL_BOLD.draw(g, Fonts.SMALL_BOLD.trim("BASE " + b.score, cw - 20 - Fonts.SMALL_BOLD.width(where) - 4), 10, 4, 0xFFFFFFFF);
			Fonts.SMALL_BOLD.drawRight(g, where, cw - 6, 4, BASE_COLOR);
			Fonts.SMALL.draw(g, Fonts.SMALL.trim("X " + b.x + "  Z " + b.z, cw - 16), 10, 13, Render2D.withAlpha(0xC9D1E3, 0xB8));
		} finally {
			pose.popMatrix();
		}
	}

	// ------------------------------------------------------------------ pills above the hotbar

	private static void drawPill(GuiGraphicsExtractor g, SusChunk c, String where, int gw, int gh, float us) {
		int pw = 108;
		int ph = 21;
		int col = SusChunk.colorFor(c.percent);
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(gw, gh);
			pose.scale(us, us);
			int x = -pw - 6;
			int y = -ph - 8;
			Render2D.shadow(g, x, y, pw, ph, 7, 3, 0x80000000);
			Render2D.roundedBox(g, x, y, pw, ph, 6, Render2D.withAlpha(0x0C1020, 0xF0), Render2D.withAlpha(col, 0x88));
			Render2D.roundedRect(g, x + 6, y + 6, 3, 9, 1, col);
			Fonts.SMALL_BOLD.draw(g, "Base " + c.percent + "%", x + 14, y + 3, Render2D.lighten(col, 0.15f));
			Fonts.SMALL.draw(g, where, x + 14, y + 11, 0xFFFFFFFF);
		} finally {
			pose.popMatrix();
		}
	}

	private static void drawBasePill(GuiGraphicsExtractor g, BaseStore.BaseEntry b, String where, int gw, int gh, float us) {
		int pw = 88;
		int ph = 14;
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(gw, gh);
			pose.scale(us, us);
			int x = -pw - 6;
			int y = -ph - 8;
			Render2D.shadow(g, x, y, pw, ph, 5, 2, 0x70000000);
			Render2D.roundedBox(g, x, y, pw, ph, 5, Render2D.withAlpha(0x0C1020, 0xEC), Render2D.withAlpha(BASE_COLOR, 0x80));
			Render2D.roundedRect(g, x + 5, y + 5, 2, 5, 1, BASE_COLOR);
			Fonts.SMALL_BOLD.draw(g, "BASE " + b.score, x + 10, y + 4, BASE_COLOR);
			Fonts.SMALL_BOLD.drawRight(g, where, x + pw - 5, y + 4, 0xFFFFFFFF);
		} finally {
			pose.popMatrix();
		}
	}
}
