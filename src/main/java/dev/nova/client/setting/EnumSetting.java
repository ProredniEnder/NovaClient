package dev.nova.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

@SuppressWarnings("unchecked")
public final class EnumSetting<E extends Enum<E>> extends Setting<E> {
	private final E[] values;

	public EnumSetting(String name, String description, E defaultValue) {
		super(name, description, defaultValue);
		this.values = (E[]) defaultValue.getDeclaringClass().getEnumConstants();
	}

	public E[] getValues() {
		return values;
	}

	public void cycle(int direction) {
		int index = get().ordinal() + direction;
		index = Math.floorMod(index, values.length);
		set(values[index]);
	}

	@Override
	public void fromJson(JsonElement element) {
		if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
			String name = element.getAsString();
			for (E candidate : values) {
				if (candidate.name().equalsIgnoreCase(name)) {
					set(candidate);
					return;
				}
			}
		}
	}

	@Override
	public JsonElement toJson() {
		return new JsonPrimitive(get().name());
	}

	@Override
	public String displayValue() {
		String raw = get().name().toLowerCase();
		StringBuilder sb = new StringBuilder();
		boolean upper = true;
		for (char c : raw.toCharArray()) {
			if (c == '_' || c == '-') {
				sb.append(' ');
				upper = true;
			} else {
				sb.append(upper ? Character.toUpperCase(c) : c);
				upper = false;
			}
		}
		return sb.toString();
	}
}
