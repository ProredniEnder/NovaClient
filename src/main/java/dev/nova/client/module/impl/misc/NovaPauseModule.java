package dev.nova.client.module.impl.misc;

import dev.nova.client.module.Category;
import dev.nova.client.module.Module;
import dev.nova.client.setting.BoolSetting;

/**
 * Nova Pause: replaces the vanilla Esc pause menu with Nova's custom dashboard — Spotify
 * now-playing card (Windows media bridge to the Spotify desktop app), scene/location card,
 * performance card, clock &amp; weather card, player card, 3D player model, server info and
 * quick actions (Options, Advancements, Statistics, Mods, More, Disconnect).
 */
public final class NovaPauseModule extends Module {
	private static volatile NovaPauseModule instance;

	private final BoolSetting spotifyCard = add(new BoolSetting("Spotify Card", "Show the Spotify now-playing card (reads and controls the Spotify desktop app).", true));
	private final BoolSetting sceneCard = add(new BoolSetting("Scene Card", "Show the current dimension, biome and chunk coordinates.", true));
	private final BoolSetting perfCard = add(new BoolSetting("Performance Card", "Show FPS, frame time and RAM usage.", true));
	private final BoolSetting clockCard = add(new BoolSetting("Clock Card", "Show local time, date and weather.", true));
	private final BoolSetting userCard = add(new BoolSetting("User Card", "Show your skin and username.", true));
	private final BoolSetting playerModel = add(new BoolSetting("Player Model", "Render your 3D player model in the centre of the pause menu.", true));

	public NovaPauseModule() {
		super("Nova Pause", "Replaces the vanilla Esc pause menu with Nova's custom dashboard (Spotify, FPS, clock, server info).", Category.MISC);
		instance = this;
	}

	public static boolean isActive() {
		NovaPauseModule m = instance;
		return m != null && m.isEnabled();
	}

	public static NovaPauseModule get() {
		return instance;
	}

	public boolean spotifyCard() {
		return spotifyCard.get();
	}

	public boolean sceneCard() {
		return sceneCard.get();
	}

	public boolean perfCard() {
		return perfCard.get();
	}

	public boolean clockCard() {
		return clockCard.get();
	}

	public boolean userCard() {
		return userCard.get();
	}

	public boolean playerModel() {
		return playerModel.get();
	}
}
