package dev.nova.client.module.impl.combat;

import dev.nova.client.mixin.LocalPlayerAccessor;
import dev.nova.client.module.impl.misc.BypassModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shared helpers for Crystal Aura / Anchor Aura (targeting, smooth aim, line of sight, hotbar swaps). */
final class CombatHelper {
	private static final long PENDING_SWAP_RESTORE_MS = 0L;

	private CombatHelper() {
	}

	static AbstractClientPlayer findTarget(Minecraft mc, LocalPlayer player, double range) {
		if (mc.level == null) {
			return null;
		}
		AbstractClientPlayer best = null;
		double bestSq = range * range;
		for (AbstractClientPlayer p : mc.level.players()) {
			if (p == player || !p.isAlive() || p.isSpectator()) {
				continue;
			}
			double d = player.distanceToSqr(p);
			if (d <= bestSq) {
				bestSq = d;
				best = p;
			}
		}
		return best;
	}

	static int findHotbarItem(LocalPlayer player, Item item) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < 9; i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty() && s.is(item)) {
				return i;
			}
		}
		return -1;
	}

	static int findEmptyHotbarSlot(LocalPlayer player) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < 9; i++) {
			if (inv.getItem(i).isEmpty()) {
				return i;
			}
		}
		return -1;
	}

	/** Distance from the player's eyes to the closest point of a bounding box. */
	static double eyeDistanceToBox(LocalPlayer player, AABB box) {
		return box.distanceToSqr(player.getEyePosition());
	}

	/**
	 * True when no collision block blocks the view from the eyes to {@code to}.
	 * If {@code allowed} is set, hitting that block is treated as clear (clicking its surface).
	 */
	static boolean hasLineOfSight(Minecraft mc, LocalPlayer player, BlockPos allowed, Vec3 to) {
		if (mc.level == null) {
			return false;
		}
		Vec3 from = player.getEyePosition();
		BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return true;
		}
		if (allowed != null && hit.getBlockPos().equals(allowed)) {
			return true;
		}
		// hit at or beyond the target point is not blocking it
		return hit.getLocation().distanceToSqr(from) >= to.distanceToSqr(from) - 0.02;
	}

	/** Mouse sensitivity rotation granularity in degrees per mouse count. */
	static float mouseGcd(Minecraft mc) {
		try {
			double s = mc.options.sensitivity().get() * 0.6 + 0.2;
			double f = s * s * s * 8.0;
			float gcd = (float) (f * 0.15);
			return Math.max(0.001f, gcd);
		} catch (Throwable t) {
			return 0.05f;
		}
	}

	/**
	 * Rounds a rotation step to a multiple of the mouse GCD without overshooting the
	 * remaining delta. Keeps packet deltas on the same lattice as real mouse input.
	 */
	static float quantizeStep(float step, float total, float gcd) {
		if (gcd <= 0.0f || !Float.isFinite(gcd)) {
			return step;
		}
		float tot = Math.abs(total);
		if (tot <= 0.0001f) {
			return 0.0f;
		}
		if (tot <= gcd) {
			return total;
		}
		float mag = Math.abs(step);
		float q = Math.round(mag / gcd) * gcd;
		if (q < gcd) {
			q = gcd;
		}
		if (q > tot) {
			q = tot;
		}
		return Math.copySign(q, total);
	}

	/**
	 * Turns the player towards a world point and returns true once the crosshair is within
	 * the configured tolerance. With Bypass Smooth Aim the turn is spread over several ticks
	 * (speed limited, GCD quantized, lightly jittered); otherwise it snaps immediately.
	 */
	static boolean aimAt(Minecraft mc, LocalPlayer player, double x, double y, double z) {
		Vec3 eye = player.getEyePosition();
		double dx = x - eye.x;
		double dy = y - eye.y;
		double dz = z - eye.z;
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float targetPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(1.0E-4, horizontal)));
		targetPitch = Mth.clamp(targetPitch, -89.5f, 89.5f);

		if (!BypassModule.smoothAim()) {
			applyRotation(mc, player, targetYaw, targetPitch);
			return true;
		}

		float curYaw = player.getYRot();
		float curPitch = player.getXRot();
		float dYaw = Mth.wrapDegrees(targetYaw - curYaw);
		float dPitch = targetPitch - curPitch;
		float err = Math.max(Math.abs(dYaw), Math.abs(dPitch));
		float tolerance = BypassModule.aimTolerance();
		if (err <= tolerance) {
			return true;
		}

		float h = BypassModule.humanize();
		float maxStep = BypassModule.aimSpeed();
		if (h > 0.0f) {
			// varying rotation speed
			maxStep *= 1.0f - 0.35f * h + (float) Math.random() * 0.45f * h;
		}
		float maxErr = Math.max(Math.abs(dYaw), Math.abs(dPitch));
		float k = Math.min(1.0f, maxStep / Math.max(1.0E-4f, maxErr));
		float stepYaw = dYaw * k;
		float stepPitch = dPitch * k;
		if (h > 0.0f) {
			// small hand-like jitter in step magnitude
			stepYaw += (float) (Math.random() * 0.35 * h) * Math.signum(stepYaw);
			stepPitch += (float) (Math.random() * 0.25 * h) * Math.signum(stepPitch);
			float gcd = mouseGcd(mc);
			stepYaw = quantizeStep(stepYaw, dYaw, gcd);
			stepPitch = quantizeStep(stepPitch, dPitch, gcd);
		}
		float newYaw = curYaw + stepYaw;
		float newPitch = Mth.clamp(curPitch + stepPitch, -90.0f, 90.0f);
		applyRotation(mc, player, newYaw, newPitch);
		float remYaw = Mth.wrapDegrees(targetYaw - newYaw);
		float remPitch = targetPitch - newPitch;
		return Math.max(Math.abs(remYaw), Math.abs(remPitch)) <= tolerance;
	}

	/**
	 * Sets the player's rotation, sends a single rotation packet and syncs LocalPlayer's
	 * last-sent rotation so vanilla does not send a duplicate packet on the next tick.
	 */
	static void applyRotation(Minecraft mc, LocalPlayer player, float yaw, float pitch) {
		pitch = Mth.clamp(pitch, -90.0f, 90.0f);
		player.setYRot(yaw);
		player.setXRot(pitch);
		player.setYHeadRot(yaw);
		ClientPacketListener conn = mc.getConnection();
		if (conn != null) {
			conn.send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, player.onGround(), player.horizontalCollision));
		}
		try {
			LocalPlayerAccessor acc = (LocalPlayerAccessor) (Object) player;
			acc.nova$setYRotLast(yaw);
			acc.nova$setXRotLast(pitch);
		} catch (Throwable ignored) {
		}
	}

	/**
	 * Hotbar swap helper: selects the wanted slot (vanilla's game mode syncs the carried
	 * item packet before the next use/attack), optionally waits one tick before acting and
	 * restores the previous slot a little later instead of swapping back in the same tick.
	 */
	static final class HotbarSwap {
		private int restoreSlot = -1;
		private int activeSlot = -1;
		private long restoreAt = 0L;

		void tick(Minecraft mc, LocalPlayer player) {
			if (restoreSlot >= 0 && System.currentTimeMillis() >= restoreAt) {
				if (player.getInventory().getSelectedSlot() == activeSlot) {
					player.getInventory().setSelectedSlot(restoreSlot);
				}
				reset();
			}
		}

		/**
		 * @return true when the wanted slot is selected and the module may act this tick;
		 *         false when it just switched and {@code waitOneTick} asked to wait.
		 */
		boolean ensureSelected(Minecraft mc, LocalPlayer player, int wanted, boolean waitOneTick) {
			if (wanted < 0 || wanted > 8) {
				return false;
			}
			int current = player.getInventory().getSelectedSlot();
			if (current == wanted) {
				return true;
			}
			if (restoreSlot < 0) {
				restoreSlot = current;
			}
			player.getInventory().setSelectedSlot(wanted);
			activeSlot = wanted;
			restoreAt = System.currentTimeMillis() + 180L;
			return !waitOneTick;
		}

		void scheduleRestore(Minecraft mc, LocalPlayer player, boolean enabled, long delayMs) {
			if (!enabled || restoreSlot < 0) {
				reset();
				return;
			}
			restoreAt = System.currentTimeMillis() + Math.max(PENDING_SWAP_RESTORE_MS, delayMs);
		}

		void forceRestore(Minecraft mc, LocalPlayer player) {
			if (restoreSlot >= 0) {
				if (player != null && player.getInventory().getSelectedSlot() == activeSlot) {
					player.getInventory().setSelectedSlot(restoreSlot);
				}
				reset();
			}
		}

		void reset() {
			restoreSlot = -1;
			activeSlot = -1;
			restoreAt = 0L;
		}
	}
}
