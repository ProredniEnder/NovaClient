package dev.nova.client.module.impl.combat;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.impl.misc.BypassModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Avtomatsko klika (napada entiteto pod križcem), ko držiš levi gumb miške. */
public final class AutoClickerModule extends Module {
	private final NumberSetting minCps = add(new NumberSetting("Min CPS", "Minimum clicks per second.", 8.0, 1.0, 20.0, 1.0, ""));
	private final NumberSetting maxCps = add(new NumberSetting("Max CPS", "Maximum clicks per second.", 12.0, 1.0, 20.0, 1.0, ""));
	private final NumberSetting cooldown = add(new NumberSetting("Cooldown", "Minimum attack strength required to click (%).", 92.0, 50.0, 100.0, 1.0, "%"));
	private final BoolSetting onHold = add(new BoolSetting("Only On Hold", "Only click while holding the left mouse button.", true));

	private long nextClickAt = 0L;

	public AutoClickerModule() {
		super("Auto Clicker", "Clicks for you at a randomized CPS.", Category.COMBAT);
	}

	@Override
	public void onDisable() {
		nextClickAt = 0L;
	}

	@Override
	public void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) {
			return;
		}
		if (!mc.mouseHandler.isMouseGrabbed()) {
			return;
		}
		if (BypassModule.paused(mc)) {
			return;
		}
		if (onHold.get() && !mc.mouseHandler.isLeftPressed()) {
			return;
		}
		Entity hit = mc.crosshairPickEntity;
		if (hit == null || hit == player || !hit.isAlive() || !(hit instanceof LivingEntity)) {
			return;
		}
		if (player.distanceToSqr(hit) > 36.0) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now < nextClickAt) {
			return;
		}
		if (player.getAttackStrengthScale(0.5f) * 100.0f < cooldown.get()) {
			return;
		}
		mc.gameMode.attack(player, hit);
		player.swing(InteractionHand.MAIN_HAND);
		double lo = Math.max(1.0, Math.min(minCps.get(), maxCps.get()));
		double hi = Math.max(1.0, Math.max(minCps.get(), maxCps.get()));
		double cps = lo + Math.random() * (hi - lo);
		nextClickAt = now + BypassModule.humanizeDelay(1000.0 / cps);
	}
}
