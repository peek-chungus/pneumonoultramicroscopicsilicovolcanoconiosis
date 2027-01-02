package dev.pneumono.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * How long the player played and what happened, for each day. The launcher reads the file and shows it. Nothing is sent anywhere.
 * Two games can be open at once, so each only adds what is new since it saved last.
 */
public final class PlayStats {
	public enum Count {
		SECONDS, KILLS, DEATHS, ACES, TOTEMS,
		/** The most kills without dying. Of this one the highest counts, not the sum. */
		STREAK;

		private final String key = name().toLowerCase(java.util.Locale.ROOT);

		private long join(long a, long b) {
			return this == STREAK ? Math.max(a, b) : a + b;
		}
	}

	private static final int FORMAT = 1;

	private final Path file;
	private final Object saving = new Object();
	private Map<String, Map<Count, Long>> fresh = new TreeMap<>();

	public PlayStats(Path file) {
		this.file = file;
	}

	public synchronized void add(LocalDate day, Count what, long amount) {
		if (amount > 0) fresh.computeIfAbsent(day.toString(), d -> new EnumMap<>(Count.class)).merge(what, amount, what::join);
	}

	/** Writes down what is new. If that fails, it is tried again the next time. */
	public void save() throws IOException {
		synchronized (saving) {
			Map<String, Map<Count, Long>> adding;
			synchronized (this) {
				if (fresh.isEmpty()) return;
				adding = fresh;
				fresh = new TreeMap<>();
			}
			boolean saved = false;
			try {
				write(adding);
				saved = true;
			} finally {
				if (!saved) putBack(adding);
			}
		}
	}

	private synchronized void putBack(Map<String, Map<Count, Long>> adding) {
		adding.forEach((day, counts) -> counts.forEach((what, amount) -> fresh.computeIfAbsent(day, d -> new EnumMap<>(Count.class)).merge(what, amount, what::join)));
	}

	private void write(Map<String, Map<Count, Long>> adding) throws IOException {
		JsonObject root = read();
		if (number(root.get("format")) > FORMAT) return; // A newer client keeps its own there.
		root.addProperty("format", FORMAT);
		if (!(root.get("days") instanceof JsonObject)) root.add("days", new JsonObject());
		JsonObject days = root.getAsJsonObject("days");
		adding.forEach((day, counts) -> {
			if (!(days.get(day) instanceof JsonObject)) days.add(day, new JsonObject());
			JsonObject there = days.getAsJsonObject(day);
			counts.forEach((what, amount) -> there.addProperty(what.key, what.join(number(there.get(what.key)), amount)));
		});
		WholeFile.save(file, root.toString());
	}

	private JsonObject read() throws IOException {
		try {
			if (JsonParser.parseString(Files.readString(file)) instanceof JsonObject root) return root;
		} catch (NoSuchFileException e) {
			return new JsonObject();
		} catch (com.google.gson.JsonParseException | java.nio.charset.CharacterCodingException e) {
			// Put aside below
		}
		Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
		return new JsonObject();
	}

	private static long number(JsonElement json) {
		try {
			return json instanceof JsonPrimitive p && p.isNumber() ? Math.max(0, p.getAsLong()) : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
