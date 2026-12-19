package dev.nova.client.ui;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.module.impl.donut.BlockEspModule;
import dev.nova.client.module.impl.donut.ItemEspModule;
import dev.nova.client.module.impl.donut.NetheriteFinderModule;
import dev.nova.client.module.impl.donut.StorageEspModule;
import dev.nova.client.module.impl.render.PlayerEspModule;
import dev.nova.client.module.impl.render.TrajectoriesModule;
import dev.nova.client.render.Render2D;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2fStack;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared world-space ESP overlay (2D projection of 3D boxes, labels, tracers and trajectory lines).
 * Used by Storage ESP, Block ESP, Item ESP, Player ESP and Trajectories.
 */
public final class EspOverlay {
	private static final int[][] EDGES = {
		{0, 1}, {1, 3}, {3, 2}, {2, 0},
		{4, 5}, {5, 7}, {7, 6}, {6, 4},
		{0, 4}, {1, 5}, {2, 6}, {3, 7}
	};

	/** One world-space box to draw. Coordinates are in world blocks. */
	public static final class Target {
		public final double x0, y0, z0, x1, y1, z1;
		public final int color;
		public final String label;
		public final double distSq;

		public Target(double x0, double y0, double z0, double x1, double y1, double z1, int color, String label, double distSq) {
			this.x0 = Math.min(x0, x1);
			this.y0 = Math.min(y0, y1);
			this.z0 = Math.min(z0, z1);
			this.x1 = Math.max(x0, x1);
			this.y1 = Math.max(y0, y1);
			this.z1 = Math.max(z0, z1);
			this.color = color;
			this.label = label;
			this.distSq = distSq;
		}
	}

	/** Camera basis snapshot for one frame. */
	public static final class View {
		public final Vec3 cam;
		public final double rx, ry, rz;
		public final double ux, uy, uz;
		public final double fx, fy, fz;
		public final double tanHalf, aspect;
		public final int gw, gh;
		public final float us;

		View(Vec3 cam, double rx, double ry, double rz, double ux, double uy, double uz,
			 double fx, double fy, double fz, double tanHalf, double aspect, int gw, int gh, float us) {
			this.cam = cam;
			this.rx = rx;
			this.ry = ry;
			this.rz = rz;
			this.ux = ux;
			this.uy = uy;
			this.uz = uz;
			this.fx = fx;
			this.fy = fy;
			this.fz = fz;
			this.tanHalf = tanHalf;
			this.aspect = aspect;
			this.gw = gw;
			this.gh = gh;
			this.us = us;
		}
	}

	private EspOverlay() {
	}

	public static View begin(GuiGraphicsExtractor g, Minecraft mc) {
		if (mc == null || mc.player == null || mc.level == null || mc.gameRenderer == null) {
			return null;
		}
		Camera cam = mc.gameRenderer.mainCamera();
		if (cam == null) {
			return null;
		}
		Vec3 cp = cam.position();
		Vector3fc fw = cam.forwardVector();
		Vector3fc upv = cam.upVector();
		Vector3fc lf = cam.leftVector();
		float fov = 70f;
		try {
			fov = cam.getFov();
		} catch (Throwable ignored) {
		}
		if (fov < 10f || fov > 150f) {
			fov = 70f;
		}
		int gw = g.guiWidth();
		int gh = g.guiHeight();
		float us = ConfigManager.uiScale;
		if (us < 0.1f) {
			us = 1f;
		}
		double tanHalf = Math.tan(Math.toRadians(fov) * 0.5);
		double aspect = gw / (double) Math.max(1, gh);
		return new View(cp,
			-lf.x(), -lf.y(), -lf.z(),
			upv.x(), upv.y(), upv.z(),
			fw.x(), fw.y(), fw.z(),
			tanHalf, aspect, gw, gh, us);
	}

