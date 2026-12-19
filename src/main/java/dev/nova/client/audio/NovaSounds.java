package dev.nova.client.audio;

import dev.nova.client.NovaClient;
import dev.nova.client.module.ModuleManager;
import dev.nova.client.module.impl.misc.NovaSoundsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.List;

/**
 * Registry + playback helper for Nova's original audio (menu music + UI sound effects).
 * Sound events are registered during client initialisation; the asset files live in
 * assets/nova/sounds/*.ogg with definitions in assets/nova/sounds.json.
 */
public final class NovaSounds {
	public static final SoundEvent MENU_MUSIC = register("menu_music");
	public static final SoundEvent UI_OPEN = register("ui_open");
	public static final SoundEvent UI_CLOSE = register("ui_close");
	public static final SoundEvent UI_CLICK = register("ui_click");
	public static final SoundEvent TOGGLE_ON = register("toggle_on");
	public static final SoundEvent TOGGLE_OFF = register("toggle_off");
	public static final SoundEvent NOTIFY = register("notify");
	public static final SoundEvent FOUND = register("found");

	private static final List<SoundEvent> SFX = List.of(UI_OPEN, UI_CLOSE, UI_CLICK, TOGGLE_ON, TOGGLE_OFF, NOTIFY, FOUND);
	private static final long FOUND_COOLDOWN_MS = 2500L;

	private static SimpleSoundInstance musicInstance;
	private static float musicInstanceVolume = -1.0f;
	private static long lastMusicStartMs = 0L;
	private static long lastFoundMs = 0L;

	private NovaSounds() {
	}

	private static SoundEvent register(String path) {
		Identifier id = Identifier.fromNamespaceAndPath(NovaClient.MOD_ID, path);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Triggers static registration; must be called from onInitializeClient (before registries freeze). */
	public static void init() {
		// class initialisation registers all sound events above
	}

	private static NovaSoundsModule module() {
		return ModuleManager.get(NovaSoundsModule.class);
	}

	// ------------------------------------------------------------------ menu music

	/**
	 * Called every client tick from NovaClient (also while a screen is open — modules don't tick
	 * on the main menu). Keeps the looping menu music running while no world is loaded and stops
	 * it as soon as the player joins a world/server.
	 */
	public static void tick(Minecraft mc) {
		if (mc == null) {
			return;
		}
		NovaSoundsModule m = module();
		boolean on = m != null && m.isEnabled();
		boolean mainMenu = mc.level == null && mc.player == null && mc.gui != null;
		boolean want = on && m != null && m.menuMusic() && mainMenu;
		if (!want) {
			stopMusic(mc);
			return;
		}
		// Suppress vanilla menu music while Nova's menu music is active.
		try {
			if (mc.getMusicManager() != null && mc.getMusicManager().getCurrentMusicTranslationKey() != null) {
				mc.getMusicManager().stopPlaying();
			}
		} catch (Throwable ignored) {
		}
		float vol = Math.max(0.0f, Math.min(1.0f, m.musicVolume()));
		if (vol <= 0.001f) {
			stopMusic(mc);
			return;
		}
		try {
			if (mc.getSoundManager() == null) {
				return;
			}
			long now = System.currentTimeMillis();
			boolean volumeChanged = musicInstance != null && Math.abs(musicInstanceVolume - vol) > 0.01f;
			boolean inactive = musicInstance == null
				|| (!mc.getSoundManager().isActive(musicInstance) && now - lastMusicStartMs > 1200L);
			if (volumeChanged || inactive) {
				stopMusic(mc);
				musicInstance = new SimpleSoundInstance(MENU_MUSIC.location(), SoundSource.MUSIC, vol, 1.0f,
					SoundInstance.createUnseededRandom(), true, 0, SoundInstance.Attenuation.NONE,
					0.0, 0.0, 0.0, true);
				mc.getSoundManager().play(musicInstance);
				musicInstanceVolume = vol;
				lastMusicStartMs = now;
			}
		} catch (Throwable ignored) {
			musicInstance = null;
			musicInstanceVolume = -1.0f;
		}
	}

	private static void stopMusic(Minecraft mc) {
		if (musicInstance != null) {
			try {
				if (mc != null && mc.getSoundManager() != null) {
					mc.getSoundManager().stop(musicInstance);
				}
			} catch (Throwable ignored) {
			}
			musicInstance = null;
		}
		musicInstanceVolume = -1.0f;
	}

	/** Explicitly stops the menu music (e.g. when switching to a world). */
	public static void stopMenuMusic() {
		stopMusic(Minecraft.getInstance());
	}

	// ------------------------------------------------------------------ SFX

	private static void play(SoundEvent event, float pitch) {
		try {
			NovaSoundsModule m = module();
			if (m == null || !m.isEnabled() || !m.uiSounds()) {
				return;
			}
			float vol = Math.max(0.0f, Math.min(1.0f, m.sfxVolume()));
			if (vol <= 0.001f) {
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.getSoundManager() == null) {
				return;
			}
			mc.getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, vol));
		} catch (Throwable ignored) {
		}
	}

	public static void playOpen() {
		play(UI_OPEN, 1.0f);
	}

	public static void playClose() {
		play(UI_CLOSE, 1.0f);
	}

	public static void playClick() {
		play(UI_CLICK, 0.97f + (float) Math.random() * 0.06f);
	}

	public static void playToggle(boolean on) {
		play(on ? TOGGLE_ON : TOGGLE_OFF, 1.0f);
	}

	public static void playNotify() {
		play(NOTIFY, 1.0f);
	}

	/** Distinctive base-found chime with a short cooldown so bulk finds don't stack up. */
	public static void playFound() {
		long now = System.currentTimeMillis();
		if (now - lastFoundMs < FOUND_COOLDOWN_MS) {
			return;
		}
		NovaSoundsModule m = module();
		if (m == null || !m.isEnabled() || !m.uiSounds() || m.sfxVolume() <= 0.001f) {
			return;
		}
		lastFoundMs = now;
		play(FOUND, 1.0f);
	}

	// ------------------------------------------------------------------ selftest helpers

	/** Lists which Nova sound events resolve in the sound manager (sounds.json loaded). */
	public static String selftestStatus() {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.getSoundManager() == null) {
				return "no-sound-manager";
			}
			StringBuilder sb = new StringBuilder();
			List<SoundEvent> all = new java.util.ArrayList<>();
			all.add(MENU_MUSIC);
			all.addAll(SFX);
			for (SoundEvent e : all) {
				boolean ok = mc.getSoundManager().getSoundEvent(e.location()) != null;
				if (sb.length() > 0) {
					sb.append(' ');
				}
				sb.append(e.location().getPath()).append('=').append(ok);
			}
			return sb.toString();
		} catch (Throwable t) {
			return "error:" + t;
		}
	}

	/** Plays every SFX very quietly once to verify the OGG assets decode (used by SelfTest). */
	public static String selftestPlaySfx() {
		StringBuilder sb = new StringBuilder();
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.getSoundManager() == null) {
				return "no-sound-manager";
			}
			for (SoundEvent e : SFX) {
				try {
					Object result = mc.getSoundManager().play(SimpleSoundInstance.forUI(e, 1.0f, 0.001f));
					sb.append(e.location().getPath()).append('=').append(result).append(' ');
				} catch (Throwable t) {
					sb.append(e.location().getPath()).append("=ERR ");
				}
			}
		} catch (Throwable t) {
			sb.append("error:").append(t);
		}
		return sb.toString().trim();
	}
}
