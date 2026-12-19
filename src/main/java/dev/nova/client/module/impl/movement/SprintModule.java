package dev.nova.client.module.impl.movement;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Samodejno sprintanje naprej (tudi brez pritisnjenega sprint gumba). */
public final class SprintModule extends Module {
	private final BoolSetting onlyMoving = add(new BoolSetting("Only Moving", "Only sprint while moving forward.", true));

	public SprintModule() {
		super("Sprint", "Keeps you sprinting while moving forward.", Category.MOVEMENT);
	}

	@Override
	public void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gui.screen() != null) {
			return;
		}
		if (player.isUsingItem() || player.input.keyPresses.shift() || player.getFoodData().getFoodLevel() <= 6) {
			return;
		}
		if (!onlyMoving.get() || player.input.hasForwardImpulse()) {
			if (!player.isSprinting()) {
				player.setSprinting(true);
			}
		}
	}
}
