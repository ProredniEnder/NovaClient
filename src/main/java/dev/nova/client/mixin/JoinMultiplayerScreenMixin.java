package dev.nova.client.mixin;

import dev.nova.client.config.UiChoices;
import dev.nova.client.ui.NovaMultiplayerScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the vanilla multiplayer server list with the custom Nova multiplayer screen. */
@Mixin(JoinMultiplayerScreen.class)
public abstract class JoinMultiplayerScreenMixin {
	@Shadow
	@Final
	private Screen lastScreen;

	@Inject(method = "init", at = @At("TAIL"))
	private void nova$swapToCustomMultiplayer(CallbackInfo ci) {
		try {
			if (!UiChoices.novaMultiplayer()) {
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc == null) {
				return;
			}
			Screen parent = this.lastScreen;
			mc.execute(() -> {
				if (mc.gui != null && mc.gui.screen() instanceof JoinMultiplayerScreen && UiChoices.novaMultiplayer()) {
					mc.gui.setScreen(new NovaMultiplayerScreen(parent));
				}
			});
		} catch (Throwable ignored) {
		}
	}
}
