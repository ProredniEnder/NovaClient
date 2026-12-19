package dev.nova.client.module.impl.misc;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;
import dev.nova.client.setting.NumberSetting;

/**
 * Nova Sounds: original Nova menu music (plays on the main menu and stops when you join a world
 * or server) plus original UI sound effects (ClickGUI open/close, clicks, toggles, notifications
 * and base-found chimes). All audio is synthesised for Nova — no third-party music.
 */
public final class NovaSoundsModule extends Module {
	private final BoolSetting menuMusic = add(new BoolSetting("Menu Music", "Play Nova's original menu music on the main menu (stops when you join a world or server).", true));
	private final NumberSetting musicVolume = add(new NumberSetting("Music Volume", "Menu music volume (also multiplied by Minecraft's Music slider).", 55.0, 0.0, 100.0, 5.0, "%"));
	private final BoolSetting uiSounds = add(new BoolSetting("UI Sounds", "Play Nova sound effects for ClickGUI, toggles, notifications and base finds.", true));
	private final NumberSetting sfxVolume = add(new NumberSetting("SFX Volume", "Volume of Nova sound effects.", 70.0, 0.0, 100.0, 5.0, "%"));

	public NovaSoundsModule() {
		super("Nova Sounds", "Original Nova menu music and UI sound effects.", Category.MISC);
	}

	public boolean menuMusic() {
		return menuMusic.get();
	}

	public float musicVolume() {
		return musicVolume.get().floatValue() / 100.0f;
	}

	public boolean uiSounds() {
		return uiSounds.get();
	}

	public float sfxVolume() {
		return sfxVolume.get().floatValue() / 100.0f;
	}
}
