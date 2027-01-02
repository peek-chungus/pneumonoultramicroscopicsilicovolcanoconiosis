package dev.pneumono.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** How loud a sound of the client is for a place on its slider. Ears hear it that way: a sound that is half as strong is not half as loud. */
public final class Loudness {
	/** The middle of the slider is a fifth of the full strength. */
	private static final double BEND = Math.log(0.2) / Math.log(0.5);
	/** The places on the slider are this far apart. */
	public static final int STEP = 5;

	private Loudness() {}

	/** What to multiply the sound with. */
	public static float strength(double percent) {
		return (float) Math.pow(percent / 100, BEND);
	}

	/** Up to v17 the slider of the camera sound was the strength itself. Who had picked one still hears it as loud as before. */
	static void replaceStrength(JsonObject root) {
		if (!(root.get("screenshots") instanceof JsonObject saved) || !(saved.remove("volume") instanceof JsonPrimitive old) || !old.isNumber()) return;
		double percent = 100 * Math.pow(Math.clamp(old.getAsDouble() / 100, 0, 1), 1 / BEND);
		saved.addProperty("loudness", Math.round(percent / STEP) * STEP);
	}
}
