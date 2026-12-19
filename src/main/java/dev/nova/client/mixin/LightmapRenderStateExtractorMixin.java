package dev.nova.client.mixin;

import dev.nova.client.module.impl.render.FullbrightModule;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fullbright: ko je modul vklopljen, v lightmap stanje podtakne visoko
 * vrednost svetlosti (15.0). Za razliko od spreminjanja options.gamma()
 * to ne vpliva na shranjevanje options.txt.
 */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {
	@Inject(method = "extract", at = @At("TAIL"))
	private void nova$fullbright(LightmapRenderState renderState, float partialTicks, CallbackInfo ci) {
		if (renderState.needsUpdate && FullbrightModule.isActive()) {
			renderState.brightness = 15.0F;
		}
	}
}
