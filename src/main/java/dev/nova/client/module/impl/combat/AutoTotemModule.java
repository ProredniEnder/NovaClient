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
 * offhand. By default it swaps silently with the inventory closed (container 0, no UI flash);
 * the optional "Open Inventory" setting opens the Minecraft inventory screen instead.
 *
 * Hotbar totems use a single SWAP click. Main-inventory totems use two quick PICKUP clicks on
 * consecutive client ticks (source -> offhand; when the old offhand holds an item it is returned
 * on the next tick). One click per tick keeps the sequence server/anti-cheat friendly while the
 * local prediction updates the offhand in ~50 ms, and 0 ms retry delay means it reacts on the
 * very next tick after the server removes a popped totem.
 */
public final class AutoTotemModule extends Module {
	private final NumberSetting triggerHealth = add(new NumberSetting("Trigger Health", "Only move a totem when health is at or below this value (20 = always).", 20, 2, 20, 1, " HP"));
	private final NumberSetting minDelay = add(new NumberSetting("Min Delay", "Minimum delay before retrying a swap (ms). 0 = instant retry.", 0, 0, 1000, 10, "ms"));
	private final NumberSetting maxDelay = add(new NumberSetting("Max Delay", "Maximum delay before retrying a swap (ms). 0 = instant retry.", 0, 0, 1500, 10, "ms"));
	private final BoolSetting hotbarFirst = add(new BoolSetting("Hotbar First", "Prefer totems from the hotbar (one-click swap) before using the main inventory.", true));
	private final BoolSetting openInventory = add(new BoolSetting("Open Inventory", "Open the Minecraft inventory screen when swapping the totem. Off = silent swap without opening the inventory (default).", false));

	private static final long CLICK_GAP_MS = 1L; // next client tick (~50 ms), never twice in the same millisecond

	private int stage = 0; // 0 = idle, 1 = click offhand slot, 2 = put old offhand item back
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

	private void finish(Minecraft mc, LocalPlayer player, long now) {
		if (openedByUs) {
			closeOwnedScreen(mc, player);
		}
		reset();
		nextSwapAt = now + randomSwapDelay();
	}

	private long randomSwapDelay() {
		double lo = Math.min(minDelay.get(), maxDelay.get());
		double hi = Math.max(minDelay.get(), maxDelay.get());
		if (hi <= 0.0) {
			return 0L;
		}
		return Math.round(lo + Math.random() * (hi - lo));
	}

	/**
	 * Makes sure we are allowed to swap and, if "Open Inventory" is enabled, opens the player
	 * inventory screen when it is currently closed.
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
		if (player.containerMenu != player.inventoryMenu) {
			reset();
			openedByUs = false;
			return;
		}
		if (openedByUs && !(mc.gui.screen() instanceof InventoryScreen)) {
			openedByUs = false;
		}
		if (BypassModule.paused(mc)) {
			return;
		}
		long now = System.currentTimeMillis();
		AbstractContainerMenu menu = player.inventoryMenu;
		int cid = menu.containerId;

		// ---- continue a swap that is already in progress (one click per tick)
		if (stage > 0) {
			if (now < nextClickAt) {
				return;
			}
			if (stage == 1) {
				// Totem is on the cursor -> put it into the offhand slot (old offhand item lands on the cursor).
				mc.gameMode.handleContainerInput(cid, InventoryMenu.SHIELD_SLOT, 0, ContainerInput.PICKUP, player);
				if (menu.getCarried().isEmpty()) {
					finish(mc, player, now);
				} else {
					stage = 2;
					nextClickAt = now + CLICK_GAP_MS;
				}
			} else {
				// Old offhand item is on the cursor -> put it back into the source slot.
				if (srcSlot >= 0) {
					mc.gameMode.handleContainerInput(cid, srcSlot, 0, ContainerInput.PICKUP, player);
				}
				finish(mc, player, now);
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
		if (!menu.getCarried().isEmpty()) {
			return; // cursor is busy (e.g. player is moving an item in the open inventory)
		}
		int src = findTotemSlot(player, hotbarFirst.get());
		if (src < 0) {
			if (openedByUs) {
				closeOwnedScreen(mc, player);
			}
			return;
		}
		if (!prepareScreen(mc, player)) {
			return;
		}
		if (!menu.getCarried().isEmpty()) {
			return;
		}

		if (src >= InventoryMenu.USE_ROW_SLOT_START && src < InventoryMenu.USE_ROW_SLOT_END) {
			// Hotbar totem: one SWAP click puts it straight into the offhand.
			int hotbarButton = src - InventoryMenu.USE_ROW_SLOT_START;
			mc.gameMode.handleContainerInput(cid, InventoryMenu.SHIELD_SLOT, hotbarButton, ContainerInput.SWAP, player);
			finish(mc, player, now);
		} else {
			// Main inventory totem: click 1 picks up the totem from its slot.
			mc.gameMode.handleContainerInput(cid, src, 0, ContainerInput.PICKUP, player);
			srcSlot = src;
			if (openInventory.get()) {
				// Visible inventory mode: finish in the same tick so the screen can immediately close.
				if (!menu.getCarried().isEmpty()) {
					mc.gameMode.handleContainerInput(cid, InventoryMenu.SHIELD_SLOT, 0, ContainerInput.PICKUP, player);
					if (!menu.getCarried().isEmpty()) {
						mc.gameMode.handleContainerInput(cid, srcSlot, 0, ContainerInput.PICKUP, player);
					}
				}
				finish(mc, player, now);
			} else {
				// Silent mode: click 2 (offhand) happens on the very next client tick (~50 ms).
				stage = 1;
				nextClickAt = now + CLICK_GAP_MS;
			}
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
