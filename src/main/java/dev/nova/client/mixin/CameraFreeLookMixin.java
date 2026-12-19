package dev.nova.client.mixin;

import dev.nova.client.module.impl.player.FreeLookModule;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Free Look: doda zamik (yaw/pitch) na kamerino rotacijo, potem ko ta prevzame rotacijo igralca. */
@Mixin(Camera.class)
public abstract class CameraFreeLookMixin {
	@Shadow
	private float yRot;

	@Shadow
	private float xRot;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("RETURN"))
	private void nova$freeLookCamera(float partialTicks, CallbackInfo ci) {
		if (FreeLookModule.isActive()) {
			float yo = FreeLookModule.yawOffset();
			float po = FreeLookModule.pitchOffset();
			if (Math.abs(yo) > 0.001f || Math.abs(po) > 0.001f) {
				this.setRotation(this.yRot + yo, Mth.clamp(this.xRot + po, -90.0F, 90.0F));
			}
		}
	}
}
