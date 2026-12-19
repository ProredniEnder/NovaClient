package dev.nova.client.module;

import com.google.gson.JsonObject;
import dev.nova.client.NovaClient;
import dev.nova.client.audio.NovaSounds;
import dev.nova.client.config.ConfigManager;
import dev.nova.client.setting.Setting;
import dev.nova.client.ui.NotificationManager;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Osnovni razred vseh modulov (Combat, Movement, Render, Misc). */
public abstract class Module {
	private final String name;
	private final String description;
	private final Category category;
	private final List<Setting<?>> settings = new ArrayList<>();
	private boolean enabled;
	private boolean beta;
	private int keybind = -1;

	protected Module(String name, String description, Category category) {
		this.name = name;
		this.description = description;
		this.category = category;
	}

	protected <T extends Setting<?>> T add(T setting) {
		settings.add(setting);
		return setting;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public Category getCategory() {
		return category;
	}

	public List<Setting<?>> getSettings() {
		return Collections.unmodifiableList(settings);
	}

	public boolean isEnabled() {
		return enabled;
	}

	/** Beta modules stay listed in the ClickGUI with a BETA badge but are inactive (no-op). */
	public boolean isBeta() {
		return beta;
	}

	protected void markBeta() {
		this.beta = true;
	}

	public int getKeybind() {
		return keybind;
	}

	public void setKeybind(int keybind) {
		if (this.keybind != keybind) {
			this.keybind = keybind;
			ConfigManager.markDirty();
		}
	}

	public void toggle() {
		setEnabled(!enabled);
	}

	public void setEnabled(boolean value) {
		if (value && beta) {
			if (this.enabled) {
				this.enabled = false;
			}
			if (NovaClient.isReady() && !ConfigManager.isLoading()) {
				NotificationManager.push(name, "Beta — currently inactive", NotificationManager.Type.INFO);
			}
			return;
		}
		if (this.enabled == value) {
			return;
		}
		this.enabled = value;
		try {
			if (value) {
				onEnable();
			} else {
				onDisable();
			}
		} catch (Throwable t) {
			NovaClient.LOGGER.error("[Nova] Module {} failed in {}: {}", name, value ? "onEnable" : "onDisable", t.toString());
		}
		if (NovaClient.isReady() && !ConfigManager.isLoading()) {
			NovaSounds.playToggle(value);
			NotificationManager.push(name, value ? "Enabled" : "Disabled",
				value ? NotificationManager.Type.SUCCESS : NotificationManager.Type.INFO);
			ConfigManager.markDirty();
		}
	}

	public void onEnable() {
	}

	public void onDisable() {
	}

	public void onTick(Minecraft mc) {
	}

	// ------------------------------------------------------------------ config

	public void writeConfig(JsonObject out) {
		for (Setting<?> setting : settings) {
			out.add(setting.getName(), setting.toJson());
		}
		out.addProperty("__keybind", keybind);
	}

	public void readConfig(JsonObject in) {
		for (Setting<?> setting : settings) {
			if (in.has(setting.getName())) {
				try {
					setting.fromJson(in.get(setting.getName()));
				} catch (Throwable t) {
					NovaClient.LOGGER.warn("[Nova] Bad value for {}.{}: {}", name, setting.getName(), t.getMessage());
				}
			}
		}
		if (in.has("__keybind")) {
			keybind = in.get("__keybind").getAsInt();
		}
	}

	public void resetSettings() {
		for (Setting<?> setting : settings) {
			setting.reset();
		}
	}
}
