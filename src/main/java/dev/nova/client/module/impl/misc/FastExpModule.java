package dev.nova.client.module.impl.misc;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.EnumSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * Fast EXP (Prestige-style, original Nova implementation):
 *  - MANUAL: throws Experience Bottles faster while you hold right click with bottles selected.
 *  - AUTOMATIC: when equipped gear has Mending and is damaged, selects an Experience Bottle from
 *    your hotbar and throws it on a randomized delay until the gear is repaired, then restores
 *    your previous hotbar slot.
 */
public final class FastExpModule extends Module {
	public enum Mode {
		MANUAL, AUTOMATIC
	}

	private final EnumSetting<Mode> mode = add(new EnumSetting<>("Mode", "Manual: faster bottles while holding right click. Automatic: repairs damaged Mending gear from your hotbar.", Mode.MANUAL));
	private final NumberSetting minDelay = add(new NumberSetting("Min Delay", "Minimum delay between bottle throws (ms).", 120, 50, 600, 10, "ms"));
	private final NumberSetting maxDelay = add(new NumberSetting("Max Delay", "Maximum delay between bottle throws (ms).", 260, 100, 800, 10, "ms"));

	private long nextThrowAt = 0L;
	private int restoreSlot = -1;
	private int activeSlot = -1;

	public FastExpModule() {
		super("Fast EXP", "Throws Experience Bottles faster, or automatically repairs damaged Mending gear.", Category.MISC);
	}

	@Override
	public void onDisable() {
		nextThrowAt = 0L;
		restoreSelectedSlot();
	}

	private long randomDelay() {
		double lo = Math.min(minDelay.get(), maxDelay.get());
		double hi = Math.max(minDelay.get(), maxDelay.get());
		return Math.round(lo + Math.random() * (hi - lo));
	}

	private void restoreSelectedSlot() {
		if (restoreSlot < 0) {
			activeSlot = -1;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc == null ? null : mc.player;
		if (player != null && activeSlot >= 0 && player.getInventory().getSelectedSlot() == activeSlot) {
			player.getInventory().setSelectedSlot(restoreSlot);
		}
		restoreSlot = -1;
		activeSlot = -1;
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
		long now = System.currentTimeMillis();

		if (mode.get() == Mode.MANUAL) {
			if (restoreSlot >= 0) {
				restoreSelectedSlot();
			}
			if (mc.options == null || !mc.options.keyUse.isDown()) {
				return;
			}
			if (!player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE)) {
				return;
			}
			if (now < nextThrowAt) {
				return;
			}
			useBottle(mc, player);
			nextThrowAt = now + randomDelay();
			return;
		}

		// AUTOMATIC
		if (!needsMending(player)) {
			restoreSelectedSlot();
			return;
		}
		int slot = findHotbarBottle(player);
		if (slot < 0) {
			restoreSelectedSlot();
			return;
		}
		int selected = player.getInventory().getSelectedSlot();
		if (slot != selected) {
			if (restoreSlot < 0) {
				restoreSlot = selected;
			}
			activeSlot = slot;
			player.getInventory().setSelectedSlot(slot);
			nextThrowAt = Math.max(nextThrowAt, now + 75L);
			return;
		}
		if (now < nextThrowAt) {
			return;
		}
		useBottle(mc, player);
		nextThrowAt = now + randomDelay();
	}

	private static void useBottle(Minecraft mc, LocalPlayer player) {
		mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
		player.swing(InteractionHand.MAIN_HAND);
	}

	private static int findHotbarBottle(LocalPlayer player) {
		for (int i = 0; i < 9; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty() && stack.is(Items.EXPERIENCE_BOTTLE)) {
				return i;
			}
		}
		return -1;
	}

	private static boolean needsMending(LocalPlayer player) {
		EquipmentSlot[] slots = {
			EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
			EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
		};
		for (EquipmentSlot slot : slots) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty() || !stack.isDamageableItem() || stack.getDamageValue() <= 0) {
				continue;
			}
			if (hasMending(stack)) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasMending(ItemStack stack) {
		var enchants = stack.getEnchantments();
		if (enchants == null || enchants.isEmpty()) {
			return false;
		}
		for (Holder<Enchantment> holder : enchants.keySet()) {
			if (holder.is(Enchantments.MENDING)) {
				return true;
			}
		}
		return false;
	}
}
