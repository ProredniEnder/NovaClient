package dev.nova.client.ui;

import dev.nova.client.hud.HudManager;
import dev.nova.client.render.Render2D;
import dev.nova.client.ui.theme.Theme;
import dev.nova.client.ui.theme.ThemeManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Skupaj s SelfTest: zaslon, ki za posnetek zaslona izriše HUD in toast-e na temnem ozadju. */
public final class SelfTestHudScreen extends Screen {
	public SelfTestHudScreen() {
		super(Component.literal("Nova SelfTest HUD"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		// temno ozadje (brez blur-a, da je posnetek berljiv)
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		Theme th = ThemeManager.get();
		Render2D.gradientV(g, 0, 0, width, height, Render2D.mix(0xFF1A2440, th.bg, 0.55f), 0xFF05070E);
		Render2D.gradientV(g, 0, height - 60, width, 60, 0x00000000, 0x66000000);
		// ponazorjen križec
		g.fill(width / 2 - 4, height / 2, width / 2 + 5, height / 2 + 1, 0xCCFFFFFF);
		g.fill(width / 2, height / 2 - 4, width / 2 + 1, height / 2 + 5, 0xCCFFFFFF);
		HudManager.renderAll(g, font);
		NotificationManager.render(g, font);
	}
}
