package dev.nova.client.mixin;

import dev.nova.client.module.impl.player.FreeLookModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Free Look: while the hold key is down, mouse movement no longer turns the player;
 * it is captured as a camera-only offset (see CameraFreeLookMixin) so movement keeps
 * following the original view direction.
 */
@Mixin(Entity.class)
public abstract class EntityTurnMixin {
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true)
	private void nova$freeLookTurn(double xo, double yo, CallbackInfo ci) {
		if ((Object) this instanceof LocalPlayer && FreeLookModule.isLooking()) {
			FreeLookModule.captureTurn(xo, yo);
			ci.cancel();
		}
	}
}
