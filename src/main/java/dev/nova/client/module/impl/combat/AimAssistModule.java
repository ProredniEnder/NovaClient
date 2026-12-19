package dev.nova.client.module.impl.combat;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.impl.misc.BypassModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.EnumSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Legit aim assist: gladko obrne pogled proti najbližji tarči v FOV. */
public final class AimAssistModule extends Module {
	public enum Mode {LEGIT, SMOOTH}

	private final NumberSetting range = add(new NumberSetting("Range", "Maximum target distance (blocks).", 4.5, 1.0, 8.0, 0.1, ""));
	private final NumberSetting fov = add(new NumberSetting("FOV", "Field of view angle in which targets are detected (degrees).", 70.0, 10.0, 180.0, 1.0, " deg"));
	private final NumberSetting speed = add(new NumberSetting("Speed", "Rotation speed towards the target.", 35.0, 1.0, 100.0, 1.0, "%"));
	private final NumberSetting randomness = add(new NumberSetting("Randomness", "Random variation in rotation speed (more human-like).", 15.0, 0.0, 100.0, 1.0, "%"));
	private final BoolSetting vertical = add(new BoolSetting("Vertical", "Also rotate vertically (pitch).", true));
	private final BoolSetting playersOnly = add(new BoolSetting("Players Only", "Target players only.", true));
	private final EnumSetting<Mode> mode = add(new EnumSetting<>("Mode", "Legit = visible smooth turning; Smooth = slower easing.", Mode.LEGIT));

	public AimAssistModule() {
		super("Aim Assist", "Smoothly aims at targets in your FOV.", Category.COMBAT);
	}

	@Override
	public void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gui.screen() != null) {
			return;
		}
		if (BypassModule.paused(mc)) {
			return;
		}
		Vec3 eye = player.getEyePosition();
		double maxRangeSq = range.get() * range.get();
		float halfFov = fov.get().floatValue() * 0.5f;

		AbstractClientPlayer best = null;
		float bestYawDelta = 0.0f;
		float bestPitchDelta = 0.0f;
		float bestScore = Float.MAX_VALUE;

		for (AbstractClientPlayer candidate : mc.level.players()) {
			if (candidate == player || !candidate.isAlive() || candidate.isSpectator()) {
				continue;
			}
			if (player.distanceToSqr(candidate) > maxRangeSq) {
				continue;
			}
			Vec3 target = candidate.position().add(0.0, (candidate.getEyeY() - candidate.getY()) * 0.8, 0.0);
			Vec3 diff = target.subtract(eye);
			double horizontal = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
			if (horizontal < 0.01) {
				continue;
			}
			float targetYaw = (float) Math.toDegrees(Math.atan2(-diff.x, diff.z));
			float targetPitch = (float) -Math.toDegrees(Math.atan2(diff.y, horizontal));
			float yawDelta = Mth.wrapDegrees(targetYaw - player.getYRot());
			float pitchDelta = targetPitch - player.getXRot();
			if (Math.abs(yawDelta) > halfFov || Math.abs(pitchDelta) > halfFov) {
				continue;
			}
			float score = yawDelta * yawDelta + pitchDelta * pitchDelta;
			if (score < bestScore) {
				bestScore = score;
				best = candidate;
				bestYawDelta = yawDelta;
				bestPitchDelta = pitchDelta;
			}
		}

		if (best == null) {
			return;
		}

		float base = speed.get().floatValue() / 100.0f;
		base *= mode.get() == Mode.SMOOTH ? 0.45f : 0.75f;
		float jitter = 1.0f + (float) ((Math.random() * 2.0 - 1.0) * (randomness.get() / 100.0) * 0.45);
		float factor = Math.max(0.0f, Math.min(1.0f, base * jitter));

		float addYaw = bestYawDelta * factor;
		if (Math.abs(addYaw) < 0.02f && Math.abs(bestYawDelta) > 0.05f) {
			addYaw = Math.copySign(0.02f, bestYawDelta);
		}
		float addPitch = vertical.get() ? bestPitchDelta * factor : 0.0f;

		// Bypass humanization: quantize the rotation step to the mouse-sensitivity lattice
		if (BypassModule.humanize() > 0.0f) {
			float gcd = CombatHelper.mouseGcd(mc);
			addYaw = CombatHelper.quantizeStep(addYaw, bestYawDelta, gcd);
			if (vertical.get()) {
				addPitch = CombatHelper.quantizeStep(addPitch, bestPitchDelta, gcd);
			}
		}
		float newYaw = player.getYRot() + addYaw;
		float newPitch = vertical.get() ? Mth.clamp(player.getXRot() + addPitch, -90.0f, 90.0f) : player.getXRot();
		// sends one consistent rotation packet (no duplicate vanilla packet next tick)
		CombatHelper.applyRotation(mc, player, newYaw, newPitch);
	}
}
