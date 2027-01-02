package dev.pneumono.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.util.Map;

/**
 * Defaults that changed since the first test builds, which saved every value. A saved value that matches one of these was
 * most likely never chosen by the player, so it is dropped once and the new default applies.
 */
final class OldDefaults {
	private static final Map<String, JsonElement> VALUES = Map.of(
			"cps.position", position("START", "START", 4, 60),
			"ping.enabled", JsonParser.parseString("false"),
			"ping.position", position("START", "START", 4, 78),
			"coordinates.position", position("START", "START", 4, 32),
			"coordinates.enabled", JsonParser.parseString("true"),
			"effects.position", position("END", "CENTER", -4, 0),
			"keystrokes.position", position("START", "END", 4, -60),
			"background_fps.limit", JsonParser.parseString("15"));

	private OldDefaults() {}

	private static JsonElement position(String h, String v, int dx, int dy) {
		return JsonParser.parseString("{\"h\":\"" + h + "\",\"v\":\"" + v + "\",\"dx\":" + dx + ",\"dy\":" + dy + "}");
	}

	static boolean matches(String module, String value, JsonElement saved) {
		return saved != null && saved.equals(VALUES.get(module + "." + value));
	}
}
