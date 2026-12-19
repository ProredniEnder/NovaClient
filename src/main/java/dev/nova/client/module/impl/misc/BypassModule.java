package dev.nova.client.module.impl.misc;

import dev.nova.client.config.ConfigManager;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.module.impl.player.StaffDetectorModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

/**
 * Bypass: humanizes combat automation so it looks like a real player.
 * - smooth aim (no instant snaps), mouse-GCD quantized steps, micro jitter
 * - randomized action timings and occasional hesitation
 * - hotbar slot changes at least one tick before an action (no same-tick swap-back)
 * - vanilla-safe interaction ranges and line-of-sight checks
 * - Staff Guard: pauses automation while detected staff is nearby
 *
 * No client-side setting can guarantee an anticheat bypass; this only removes the
 * most obvious packet patterns. Use at your own risk.
 */
public final class BypassModule extends Module {
	private static BypassModule instance;

	private final BoolSetting smoothAim = add(new BoolSetting("Smooth Aim", "Rotate towards targets over several ticks instead of snapping.", true));
	private final NumberSetting aimSpeed = add(new NumberSetting("Aim Speed", "Maximum rotation speed while aiming (degrees per tick).", 16.0, 4.0, 40.0, 1.0, " deg/t"));
	private final NumberSetting aimTolerance = add(new NumberSetting("Aim Tolerance", "Angle at which an action is allowed to fire.", 2.0, 0.5, 6.0, 0.25, " deg"));
	private final NumberSetting humanize = add(new NumberSetting("Humanize", "Amount of mouse-GCD quantization, speed variance and aim jitter.", 60.0, 0.0, 100.0, 5.0, "%"));
	private final NumberSetting timingJitter = add(new NumberSetting("Timing Jitter", "Random variation of action/click delays plus rare micro-pauses.", 45.0, 0.0, 100.0, 5.0, "%"));
	private final BoolSetting safeReach = add(new BoolSetting("Safe Reach", "Clamp place/break ranges to vanilla-safe values.", true));
	private final BoolSetting slotDelay = add(new BoolSetting("Slot Delay", "Switch hotbar slot one tick before using an item; restore later.", true));
	private final BoolSetting staffGuard = add(new BoolSetting("Staff Guard", "Pause combat automation while detected staff is nearby.", true));
	private final NumberSetting staffRadius = add(new NumberSetting("Staff Radius", "Distance at which Staff Guard pauses automation (blocks).", 24.0, 8.0, 64.0, 2.0, ""));

	public BypassModule() {
		super("Bypass", "Humanizes aim, clicks and swaps of combat modules (legit-like).", Category.MISC);
		instance = this;
	}

	@Override
	public void onEnable() {
		if (ConfigManager.isLoading()) {
			return;
		}
		// Staff Guard needs staff data from the Staff Detector; turning it on shows the HUD list too.
		StaffDetectorModule detector = ModuleManager.get(StaffDetectorModule.class);
		if (detector != null && !detector.isEnabled()) {
			detector.setEnabled(true);
		}
	}

	// ------------------------------------------------------------------ static accessors

	public static BypassModule get() {
		return instance;
	}

	public static boolean isActive() {
		return instance != null && instance.isEnabled();
	}

	/** Auto-enables Bypass when a blatant combat module is switched on (unless the config is loading). */
	public static void ensureEnabled() {
		if (instance != null && !instance.isEnabled() && !ConfigManager.isLoading()) {
			instance.setEnabled(true);
		}
	}

	public static boolean smoothAim() {
		return isActive() && instance.smoothAim.get();
	}

	public static float aimSpeed() {
		return isActive() ? instance.aimSpeed.get().floatValue() : 180.0f;
	}

	public static float aimTolerance() {
		return isActive() ? instance.aimTolerance.get().floatValue() : 0.05f;
	}

	public static float humanize() {
		return isActive() ? instance.humanize.get().floatValue() / 100.0f : 0.0f;
	}

	public static float timingJitter() {
		return isActive() ? instance.timingJitter.get().floatValue() / 100.0f : 0.0f;
	}

	public static boolean safeReach() {
		return isActive() && instance.safeReach.get();
	}

	public static boolean slotDelay() {
		return isActive() && instance.slotDelay.get();
	}

	/**
	 * Adds human-like variation to a delay in milliseconds. Returns the input unchanged
	 * (rounded) when Bypass is off or Timing Jitter is 0.
	 */
	public static long humanizeDelay(double baseMs) {
		float j = timingJitter();
		if (baseMs <= 0.0 || j <= 0.0f) {
			return Math.max(0L, Math.round(baseMs));
		}
		double factor = 1.0 + (Math.random() * 2.0 - 1.0) * 0.35 * j;
		double out = baseMs * factor;
		// occasional hesitation (never on every action)
		if (Math.random() < 0.07 * j) {
			out += baseMs * (0.35 + Math.random() * 0.75 * j);
		}
		out = Math.max(baseMs * 0.45, out);
		return Math.max(0L, Math.round(out));
	}

	/** True while staff automation should pause (Staff Guard active and detected staff is nearby). */
	public static boolean paused(Minecraft mc) {
		if (!isActive() || mc == null || mc.level == null || mc.player == null) {
			return false;
		}
		if (!instance.staffGuard.get()) {
			return false;
		}
		List<String> names = StaffDetectorModule.getStaffNames();
		if (names.isEmpty()) {
			return false;
		}
		double r = instance.staffRadius.get();
		double rSq = r * r;
		LocalPlayer self = mc.player;
		for (AbstractClientPlayer p : mc.level.players()) {
			if (p == self || p.isSpectator() || !p.isAlive()) {
				continue;
			}
			if (!containsIgnoreCase(names, p.getScoreboardName())) {
				continue;
			}
			if (p.distanceToSqr(self) <= rSq) {
				return true;
			}
		}
		return false;
	}

	private static boolean containsIgnoreCase(List<String> list, String value) {
		for (String s : list) {
			if (s.equalsIgnoreCase(value)) {
				return true;
			}
		}
		return false;
	}
}
