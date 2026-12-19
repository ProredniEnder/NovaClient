package dev.nova.client.module;

import com.mojang.blaze3d.platform.InputConstants;
import dev.nova.client.NovaClient;
import dev.nova.client.module.impl.combat.AimAssistModule;
import dev.nova.client.module.impl.combat.AnchorAuraModule;
import dev.nova.client.module.impl.combat.AutoClickerModule;
import dev.nova.client.module.impl.combat.CrystalAuraModule;
import dev.nova.client.module.impl.combat.TriggerBotModule;
import dev.nova.client.module.impl.donut.BaseHunterModule;
import dev.nova.client.module.impl.donut.DonutModeModule;
import dev.nova.client.module.impl.donut.SusChunksModule;
import dev.nova.client.module.impl.misc.BypassModule;
import dev.nova.client.module.impl.misc.FpsBoostModule;
import dev.nova.client.module.impl.movement.SprintModule;
import dev.nova.client.module.impl.player.FreeLookModule;
import dev.nova.client.module.impl.player.StaffDetectorModule;
import dev.nova.client.module.impl.render.FullbrightModule;
import dev.nova.client.module.impl.render.SlowHandModule;
import dev.nova.client.module.impl.render.ZoomModule;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class ModuleManager {
	private static final List<Module> MODULES = new ArrayList<>();
	private static final Map<Class<?>, Module> BY_CLASS = new HashMap<>();
	private static final Map<Module, Boolean> KEY_STATE = new IdentityHashMap<>();

	private ModuleManager() {
	}

	public static void init() {
		if (!MODULES.isEmpty()) {
			return;
		}
		register(new SprintModule());
		register(new FullbrightModule());
		register(new ZoomModule());
		register(new FpsBoostModule());
		register(new AutoClickerModule());
		register(new TriggerBotModule());
		register(new AimAssistModule());
		register(new BaseHunterModule());
		register(new SusChunksModule());
		register(new DonutModeModule());
		// newer modules are appended so existing ClickGUI positions stay stable
		register(new CrystalAuraModule());
		register(new AnchorAuraModule());
		register(new FreeLookModule());
		register(new StaffDetectorModule());
		register(new BypassModule());
		register(new SlowHandModule());
		register(new dev.nova.client.module.impl.donut.ChunkLoaderModule());
		// Prestige-inspired additions (base hunt + visual + utility) — appended to keep ClickGUI positions stable
		register(new dev.nova.client.module.impl.donut.StorageEspModule());
		register(new dev.nova.client.module.impl.donut.BlockEspModule());
		register(new dev.nova.client.module.impl.donut.ItemEspModule());
		register(new dev.nova.client.module.impl.render.PlayerEspModule());
		register(new dev.nova.client.module.impl.render.TrajectoriesModule());
		register(new dev.nova.client.module.impl.combat.AutoTotemModule());
		register(new dev.nova.client.module.impl.misc.AutoArmorModule());
		register(new dev.nova.client.module.impl.misc.FastPlaceModule());
		register(new dev.nova.client.module.impl.misc.FastExpModule());
		register(new dev.nova.client.module.impl.misc.AutoToolModule());
		register(new dev.nova.client.module.impl.donut.NetheriteFinderModule());
		register(new dev.nova.client.module.impl.misc.NovaSoundsModule());
		register(new dev.nova.client.module.impl.misc.NovaPauseModule());
		// Base Finding expansion: point markers for spawners, portals and storage stashes
		register(new dev.nova.client.module.impl.donut.SpawnerFinderModule());
		register(new dev.nova.client.module.impl.donut.PortalFinderModule());
		register(new dev.nova.client.module.impl.donut.StashFinderModule());
	}

	private static void register(Module module) {
		MODULES.add(module);
		BY_CLASS.put(module.getClass(), module);
		KEY_STATE.put(module, false);
	}

	public static List<Module> getModules() {
		return Collections.unmodifiableList(MODULES);
	}

	public static List<Module> getByCategory(Category category) {
		List<Module> out = new ArrayList<>();
		for (Module m : MODULES) {
			if (m.getCategory() == category) {
				out.add(m);
			}
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	public static <T extends Module> T get(Class<T> type) {
		return (T) BY_CLASS.get(type);
	}

	public static Module getByName(String name) {
		if (name == null) {
			return null;
		}
		String norm = name.trim().replace(" ", "").replace("_", "").replace("-", "");
		for (Module m : MODULES) {
			if (m.getName().replace(" ", "").equalsIgnoreCase(norm)) {
				return m;
			}
		}
		return null;
	}

	public static int enabledCount() {
		int count = 0;
		for (Module m : MODULES) {
			if (m.isEnabled() && !m.isBeta()) {
				count++;
			}
		}
		return count;
	}

	public static void onTick(Minecraft mc) {
		for (Module m : MODULES) {
			if (!m.isEnabled()) {
				continue;
			}
			try {
				m.onTick(mc);
			} catch (Throwable t) {
				NovaClient.LOGGER.error("[Nova] Module {} tick failed: {}", m.getName(), t.toString());
			}
		}
	}

	/** Toggle modulov prek njihovih keybindov (edge-triggered, samo ko ni odprt noben screen). */
	public static void handleKeybinds(Minecraft mc) {
		if (mc.getWindow() == null || mc.gui.screen() != null) {
			for (Module m : MODULES) {
				KEY_STATE.put(m, false);
			}
			return;
		}
		for (Module m : MODULES) {
			int key = m.getKeybind();
			boolean down = key > 0 && InputConstants.isKeyDown(mc.getWindow(), key);
			boolean was = Boolean.TRUE.equals(KEY_STATE.get(m));
			if (down && !was) {
				try {
					m.toggle();
				} catch (Throwable t) {
					NovaClient.LOGGER.error("[Nova] Module {} keybind failed: {}", m.getName(), t.toString());
				}
			}
			KEY_STATE.put(m, down);
		}
	}
}
