package dev.nova.client.module.impl.misc;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Auto Tool (Prestige-style, original Nova implementation): while you are mining a block, selects
 * the best tool for it from your hotbar — preferring tools that can actually harvest the block,
 * then the highest mining speed. Uses a small randomized swap delay.
 */
public final class AutoToolModule extends Module {
	private final BoolSetting preferCorrect = add(new BoolSetting("Prefer Correct Tool", "Prefer tools that can harvest the block over raw mining speed.", true));
	private final NumberSetting delay = add(new NumberSetting("Delay", "Minimum delay between hotbar tool swaps (ms).", 80, 0, 500, 10, "ms"));

	private long nextSwapAt = 0L;

	public AutoToolModule() {
		super("Auto Tool", "Automatically swaps to the best hotbar tool while mining.", Category.MISC);
	}

	@Override
	public void onDisable() {
		nextSwapAt = 0L;
	}

	@Override
	public void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) {
			return;
		}
		if (BypassModule.paused(mc)) {
			return;
		}
		if (!mc.gameMode.isDestroying()) {
			return;
		}
		if (!(mc.hitResult instanceof BlockHitResult hit)) {
			return;
		}
		BlockState state = mc.level.getBlockState(hit.getBlockPos());
		if (state.isAir()) {
			return;
		}
		Inventory inv = player.getInventory();
		int selected = inv.getSelectedSlot();
		boolean correctFirst = preferCorrect.get();
		double bestScore = toolScore(inv.getItem(selected), state, correctFirst);
		int bestSlot = selected;
		for (int i = 0; i < 9; i++) {
			if (i == selected) {
				continue;
			}
			ItemStack stack = inv.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			double score = toolScore(stack, state, correctFirst);
			if (score > bestScore + 0.01) {
				bestScore = score;
				bestSlot = i;
			}
		}
		if (bestSlot != selected) {
			long now = System.currentTimeMillis();
			if (now < nextSwapAt) {
				return;
			}
			inv.setSelectedSlot(bestSlot);
			nextSwapAt = now + Math.round(delay.get() + Math.random() * 35.0);
		}
	}

	private static double toolScore(ItemStack stack, BlockState state, boolean preferCorrect) {
		if (stack == null || stack.isEmpty()) {
			return 0.0;
		}
		float speed = stack.getDestroySpeed(state);
		boolean correct = stack.isCorrectToolForDrops(state);
		if (speed <= 1.0f && !correct) {
			return 0.0; // not a tool for this block
		}
		double score = speed;
		if (preferCorrect && correct) {
			score += 1000.0;
		}
		return score;
	}
}
