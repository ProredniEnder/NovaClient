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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Trigger Bot — "legit / sloppy" edition.
 *
 * Why the old version got flagged:
 *  - it attacked anything within 6 blocks (vanilla survival reach is 3.0 eye-to-hitbox) -> reach flags,
 *  - it trusted mc.crosshairPickEntity from the last rendered frame (stale by up to a tick), so an
 *    attack packet could be sent when the target was no longer under the crosshair,
 *  - every swing fired on the exact same tick the cooldown threshold was crossed -> robotic rhythm.
 *
 * Now:
 *  - reach is clamped to the vanilla entity interaction range (eye to hitbox, small margin),
 *  - every attack is validated at packet time with a fresh view-ray vs. hitbox test,
 *  - human reaction time (160-340 ms default) with a heavy tail and rare distraction pauses,
 *  - Sloppiness: hesitations / skipped click windows, randomized attack-strength threshold per swing
 *    and irregular extra delays so the click rhythm is not constant,
 *  - never attacks while eating, blocking/using an item or while Staff Guard pauses automation.
 *
 * No client-side setting can guarantee an anticheat bypass. Use at your own risk.
 */
public final class TriggerBotModule extends Module {
	private final NumberSetting minDelay = add(new NumberSetting("Min Reaction", "Shortest reaction time before the first hit on a new target (ms).", 160.0, 0.0, 800.0, 10.0, "ms"));
	private final NumberSetting maxDelay = add(new NumberSetting("Max Reaction", "Longest base reaction time before the first hit on a new target (ms).", 340.0, 0.0, 1000.0, 10.0, "ms"));
	private final NumberSetting cooldown = add(new NumberSetting("Cooldown", "Base attack strength required before a swing (%).", 94.0, 50.0, 100.0, 1.0, "%"));
	private final NumberSetting cooldownJitter = add(new NumberSetting("Cooldown Jitter", "Random variation of the attack strength threshold per swing (%).", 8.0, 0.0, 25.0, 1.0, "%"));
	private final NumberSetting sloppiness = add(new NumberSetting("Sloppiness", "How imperfect the bot is: slower reactions, hesitations, skipped click windows, irregular rhythm.", 65.0, 0.0, 100.0, 5.0, "%"));
	private final NumberSetting reachSetting = add(new NumberSetting("Max Reach", "Maximum eye-to-hitbox attack distance (clamped to the vanilla survival reach).", 2.85, 2.0, 3.0, 0.05, ""));
	private final BoolSetting playersOnly = add(new BoolSetting("Players Only", "Attack only players.", true));
	private final BoolSetting weaponOnly = add(new BoolSetting("Weapon Only", "Only with a sword / axe / mace / trident / spear in the main hand.", false));

	private int lastTargetId = -1;
	private long nextAttackAt = 0L;
	private float threshold = 0.94f;

	public TriggerBotModule() {
		super("Trigger Bot", "Attacks the entity under your crosshair — humanized reaction, hesitation and vanilla-safe reach.", Category.COMBAT);
	}

	@Override
	public void onDisable() {
		lastTargetId = -1;
		nextAttackAt = 0L;
		threshold = 0.94f;
	}

	@Override
	public void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) {
			lastTargetId = -1;
			return;
		}
		if (BypassModule.paused(mc)) {
			lastTargetId = -1;
			return;
		}
		Entity hit = mc.crosshairPickEntity;
		if (!validTarget(player, hit)) {
			lastTargetId = -1;
			return;
		}
		long now = System.currentTimeMillis();
		if (hit.getId() != lastTargetId) {
			lastTargetId = hit.getId();
			scheduleReaction(now);
			return;
		}
		if (now < nextAttackAt) {
			return;
		}
		double reach = maxReach(player);
		// fresh check at packet time: the crosshair (current rotation) must still be on the target
		if (!underCrosshair(player, hit, reach)) {
			return;
		}
		if (player.getAttackStrengthScale(0.5f) * 100.0f < threshold) {
			return;
		}
		double slop = sloppiness.get() / 100.0;
		// hesitation: skip this click window like a human who mistimed the click
		if (Math.random() < 0.04 + 0.12 * slop) {
			double extra = 70.0 + Math.random() * (120.0 + 180.0 * slop);
			nextAttackAt = now + BypassModule.humanizeDelay(extra);
			return;
		}
		mc.gameMode.attack(player, hit);
		player.swing(InteractionHand.MAIN_HAND);
		// next swing: new random strength threshold + irregular extra delay (the cooldown gate takes ~11-13 ticks)
		threshold = rollThreshold();
		double extraDelay = 0.0;
		if (Math.random() < 0.35 + 0.45 * slop) {
			extraDelay = 10.0 + Math.random() * (40.0 + 90.0 * slop);
		}
		nextAttackAt = now + BypassModule.humanizeDelay(extraDelay);
	}

	private void scheduleReaction(long now) {
		double lo = Math.min(minDelay.get(), maxDelay.get());
		double hi = Math.max(minDelay.get(), maxDelay.get());
		double slop = sloppiness.get() / 100.0;
		double base = lo + Math.random() * (hi - lo);
		// heavy tail: some reactions are noticeably slower
		if (Math.random() < 0.22 + 0.35 * slop) {
			base *= 1.15 + Math.random() * (0.45 + 0.85 * slop);
		}
		// rare distraction (looked away, blinked, ...)
		if (Math.random() < 0.08 + 0.18 * slop) {
			base += 120.0 + Math.random() * (200.0 + 260.0 * slop);
		}
		nextAttackAt = now + BypassModule.humanizeDelay(base);
		threshold = rollThreshold();
	}

	private float rollThreshold() {
		double base = cooldown.get();
		double j = cooldownJitter.get() * (0.5 + 0.5 * sloppiness.get() / 100.0);
		double v = base + (Math.random() * 2.0 - 1.0) * j;
		v = Math.max(50.0, Math.min(100.0, v));
		return (float) v;
	}

	private double maxReach(LocalPlayer player) {
		double vanilla = 3.0;
		try {
			vanilla = player.entityInteractionRange();
		} catch (Throwable ignored) {
		}
		return Math.max(1.5, Math.min(reachSetting.get(), vanilla - 0.05));
	}

	private boolean validTarget(LocalPlayer player, Entity hit) {
		if (hit == null || hit == player || !hit.isAlive() || !(hit instanceof LivingEntity)) {
			return false;
		}
		if (playersOnly.get() && !(hit instanceof Player)) {
			return false;
		}
		if (weaponOnly.get() && !isWeapon(player)) {
			return false;
		}
		if (player.isUsingItem() || player.isBlocking()) {
			return false; // eating / drawing a bow / blocking with a shield — cannot attack simultaneously
		}
		double reach = maxReach(player);
		double d2 = hit.getBoundingBox().distanceToSqr(player.getEyePosition());
		return d2 <= reach * reach;
	}

	/** Fresh view-ray test against the (slightly inflated) target hitbox within reach. */
	private static boolean underCrosshair(LocalPlayer player, Entity hit, double reach) {
		try {
			Vec3 eye = player.getEyePosition();
			Vec3 look = player.getViewVector(1.0f);
			double maxDist = reach + 0.4;
			AABB box = hit.getBoundingBox().inflate(0.06);
			return box.clip(eye, eye.add(look.scale(maxDist))).isPresent();
		} catch (Throwable t) {
			return true;
		}
	}

	private static boolean isWeapon(LocalPlayer player) {
		String id = player.getMainHandItem().getItem().toString();
		return id.contains("sword") || id.contains("axe") || id.contains("mace") || id.contains("trident") || id.contains("spear");
	}
}
