package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;
import dev.pneumono.core.Module;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Which tiles each tab of the menu has, and in which order. */
final class TileOrder {
	/** Mods that others made and that come with our packs, and anti-drop, which was a mod of its own. One whose mod is missing has no tile. */
	static final List<Module> MODS = modules("saturation", "armor", "anti_drop", "crystal_optimizer", "anchor_optimizer", "consumable_optimizer",
			"shield_fixes", "shield_status", "hitboxes", "totem_counter", "effects", "shulker_tooltip", "skin_layers");
	/** What is there for fun only. Nothing in it changes how anyone plays. */
	static final List<Module> SLOP = modules("wings", "capes", "pet", "kill_effects", "media_player", "custom_text", "menu_blur", "emote_wheel");
	static final List<Module> HUD = tab(List.of(Module.Category.HUD), "fps", "ping", "tps", "cps", "keystrokes", "coordinates", "clock", "items");
	static final List<Module> GAME = tab(List.of(Module.Category.VISUAL, Module.Category.GAMEPLAY), "no_fog", "fullbright", "zoom", "crosshair",
			"sprint_toggle", "sidebar_and_chat", "screenshots", "keep_playing", "auto_clicker", "name_changer", "freelook", "freecam",
			"clear_view", "block_outline", "shaders", "motion_blur", "fog", "skins", "title_screen");
	static final List<Module> SPEED = tab(List.of(Module.Category.PERFORMANCE), "fast_drawing", "crowds", "particles", "background_fps",
			"smooth_motion", "low_latency", "fewer_freezes", "fast_world_load", "fast_worlds", "quick_start");

	private TileOrder() {}

	private static List<Module> modules(String... ids) {
		return Arrays.stream(ids).flatMap(id -> Modules.TILES.stream().filter(m -> m.id.equals(id))).toList();
	}

	/** Every tile of these categories that is not on the tabs Mods and Slop. One that is not named comes last, so that no feature gets lost. */
	private static List<Module> tab(List<Module.Category> categories, String... ids) {
		List<Module> tiles = new ArrayList<>(modules(ids));
		for (Module m : Modules.TILES) if (categories.contains(m.category) && !tiles.contains(m) && !MODS.contains(m) && !SLOP.contains(m)) tiles.add(m);
		return List.copyOf(tiles);
	}
}
