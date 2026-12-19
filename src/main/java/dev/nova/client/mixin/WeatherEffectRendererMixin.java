package dev.nova.client.mixin;

import dev.nova.client.render.NovaSkyRenderer;
import dev.nova.client.visual.NovaSkyFx;
import dev.nova.client.visual.NovaVisuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Void Storm skybox: injects real world-space rain columns into the vanilla weather renderer
 * right before it renders, while the storm theme is active and the server weather is clear.
 * The streaks fall in the world (not glued to the screen), respect terrain height/lighting
 * and disappear when the theme or custom skybox is disabled.
 */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMixin {
	@Shadow
	private WeatherEffectRenderer.ColumnInstance createRainColumnInstance(RandomSource random, long ticks, int x, int bottomY, int topY,
																		 int z, int lightCoords, float partialTicks) {
		throw new AssertionError();
	}

	@Inject(method = "render", at = @At("HEAD"))
	private void nova$stormRainRender(Vec3 cameraPos, WeatherRenderState renderState, CallbackInfo ci) {
		try {
			Minecraft mc = Minecraft.getInstance();
			ClientLevel level = mc != null ? mc.level : null;
			if (level == null || cameraPos == null || renderState == null) {
				return;
			}
			if (level.dimensionType().skybox() != DimensionType.Skybox.OVERWORLD) {
				return;
			}
			if (!NovaSkyRenderer.isCustomSkyActive() || !NovaSkyFx.isStorm(NovaVisuals.get().id)) {
				return;
			}
			// if the server already sends rain columns, keep them and just make the storm heavier
			if (renderState.intensity > 0.02f && !renderState.rainColumns.isEmpty()) {
				renderState.intensity = Math.max(renderState.intensity, 0.9f);
				return;
			}
			int radius = 11;
			int cx = (int) Math.floor(cameraPos.x);
			int cy = (int) Math.floor(cameraPos.y);
			int cz = (int) Math.floor(cameraPos.z);
			float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			RandomSource random = RandomSource.createThreadLocalInstance();
			int added = 0;
			for (int z = cz - radius; z <= cz + radius; z++) {
				for (int x = cx - radius; x <= cx + radius; x++) {
					int terrainHeight = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
					int y0 = Math.max(cy - 11, terrainHeight);
					int y1 = Math.max(cy + 15, terrainHeight);
					if (y1 - y0 == 0) {
						continue;
					}
					int seed = x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761;
					random.setSeed(seed);
					int lightSampleY = Math.max(cy, terrainHeight);
					int light = LightCoordsUtil.getLightCoords(level, pos.set(x, lightSampleY, z));
					renderState.rainColumns.add(this.createRainColumnInstance(random, level.getGameTime(), x, y0, y1, z, light, partialTicks));
					added++;
				}
			}
			if (added > 0) {
				renderState.intensity = 1.0f;
				renderState.radius = Math.max(renderState.radius, radius);
			}
		} catch (Throwable ignored) {
		}
	}
}
