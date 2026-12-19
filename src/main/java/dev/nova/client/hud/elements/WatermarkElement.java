package dev.nova.client.hud.elements;

import dev.nova.client.NovaClient;
import dev.nova.client.hud.HudElement;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.Fonts;
import dev.nova.client.ui.theme.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Zgoraj levo: kompakten Nova pill z novo emblem ikono in verzijo (gladka pisava). */
public final class WatermarkElement extends HudElement {
	private static final Identifier EMBLEM = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, "textures/gui/loading_emblem.png");

	public WatermarkElement() {
		super("watermark", "Watermark", "Nova logo in verzija.", Anchor.LEFT, 0.012f, 0.022f, true);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, Theme th, int anchorX, int anchorY) {
		String brand = "Nova";
		String ver = "v" + NovaClient.VERSION;
		int logo = 14;
		int brandW = Fonts.BOLD.width(brand);
		int verW = Fonts.BODY.width(ver);
		int w = 4 + logo + 4 + brandW + 5 + verW + 7;
		int h = 18;
		int left = fitLeft(w, false);
		int top = fitTop(h);
		setBounds(left, top, w, h);

		Render2D.shadow(g, left, top, w, h, 6, 2, 0x66000000);
		Render2D.roundedBox(g, left, top, w, h, 7, Render2D.withAlpha(th.panel, 0xE8), Render2D.withAlpha(0xFFFFFFFF, 0x2C));

		// Nova emblem (zvezdica z orbito)
		Render2D.tex(g, EMBLEM, 512, 512, left + 4, top + 2, logo, logo, -1);

		int tx = left + 4 + logo + 4;
		Fonts.BOLD.draw(g, brand, tx, top + 5, th.text);
		Fonts.BODY.draw(g, ver, tx + brandW + 5, top + 5, Render2D.multiplyAlpha(th.muted, 0.95f));
	}
}
