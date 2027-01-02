package dev.pneumono.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** One user-editable value. Every setting validates what it is given, so a damaged config can never break the game. */
public abstract sealed class Setting<T> {
	public final String id;
	public final String name;
	public final T defaultValue;
	private volatile T value;

	Setting(String id, String name, T defaultValue) {
		this.id = id;
		this.name = name;
		this.defaultValue = Objects.requireNonNull(defaultValue);
		this.value = defaultValue;
	}

	public final T get() {
		return value;
	}

	public final void set(T next) {
		value = sanitize(Objects.requireNonNull(next));
	}

	public final boolean isDefault() {
		return value.equals(defaultValue);
	}

	public final void reset() {
		value = defaultValue;
	}

	T sanitize(T next) {
		return next;
	}

	/** One step up for 1 or down for -1, as the arrow keys do it. */
	public abstract void step(int by);

	/** Text shown next to the setting in the menu. */
	public final String display() {
		return display(value);
	}

	/** The same for a value that it does not have. */
	abstract String display(T value);

	/** The value for the code of a {@link Setup}, in letters, digits, dots, minus and "_". Null if it is nobody else's business. */
	abstract String share();

	/** What a code says, within the limits of this setting, or null if it says nothing this setting can be. Changes nothing. */
	abstract T shared(String text);

	abstract JsonElement save();

	/** Reads a saved value. Throws a RuntimeException on the wrong type; the caller keeps the current value. */
	abstract void load(JsonElement json);

	public static final class Bool extends Setting<Boolean> {
		public Bool(String id, String name, boolean def) {
			super(id, name, def);
		}

		public void toggle() {
			set(!get());
		}

		@Override public void step(int by) {
			set(by > 0);
		}

		@Override String display(Boolean value) {
			return value ? "On" : "Off";
		}

		@Override String share() {
			return get() ? "1" : "0";
		}

		@Override Boolean shared(String text) {
			return text.equals("1") ? Boolean.TRUE : text.equals("0") ? Boolean.FALSE : null;
		}

		@Override JsonElement save() {
			return new JsonPrimitive(get());
		}

		@Override void load(JsonElement json) {
			if (!json.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("not a boolean: " + json);
			set(json.getAsBoolean());
		}
	}

	public static final class Num extends Setting<Double> {
		private static final Pattern NUMBER = Pattern.compile("-?[0-9]{1,9}(\\.[0-9]{1,9})?");
		public final double min;
		public final double max;
		public final double step;

		public Num(String id, String name, double def, double min, double max, double step) {
			super(id, name, def);
			if (!(min < max) || !(step > 0) || def < min || def > max) throw new IllegalArgumentException("bad range for " + id);
			this.min = min;
			this.max = max;
			this.step = step;
		}

		/** What a saved {@link Setup} says about this, or the default if it says nothing. */
		public double in(String text) {
			Double value = text == null ? null : shared(text);
			return value == null ? defaultValue : value;
		}

		public int asInt() {
			return (int) Math.round(get());
		}

		public double fraction() {
			return (get() - min) / (max - min);
		}

		public void setFraction(double fraction) {
			set(min + Math.clamp(fraction, 0.0, 1.0) * (max - min));
		}

		@Override public void step(int by) {
			set(get() + by * step);
		}

		@Override Double sanitize(Double next) {
			if (!Double.isFinite(next)) return defaultValue;
			double snapped = min + Math.round((next - min) / step) * step;
			// 0.15 would become 0.15000000000000002 and no longer count as the default.
			snapped = Math.round(snapped * 1e6) / 1e6;
			return Math.clamp(snapped, min, max);
		}

		@Override String display(Double value) {
			return step >= 1 ? Long.toString(Math.round(value)) : String.format(Locale.ROOT, step >= 0.1 ? "%.1f" : "%.2f", value);
		}

		@Override String share() {
			return BigDecimal.valueOf(get()).stripTrailingZeros().toPlainString();
		}

		@Override Double shared(String text) {
			return NUMBER.matcher(text).matches() ? sanitize(Double.valueOf(text)) : null;
		}

		@Override JsonElement save() {
			return new JsonPrimitive(get());
		}

		@Override void load(JsonElement json) {
			set(json.getAsDouble());
		}
	}

	/** A short text on one line. */
	public static final class Text extends Setting<String> {
		public final int most;

		public Text(String id, String name, String def, int most) {
			super(id, name, def);
			this.most = most;
		}

		/** Without what a text box does not let the player type either. */
		@Override String sanitize(String next) {
			StringBuilder out = new StringBuilder();
			next.codePoints().filter(c -> c >= ' ' && c != 127 && c != '§').limit(most).forEach(out::appendCodePoint);
			return out.toString();
		}

		/** There is no next text. */
		@Override public void step(int by) {}

		@Override String display(String value) {
			return value;
		}

		/** What the player typed stays here, and nobody else types for them. */
		@Override String share() {
			return null;
		}

		@Override String shared(String text) {
			return null;
		}

		@Override JsonElement save() {
			return new JsonPrimitive(get());
		}

		@Override void load(JsonElement json) {
			if (!json.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("not a text: " + json);
			set(json.getAsString());
		}
	}

	public static final class Choice<E extends Enum<E>> extends Setting<E> {
		private final E[] options;

		public Choice(String id, String name, E def) {
			super(id, name, def);
			this.options = def.getDeclaringClass().getEnumConstants();
		}

		public void cycle(int by) {
			set(options[Math.floorMod(get().ordinal() + by, options.length)]);
		}

		@Override public void step(int by) {
			cycle(by);
		}

		@Override String share() {
			return get().name();
		}

		@Override E shared(String text) {
			for (E option : options) if (option.name().equals(text)) return option;
			return null;
		}

		@Override String display(E value) {
			String s = value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
			return Character.toUpperCase(s.charAt(0)) + s.substring(1);
		}

		@Override JsonElement save() {
			return new JsonPrimitive(get().name());
		}

		@Override void load(JsonElement json) {
			E option = shared(json.getAsString());
			if (option == null) throw new IllegalArgumentException("unknown option " + json);
			set(option);
		}
	}
}
