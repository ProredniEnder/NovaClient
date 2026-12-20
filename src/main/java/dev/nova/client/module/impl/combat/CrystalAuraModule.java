package dev.nova.client.module.impl.combat;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.impl.misc.BypassModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Crystal Aura: automatically places End Crystals on obsidian/bedrock near the target
 * and breaks them again. Works through normal player interactions (gameMode.useItemOn /
 * gameMode.attack). With Bypass enabled it aims smoothly, waits for the crosshair before
 * acting, delays hotbar swaps and humanizes action timings.
 */
public final class CrystalAuraModule extends Module {
	private static final int ACT_NONE = 0;
	private static final int ACT_PLACE = 1;
	private static final int ACT_BREAK = 2;
	private static final long PENDING_TIMEOUT_MS = 750L;

	private final NumberSetting targetRange = add(new NumberSetting("Target Range", "Maximum target distance (blocks).", 6.0, 2.0, 10.0, 0.5, ""));
	private final NumberSetting placeRange = add(new NumberSetting("Place Range", "Maximum distance from your eyes to place a crystal.", 4.5, 2.0, 6.0, 0.5, ""));
	private final NumberSetting breakRange = add(new NumberSetting("Break Range", "Maximum distance to hit a crystal (up to the hitbox edge).", 4.0, 1.0, 6.0, 0.5, ""));
	private final NumberSetting placeDelay = add(new NumberSetting("Place Delay", "Delay between crystal placements (ms).", 80.0, 0.0, 500.0, 10.0, "ms"));
	private final NumberSetting breakDelay = add(new NumberSetting("Break Delay", "Delay between crystal hits (ms).", 60.0, 0.0, 500.0, 10.0, "ms"));
	private final NumberSetting selfSafe = add(new NumberSetting("Self Safe Distance", "Never place a crystal closer than this to yourself.", 3.0, 1.5, 6.0, 0.5, ""));
	private final BoolSetting rotate = add(new BoolSetting("Rotate", "Turn your view towards the action (place / hit).", true));
	private final BoolSetting swapBack = add(new BoolSetting("Swap Back", "Restore the previous hotbar slot after use.", true));

	private long nextPlaceAt = 0L;
	private long nextBreakAt = 0L;
	private int pendingType = ACT_NONE;
	private BlockPos pendingBase = null;
	private int pendingCrystalId = -1;
	private long pendingSince = 0L;
	private final CombatHelper.HotbarSwap swap = new CombatHelper.HotbarSwap();

	public CrystalAuraModule() {
		super("Crystal Aura", "Places and breaks End Crystals near your target.", Category.COMBAT);
	}

	@Override
	public void onEnable() {
		BypassModule.ensureEnabled();
	}

	@Override
	public void onDisable() {
		clearPending();
		nextPlaceAt = 0L;
		nextBreakAt = 0L;
		AuraCoordinator.releaseCrystal();
		Minecraft mc = Minecraft.getInstance();
		if (mc != null) {
			swap.forceRestore(mc, mc.player);
		}
	}

	private void clearPending() {
		pendingType = ACT_NONE;
		pendingBase = null;
		pendingCrystalId = -1;
		pendingSince = 0L;
	}

	private double placeRange() {
		double r = placeRange.get();
		return BypassModule.safeReach() ? Math.min(r, 4.5) : r;
	}

	private double breakRange() {
		double r = breakRange.get();
		return BypassModule.safeReach() ? Math.min(r, 3.6) : r;
	}

