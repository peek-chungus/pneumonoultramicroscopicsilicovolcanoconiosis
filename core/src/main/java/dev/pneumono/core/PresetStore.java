package dev.pneumono.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** The player's saved setups, by name, and the ones that Undo goes back to, in one small file. Older clients kept HUD layouts in it, which are setups of only that. */
public final class PresetStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	/** No preset can have this name. Its value is an object, which older clients skip. */
	private static final String UNDO = "";
	private static final int MAX_UNDO = 10;
	private final Path file;
	private final Map<String, Setup> presets = new LinkedHashMap<>();
	/** Entries this version cannot read, such as presets of a newer client. They are written back as they were. */
	private final Map<String, JsonElement> unreadable = new LinkedHashMap<>();
	private final Deque<Setup> undo = new ArrayDeque<>();

	public PresetStore(Path file) {
		this.file = file;
	}

	/** Reads the file, skipping entries that are not valid. A file it cannot read at all is kept as a backup. */
	public void load() throws IOException {
		presets.clear();
		unreadable.clear();
		undo.clear();
		if (!Files.exists(file)) return;
		JsonObject root;
		try {
			root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			throw new IOException("presets unreadable, kept a backup", e);
		}
		for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
			try {
				if (entry.getKey().equals(UNDO)) {
					for (JsonElement code : entry.getValue().getAsJsonObject().getAsJsonArray("undo")) if (undo.size() < MAX_UNDO) undo.addLast(Setup.parse(code.getAsString()));
					continue;
				}
				presets.put(entry.getKey(), Setup.parse(entry.getValue().getAsString()));
			} catch (RuntimeException e) {
				// One damaged preset should not cost the player the others.
				if (!entry.getKey().equals(UNDO)) unreadable.put(entry.getKey(), entry.getValue());
			}
		}
	}

	public Map<String, Setup> all() {
		return new LinkedHashMap<>(presets);
	}

	public void put(String name, Setup preset) throws IOException {
		presets.put(name, preset);
		save();
	}

	/** Gives one another name in the same place. Nothing happens if that is taken. */
	public void rename(String name, String next) throws IOException {
		if (!presets.containsKey(name) || presets.containsKey(next) || unreadable.containsKey(next) || next.equals(UNDO)) return;
		Map<String, Setup> before = all();
		presets.clear();
		before.forEach((key, preset) -> presets.put(key.equals(name) ? next : key, preset));
		save();
	}

	public void remove(String name) throws IOException {
		presets.remove(name);
		save();
	}

	/** Remembers what is about to be replaced, also after a restart. */
	public void remember(Setup replaced) throws IOException {
		undo.addFirst(replaced);
		if (undo.size() > MAX_UNDO) undo.removeLast();
		save();
	}

	/** Whether there is a setup to go back to that differs from the one in use. */
	public boolean canUndo(Predicate<Setup> differs) {
		return undo.stream().anyMatch(differs);
	}

	/** Takes back the newest remembered setup that differs from the one in use, or null when there is none. */
	public Setup undo(Predicate<Setup> differs) throws IOException {
		if (!canUndo(differs)) return null;
		Setup back = undo.removeFirst();
		while (!differs.test(back)) back = undo.removeFirst();
		save();
		return back;
	}

	private void save() throws IOException {
		JsonObject root = new JsonObject();
		unreadable.forEach(root::add);
		presets.forEach((name, preset) -> root.addProperty(name, preset.code()));
		if (!undo.isEmpty()) {
			JsonArray codes = new JsonArray();
			for (Setup p : undo) codes.add(p.code());
			JsonObject last = new JsonObject();
			last.add("undo", codes);
			root.add(UNDO, last);
		}
		WholeFile.save(file, GSON.toJson(root));
	}
}