	/** Projects a world position into GUI pixels. Returns {x, y, depth} or null when behind the camera. */
	public static double[] project(View v, double wx, double wy, double wz) {
		double dx = wx - v.cam.x;
		double dy = wy - v.cam.y;
		double dz = wz - v.cam.z;
		double vx = dx * v.rx + dy * v.ry + dz * v.rz;
		double vy = dx * v.ux + dy * v.uy + dz * v.uz;
		double vz = dx * v.fx + dy * v.fy + dz * v.fz;
		if (vz <= 0.1) {
			return null;
		}
		double ndcX = vx / (vz * v.tanHalf * v.aspect);
		double ndcY = vy / (vz * v.tanHalf);
		return new double[]{(ndcX * 0.5 + 0.5) * v.gw, (0.5 - ndcY * 0.5) * v.gh, vz};
	}

	/** Draws a rotated glowing line (core + soft glow) in GUI pixels. */
	public static void line(GuiGraphicsExtractor g, View v, double x1, double y1, double x2, double y2,
							int glowColor, int coreColor, float widthMul) {
		if (Math.max(x1, x2) < -32 || Math.min(x1, x2) > v.gw + 32
			|| Math.max(y1, y2) < -32 || Math.min(y1, y2) > v.gh + 32) {
			return;
		}
		double dx = x2 - x1;
		double dy = y2 - y1;
		double len = Math.sqrt(dx * dx + dy * dy);
		if (len < 0.6 || len > 6000.0) {
			return;
		}
		float ang = (float) Math.atan2(dy, dx);
		int ilen = (int) Math.ceil(len);
		int coreH = Math.max(1, Math.round(v.us * widthMul));
		int glowH = Math.max(coreH + 2, Math.round(5.2f * v.us * widthMul));
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate((float) x1, (float) y1);
			pose.rotate(ang);
			int gh0 = glowH / 2;
			int ch0 = coreH / 2;
			if (((glowColor >>> 24) & 0xFF) != 0) {
				g.fill(0, -gh0, ilen, glowH - gh0, glowColor);
			}
			g.fill(0, -ch0, ilen, coreH - ch0, coreColor);
		} finally {
			pose.popMatrix();
		}
	}

	/** Small pill label anchored at GUI pixel (sx, sy) (the pill's bottom-center touches the point). */
	public static void tag(GuiGraphicsExtractor g, View v, double sx, double sy, String text, int color) {
		tag(g, v, sx, sy, text, color, null);
	}

	/**
	 * Pill label with optional collision avoidance: if {@code occupied} is given, the label is
	 * shifted upwards a few rows to avoid overlapping an already drawn label and skipped when
	 * there is still no free spot.
	 */
	public static void tag(GuiGraphicsExtractor g, View v, double sx, double sy, String text, int color, List<int[]> occupied) {
		if (text == null || text.isEmpty()) {
			return;
		}
		if (text.length() > 52) {
			text = text.substring(0, 50) + "…";
		}
		float s = v.us;
		int logicalW = Fonts.SMALL_BOLD.width(text) + 17;
		int w = Math.max(24, Math.round(logicalW * s));
		int h = Math.max(11, Math.round(14 * s));
		int baseTx = (int) Math.round(sx - w / 2.0);
		int baseTy = (int) Math.round(sy - h);
		baseTx = Math.max(3, Math.min(v.gw - w - 3, baseTx));
		baseTy = Math.max(3, Math.min(v.gh - h - 3, baseTy));
		int tx = baseTx;
		int ty = baseTy;
		if (occupied != null) {
			boolean placed = false;
			int step = h + 2;
			for (int attempt = 0; attempt < 4; attempt++) {
				int cy = baseTy - attempt * step;
				if (cy < 3) {
					break;
				}
				boolean clash = false;
				for (int[] r : occupied) {
					if (baseTx < r[0] + r[2] && baseTx + w > r[0] && cy < r[1] + r[3] && cy + h > r[1]) {
						clash = true;
						break;
					}
				}
				if (!clash) {
					ty = cy;
					placed = true;
					break;
				}
			}
			if (!placed) {
				return;
			}
			occupied.add(new int[]{tx, ty, w + 2, h + 2});
		}
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		try {
			pose.translate(tx, ty);
			pose.scale(s, s);
			Render2D.roundedBox(g, 0, 0, logicalW, 14, 5, 0xE80B1020, Render2D.withAlpha(color, 0xCC));
			Render2D.roundedRect(g, 5, 5, 4, 4, 2, Render2D.withAlpha(color, 0xFF));
			Fonts.SMALL_BOLD.draw(g, text, 12, 3, 0xFFFFFFFF);
		} finally {
			pose.popMatrix();
		}
	}

	public static void render(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font) {
		boolean storageOn = StorageEspModule.isActive();
		boolean blockOn = BlockEspModule.isActive();
		boolean itemOn = ItemEspModule.isActive();
		boolean playerOn = PlayerEspModule.isActive();
		boolean debrisOn = NetheriteFinderModule.isActive();
		boolean trajOn = TrajectoriesModule.isActive();
		if (!storageOn && !blockOn && !itemOn && !playerOn && !debrisOn && !trajOn) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		View v = begin(g, mc);
		if (v == null) {
			return;
		}
		try {
			List<int[]> occupiedLabels = new ArrayList<>();
			if (storageOn) {
				renderTargets(g, v, StorageEspModule.targets(), StorageEspModule.maxRender(),
					StorageEspModule.tracers(), StorageEspModule.labels(), StorageEspModule.rangeBlocks(), occupiedLabels);
			}
			if (blockOn) {
				renderTargets(g, v, BlockEspModule.targets(), BlockEspModule.maxRender(),
					BlockEspModule.tracers(), BlockEspModule.labels(), BlockEspModule.rangeBlocks(), occupiedLabels);
			}
			if (itemOn) {
				renderTargets(g, v, ItemEspModule.targets(), ItemEspModule.maxRender(),
					ItemEspModule.tracers(), ItemEspModule.labels(), ItemEspModule.rangeBlocks(), occupiedLabels);
			}
			if (playerOn) {
				renderTargets(g, v, PlayerEspModule.targets(), PlayerEspModule.maxRender(),
					PlayerEspModule.tracers(), PlayerEspModule.labels(), PlayerEspModule.rangeBlocks(), occupiedLabels);
			}
			if (debrisOn) {
				renderTargets(g, v, NetheriteFinderModule.targets(), NetheriteFinderModule.maxRender(),
					NetheriteFinderModule.tracers(), NetheriteFinderModule.labels(), NetheriteFinderModule.rangeBlocks(), occupiedLabels);
			}
			if (trajOn) {
				renderTrajectory(g, v, occupiedLabels);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void renderTargets(GuiGraphicsExtractor g, View v, List<Target> all, int maxRender,
									  boolean tracers, boolean labels, double maxDistBlocks, List<int[]> occupiedLabels) {
		if (all == null || all.isEmpty()) {
			return;
		}
		double maxSq = maxDistBlocks * maxDistBlocks;
		List<Target> list = new ArrayList<>(all.size());
		for (Target t : all) {
			if (t != null && t.distSq <= maxSq) {
				list.add(t);
			}
		}
		if (list.isEmpty()) {
			return;
		}
		list.sort((a, b) -> Double.compare(a.distSq, b.distSq));
		int n = Math.min(list.size(), Math.max(1, maxRender));
		if (tracers) {
			for (int i = 0; i < n; i++) {
				Target t = list.get(i);
				double[] c = project(v, (t.x0 + t.x1) * 0.5, (t.y0 + t.y1) * 0.5, (t.z0 + t.z1) * 0.5);
				if (c == null) {
					continue;
				}
				line(g, v, v.gw * 0.5, v.gh - 1.0, c[0], c[1],
					Render2D.withAlpha(t.color, 0x58), Render2D.withAlpha(t.color, 0xB8), 0.75f);
			}
		}
		double[][] sc = new double[8][];
		for (int i = 0; i < n; i++) {
			Target t = list.get(i);
			for (int k = 0; k < 8; k++) {
				double wx = (k & 1) == 0 ? t.x0 : t.x1;
				double wz = (k & 2) == 0 ? t.z0 : t.z1;
				double wy = (k & 4) == 0 ? t.y0 : t.y1;
				sc[k] = project(v, wx, wy, wz);
			}
			int any = 0;
			for (int k = 0; k < 8; k++) {
				if (sc[k] != null) {
					any++;
				}
			}
			if (any < 2) {
				continue;
			}
			int glow = Render2D.withAlpha(t.color, 0x52);
			int core = Render2D.withAlpha(Render2D.lighten(t.color, 0.22f), 0xE6);
			for (int[] e : EDGES) {
				double[] a = sc[e[0]];
				double[] b = sc[e[1]];
				if (a == null || b == null) {
					continue;
				}
				line(g, v, a[0], a[1], b[0], b[1], glow, core, 1.0f);
			}
			if (labels && t.label != null && !t.label.isEmpty()) {
				double[] lp = project(v, (t.x0 + t.x1) * 0.5, t.y1 + 0.22, (t.z0 + t.z1) * 0.5);
				if (lp != null) {
					double dist = Math.sqrt(t.distSq);
					String distText = dist >= 10.0 ? String.valueOf((int) Math.round(dist)) : String.format(Locale.ROOT, "%.1f", dist);
					tag(g, v, lp[0], lp[1] - 2.0, t.label + "  " + distText + "m", t.color, occupiedLabels);
				}
			}
		}
	}

	private static void renderTrajectory(GuiGraphicsExtractor g, View v, List<int[]> occupiedLabels) {
		List<double[]> pts = TrajectoriesModule.points();
		int col = TrajectoriesModule.lineColor();
		if (TrajectoriesModule.showLine() && pts != null && pts.size() >= 2) {
			double[] prev = null;
			for (double[] p : pts) {
				double[] sp = project(v, p[0], p[1], p[2]);
				if (sp != null && prev != null) {
					line(g, v, prev[0], prev[1], sp[0], sp[1],
						Render2D.withAlpha(col, 0x50), Render2D.withAlpha(col, 0xE6), 0.85f);
				}
				prev = sp;
			}
		}
		double[] land = TrajectoriesModule.landing();
		if (land != null && TrajectoriesModule.showLanding()) {
			double[] lp = project(v, land[0], land[1] + 0.05, land[2]);
			if (lp != null) {
				int glow = Render2D.withAlpha(col, 0x60);
				int core = Render2D.withAlpha(Render2D.lighten(col, 0.2f), 0xF0);
				line(g, v, lp[0] - 8, lp[1], lp[0] + 8, lp[1], glow, core, 1.2f);
				line(g, v, lp[0], lp[1] - 5, lp[0], lp[1] + 5, glow, core, 1.2f);
				// small diamond outline
				int r = 5;
				line(g, v, lp[0] - r, lp[1] - r, lp[0], lp[1] - 2 * r, glow, core, 0.9f);
				line(g, v, lp[0], lp[1] - 2 * r, lp[0] + r, lp[1] - r, glow, core, 0.9f);
				line(g, v, lp[0] + r, lp[1] - r, lp[0], lp[1], glow, core, 0.9f);
				line(g, v, lp[0], lp[1], lp[0] - r, lp[1] - r, glow, core, 0.9f);
				if (lp[0] > 10 && lp[0] < v.gw - 10 && lp[1] > 10 && lp[1] < v.gh - 10) {
					String label = TrajectoriesModule.landingLabel();
					tag(g, v, lp[0], lp[1] - 10.0, label, col, occupiedLabels);
				}
			}
		}
	}
}
