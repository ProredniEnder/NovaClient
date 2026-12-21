package dev.nova.client.module.impl.misc;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

/**
 * FPS Boost: med delovanjem zniža zahtevne vanilla grafične nastavitve
 * (delci, oblaki, senca entitet, AO, render distance, entity distance, vinjeta),
 * ob izklopu pa vse povrne na prvotne vrednosti.
 */
public final class FpsBoostModule extends Module {
	private final BoolSetting particles = add(new BoolSetting("Particles", "Particles set to Minimal.", true));
	private final BoolSetting clouds = add(new BoolSetting("Clouds", "Clouds set to Off.", true));
	private final BoolSetting bobbing = add(new BoolSetting("View Bobbing", "View bobbing set to Off.", true));
	private final BoolSetting shadows = add(new BoolSetting("Entity Shadows", "Entity shadows set to Off.", true));
	private final BoolSetting smoothLighting = add(new BoolSetting("Smooth Lighting", "Smooth lighting (AO) set to Off.", true));
	private final BoolSetting vignette = add(new BoolSetting("Vignette", "Vignette post effect set to Off.", true));
	private final NumberSetting entityDistance = add(new NumberSetting("Entity Distance", "Entity render distance (%) - 50% is the vanilla minimum.", 50.0, 50.0, 100.0, 5.0, "%"));
	private final BoolSetting clampRenderDistance = add(new BoolSetting("Clamp Render Distance", "Caps render distance at Max Chunks while enabled.", true));
	private final NumberSetting renderDistance = add(new NumberSetting("Max Chunks", "Maximum render distance (in chunks) when clamped.", 8, 4, 16, 1, " ch"));

	private boolean saved = false;
	private ParticleStatus origParticles;
	private CloudStatus origClouds;
	private boolean origBobbing;
	private boolean origShadows;
	private boolean origAo;
	private boolean origVignette;
	private double origEntityDistance;
	private int origRenderDistance;

	public FpsBoostModule() {
		super("FPS Boost", "Aggressively lowers demanding vanilla graphics options while enabled.", Category.MISC);
	}

	@Override
	public void onEnable() {
		Minecraft mc = Minecraft.getInstance();
		if (mc != null && mc.options != null) {
			if (!saved) {
				capture(mc.options);
			}
			apply(mc.options);
		}
	}

	@Override
	public void onDisable() {
		Minecraft mc = Minecraft.getInstance();
		Options o = mc == null ? null : mc.options;
		if (o == null || !saved) {
			saved = false;
			return;
		}
		try {
			o.particles().set(origParticles);
			o.cloudStatus().set(origClouds);
			o.bobView().set(origBobbing);
			o.entityShadows().set(origShadows);
			o.ambientOcclusion().set(origAo);
			o.vignette().set(origVignette);
			o.entityDistanceScaling().set(origEntityDistance);
			if (o.renderDistance().get() != origRenderDistance) {
				o.renderDistance().set(origRenderDistance);
			}
		} catch (Throwable ignored) {
		}
		saved = false;
	}

	@Override
	public void onTick(Minecraft mc) {
		if (mc.options == null) {
			return;
		}
		if (!saved) {
			capture(mc.options);
		}
		apply(mc.options);
	}

	private void capture(Options o) {
		origParticles = o.particles().get();
		origClouds = o.cloudStatus().get();
		origBobbing = o.bobView().get();
		origShadows = o.entityShadows().get();
		origAo = o.ambientOcclusion().get();
		origVignette = o.vignette().get();
		origEntityDistance = o.entityDistanceScaling().get();
		origRenderDistance = o.renderDistance().get();
		saved = true;
	}

	private void apply(Options o) {
		if (particles.get() && o.particles().get() != ParticleStatus.MINIMAL) {
			o.particles().set(ParticleStatus.MINIMAL);
		}
		if (clouds.get() && o.cloudStatus().get() != CloudStatus.OFF) {
			o.cloudStatus().set(CloudStatus.OFF);
		}
		if (bobbing.get() && o.bobView().get()) {
			o.bobView().set(false);
		}
		if (shadows.get() && o.entityShadows().get()) {
			o.entityShadows().set(false);
		}
		if (smoothLighting.get() && o.ambientOcclusion().get()) {
			o.ambientOcclusion().set(false);
		}
		if (vignette.get() && o.vignette().get()) {
			o.vignette().set(false);
		}
		// Vanilla's Entity Distance option only accepts 50%-500%; never pass an illegal value
		// (OptionInstance would log an error every tick and never apply it).
		double scale = Math.max(0.5, Math.min(1.0, entityDistance.get() / 100.0));
		if (scale < 0.999 && Math.abs(o.entityDistanceScaling().get() - scale) > 0.001) {
			o.entityDistanceScaling().set(scale);
		}
		int maxChunks = (int) Math.round(renderDistance.get());
		int wantRd = clampRenderDistance.get() ? Math.min(origRenderDistance, maxChunks) : origRenderDistance;
		if (o.renderDistance().get() != wantRd) {
			o.renderDistance().set(wantRd);
		}
	}
}
