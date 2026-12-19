package dev.nova.client.module.impl.misc;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

/**
 * Auto Armor (Prestige-style, original Nova implementation): equips the best armor pieces found
 * in your inventory (armor points + toughness, small bonus for enchantments and durability) by
 * comparing them with what you are wearing. Swaps happen through short three-click pickup
 * sequences (one click per step, randomized gaps) in the player inventory container.
 */
public final class AutoArmorModule extends Module {
	private static final int[] ARMOR_MENU_SLOTS = {
		InventoryMenu.ARMOR_SLOT_START, InventoryMenu.ARMOR_SLOT_START + 1,
		InventoryMenu.ARMOR_SLOT_START + 2, InventoryMenu.ARMOR_SLOT_START + 3
	};
	private static final EquipmentSlot[] ARMOR_EQUIP = {
		EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
	};

	private final NumberSetting minDelay = add(new NumberSetting("Min Delay", "Minimum delay between armor swaps (ms).", 140, 40, 1000, 10, "ms"));
	private final NumberSetting maxDelay = add(new NumberSetting("Max Delay", "Maximum delay between armor swaps (ms).", 340, 100, 1500, 10, "ms"));
	private final BoolSetting preferEnchanted = add(new BoolSetting("Prefer Enchanted", "Give enchanted armor a small score bonus.", true));
	private final BoolSetting keepElytra = add(new BoolSetting("Keep Elytra", "Never replace an equipped elytra with a chestplate.", true));

	private int stage = 0;
	private int srcSlot = -1;
	private int dstSlot = -1;
	private long nextClickAt = 0L;
	private long nextSwapAt = 0L;

	public AutoArmorModule() {
		super("Auto Armor", "Automatically equips the best armor from your inventory.", Category.MISC);
	}

	@Override
	public void onDisable() {
		reset();
		nextSwapAt = 0L;
	}

	private void reset() {
		stage = 0;
		srcSlot = -1;
		dstSlot = -1;
		nextClickAt = 0L;
	}

	private long randomDelay() {
		double lo = Math.min(minDelay.get(), maxDelay.get());
		double hi = Math.max(minDelay.get(), maxDelay.get());
		return Math.round(lo + Math.random() * (hi - lo));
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
		if (player.containerMenu != player.inventoryMenu) {
			reset();
			return;
		}
		long now = System.currentTimeMillis();
		int cid = player.inventoryMenu.containerId;

		if (stage > 0) {
			if (now < nextClickAt) {
				return;
			}
			if (stage == 1) {
				// new armor piece is on the cursor -> place it into the armor slot (picks up the old piece)
				mc.gameMode.handleContainerInput(cid, dstSlot, 0, ContainerInput.PICKUP, player);
				stage = 2;
				nextClickAt = now + 55L + Math.round(Math.random() * 45.0);
			} else {
				// old armor piece is on the cursor -> put it back into the source inventory slot
				if (srcSlot >= 0) {
					mc.gameMode.handleContainerInput(cid, srcSlot, 0, ContainerInput.PICKUP, player);
				}
				reset();
				nextSwapAt = now + randomDelay();
			}
			return;
		}

		if (now < nextSwapAt) {
			return;
		}
		AbstractContainerMenu menu = player.inventoryMenu;
		if (!menu.getCarried().isEmpty()) {
			return;
		}
		boolean enchantedBonus = preferEnchanted.get();
		for (int i = 0; i < ARMOR_MENU_SLOTS.length; i++) {
			EquipmentSlot equip = ARMOR_EQUIP[i];
			ItemStack current = menu.getSlot(ARMOR_MENU_SLOTS[i]).getItem();
			if (keepElytra.get() && equip == EquipmentSlot.CHEST && !current.isEmpty() && current.is(Items.ELYTRA)) {
				continue;
			}
			double currentScore = Math.max(0.0, score(current, equip, enchantedBonus));
			int bestSrc = -1;
			double bestScore = currentScore + 0.01;
			for (int slot = InventoryMenu.INV_SLOT_START; slot < InventoryMenu.USE_ROW_SLOT_END; slot++) {
				ItemStack cand = menu.getSlot(slot).getItem();
				if (cand.isEmpty()) {
					continue;
				}
				double sc = score(cand, equip, enchantedBonus);
				if (sc > bestScore) {
					bestScore = sc;
					bestSrc = slot;
				}
			}
			if (bestSrc >= 0) {
				srcSlot = bestSrc;
				dstSlot = ARMOR_MENU_SLOTS[i];
				mc.gameMode.handleContainerInput(cid, srcSlot, 0, ContainerInput.PICKUP, player);
				stage = 1;
				nextClickAt = now + 55L + Math.round(Math.random() * 45.0);
				return;
			}
		}
	}

	/** Armor score for the given slot; -1 when the stack is not armor for that slot. */
	private static double score(ItemStack stack, EquipmentSlot slot, boolean enchantedBonus) {
		if (stack == null || stack.isEmpty()) {
			return 0.0;
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable == null || equippable.slot() != slot) {
			return -1.0;
		}
		double armor = 0.0;
		double toughness = 0.0;
		ItemAttributeModifiers mods = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
		if (mods != null) {
			armor = mods.compute(Attributes.ARMOR, 0.0, slot);
			toughness = mods.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot);
		}
		if (armor <= 0.0 && toughness <= 0.0) {
			return -1.0;
		}
		double score = armor + toughness * 0.5;
		if (enchantedBonus && stack.isEnchanted()) {
			score += 0.25;
		}
		if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
			double remain = 1.0 - stack.getDamageValue() / (double) stack.getMaxDamage();
			score += Math.max(0.0, Math.min(1.0, remain)) * 0.05;
		}
		return score;
	}
}
