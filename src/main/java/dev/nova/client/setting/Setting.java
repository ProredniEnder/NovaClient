package dev.nova.client.setting;

import com.google.gson.JsonElement;
import dev.nova.client.config.ConfigManager;

import java.util.Objects;

/**
 * Osnovni razred za vse nastavitve modulov (bool, number, enum, keybind, color).
 */
public abstract class Setting<T> {
	private final String name;
	private final String description;
	private final T defaultValue;
	protected T value;

	protected Setting(String name, String description, T defaultValue) {
		this.name = name;
		this.description = description;
		this.defaultValue = defaultValue;
		this.value = defaultValue;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public T get() {
		return value;
	}

	public T getDefault() {
		return defaultValue;
	}

	public boolean isDefault() {
		return Objects.equals(value, defaultValue);
	}

	public void set(T newValue) {
		if (!Objects.equals(value, newValue)) {
			value = newValue;
			ConfigManager.markDirty();
		}
	}

	public void reset() {
		set(defaultValue);
	}

	/** Prebere vrednost iz JSON-a (če se ujema tip); ob napaki ohrani trenutno vrednost. */
	public abstract void fromJson(JsonElement element);

	public abstract JsonElement toJson();

	/** Kratek zapis vrednosti za prikaz v UI. */
	public abstract String displayValue();
}
