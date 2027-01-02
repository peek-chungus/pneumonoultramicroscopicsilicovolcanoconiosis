package dev.pneumono.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A feature the player can switch on or off, with its settings. */
public class Module {
	public enum Category { PERFORMANCE, HUD, VISUAL, GAMEPLAY }

	public final String id;
	public final String name;
	public final String description;
	public final Category category;
	public final Setting.Bool enabled;
	private final List<Setting<?>> settings = new ArrayList<>();

	public Module(String id, String name, String description, Category category, boolean enabledByDefault) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.category = category;
		this.enabled = new Setting.Bool("enabled", "Enabled", enabledByDefault);
	}

	protected final <S extends Setting<?>> S add(S setting) {
		for (Setting<?> s : settings) {
			if (s.id.equals(setting.id)) throw new IllegalArgumentException("duplicate setting " + id + "." + setting.id);
		}
		settings.add(setting);
		return setting;
	}

	/** Whether the feature should do anything right now. */
	public final boolean on() {
		return enabled.get();
	}

	/** False for a part of another feature, which does not need its own tile in the menu. */
	public boolean hasTile() {
		return true;
	}

	/** Whether a {@link Setup} holds this feature. Not if it can't run here, or if it decides what the next start of the game loads. */
	public boolean shared() {
		return true;
	}

	/** Whether a {@link Setup} holds this setting. Not if the right value depends on the computer. */
	protected boolean shared(Setting<?> setting) {
		return true;
	}

	public final List<Setting<?>> settings() {
		return Collections.unmodifiableList(settings);
	}

	/** The settings that do something right now, for the menu. */
	public List<Setting<?>> shownSettings() {
		return settings();
	}
}
