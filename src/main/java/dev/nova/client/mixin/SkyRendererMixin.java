package dev.nova.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nova.client.render.NovaSkyRenderer;
import dev.nova.client.visual.NovaVisuals;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks the vanilla sky renderer to draw the Nova skybox (day/night + effects) instead of
 * the vanilla sky disc, sun/moon/stars and sunrise/sunset fan. The sun and moon are baked
 * into our skybox textures, so vanilla's ones are hidden while the custom sky is active.
 */
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void nova$captureSkyState(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo ci) {
		try {
			NovaSkyRenderer.capture(state);
			if (NovaSkyRenderer.isCustomSkyActive()) {
				float dayF = NovaSkyRenderer.dayFactor();
				state.skyColor = NovaVisuals.fogColor(NovaVisuals.get(), dayF) | 0xFF000000;
				state.starBrightness = 0.0f;
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "renderSkyDisc", at = @At("HEAD"), cancellable = true)
	private void nova$renderCustomSkyDisc(int skyColor, CallbackInfo ci) {
		try {
			if (NovaSkyRenderer.renderCustomSky()) {
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "renderSunMoonAndStars", at = @At("HEAD"), cancellable = true)
	private void nova$hideVanillaSunMoon(PoseStack poseStack, float sunAngle, float moonAngle, float starAngle, MoonPhase moonPhase,
										  float rainBrightness, float starBrightness, CallbackInfo ci) {
		try {
			if (NovaSkyRenderer.isCustomSkyActive()) {
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "renderSunriseAndSunset", at = @At("HEAD"), cancellable = true)
	private void nova$hideVanillaSunrise(PoseStack poseStack, float sunAngle, int sunriseAndSunsetColor, CallbackInfo ci) {
		try {
			if (NovaSkyRenderer.isCustomSkyActive()) {
				ci.cancel();
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void nova$closeDome(CallbackInfo ci) {
		try {
			NovaSkyRenderer.closeDome();
		} catch (Throwable ignored) {
		}
	}
}
