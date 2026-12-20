package dev.nova.client.module.impl.combat;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.module.impl.misc.BypassModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Anchor Aura: places a Respawn Anchor near the target, charges it with glowstone and
 * then uses it so it explodes (Overworld / End only; in the Nether an anchor sets spawn).
 * Uses normal player interactions. With Bypass enabled it aims smoothly, waits for the
 * crosshair, delays hotbar swaps and humanizes timings.
 */
public final class AnchorAuraModule extends Module {
	private static final int ACT_NONE = 0;
	private static final int ACT_EXPLODE = 1;
	private static final int ACT_CHARGE = 2;
	private static final int ACT_PLACE = 3;
	private static final long PENDING_TIMEOUT_MS = 850L;

	private final NumberSetting targetRange = add(new NumberSetting("Target Range", "Maximum target distance (blocks).", 6.0, 2.0, 10.0, 0.5, ""));
	private final NumberSetting placeRange = add(new NumberSetting("Place Range", "Maximum distance from your eyes to place an anchor.", 4.5, 2.0, 6.0, 0.5, ""));
	private final NumberSetting actionRange = add(new NumberSetting("Action Range", "Maximum distance to charge or detonate an anchor.", 4.5, 2.0, 6.0, 0.5, ""));
	private final NumberSetting placeDelay = add(new NumberSetting("Place Delay", "Delay between anchor placements (ms).", 120.0, 0.0, 600.0, 10.0, "ms"));
	private final NumberSetting actionDelay = add(new NumberSetting("Action Delay", "Delay between charging and detonating (ms).", 70.0, 0.0, 600.0, 10.0, "ms"));
	private final NumberSetting selfSafe = add(new NumberSetting("Self Safe Distance", "Never place or detonate an anchor closer than this to yourself.", 3.5, 1.5, 8.0, 0.5, ""));
	private final BoolSetting autoPlace = add(new BoolSetting("Auto Place", "Automatically place a Respawn Anchor near the target.", true));
	private final BoolSetting rotate = add(new BoolSetting("Rotate", "Turn your view towards the action.", true));
	private final BoolSetting swapBack = add(new BoolSetting("Swap Back", "Restore the previous hotbar slot after use.", true));

	private long nextPlaceAt = 0L;
	private long nextActionAt = 0L;
	private int pendingType = ACT_NONE;
	private BlockPos pendingPos = null;
	private long pendingSince = 0L;
	private final CombatHelper.HotbarSwap swap = new CombatHelper.HotbarSwap();

	public AnchorAuraModule() {
		super("Anchor Aura", "Places, charges and detonates Respawn Anchors near your target.", Category.COMBAT);
	}

	@Override
	public void onEnable() {
		BypassModule.ensureEnabled();
	}

	@Override
	public void onDisable() {
		clearPending();
		nextPlaceAt = 0L;
		nextActionAt = 0L;
		AuraCoordinator.releaseAnchor();
		Minecraft mc = Minecraft.getInstance();
		if (mc != null) {
			swap.forceRestore(mc, mc.player);
		}
	}

	private void clearPending() {
		pendingType = ACT_NONE;
		pendingPos = null;
		pendingSince = 0L;
	}

	private double placeRange() {
		double r = placeRange.get();
		return BypassModule.safeReach() ? Math.min(r, 4.5) : r;
	}

	private double actionRange() {
		double r = actionRange.get();
		return BypassModule.safeReach() ? Math.min(r, 4.5) : r;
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
			AuraCoordinator.releaseAnchor();
			return;
		}
		if (Level.NETHER.equals(mc.level.dimension())) {
			clearPending();
			AuraCoordinator.releaseAnchor();
			return; // in the Nether an anchor sets spawn instead of exploding
		}
		AbstractClientPlayer target = CombatHelper.findTarget(mc, player, targetRange.get());
		if (target == null) {
			clearPending();
			AuraCoordinator.releaseAnchor();
			return;
		}
		long now = System.currentTimeMillis();
		boolean both = AuraCoordinator.bothEnabled();
		CrystalAuraModule crystalAura = both ? ModuleManager.get(CrystalAuraModule.class) : null;

		// ---- validate pending action
		if (pendingType == ACT_EXPLODE) {
			if (pendingPos == null || now - pendingSince > PENDING_TIMEOUT_MS
				|| !isValidAnchor(mc, player, pendingPos, target, true)) {
				clearPending();
			}
		} else if (pendingType == ACT_CHARGE) {
			if (pendingPos == null || now - pendingSince > PENDING_TIMEOUT_MS
				|| !isValidAnchor(mc, player, pendingPos, target, false)) {
				clearPending();
			}
		} else if (pendingType == ACT_PLACE) {
			if (pendingPos == null || now - pendingSince > PENDING_TIMEOUT_MS
				|| !isValidPlacePos(mc, player, pendingPos, target)) {
				clearPending();
			}
		}

