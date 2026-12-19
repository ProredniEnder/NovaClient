package dev.nova.client.module.impl.donut;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.hud.HudManager;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.module.impl.misc.FpsBoostModule;
import dev.nova.client.module.impl.movement.SprintModule;
import dev.nova.client.ui.NotificationManager;

/**
 * DonutSMP Mode: en klik vklopi DonutSMP komplet (BaseHunter, FPS Boost,
 * Sprint, Donut Region HUD in Base Radar). Izklop odstrani Donut orodja.
 */
public final class DonutModeModule extends Module {
	public DonutModeModule() {
		super("DonutSMP Mode", "DonutSMP preset — BaseHunter, region map, FPS Boost and Sprint.", Category.MISC);
	}

	@Override
	public void onEnable() {
		if (ConfigManager.isLoading()) {
			return;
		}
		enable(FpsBoostModule.class);
		enable(BaseHunterModule.class);
		enable(SprintModule.class);
		HudManager.setEnabled("donut_region", true);
		HudManager.setEnabled("base_radar", true);
		NotificationManager.toast("DonutSMP Mode", "BaseHunter + FPS Boost + Sprint + region map enabled.", NotificationManager.Type.SUCCESS);
	}

	@Override
	public void onDisable() {
		if (ConfigManager.isLoading()) {
			return;
		}
		BaseHunterModule bh = ModuleManager.get(BaseHunterModule.class);
		if (bh != null) {
			bh.setEnabled(false);
		}
		HudManager.setEnabled("donut_region", false);
		HudManager.setEnabled("base_radar", false);
	}

	private static void enable(Class<? extends Module> type) {
		Module m = ModuleManager.get(type);
		if (m != null && !m.isEnabled()) {
			m.setEnabled(true);
		}
	}
}
