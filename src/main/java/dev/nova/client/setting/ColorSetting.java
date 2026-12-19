package dev.nova.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.nova.client.render.Render2D;

import java.util.Locale;

public final class ColorSetting extends Setting<Integer> {
	/** Privzeta paleta za hitro izbiranje barv v UI. */
	public static final int[] PALETTE = {
		0xFF6C5CE7, 0xFFFF5C7A, 0xFFFF8A3D, 0xFFFFD166,
		0xFF3DDC97, 0xFF2EC4F1, 0xFFB388FF, 0xFFFFFFFF
	};

	public ColorSetting(String name, String description, int defaultArgb) {
		super(name, description, defaultArgb);
	}

	@Override
	public void fromJson(JsonElement element) {
		if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
			set(element.getAsInt());
		}
	}

	@Override
	public JsonElement toJson() {
		return new JsonPrimitive(get());
	}

	@Override
	public String displayValue() {
		return String.format(Locale.ROOT, "#%06X", get() & 0xFFFFFF);
	}

	/** Preklopi na naslednjo barvo iz palete (za hitro spreminjanje brez color pickerja). */
	public void cycle() {
		int current = get() | 0xFF000000;
		for (int i = 0; i < PALETTE.length; i++) {
			if (PALETTE[i] == current) {
				set(PALETTE[(i + 1) % PALETTE.length]);
				return;
			}
		}
		set(PALETTE[0]);
	}

	public int withAlpha(int alpha) {
		return Render2D.withAlpha(get(), alpha);
	}
}
