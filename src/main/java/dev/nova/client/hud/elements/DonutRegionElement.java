package dev.nova.client.hud.elements;

import dev.nova.client.hud.HudElement;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.world.DonutRegions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** DonutSMP 9x9 region zemljevid (-225k .. +225k) z trenutno regijo. */
public final class DonutRegionElement extends HudElement {
	private static final int W = 66;
	private static final int H = 73;
	private static final int CELL = 4;
	private static final int GAP = 1;

	public DonutRegionElement() {
		super("donut_region", "Donut Region", "DonutSMP 9x9 region map with your current region.", Anchor.RIGHT, 0.985f, 0.26f, false);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, Theme th, int anchorX, int anchorY) {
		int left = fitLeft(W, true);
		int top = fitTop(H);
		setBounds(left, top, W, H);

		double bx = 0;
		double bz = 0;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			bx = mc.player.getX();
			bz = mc.player.getZ();
		}
		int rx = DonutRegions.regionIndex(bx);
		int rz = DonutRegions.regionIndex(bz);

		Render2D.shadow(g, left, top, W, H, 7, 3, 0x60000000);
		Render2D.roundedBox(g, left, top, W, H, 7, Render2D.withAlpha(th.panel, 0xE6), Render2D.withAlpha(0xFFFFFFFF, 0x2C));

		int grid = DonutRegions.GRID;
		int gridPx = grid * CELL + (grid - 1) * GAP;
		int gx = left + (W - gridPx) / 2;
		int gy = top + 5;

		for (int r = 0; r < grid; r++) {
			for (int c = 0; c < grid; c++) {
				int cx = gx + c * (CELL + GAP);
				int cy = gy + r * (CELL + GAP);
				boolean cur = r == rz && c == rx;
				if (cur) {
					Render2D.roundedRect(g, cx - 1, cy - 1, CELL + 2, CELL + 2, 2, Render2D.withAlpha(th.accent, 0x66));
					Render2D.roundedRect(g, cx, cy, CELL, CELL, 1, th.accent);
				} else if (r == rz || c == rx) {
					Render2D.roundedRect(g, cx, cy, CELL, CELL, 1, Render2D.mix(th.track, th.accent, 0.22f));
				} else {
					Render2D.roundedRect(g, cx, cy, CELL, CELL, 1, Render2D.withAlpha(th.track, 0xD8));
				}
			}
		}

		String region = "Region " + (rx + 1) + "·" + (rz + 1);
		Render2D.textBoldCentered(g, font, region, left + W / 2, top + 53, th.text);
		String coords = "x " + DonutRegions.formatK(bx) + "  z " + DonutRegions.formatK(bz);
		Render2D.textCentered(g, font, Render2D.trim(font, coords, W - 6), left + W / 2, top + 62,
			Render2D.multiplyAlpha(th.muted, 0.9f));
	}
}
