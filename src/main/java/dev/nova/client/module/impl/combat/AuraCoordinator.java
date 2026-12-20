package dev.nova.client.module.impl.combat;

import dev.nova.client.module.ModuleManager;
import net.minecraft.core.BlockPos;

/**
 * Shared arbitration between Crystal Aura and Anchor Aura when both are enabled together.
 *
 * Rules:
 *  - Only one aura may act at a time; a short lease covers the active action / hotbar swap.
 *  - An existing anchor that can be charged or detonated preempts Crystal Aura so the anchor
 *    sequence is always finished (no half-charged anchors left behind).
 *  - Otherwise Crystal Aura is the primary damage source while it has a concrete action
 *    (an End Crystal to break or an obsidian/bedrock base + crystal to place).
 *  - Anchor Aura places a new anchor only when Crystal Aura has nothing it can do this tick
 *    (for example target standing on regular blocks without obsidian/bedrock, or no crystals).
 */
final class AuraCoordinator {
	enum Mode {
		NONE, CRYSTAL, ANCHOR
	}

	private static volatile Mode mode = Mode.NONE;
	private static volatile long leaseUntil = 0L;
	private static volatile BlockPos anchorFocus = null;
	private static volatile long anchorFocusUntil = 0L;

	private AuraCoordinator() {
	}

	static boolean bothEnabled() {
		try {
			CrystalAuraModule crystal = ModuleManager.get(CrystalAuraModule.class);
			AnchorAuraModule anchor = ModuleManager.get(AnchorAuraModule.class);
			return crystal != null && anchor != null && crystal.isEnabled() && anchor.isEnabled();
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean anchorOwned(long now) {
		return (anchorFocus != null && now < anchorFocusUntil) || (mode == Mode.ANCHOR && now < leaseUntil);
	}

	static boolean canAct(Mode who) {
		if (!bothEnabled()) {
			return true;
		}
		long now = System.currentTimeMillis();
		if (who == Mode.ANCHOR) {
			if (anchorFocus != null && now < anchorFocusUntil) {
				return true;
			}
			return mode != Mode.CRYSTAL || now >= leaseUntil;
		}
		if (anchorOwned(now)) {
			return false;
		}
		return mode != Mode.ANCHOR || now >= leaseUntil;
	}

	/** Reserve Crystal Aura's next place/break action (never overrides an active anchor sequence). */
	static void claimCrystal(long ms) {
		if (!bothEnabled()) {
			return;
		}
		long now = System.currentTimeMillis();
		if (anchorOwned(now)) {
			return;
		}
		mode = Mode.CRYSTAL;
		leaseUntil = Math.max(leaseUntil, now + Math.max(120L, ms));
	}

	/** Mark that Anchor Aura has started/continues an anchor sequence around {@code pos}. */
	static void claimAnchorSequence(BlockPos pos, long ms) {
		if (!bothEnabled()) {
			return;
		}
		long now = System.currentTimeMillis();
		long until = now + Math.max(250L, ms);
		mode = Mode.ANCHOR;
		leaseUntil = Math.max(leaseUntil, until);
		if (pos != null) {
			anchorFocus = pos;
			anchorFocusUntil = Math.max(anchorFocusUntil, until);
		}
	}

	static void releaseAnchor() {
		anchorFocus = null;
		anchorFocusUntil = 0L;
		if (mode == Mode.ANCHOR) {
			mode = Mode.NONE;
			leaseUntil = 0L;
		}
	}

	static void releaseCrystal() {
		if (mode == Mode.CRYSTAL) {
			mode = Mode.NONE;
			leaseUntil = 0L;
		}
	}

	static void reset() {
		mode = Mode.NONE;
		leaseUntil = 0L;
		anchorFocus = null;
		anchorFocusUntil = 0L;
	}
}