		// ---- scan nearby anchors around the target
		AnchorScan scan = pendingType == ACT_NONE ? scanAnchors(mc, player, target) : null;
		boolean actionableExplode = scan != null && scan.explode != null && chooseExplodeSlot(player) >= 0;
		boolean actionableCharge = scan != null && scan.charge != null
			&& CombatHelper.findHotbarItem(player, Items.GLOWSTONE) >= 0;

		if (both) {
			if (pendingType == ACT_PLACE || pendingType == ACT_EXPLODE || pendingType == ACT_CHARGE) {
				// Finish the anchor sequence already in progress.
				AuraCoordinator.claimAnchorSequence(pendingPos, 2400L);
			} else if (actionableExplode || actionableCharge) {
				// Existing anchor near the target: charge/detonate it before switching to crystals.
				AuraCoordinator.claimAnchorSequence(actionableExplode ? scan.explode : scan.charge, 2400L);
			} else {
				// No anchor sequence in progress - drop any stale anchor hold first.
				AuraCoordinator.releaseAnchor();
				if (!AuraCoordinator.canAct(AuraCoordinator.Mode.ANCHOR)) {
					return; // Crystal Aura owns the current action / hotbar swap
				}
				if (crystalAura != null && crystalAura.isEnabled() && crystalAura.hasOpportunity(mc, player, target)) {
					return; // Crystal Aura has a real action available - let it take this tick
				}
			}
		}

		// ---- choose a new action
		if (pendingType == ACT_NONE) {
			if (actionableExplode && now >= nextActionAt) {
				pendingType = ACT_EXPLODE;
				pendingPos = scan.explode;
				pendingSince = now;
			} else if (actionableCharge && now >= nextActionAt) {
				pendingType = ACT_CHARGE;
				pendingPos = scan.charge;
				pendingSince = now;
			} else if (autoPlace.get() && scan.explode == null && scan.charge == null && now >= nextPlaceAt) {
				int anchorSlot = CombatHelper.findHotbarItem(player, Items.RESPAWN_ANCHOR);
				int glowSlot = CombatHelper.findHotbarItem(player, Items.GLOWSTONE);
				if (anchorSlot >= 0 && glowSlot >= 0) {
					BlockPos pos = findPlacePos(mc, player, target);
					if (pos != null) {
						pendingType = ACT_PLACE;
						pendingPos = pos;
						pendingSince = now;
					}
				}
			}
		}
		if (pendingType == ACT_NONE) {
			if (both && !actionableExplode && !actionableCharge) {
				// Nothing actionable around an existing anchor and no place possible: let Crystal Aura act.
				AuraCoordinator.releaseAnchor();
			}
			return;
		}
		if (both && pendingPos != null) {
			AuraCoordinator.claimAnchorSequence(pendingPos, 2400L);
		}

