package dev.nova.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** SelfTest-only screen that previews the Nova loading overlay at a fixed progress. */
public final class SelfTestLoadingScreen extends Screen {
	public SelfTestLoadingScreen() {
		super(Component.literal("Nova Loading Preview"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		// our overlay paints over everything
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		NovaLoadingOverlay.render(g, this, 0.92f);
	}
}
