package dev.nova.client.module.impl.render;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;

/**
 * Fullbright: LightmapRenderStateExtractorMixin podtakne visoko svetlost v lightmap,
 * kadar je ta modul vklopljen (brez spremembe options.txt).
 */
public final class FullbrightModule extends Module {
	private static volatile boolean active = false;

	public FullbrightModule() {
		super("Fullbright", "Maximum brightness — see in the dark.", Category.RENDER);
	}

	public static boolean isActive() {
		return active;
	}

	@Override
	public void onEnable() {
		active = true;
	}

	@Override
	public void onDisable() {
		active = false;
	}

	/** Ob nalaganju konfiguracije: nastavi stanje brez notifikacije. */
	public void applyLoadedState(boolean value) {
		active = value;
		setEnabledSilently(value);
	}

	private void setEnabledSilently(boolean value) {
		// setEnabled() brez notifikacij med loadanjem (NovaClient.isReady() je takrat še false)
		super.setEnabled(value);
	}
}
