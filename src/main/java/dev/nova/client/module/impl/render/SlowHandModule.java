package dev.nova.client.module.impl.render;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.NumberSetting;

/**
 * Slow Hand: slows down the first-person hand swing animation when attacking or mining.
 * Purely visual - attack speed, block breaking speed and packets stay vanilla.
 */
public final class SlowHandModule extends Module {
	private static SlowHandModule instance;

	private final NumberSetting speed = add(new NumberSetting("Speed", "Hand swing animation speed (100% = vanilla, lower = slower).", 20.0, 5.0, 100.0, 5.0, "%"));

	public SlowHandModule() {
		super("Slow Hand", "Slows the hand swing animation when attacking or mining (visual only).", Category.RENDER);
		instance = this;
	}

	/** Swing progress multiplier per tick: 1.0 when disabled (vanilla), lower when active. */
	public static float activeSpeed() {
		SlowHandModule m = instance;
		if (m == null || !m.isEnabled()) {
			return 1.0f;
		}
		return Math.max(0.05f, Math.min(1.0f, m.speed.get().floatValue() / 100.0f));
	}
}