	@Override
	public void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null || mc.getConnection() == null || mc.gui.screen() != null) {
			return;
		}
		swap.tick(mc, player);
		if (BypassModule.paused(mc)) {
			clearPending();
			AuraCoordinator.releaseCrystal();
			return;
		}
		AbstractClientPlayer target = CombatHelper.findTarget(mc, player, targetRange.get());
		if (target == null) {
			clearPending();
			AuraCoordinator.releaseCrystal();
			return;
		}
		long now = System.currentTimeMillis();
		boolean both = AuraCoordinator.bothEnabled();

		// ---- validate the pending action
		if (pendingType == ACT_BREAK) {
			EndCrystal c = crystalById(mc, pendingCrystalId);
			if (c == null || now - pendingSince > PENDING_TIMEOUT_MS) {
				clearPending();
			}
		} else if (pendingType == ACT_PLACE) {
			if (pendingBase == null || now - pendingSince > PENDING_TIMEOUT_MS
				|| !isValidBase(mc, player, pendingBase, target)) {
				clearPending();
			}
		}

		if (both && !AuraCoordinator.canAct(AuraCoordinator.Mode.CRYSTAL)) {
			// Anchor Aura owns the current sequence (finishing an anchor) - wait for it.
			clearPending();
			return;
		}

		// ---- pick a new action
		if (pendingType == ACT_NONE) {
			if (now >= nextBreakAt) {
				EndCrystal c = findBreakTarget(mc, player, target);
				if (c != null) {
					pendingType = ACT_BREAK;
					pendingCrystalId = c.getId();
					pendingSince = now;
					AuraCoordinator.claimCrystal(380L);
				}
			}
			if (pendingType == ACT_NONE && now >= nextPlaceAt) {
				BlockPos base = findPlaceBase(mc, player, target);
				if (base != null) {
					pendingType = ACT_PLACE;
					pendingBase = base;
					pendingSince = now;
					AuraCoordinator.claimCrystal(380L);
				}
			}
		}
		if (pendingType == ACT_NONE) {
			return;
		}

		// ---- execute
		if (pendingType == ACT_BREAK) {
			EndCrystal crystal = crystalById(mc, pendingCrystalId);
			if (crystal == null || CombatHelper.eyeDistanceToBox(player, crystal.getBoundingBox()) > breakRange()) {
				clearPending();
				return;
			}
			Vec3 center = crystal.getBoundingBox().getCenter();
			if (rotate.get()) {
				if (!CombatHelper.aimAt(mc, player, center.x, center.y, center.z)) {
					return;
				}
			} else if (BypassModule.isActive()
				&& !CombatHelper.hasLineOfSight(mc, player, null, center)) {
				return;
			}
			if (rotate.get() && !CombatHelper.hasLineOfSight(mc, player, null, center)) {
				return; // wait until a clear angle opens up
			}
			mc.gameMode.attack(player, crystal);
			player.swing(InteractionHand.MAIN_HAND);
			nextBreakAt = now + BypassModule.humanizeDelay(breakDelay.get());
			swap.scheduleRestore(mc, player, swapBack.get(), 140L + (long) (Math.random() * 60.0));
			AuraCoordinator.claimCrystal(380L);
			clearPending();
		} else if (pendingType == ACT_PLACE) {
			BlockPos base = pendingBase;
			if (base == null || !isValidBase(mc, player, base, target)) {
				clearPending();
				return;
			}
			int crystalSlot = CombatHelper.findHotbarItem(player, Items.END_CRYSTAL);
			if (crystalSlot < 0) {
				clearPending();
				return;
			}
			double hx = base.getX() + 0.5;
			double hy = base.getY() + 1.0;
			double hz = base.getZ() + 0.5;
			if (rotate.get()) {
				if (!CombatHelper.aimAt(mc, player, hx, hy, hz)) {
					return;
				}
			}
			if (BypassModule.isActive()
				&& !CombatHelper.hasLineOfSight(mc, player, base, new Vec3(hx, base.getY() + 0.98, hz))) {
				clearPending();
				return;
			}
			if (!swap.ensureSelected(mc, player, crystalSlot, BypassModule.slotDelay())) {
				return; // slot packet goes out first, action next tick
			}
			BlockHitResult hit = new BlockHitResult(new Vec3(hx, hy, hz), Direction.UP, base, false);
			mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
			player.swing(InteractionHand.MAIN_HAND);
			nextPlaceAt = now + BypassModule.humanizeDelay(placeDelay.get());
			swap.scheduleRestore(mc, player, swapBack.get(), 160L + (long) (Math.random() * 80.0));
			AuraCoordinator.claimCrystal(380L);
			clearPending();
		}
	}

	/** True when Crystal Aura has a concrete break or place action available right now. */
	boolean hasOpportunity(Minecraft mc, LocalPlayer player, AbstractClientPlayer target) {
		if (findBreakTarget(mc, player, target) != null) {
			return true;
		}
		if (CombatHelper.findHotbarItem(player, Items.END_CRYSTAL) < 0) {
			return false;
		}
		return findPlaceBase(mc, player, target) != null;
	}

	private static EndCrystal crystalById(Minecraft mc, int id) {
		if (mc.level == null || id < 0) {
			return null;
		}
		Entity e = mc.level.getEntity(id);
		if (e instanceof EndCrystal c && c.isAlive()) {
			return c;
		}
		return null;
	}

	private EndCrystal findBreakTarget(Minecraft mc, LocalPlayer player, AbstractClientPlayer target) {
		double br = breakRange();
		EndCrystal best = null;
		double bestSq = Double.MAX_VALUE;
		for (EndCrystal crystal : mc.level.getEntitiesOfClass(EndCrystal.class, player.getBoundingBox().inflate(br + 2.0))) {
			if (!crystal.isAlive()) {
				continue;
			}
			double dSelf = CombatHelper.eyeDistanceToBox(player, crystal.getBoundingBox());
			if (dSelf > br * br) {
				continue;
			}
			if (target.distanceToSqr(crystal) > 36.0) {
				continue;
			}
			if (BypassModule.isActive() && !CombatHelper.hasLineOfSight(mc, player, null, crystal.getBoundingBox().getCenter())) {
				continue;
			}
			if (dSelf < bestSq) {
				bestSq = dSelf;
				best = crystal;
			}
		}
		return best;
	}

	private boolean isValidBase(Minecraft mc, LocalPlayer player, BlockPos base, AbstractClientPlayer target) {
		BlockState state = mc.level.getBlockState(base);
		if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK)) {
			return false;
		}
		BlockPos cpos = base.above();
		if (!mc.level.getBlockState(cpos).isAir() || !mc.level.getBlockState(cpos.above()).isAir()) {
			return false;
		}
		if (!mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(cpos).inflate(0.6)).isEmpty()) {
			return false;
		}
		double cx = base.getX() + 0.5;
		double cy = base.getY() + 1.0;
		double cz = base.getZ() + 0.5;
		double dSelfSq = player.getEyePosition().distanceToSqr(cx, cy, cz);
		double pr = placeRange();
		if (dSelfSq > pr * pr || dSelfSq < selfSafe.get() * selfSafe.get()) {
			return false;
		}
		return target.distanceToSqr(cx, cy, cz) <= 16.0;
	}

	private BlockPos findPlaceBase(Minecraft mc, LocalPlayer player, AbstractClientPlayer target) {
		double pr = placeRange();
		double prSq = pr * pr;
		double safeSq = selfSafe.get() * selfSafe.get();
		Vec3 eye = player.getEyePosition();
		BlockPos tp = target.blockPosition();
		BlockPos bestBase = null;
		double bestScore = Double.MAX_VALUE;
		int rad = (int) Math.ceil(pr) + 1;
		for (int dx = -rad; dx <= rad; dx++) {
			for (int dz = -rad; dz <= rad; dz++) {
				for (int dy = -3; dy <= 3; dy++) {
					BlockPos base = tp.offset(dx, dy, dz);
					double cx = base.getX() + 0.5;
					double cy = base.getY() + 1.0;
					double cz = base.getZ() + 0.5;
					double dSelfSq = eye.distanceToSqr(cx, cy, cz);
					if (dSelfSq > prSq || dSelfSq < safeSq) {
						continue;
					}
					double dTargetSq = target.distanceToSqr(cx, cy, cz);
					if (dTargetSq > 16.0) {
						continue;
					}
					BlockState baseState = mc.level.getBlockState(base);
					if (!baseState.is(Blocks.OBSIDIAN) && !baseState.is(Blocks.BEDROCK)) {
						continue;
					}
					BlockPos cpos = base.above();
					if (!mc.level.getBlockState(cpos).isAir() || !mc.level.getBlockState(cpos.above()).isAir()) {
						continue;
					}
					if (!mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(cpos).inflate(0.6)).isEmpty()) {
						continue;
					}
					if (BypassModule.isActive()
						&& !CombatHelper.hasLineOfSight(mc, player, base, new Vec3(cx, base.getY() + 0.98, cz))) {
						continue;
					}
					if (dTargetSq < bestScore) {
						bestScore = dTargetSq;
						bestBase = base;
					}
				}
			}
		}
		return bestBase;
	}
}
