package dev.nova.client.mixin;

import dev.nova.client.ui.NovaLoadingOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the Nova loading overlay while connecting to a server. */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void nova$loadingOverlay(GuiGraphicsExtractor g, int mouseX, int mouseY, float a, CallbackInfo ci) {
		try {
			Screen self = (Screen) (Object) this;
			NovaLoadingOverlay.render(g, self, -1.0f);
		} catch (Throwable ignored) {
		}
	}
}
