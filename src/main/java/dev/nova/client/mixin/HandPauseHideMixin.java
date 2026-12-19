package dev.nova.client.mixin;

import dev.nova.client.ui.NovaPauseScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the first-person hand while the Nova pause screen is open (clean world backdrop). */
@Mixin(GameRenderer.class)
public abstract class HandPauseHideMixin {
	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void nova$hideHandInPause(CameraRenderState cameraRenderState, float partialTick, Matrix4fc matrix, CallbackInfo ci) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc != null && mc.gui != null && mc.gui.screen() instanceof NovaPauseScreen) {
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}
}
