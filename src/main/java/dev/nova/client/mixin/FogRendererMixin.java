package dev.nova.client.mixin;

import dev.nova.client.render.NovaSkyRenderer;
import dev.nova.client.visual.NovaVisuals;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tints the terrain / sky fog towards the visual theme's horizon colour while the custom skybox is active. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Inject(method = "computeFogColor", at = @At("RETURN"))
	private void nova$themeFogColor(Camera camera, float partialTicks, ClientLevel level, int renderDistance,
									float darkenWorldAmount, Vector4f dest, CallbackInfo ci) {
		try {
			if (!NovaSkyRenderer.isCustomSkyActive() || level == null || camera == null) {
				return;
			}
			Entity e = camera.entity();
			if (!(e instanceof LocalPlayer player)) {
				return;
			}
			if (player.isUnderWater() || player.isInLava() || player.isSpectator()) {
				return;
			}
			if (player.hasEffect(MobEffects.DARKNESS) || player.hasEffect(MobEffects.BLINDNESS)) {
				return;
			}
			int c = NovaVisuals.fogColor(NovaVisuals.get(), NovaSkyRenderer.dayFactor());
			float r = ((c >> 16) & 0xFF) / 255.0f;
			float g = ((c >> 8) & 0xFF) / 255.0f;
			float b = (c & 0xFF) / 255.0f;
			// Void Storm: lightning briefly lights up the fog / horizon
			if (dev.nova.client.visual.NovaSkyFx.isStorm(NovaVisuals.get().id)) {
				float flash = dev.nova.client.visual.NovaSkyFx.lightningFlash(NovaVisuals.get().id, System.currentTimeMillis());
				if (flash > 0.02f) {
					float f = Math.min(0.55f, flash * 0.45f);
					r = r + (0.78f - r) * f;
					g = g + (0.74f - g) * f;
					b = b + (1.00f - b) * f;
				}
			}
			dest.set(r, g, b, 1.0f);
		} catch (Throwable ignored) {
		}
	}
}
