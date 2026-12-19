package dev.nova.client.module.impl.misc;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

/**
 * Fast Place (Prestige-style, original Nova implementation): shortens the vanilla right-click
 * use cooldown (normally 4 ticks) while you hold right click, rolling a random cooldown inside
 * the configured tick window. "Blocks Only" restricts it to block items. Implemented with the
 * {@code MinecraftUseDelayMixin} hook on {@code Minecraft.handleKeybinds}.
 */
public final class FastPlaceModule extends Module {
	private static volatile FastPlaceModule instance;

	private final BoolSetting blocksOnly = add(new BoolSetting("Blocks Only", "Only speed up block items, not pearls, potions or other usable items.", true));
	private final NumberSetting minSpeed = add(new NumberSetting("Min Speed", "Fastest right-click cooldown in ticks (0 = use every tick, vanilla = 4).", 1, 0, 4, 1, "t"));
	private final NumberSetting maxSpeed = add(new NumberSetting("Max Speed", "Slowest right-click cooldown in ticks rolled per placement.", 2, 0, 4, 1, "t"));

	public FastPlaceModule() {
		super("Fast Place", "Allows you to place blocks faster with a randomized use cooldown.", Category.MISC);
		instance = this;
	}

	/** Called from MinecraftUseDelayMixin at the end of Minecraft.handleKeybinds. */
	public static int adjustDelay(Minecraft mc, int current) {
		FastPlaceModule m = instance;
		if (m == null || !m.isEnabled() || mc == null || mc.player == null || mc.options == null) {
			return current;
		}
		if (mc.gui != null && mc.gui.screen() != null) {
			return current;
		}
		if (BypassModule.paused(mc)) {
			return current;
		}
		if (!mc.options.keyUse.isDown()) {
			return current;
		}
		if (m.blocksOnly.get()) {
			LocalPlayer player = mc.player;
			ItemStack held = player.getMainHandItem();
			if (!(held.getItem() instanceof BlockItem)) {
				return current;
			}
		}
		int lo = (int) Math.round(Math.min(m.minSpeed.get(), m.maxSpeed.get()));
		int hi = (int) Math.round(Math.max(m.minSpeed.get(), m.maxSpeed.get()));
		lo = Math.max(0, Math.min(4, lo));
		hi = Math.max(0, Math.min(4, hi));
		int pick = lo + (int) (Math.random() * (hi - lo + 1));
		return Math.min(current, pick);
	}
}
