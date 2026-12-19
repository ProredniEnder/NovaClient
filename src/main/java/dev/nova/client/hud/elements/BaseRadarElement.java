package dev.nova.client.hud.elements;

import dev.nova.client.hud.HudElement;
import dev.nova.client.module.impl.donut.BaseHunterModule;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.Fonts;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.world.BaseStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Compact single-line chip for the nearest base flagged by BaseHunter. */
public final class BaseRadarElement extends HudElement {
	private static final int W = 88;
	private static final int H = 15;

	public BaseRadarElement() {
		super("base_radar", "Base Radar", "Compact nearest base chip (distance, direction and score).", Anchor.RIGHT, 0.985f, 0.47f, false);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, Theme th, int anchorX, int anchorY) {
		int left = fitLeft(W, true);
		int top = fitTop(H);
		setBounds(left, top, W, H);

		Render2D.shadow(g, left, top, W, H, 5, 2, 0x50000000);
		Render2D.roundedBox(g, left, top, W, H, 5, Render2D.withAlpha(th.panel, 0xE2), Render2D.withAlpha(0xFFFFFFFF, 0x22));

		BaseStore.BaseEntry near = null;
		double px = 0;
		double pz = 0;
		String dim = BaseStore.currentDimension();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			px = mc.player.getX();
			pz = mc.player.getZ();
			near = BaseStore.nearest(dim, px, pz);
		}

		if (near == null) {
			String msg = BaseHunterModule.isActive()
				? "No base in " + (int) BaseStore.MAX_NEARBY_DISTANCE + "m"
				: "BaseHunter off";
			Fonts.SMALL.draw(g, Fonts.SMALL.trim(msg, W - 12), left + 6, top + 4, Render2D.multiplyAlpha(th.muted, 0.9f));
			return;
		}

		double dx = near.x - px;
		double dz = near.z - pz;
		double dist = Math.hypot(dx, dz);
		String right = BaseStore.formatDistance(dist) + " " + BaseStore.compass(dx, dz);

		Render2D.roundedRect(g, left + 5, top + 5, 3, 5, 1, th.accent);
		Fonts.SMALL_BOLD.draw(g, Fonts.SMALL_BOLD.trim("BASE " + near.score, W - 12 - Fonts.SMALL_BOLD.width(right) - 8), left + 11, top + 4, th.text);
		Fonts.SMALL_BOLD.drawRight(g, right, left + W - 6, top + 4, th.accent);
	}
}
