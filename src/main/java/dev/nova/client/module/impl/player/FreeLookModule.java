package dev.nova.client.module.impl.player;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.KeybindSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * Free Look: while the bind key is held (default V), the mouse turns only the camera
 * (yaw/pitch offset applied in the camera mixin); the player body and movement direction
 * stay unchanged. On release the camera eases back smoothly.
 */
public final class FreeLookModule extends Module {
	private final KeybindSetting key = add(new KeybindSetting("Key", "Hold to look around without turning your player.", GLFW.GLFW_KEY_V));
	private final NumberSetting sensitivity = add(new NumberSetting("Sensitivity", "Mouse sensitivity multiplier while free looking.", 100.0, 25.0, 250.0, 5.0, "%"));

	private static volatile boolean enabled = false;
	private static volatile boolean looking = false;
	private static volatile float yawOffset = 0f;
	private static volatile float pitchOffset = 0f;
	private static volatile float sensMul = 1f;

	public FreeLookModule() {
		super("Free Look", "Hold a key to look around without changing your movement direction.", Category.PLAYER);
	}

	/** True while the hold key is held and the mouse should be captured into the camera offset. */
	public static boolean isLooking() {
		if (!enabled || !looking) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.player != null && mc.gui != null && mc.gui.screen() == null;
	}

	/** True while a free-look camera offset (including the ease-back) should be rendered. */
	public static boolean isActive() {
		if (!enabled) {
			return false;
		}
		if (Math.abs(yawOffset) < 0.001f && Math.abs(pitchOffset) < 0.001f) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.player != null && mc.gui != null && mc.gui.screen() == null;
	}

	/** Called by EntityTurnMixin while free looking (mouse delta in player units). */
	public static void captureTurn(double xo, double yo) {
		float xDelta = (float) yo * 0.15F * sensMul;
		float yDelta = (float) xo * 0.15F * sensMul;
		pitchOffset = Mth.clamp(pitchOffset + xDelta, -150f, 150f);
		yawOffset += yDelta;
		if (yawOffset > 180f) {
			yawOffset -= 360f;
		} else if (yawOffset < -180f) {
			yawOffset += 360f;
		}
	}

	public static float yawOffset() {
		return yawOffset;
	}

	public static float pitchOffset() {
		return pitchOffset;
	}

	@Override
	public void onEnable() {
		enabled = true;
		looking = false;
		yawOffset = 0f;
		pitchOffset = 0f;
	}

	@Override
	public void onDisable() {
		enabled = false;
		looking = false;
		yawOffset = 0f;
		pitchOffset = 0f;
	}

	@Override
	public void onTick(Minecraft mc) {
		if (!enabled) {
			return;
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.getWindow() == null || mc.gui == null || mc.gui.screen() != null) {
			looking = false;
			yawOffset = 0f;
			pitchOffset = 0f;
			return;
		}
		sensMul = sensitivity.get().floatValue() / 100f;
		int code = key.get();
		boolean down = code > 0 && InputConstants.isKeyDown(mc.getWindow(), code);
		looking = down;
		if (!down) {
			// ease the camera back to the player's real view
			yawOffset *= 0.5f;
			pitchOffset *= 0.5f;
			if (Math.abs(yawOffset) < 0.08f) {
				yawOffset = 0f;
			}
			if (Math.abs(pitchOffset) < 0.08f) {
				pitchOffset = 0f;
			}
		}
		if (down || Math.abs(yawOffset) > 0.001f) {
			player.setYHeadRot(player.getYRot() + yawOffset);
		}
	}
}
