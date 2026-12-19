package dev.nova.client.hud.elements;

import dev.nova.client.hud.HudElement;
import dev.nova.client.module.impl.donut.SusChunksModule;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.Fonts;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.world.BaseStore;
import dev.nova.client.world.SusChunk;
import dev.nova.client.world.SusChunkStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Comparator;
import java.util.List;

/**
 * HUD lista sumljivih chunkov: vsaka vrstica ima barvno % značko, smer+razdaljo in
 * tanko vrstico napredka (barvo po odstotku). Glava ima akcentno črto in števec najdb.
 */
public final class SusChunksElement extends HudElement {
	private static final int W = 154;
	private static final int HEADER_H = 23;
	private static final int ROW_H = 17;

	public SusChunksElement() {
		super("sus_chunks", "Sus Chunks", "List of suspicious chunks from the Sus Chunks module.", Anchor.RIGHT, 0.985f, 0.60f, false);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, Theme th, int anchorX, int anchorY) {
		Minecraft mc = Minecraft.getInstance();
		String dim = BaseStore.currentDimension();
		List<SusChunk> chunks = SusChunkStore.snapshot(dim);
		double px = mc.player != null ? mc.player.getX() : 0;
		double pz = mc.player != null ? mc.player.getZ() : 0;
		chunks.sort(Comparator.comparingDouble(c -> Math.hypot(c.x - px, c.z - pz)));
		int rows = Math.min(4, chunks.size());
		int body = Math.max(1, rows);
		int h = HEADER_H + body * ROW_H + 4;
		int left = fitLeft(W, true);
		int top = fitTop(h);
		setBounds(left, top, W, h);

		Render2D.shadow(g, left, top, W, h, 8, 4, 0x70000000);
		Render2D.roundedBox(g, left, top, W, h, 8, Render2D.withAlpha(th.panel, 0xEC), Render2D.withAlpha(0xFFFFFF, 0x26));
		// header
		Render2D.roundedRect(g, left + 8, top + 7, 3, 9, 1, Render2D.withAlpha(th.accent, 0xFF));
		Fonts.SMALL_BOLD.draw(g, "SUS CHUNKS", left + 15, top + 7, Render2D.withAlpha(0xE8EBF8, 0xD8));
		String countTxt = String.valueOf(chunks.size());
		int cw = Math.max(17, Fonts.SMALL_BOLD.width(countTxt) + 11);
		int chipX = left + W - 8 - cw;
		Render2D.roundedRect(g, chipX, top + 5, cw, 12, 6, Render2D.withAlpha(th.accent, 0x38));
		Fonts.SMALL_BOLD.drawCentered(g, countTxt, chipX + cw / 2, top + 7, Render2D.withAlpha(Render2D.lighten(th.accent, 0.4f), 0xFF));
		// divider
		Render2D.fill(g, left + 8, top + HEADER_H - 3, W - 16, 1, Render2D.withAlpha(0xFFFFFF, 0x14));

		if (!SusChunksModule.isActive()) {
			Render2D.roundedRect(g, left + 10, top + HEADER_H + 4, 5, 5, 2, Render2D.withAlpha(0xFFFFB454, 0xCC));
			Fonts.SMALL.draw(g, "BETA — currently inactive", left + 20, top + HEADER_H + 3, Render2D.multiplyAlpha(th.muted, 0.85f));
			return;
		}
		if (rows == 0) {
			Render2D.roundedRect(g, left + 10, top + HEADER_H + 4, 5, 5, 2, Render2D.withAlpha(th.accent, 0xA0));
			Fonts.SMALL.draw(g, "Scanning chunks…", left + 20, top + HEADER_H + 3, Render2D.multiplyAlpha(th.muted, 0.8f));
			return;
		}

		int y = top + HEADER_H;
		for (int i = 0; i < rows; i++) {
			SusChunk c = chunks.get(i);
			double dx = c.x - px;
			double dz = c.z - pz;
			String where = BaseStore.formatDistance(Math.hypot(dx, dz)) + " " + BaseStore.compass(dx, dz);
			int col = SusChunk.colorFor(c.percent);
			// hover-like subtle row background
			Render2D.roundedRect(g, left + 5, y, W - 10, ROW_H - 2, 4, 0x12FFFFFF);
			// percent chip
			String pct = c.percent + "%";
			int chipW = Math.max(32, Fonts.SMALL_BOLD.width(pct) + 10);
			Render2D.roundedRect(g, left + 9, y + 2, chipW, 11, 4, Render2D.withAlpha(col, 0x33));
			Fonts.SMALL_BOLD.drawCentered(g, pct, left + 9 + chipW / 2, y + 4, Render2D.lighten(col, 0.12f));
			// distance + direction
			Fonts.SMALL.drawRight(g, where, left + W - 10, y + 4, Render2D.withAlpha(0xE8EBF8, 0xE6));
			// thin progress bar (color by chance)
			int bx = left + 9;
			int bw = W - 18;
			int by = y + 12;
			Render2D.roundedRect(g, bx, by, bw, 2, 1, Render2D.withAlpha(0xFFFFFF, 0x1C));
			int fw = Math.max(3, Math.round(bw * (c.percent / 100f)));
			Render2D.roundedRect(g, bx, by, fw, 2, 1, Render2D.withAlpha(col, 0xE6));
			y += ROW_H;
		}
	}
}
