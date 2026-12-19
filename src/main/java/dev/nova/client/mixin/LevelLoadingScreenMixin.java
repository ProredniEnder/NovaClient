package dev.nova.client.mixin;

import dev.nova.client.ui.NovaLoadingOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the Nova loading overlay over the vanilla world loading screen (singleplayer & server joins). */
@Mixin(LevelLoadingScreen.class)
public abstract class LevelLoadingScreenMixin {
	@Shadow
	private LevelLoadTracker loadTracker;

	@Shadow
	private float smoothedProgress;

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void nova$loadingOverlay(GuiGraphicsExtractor g, int mouseX, int mouseY, float a, CallbackInfo ci) {
		try {
			Screen self = (Screen) (Object) this;
			float p = (loadTracker != null && loadTracker.hasProgress()) ? smoothedProgress : -1.0f;
			NovaLoadingOverlay.render(g, self, p);
		} catch (Throwable ignored) {
		}
	}
}
