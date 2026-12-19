package dev.nova.client.hud.elements;

import dev.nova.client.hud.HudElement;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.Fonts;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;

/** Spodaj levo: kompakten info panel (FPS, ping, koordinate) z gladko pisavo. */
public final class InfoElement extends HudElement {
	public InfoElement() {
		super("info", "Info", "FPS, ping in koordinate.", Anchor.LEFT, 0.012f, 0.86f, true);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, Theme th, int anchorX, int anchorY) {
		Minecraft mc = Minecraft.getInstance();
		int fps = mc.getFps();
		String fpsText = fps + " fps";
		String pingText = "--";
		try {
			if (mc.getSingleplayerServer() != null) {
				pingText = "Local";
			} else if (mc.getConnection() != null && mc.player != null) {
				PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
				pingText = (info != null ? info.getLatency() : 0) + " ms";
			}
		} catch (Throwable ignored) {
		}
		String coordsText = "--";
		if (mc.player != null) {
			coordsText = (int) Math.floor(mc.player.getX()) + ", " + (int) Math.floor(mc.player.getY()) + ", " + (int) Math.floor(mc.player.getZ());
		}

		String[][] rows = {{"FPS", fpsText}, {"PING", pingText}, {"COORDS", coordsText}};
		int w = 68;
		for (String[] row : rows) {
			w = Math.max(w, 22 + Fonts.SMALL_BOLD.width(row[0]) + 10 + Fonts.BODY.width(row[1]));
		}
		int rowH = 11;
		int pad = 5;
		int h = rows.length * rowH + pad * 2 - 2;
		int left = fitLeft(w, false);
		int top = fitTop(h);
		setBounds(left, top, w, h);

		Render2D.shadow(g, left, top, w, h, 7, 3, 0x60000000);
		Render2D.roundedBox(g, left, top, w, h, 7, Render2D.withAlpha(th.panel, 0xE4), Render2D.withAlpha(0xFFFFFFFF, 0x2C));
		Render2D.roundedRect(g, left + 2, top + 5, 2, h - 10, 1, Render2D.multiplyAlpha(th.accent, 0.9f));

		int y = top + pad;
		for (String[] row : rows) {
			Fonts.SMALL_BOLD.draw(g, row[0], left + 9, y + 2, Render2D.multiplyAlpha(th.muted, 0.85f));
			int valueColor = th.text;
			if (row[0].equals("FPS")) {
				valueColor = fps < 30 ? th.danger : (fps >= 60 ? th.success : th.text);
			}
			Fonts.BODY.drawRight(g, row[1], left + w - 7, y, valueColor);
			y += rowH;
		}
	}
}
