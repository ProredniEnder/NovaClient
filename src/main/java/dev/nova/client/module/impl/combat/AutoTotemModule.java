package dev.nova.client.module.impl.combat;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.impl.misc.BypassModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Auto Totem (Prestige-style, original Nova implementation): keeps a Totem of Undying in your
 * offhand. Totems in the hotbar are swapped with a single SWAP click; totems from the main
 * inventory are moved with a short three-click pickup sequence (one click per step, with small
 * randomized gaps). Works while the inventory screen is closed (container id 0).
 */
public final class AutoTotemModule extends Module {
	private final NumberSetting triggerHealth = add(new NumberSetting("Trigger Health", "Only move a totem when health is at or below this value (20 = always).", 20, 2, 20, 1, " HP"));
	private final NumberSetting minDelay = add(new NumberSetting("Min Delay", "Minimum delay between completed totem swaps (ms).", 160, 50, 1000, 10, "ms"));
	private final NumberSetting maxDelay = add(new NumberSetting("Max Delay", "Maximum delay between completed totem swaps (ms).", 360, 100, 1500, 10, "ms"));
	private final BoolSetting hotbarFirst = add(new BoolSetting("Hotbar First", "Prefer totems from the hotbar (one-click swap) before using the main inventory.", true));

	private int stage = 0;
	private int srcSlot = -1;
	private long nextClickAt = 0L;
	private long nextSwapAt = 0L;

	public AutoTotemModule() {
		super("Auto Totem", "Automatically keeps a Totem of Undying in your offhand.", Category.COMBAT);
	}

	@Override
	public void onDisable() {
		reset();
		nextSwapAt = 0L;
	}

	private void reset() {
		stage = 0;
		srcSlot = -1;
		nextClickAt = 0L;
	}

	private long randomSwapDelay() {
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
				// totem is on the cursor -> place it into the offhand slot (picks up the old offhand item)
				mc.gameMode.handleContainerInput(cid, InventoryMenu.SHIELD_SLOT, 0, ContainerInput.PICKUP, player);
				stage = 2;
				nextClickAt = now + 55L + Math.round(Math.random() * 45.0);
			} else {
				// old offhand item is on the cursor -> put it back into the source slot
				if (srcSlot >= 0) {
					mc.gameMode.handleContainerInput(cid, srcSlot, 0, ContainerInput.PICKUP, player);
				}
				reset();
				nextSwapAt = now + randomSwapDelay();
			}
			return;
		}

		if (now < nextSwapAt) {
			return;
		}
		double threshold = triggerHealth.get();
		if (threshold < 19.99 && player.getHealth() > threshold) {
			return;
		}
		int src = findTotemSlot(player, hotbarFirst.get());
		if (src < 0) {
			return;
		}
		if (src >= InventoryMenu.USE_ROW_SLOT_START && src < InventoryMenu.USE_ROW_SLOT_END) {
			int hotbarButton = src - InventoryMenu.USE_ROW_SLOT_START;
			mc.gameMode.handleContainerInput(cid, InventoryMenu.SHIELD_SLOT, hotbarButton, ContainerInput.SWAP, player);
			nextSwapAt = now + randomSwapDelay();
		} else {
			if (!player.inventoryMenu.getCarried().isEmpty()) {
				return;
			}
			mc.gameMode.handleContainerInput(cid, src, 0, ContainerInput.PICKUP, player);
			srcSlot = src;
			stage = 1;
			nextClickAt = now + 55L + Math.round(Math.random() * 45.0);
		}
	}

	/** Returns the InventoryMenu slot id of a totem to move, or -1 when offhand already holds one / none found. */
	private static int findTotemSlot(LocalPlayer player, boolean hotbarFirst) {
		AbstractContainerMenu menu = player.inventoryMenu;
		ItemStack offhand = menu.getSlot(InventoryMenu.SHIELD_SLOT).getItem();
		if (!offhand.isEmpty() && offhand.is(Items.TOTEM_OF_UNDYING)) {
			return -1;
		}
		if (hotbarFirst) {
			int hot = findInRange(menu, InventoryMenu.USE_ROW_SLOT_START, InventoryMenu.USE_ROW_SLOT_END);
			if (hot >= 0) {
				return hot;
			}
			return findInRange(menu, InventoryMenu.INV_SLOT_START, InventoryMenu.INV_SLOT_END);
		}
		int main = findInRange(menu, InventoryMenu.INV_SLOT_START, InventoryMenu.INV_SLOT_END);
		return main >= 0 ? main : findInRange(menu, InventoryMenu.USE_ROW_SLOT_START, InventoryMenu.USE_ROW_SLOT_END);
	}

	private static int findInRange(AbstractContainerMenu menu, int fromInclusive, int toExclusive) {
		for (int slot = fromInclusive; slot < toExclusive; slot++) {
			ItemStack stack = menu.getSlot(slot).getItem();
			if (!stack.isEmpty() && stack.is(Items.TOTEM_OF_UNDYING)) {
				return slot;
			}
		}
		return -1;
	}
}
