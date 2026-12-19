package dev.nova.client.mixin;

import dev.nova.client.config.UiChoices;
import dev.nova.client.ui.NovaSingleplayerScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the vanilla singleplayer world list with the custom Nova singleplayer screen. */
@Mixin(SelectWorldScreen.class)
public abstract class SelectWorldScreenMixin {
	@Shadow
	@Final
	protected Screen lastScreen;

	@Inject(method = "init", at = @At("TAIL"))
	private void nova$swapToCustomSingleplayer(CallbackInfo ci) {
		try {
			if (!UiChoices.novaSingleplayer()) {
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc == null) {
				return;
			}
			Screen parent = this.lastScreen;
			mc.execute(() -> {
				if (mc.gui != null && mc.gui.screen() instanceof SelectWorldScreen && UiChoices.novaSingleplayer()) {
					mc.gui.setScreen(new NovaSingleplayerScreen(parent));
				}
			});
		} catch (Throwable ignored) {
		}
	}
}
