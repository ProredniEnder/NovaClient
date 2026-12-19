package dev.nova.client.module.impl.render;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.KeybindSetting;
import dev.nova.client.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Drži tipko za približanje (zoom). */
public final class ZoomModule extends Module {
	private final NumberSetting factor = add(new NumberSetting("Factor", "Zoom magnification factor.", 3.0, 1.5, 6.0, 0.5, "x"));
	private final KeybindSetting key = add(new KeybindSetting("Key", "Hold this key to zoom in.", GLFW.GLFW_KEY_C));

	private boolean zoomed = false;
	private int baseFov = 70;

	public ZoomModule() {
		super("Zoom", "Hold a key to zoom in.", Category.RENDER);
	}

	@Override
	public void onEnable() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options != null) {
			baseFov = mc.options.fov().get();
		}
		zoomed = false;
	}

	@Override
	public void onDisable() {
		Minecraft mc = Minecraft.getInstance();
		if (zoomed && mc.options != null) {
			mc.options.fov().set(baseFov);
		}
		zoomed = false;
	}

	@Override
	public void onTick(Minecraft mc) {
		if (mc.options == null || mc.getWindow() == null) {
			return;
		}
		int code = key.get();
		boolean wantZoom = code > 0 && mc.gui.screen() == null && InputConstants.isKeyDown(mc.getWindow(), code);
		if (wantZoom) {
			int target = Math.max(30, Math.min(110, (int) Math.round(baseFov / factor.get())));
			if (mc.options.fov().get() != target) {
				mc.options.fov().set(target);
			}
			zoomed = true;
		} else if (zoomed) {
			mc.options.fov().set(baseFov);
			zoomed = false;
		} else {
			// če je uporabnik ročno spremenil FOV, sproti spremljaj bazni FOV
			baseFov = mc.options.fov().get();
		}
	}
}