		// ---- execute
		BlockPos pos = pendingPos;
		if (pos == null) {
			clearPending();
			return;
		}
		if (pendingType == ACT_EXPLODE) {
			if (!isValidAnchor(mc, player, pos, target, true)) {
				clearPending();
				return;
			}
			double hx = pos.getX() + 0.5;
			double hy = pos.getY() + 1.0;
			double hz = pos.getZ() + 0.5;
			if (rotate.get() && !CombatHelper.aimAt(mc, player, hx, hy, hz)) {
				return;
			}
			if (BypassModule.isActive()
				&& !CombatHelper.hasLineOfSight(mc, player, pos, new Vec3(hx, pos.getY() + 0.85, hz))) {
				return;
			}
			int slot = chooseExplodeSlot(player);
			if (slot < 0) {
				clearPending();
				return;
			}
			if (!swap.ensureSelected(mc, player, slot, BypassModule.slotDelay())) {
				return;
			}
			BlockHitResult hit = new BlockHitResult(new Vec3(hx, hy, hz), Direction.UP, pos, false);
			mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
			player.swing(InteractionHand.MAIN_HAND);
			nextActionAt = now + BypassModule.humanizeDelay(actionDelay.get());
			swap.scheduleRestore(mc, player, swapBack.get(), 170L + (long) (Math.random() * 80.0));
			AuraCoordinator.releaseAnchor();
			clearPending();
		} else if (pendingType == ACT_CHARGE) {
			if (!isValidAnchor(mc, player, pos, target, false)) {
				clearPending();
				return;
			}
			int glowSlot = CombatHelper.findHotbarItem(player, Items.GLOWSTONE);
			if (glowSlot < 0) {
				clearPending();
				return;
			}
			double hx = pos.getX() + 0.5;
			double hy = pos.getY() + 1.0;
			double hz = pos.getZ() + 0.5;
			if (rotate.get() && !CombatHelper.aimAt(mc, player, hx, hy, hz)) {
				return;
			}
			if (BypassModule.isActive()
				&& !CombatHelper.hasLineOfSight(mc, player, pos, new Vec3(hx, pos.getY() + 0.85, hz))) {
				return;
			}
			if (!swap.ensureSelected(mc, player, glowSlot, BypassModule.slotDelay())) {
				return;
			}
			BlockHitResult hit = new BlockHitResult(new Vec3(hx, hy, hz), Direction.UP, pos, false);
			mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
			player.swing(InteractionHand.MAIN_HAND);
			nextActionAt = now + BypassModule.humanizeDelay(actionDelay.get());
			swap.scheduleRestore(mc, player, swapBack.get(), 160L + (long) (Math.random() * 80.0));
			if (AuraCoordinator.bothEnabled()) {
				AuraCoordinator.claimAnchorSequence(pos, 2400L);
			}
			clearPending();
		} else if (pendingType == ACT_PLACE) {
			if (!isValidPlacePos(mc, player, pos, target)) {
				clearPending();
				return;
			}
			int anchorSlot = CombatHelper.findHotbarItem(player, Items.RESPAWN_ANCHOR);
			if (anchorSlot < 0) {
				clearPending();
				return;
			}
			BlockPos below = pos.below();
			double hx = pos.getX() + 0.5;
			double hy = pos.getY();
			double hz = pos.getZ() + 0.5;
			if (rotate.get() && !CombatHelper.aimAt(mc, player, hx, hy, hz)) {
				return;
			}
			if (BypassModule.isActive()
				&& !CombatHelper.hasLineOfSight(mc, player, below, new Vec3(hx, pos.getY() - 0.02, hz))) {
				return;
			}
			if (!swap.ensureSelected(mc, player, anchorSlot, BypassModule.slotDelay())) {
				return;
			}
			BlockHitResult hit = new BlockHitResult(new Vec3(hx, hy, hz), Direction.UP, below, false);
			mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
			player.swing(InteractionHand.MAIN_HAND);
			nextPlaceAt = now + BypassModule.humanizeDelay(placeDelay.get());
			swap.scheduleRestore(mc, player, swapBack.get(), 170L + (long) (Math.random() * 80.0));
			if (AuraCoordinator.bothEnabled()) {
				AuraCoordinator.claimAnchorSequence(pos, 2400L);
			}
			clearPending();
		}
	}

	private static final class AnchorScan {
		BlockPos explode;
		BlockPos charge;
	}

	/** Finds full anchors to detonate and partially charged anchors to top up near the target. */
	private AnchorScan scanAnchors(Minecraft mc, LocalPlayer player, AbstractClientPlayer target) {
		AnchorScan scan = new AnchorScan();
		double ar = actionRange();
		double arSq = ar * ar;
		double safeSq = selfSafe.get() * selfSafe.get();
		Vec3 eye = player.getEyePosition();
		BlockPos tp = target.blockPosition();
		double explodeScore = Double.MAX_VALUE;
		double chargeScore = Double.MAX_VALUE;
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				for (int dy = -3; dy <= 3; dy++) {
					BlockPos pos = tp.offset(dx, dy, dz);
					BlockState state = mc.level.getBlockState(pos);
					if (!(state.getBlock() instanceof RespawnAnchorBlock)) {
						continue;
					}
					double cx = pos.getX() + 0.5;
					double cy = pos.getY() + 0.5;
					double cz = pos.getZ() + 0.5;
					double dSelfSq = eye.distanceToSqr(cx, cy, cz);
					if (dSelfSq > arSq || dSelfSq < safeSq) {
						continue;
					}
					double dTargetSq = target.distanceToSqr(cx, cy, cz);
					if (dTargetSq > 36.0) {
						continue;
					}
					if (BypassModule.isActive()
						&& !CombatHelper.hasLineOfSight(mc, player, pos, new Vec3(cx, pos.getY() + 0.85, cz))) {
						continue;
					}
					int charge = state.getValue(RespawnAnchorBlock.CHARGE);
					if (charge >= RespawnAnchorBlock.MAX_CHARGES) {
						if (dTargetSq < explodeScore) {
							explodeScore = dTargetSq;
							scan.explode = pos;
						}
					} else {
						double score = dTargetSq - charge * 6.0;
						if (score < chargeScore) {
							chargeScore = score;
							scan.charge = pos;
						}
					}
				}
			}
		}
		return scan;
	}

	private boolean isValidAnchor(Minecraft mc, LocalPlayer player, BlockPos pos, AbstractClientPlayer target, boolean full) {
		BlockState state = mc.level.getBlockState(pos);
		if (!(state.getBlock() instanceof RespawnAnchorBlock)) {
			return false;
		}
		int charge = state.getValue(RespawnAnchorBlock.CHARGE);
		if (full ? charge < RespawnAnchorBlock.MAX_CHARGES : charge >= RespawnAnchorBlock.MAX_CHARGES) {
			return false;
		}
		double cx = pos.getX() + 0.5;
		double cy = pos.getY() + 0.5;
		double cz = pos.getZ() + 0.5;
		double ar = actionRange();
		double dSelfSq = player.getEyePosition().distanceToSqr(cx, cy, cz);
		if (dSelfSq > ar * ar || dSelfSq < selfSafe.get() * selfSafe.get()) {
			return false;
		}
		return target.distanceToSqr(cx, cy, cz) <= 36.0;
	}

	private boolean isValidPlacePos(Minecraft mc, LocalPlayer player, BlockPos pos, AbstractClientPlayer target) {
		if (!mc.level.getBlockState(pos).isAir() || !mc.level.getBlockState(pos.above()).isAir()) {
			return false;
		}
		BlockPos below = pos.below();
		BlockState support = mc.level.getBlockState(below);
		if (support.isAir() || !support.isFaceSturdy(mc.level, below, Direction.UP)) {
			return false;
		}
		double cx = pos.getX() + 0.5;
		double cy = pos.getY() + 0.5;
		double cz = pos.getZ() + 0.5;
		double pr = placeRange();
		double dSelfSq = player.getEyePosition().distanceToSqr(cx, cy, cz);
		if (dSelfSq > pr * pr || dSelfSq < selfSafe.get() * selfSafe.get()) {
			return false;
		}
		double dTargetSq = target.distanceToSqr(cx, cy, cz);
		return dTargetSq <= 12.25 && dTargetSq >= 0.5;
	}

	private BlockPos findPlacePos(Minecraft mc, LocalPlayer player, AbstractClientPlayer target) {
		double pr = placeRange();
		double prSq = pr * pr;
		double safeSq = selfSafe.get() * selfSafe.get();
		Vec3 eye = player.getEyePosition();
		BlockPos tp = target.blockPosition();
		BlockPos best = null;
		double bestScore = Double.MAX_VALUE;
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				for (int dy = -2; dy <= 3; dy++) {
					BlockPos pos = tp.offset(dx, dy, dz);
					if (!mc.level.getBlockState(pos).isAir() || !mc.level.getBlockState(pos.above()).isAir()) {
						continue;
					}
					BlockPos below = pos.below();
					BlockState support = mc.level.getBlockState(below);
					if (support.isAir() || !support.isFaceSturdy(mc.level, below, Direction.UP)) {
						continue;
					}
					double cx = pos.getX() + 0.5;
					double cy = pos.getY() + 0.5;
					double cz = pos.getZ() + 0.5;
					double dSelfSq = eye.distanceToSqr(cx, cy, cz);
					if (dSelfSq > prSq || dSelfSq < safeSq) {
						continue;
					}
					double dTargetSq = target.distanceToSqr(cx, cy, cz);
					if (dTargetSq > 12.25 || dTargetSq < 0.5) {
						continue;
					}
					if (BypassModule.isActive()
						&& !CombatHelper.hasLineOfSight(mc, player, below, new Vec3(cx, pos.getY() - 0.02, cz))) {
						continue;
					}
					if (dTargetSq < bestScore) {
						bestScore = dTargetSq;
						best = pos;
					}
				}
			}
		}
		return best;
	}

	/** Picks a slot that is not glowstone (using a full anchor with any other item detonates it). */
	private static int chooseExplodeSlot(LocalPlayer player) {
		int cur = player.getInventory().getSelectedSlot();
		if (!player.getInventory().getItem(cur).is(Items.GLOWSTONE)) {
			return cur;
		}
		int empty = CombatHelper.findEmptyHotbarSlot(player);
		if (empty >= 0) {
			return empty;
		}
		for (int i = 0; i < 9; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (!s.isEmpty() && !s.is(Items.GLOWSTONE) && !s.is(Items.RESPAWN_ANCHOR) && !(s.getItem() instanceof BlockItem)) {
				return i;
			}
		}
		for (int i = 0; i < 9; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (!s.isEmpty() && !s.is(Items.GLOWSTONE)) {
				return i;
			}
		}
		return -1;
	}
}
