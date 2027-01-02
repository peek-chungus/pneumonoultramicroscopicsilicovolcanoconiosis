package dev.pneumono.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Saves what the player changed as JSON. Values at their default are left out, so a better default reaches everyone who did
 * not pick their own. A bad value is skipped on its own, and an unreadable file is kept as a backup.
 */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String VERSION = "version";
	private static final int CURRENT = 2;
	/** The id of the feature that low fire became a part of. */
	public static final String CLEAR_VIEW = "clear_view";
	private final Path file;
	/** What the file held when it was read, so that entries only another version of the client knows are written back. */
	private JsonObject read = new JsonObject();
	/** What the file holds now. A menu that is closed without a change doesn't have to wait for the disk. */
	private String written;
	/** What the last call of {@link #saveSettled} would have written. */
	private String settling;
	/** What {@link #saveSettled} could not write. Trying takes a moment in which the game stands still, so it tries each text only once. */
	private String failed;

	public Config(Path file) {
		this.file = file;
	}

	/** Returns the problems found, for the log. Never throws. */
	public List<String> load(List<? extends Module> modules) {
		List<String> problems = new ArrayList<>();
		if (!Files.exists(file)) return problems;
		JsonObject root;
		try {
			String text = Files.readString(file);
			root = JsonParser.parseString(text).getAsJsonObject();
			written = text;
		} catch (IOException | RuntimeException e) {
			problems.add("config unreadable, using defaults: " + e);
			try {
				Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException copyFailed) {
				problems.add("could not back up config: " + copyFailed);
			}
			return problems;
		}
		boolean savesOnlyChanges = root.has(VERSION);
		if (!savesOnlyChanges) dropOldDefaults(root);
		replaceAutoSprint(root);
		replaceLowFire(root);
		Loudness.replaceStrength(root);
		read = root;
		for (Module m : modules) {
			if (!(root.get(m.id) instanceof JsonObject saved)) continue;
			read(problems, m, m.enabled, saved.get("enabled"));
			for (Setting<?> s : m.settings()) read(problems, m, s, saved.get(s.id));
			if (m instanceof HudModule hud && saved.get("position") instanceof JsonObject p) {
				try {
					hud.position.load(HudPosition.Anchor.valueOf(p.get("h").getAsString()), HudPosition.Anchor.valueOf(p.get("v").getAsString()),
							p.get("dx").getAsInt(), p.get("dy").getAsInt(), savesOnlyChanges);
				} catch (RuntimeException e) {
					problems.add(m.id + ".position: " + e);
				}
			}
		}
		return problems;
	}

	private static void dropOldDefaults(JsonObject root) {
		for (String module : root.keySet()) {
			if (!(root.get(module) instanceof JsonObject saved)) continue;
			for (String key : List.copyOf(saved.keySet())) if (OldDefaults.matches(module, key, saved.get(key))) saved.remove(key);
		}
	}

	/** Auto sprint held the sprint key all the time. The sprint toggle took its place, so who had the one on gets the other, once. */
	private static void replaceAutoSprint(JsonObject root) {
		if (root.remove("auto_sprint") instanceof JsonObject old && new JsonPrimitive(true).equals(old.get("enabled")) && !root.has("sprint_toggle")) root.add("sprint_toggle", old);
	}

	/** Low fire was a feature of its own. Who had it on keeps just that, as high as it was, and nothing else changes until they ask for it. */
	private static void replaceLowFire(JsonObject root) {
		if (!(root.remove("low_fire") instanceof JsonObject old) || root.has(CLEAR_VIEW)) return;
		if (new JsonPrimitive(true).equals(old.get("enabled"))) {
			old.addProperty("no_explosions", false);
			for (String size : List.of("totem", "totem_particles", "shield", "sword")) old.addProperty(size, 100);
		}
		root.add(CLEAR_VIEW, old);
	}

	private static void read(List<String> problems, Module m, Setting<?> s, JsonElement json) {
		if (json == null) return;
		try {
			s.load(json);
		} catch (RuntimeException e) {
			problems.add(m.id + "." + s.id + ": " + e);
		}
	}

	private static void put(JsonObject out, String key, Setting<?> setting) {
		if (setting.isDefault()) out.remove(key);
		else out.add(key, setting.save());
	}

	public void save(List<? extends Module> modules) throws IOException {
		write(text(modules));
	}

	/**
	 * For a menu that is still open, called about once a second. Saves only what has stayed the same since the last call, so that
	 * a slider doesn't write to the disk all the time while it is moved. Returns whether everything is in the file now.
	 */
	public boolean saveSettled(List<? extends Module> modules) throws IOException {
		String text = text(modules);
		boolean settled = text.equals(settling);
		settling = text;
		if (!settled || text.equals(failed)) return false;
		failed = text;
		write(text);
		failed = null;
		return true;
	}

	private String text(List<? extends Module> modules) {
		JsonObject root = read.deepCopy();
		root.addProperty(VERSION, CURRENT);
		for (Module m : modules) {
			JsonObject out = root.remove(m.id) instanceof JsonObject known ? known : new JsonObject();
			put(out, "enabled", m.enabled);
			for (Setting<?> s : m.settings()) put(out, s.id, s);
			if (m instanceof HudModule) out.remove("position");
			if (m instanceof HudModule hud && !hud.position.isDefault()) {
				JsonObject p = new JsonObject();
				p.addProperty("h", hud.position.h().name());
				p.addProperty("v", hud.position.v().name());
				p.addProperty("dx", hud.position.dx());
				p.addProperty("dy", hud.position.dy());
				out.add("position", p);
			}
			if (!out.isEmpty()) root.add(m.id, out);
		}
		return GSON.toJson(root);
	}

	private void write(String text) throws IOException {
		if (text.equals(written) && Files.exists(file)) return;
		WholeFile.save(file, text);
		written = text;
	}
}
