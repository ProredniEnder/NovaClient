package dev.nova.client.mixin;

import dev.nova.client.config.UiChoices;
import dev.nova.client.ui.NovaHomeScreen;
import dev.nova.client.visual.NovaVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the vanilla title screen with the Nova home screen when "Custom Home" is enabled. */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin {
	@Inject(method = "init", at = @At("TAIL"))
	private void nova$swapToHome(CallbackInfo ci) {
		try {
			if (!NovaVisuals.customHome() || !UiChoices.novaMainMenu()) {
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc == null) {
				return;
			}
			mc.execute(() -> {
				if (mc.gui != null && mc.gui.screen() instanceof TitleScreen && NovaVisuals.customHome() && UiChoices.novaMainMenu()) {
					mc.gui.setScreen(new NovaHomeScreen());
				}
			});
		} catch (Throwable ignored) {
		}
	}
}
