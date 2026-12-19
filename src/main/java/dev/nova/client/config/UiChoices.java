package dev.nova.client.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nova.client.NovaClient;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Launcher setup choices (config/nova/ui_choices.json), written by the Nova Setup Wizard:
 *  - mainMenu / multiplayer / singleplayer: "nova" (custom UI) or "vanilla"
 *  - performance: "optimized" or "vanilla"
 * Missing file or missing keys default to the full Nova experience + optimized mode.
 */
public final class UiChoices {
	private static boolean loaded = false;
	private static boolean novaMainMenu = true;
	private static boolean novaMultiplayer = true;
	private static boolean novaSingleplayer = true;
	private static boolean performanceOptimized = true;

	private UiChoices() {
	}

	public static synchronized void load() {
		loaded = true;
		try {
			Path f = FabricLoader.getInstance().getConfigDir().resolve("nova").resolve("ui_choices.json");
			if (!Files.isRegularFile(f)) {
				return;
			}
			JsonElement el = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
			if (!el.isJsonObject()) {
				return;
			}
			JsonObject o = el.getAsJsonObject();
			novaMainMenu = !isVanilla(o, "mainMenu");
			novaMultiplayer = !isVanilla(o, "multiplayer");
			novaSingleplayer = !isVanilla(o, "singleplayer");
			performanceOptimized = !isVanilla(o, "performance");
		} catch (Throwable t) {
			NovaClient.LOGGER.warn("[Nova] Could not read ui_choices.json: {}", t.toString());
		}
	}

	private static boolean isVanilla(JsonObject o, String key) {
		if (!o.has(key) || !o.get(key).isJsonPrimitive()) {
			return false;
		}
		return "vanilla".equalsIgnoreCase(o.get(key).getAsString().trim());
	}

	private static void ensure() {
		if (!loaded) {
			load();
		}
	}

	public static boolean novaMainMenu() {
		ensure();
		return novaMainMenu;
	}

	public static boolean novaMultiplayer() {
		ensure();
		return novaMultiplayer;
	}

	public static boolean novaSingleplayer() {
		ensure();
		return novaSingleplayer;
	}

	public static boolean performanceOptimized() {
		ensure();
		return performanceOptimized;
	}
}
