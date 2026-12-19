package dev.nova.client.mixin;

import dev.nova.client.ui.NovaPauseScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the vanilla HUD (hotbar, chat, bars...) while the Nova pause screen is open. */
@Mixin(Hud.class)
public abstract class HudPauseHideMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void nova$hideHudInPause(GuiGraphicsExtractor g, DeltaTracker deltaTracker, CallbackInfo ci) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc != null && mc.gui != null && mc.gui.screen() instanceof NovaPauseScreen) {
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}
}
