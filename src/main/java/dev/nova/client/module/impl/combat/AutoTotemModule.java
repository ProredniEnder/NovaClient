package dev.nova.client.module.impl.combat;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.module.impl.misc.BypassModule;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Auto Totem (Prestige-style, original Nova implementation): keeps a Totem of Undying in your
 * offhand. Works both with the inventory closed (silent container clicks) and with the player
 * inventory open. When "Open Inventory" is enabled it briefly opens the Minecraft inventory
 * screen and performs the real slot clicks there, one click per tick, then closes it again.
 * Hotbar totems are moved with a single SWAP click; totems from the main inventory are moved
 * with a three-click pickup sequence (source -> offhand -> put the old offhand item back).
 */
public final class AutoTotemModule extends Module {
	private final NumberSetting triggerHealth = add(new NumberSetting("Trigger Health", "Only move a totem when health is at or below this value (20 = always).", 20, 2, 20, 1, " HP"));
	private final NumberSetting minDelay = add(new NumberSetting("Min Delay", "Minimum delay between totem swaps (ms).", 80, 40, 1000, 10, "ms"));
	private final NumberSetting maxDelay = add(new NumberSetting("Max Delay", "Maximum delay between totem swaps (ms).", 180, 100, 1500, 10, "ms"));
	private final BoolSetting hotbarFirst = add(new BoolSetting("Hotbar First", "Prefer totems from the hotbar (one-click swap) before using the main inventory.", true));
	private final BoolSetting openInventory = add(new BoolSetting("Open Inventory", "Open the Minecraft inventory screen and click the totem into the offhand there (closes it again after the swap).", true));

	private static final long CLICK_GAP_MS = 25L; // one click per game tick (~50 ms), but never twice in the same millisecond

	private int stage = 0; // 0 = idle, 1 = click offhand slot, 2 = put old offhand item back, 3 = close owned screen
	private int srcSlot = -1;
	private long nextClickAt = 0L;
	private long nextSwapAt = 0L;
	private boolean openedByUs = false;

	public AutoTotemModule() {
		super("Auto Totem", "Automatically keeps a Totem of Undying in your offhand.", Category.COMBAT);
	}

	@Override
	public void onDisable() {
		Minecraft mc = Minecraft.getInstance();
		if (mc != null && openedByUs && mc.gui.screen() instanceof InventoryScreen) {
			// Only close the screen if we own it and nothing is left on the cursor.
			if (mc.player == null || mc.player.inventoryMenu.getCarried().isEmpty()) {
				mc.gui.setScreen(null);
			}
		}
		openedByUs = false;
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

	/**
	 * Makes sure we are allowed to start a new swap and, if "Open Inventory" is enabled,
	 * opens the player inventory screen when it is currently closed.
	 *
	 * @return false when another screen (chat, pause, chest, ...) blocks automation
	 */
	private boolean prepareScreen(Minecraft mc, LocalPlayer player) {
		if (mc.gui.screen() == null) {
			if (!openInventory.get()) {
				return true; // silent clicks with the inventory closed
			}
			mc.gui.setScreen(new InventoryScreen(player));
			openedByUs = true;
			return true;
		}
		return mc.gui.screen() instanceof InventoryScreen;
	}

	private void closeOwnedScreen(Minecraft mc, LocalPlayer player) {
		if (openedByUs && mc.gui.screen() instanceof InventoryScreen && player.inventoryMenu.getCarried().isEmpty()) {
			mc.gui.setScreen(null);
		}
		openedByUs = false;
	}

	@Override
	public void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null) {
			return;
		}
		if (BypassModule.paused(mc) && stage == 0) {
			return; // no new swaps while paused, but finish a click sequence that is already in progress
		}
		if (player.containerMenu != player.inventoryMenu) {
			reset();
			openedByUs = false;
			return;
		}
		long now = System.currentTimeMillis();
		int cid = player.inventoryMenu.containerId;

		// If the user closed or switched the screen themselves, forget that we opened it.
		if (openedByUs && !(mc.gui.screen() instanceof InventoryScreen)) {
			openedByUs = false;
		}

		if (stage > 0) {
			if (now < nextClickAt) {
				return;
			}
			if (stage == 1) {
				// Totem is on the cursor -> click it into the offhand slot (picks up the old offhand item).
				mc.gameMode.handleContainerInput(cid, InventoryMenu.SHIELD_SLOT, 0, ContainerInput.PICKUP, player);
				stage = 2;
				nextClickAt = now + CLICK_GAP_MS;
			} else if (stage == 2) {
				// Old offhand item is on the cursor -> click it back into the source slot.
				if (srcSlot >= 0) {
					mc.gameMode.handleContainerInput(cid, srcSlot, 0, ContainerInput.PICKUP, player);
				}
				stage = 3;
				nextClickAt = now + CLICK_GAP_MS;
			} else {
				// Done: close the inventory screen if Auto Totem opened it.
				closeOwnedScreen(mc, player);
				reset();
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
		if (!player.inventoryMenu.getCarried().isEmpty()) {
			return; // cursor is busy (e.g. player is moving an item in the open inventory)
		}
		int src = findTotemSlot(player, hotbarFirst.get());
		if (src < 0) {
			return;
		}
		if (!prepareScreen(mc, player)) {
			return;
		}
		if (!player.inventoryMenu.getCarried().isEmpty()) {
			return;
		}
		if (src >= InventoryMenu.USE_ROW_SLOT_START && src < InventoryMenu.USE_ROW_SLOT_END) {
			int hotbarButton = src - InventoryMenu.USE_ROW_SLOT_START;
			mc.gameMode.handleContainerInput(cid, InventoryMenu.SHIELD_SLOT, hotbarButton, ContainerInput.SWAP, player);
			nextSwapAt = now + randomSwapDelay();
			if (openedByUs) {
				stage = 3;
				nextClickAt = now + CLICK_GAP_MS;
			}
		} else {
			mc.gameMode.handleContainerInput(cid, src, 0, ContainerInput.PICKUP, player);
			srcSlot = src;
			stage = 1;
			nextClickAt = now + CLICK_GAP_MS;
			nextSwapAt = now + randomSwapDelay();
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
