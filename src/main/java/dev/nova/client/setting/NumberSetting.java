package dev.nova.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Locale;

public final class NumberSetting extends Setting<Double> {
	private final double min;
	private final double max;
	private final double step;
	private final String unit;
	private final int decimals;

	public NumberSetting(String name, String description, double defaultValue, double min, double max, double step, String unit) {
		super(name, description, snap(defaultValue, min, max, step));
		this.min = min;
		this.max = max;
		this.step = step;
		this.unit = unit == null ? "" : unit;
		this.decimals = step >= 1.0 ? 0 : (step >= 0.1 ? 1 : 2);
	}

	private static double snap(double value, double min, double max, double step) {
		double clamped = Math.max(min, Math.min(max, value));
		if (step > 0) {
			clamped = Math.round((clamped - min) / step) * step + min;
		}
		return Math.max(min, Math.min(max, clamped)) + 0.0;
	}

	@Override
	public void set(Double newValue) {
		super.set(snap(newValue, min, max, step));
	}

	public double getMin() {
		return min;
	}

	public double getMax() {
		return max;
	}

	public double getStep() {
		return step;
	}

	public double getRatio() {
		return max <= min ? 0.0 : (get() - min) / (max - min);
	}

	public void setRatio(double ratio) {
		double clamped = Math.max(0.0, Math.min(1.0, ratio));
		set(min + clamped * (max - min));
	}

	@Override
	public void fromJson(JsonElement element) {
		if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
			set(element.getAsDouble());
		}
	}

	@Override
	public JsonElement toJson() {
		return new JsonPrimitive(get());
	}

	@Override
	public String displayValue() {
		String number = String.format(Locale.ROOT, "%." + decimals + "f", get());
		return unit.isEmpty() ? number : number + unit;
	}
}
