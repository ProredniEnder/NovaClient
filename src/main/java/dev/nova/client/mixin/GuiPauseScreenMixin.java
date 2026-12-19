package dev.nova.client.mixin;

import dev.nova.client.module.impl.misc.NovaPauseModule;
import dev.nova.client.ui.NovaPauseScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Nova Pause: when the vanilla game wants to open its pause screen (Esc in game / focus loss),
 * open NovaPauseScreen instead while the Nova Pause module is enabled.
 */
@Mixin(Gui.class)
public abstract class GuiPauseScreenMixin {
	@Inject(method = "setPauseScreen", at = @At("HEAD"), cancellable = true)
	private void nova$customPauseScreen(boolean bl, boolean bl2, CallbackInfo ci) {
		try {
			if (!NovaPauseModule.isActive()) {
				return;
			}
			Gui gui = (Gui) (Object) this;
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.player == null || gui == null) {
				return;
			}
			Screen current = gui.screen();
			if (current == null) {
				gui.setScreen(new NovaPauseScreen());
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}
}
