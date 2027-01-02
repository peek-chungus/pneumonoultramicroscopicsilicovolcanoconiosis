package dev.pneumono.client;

import dev.pneumono.core.PresetStore;
import dev.pneumono.core.Setup;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Setups of the whole client to switch to with one click: some that are always there, and those that the player saved. */
public final class Presets {
	/** @param own whether the player saved it */
	public record Preset(String name, String about, Setup setup, boolean own) {}

	/** They only name what they are about. Everything else stays as the player has it. */
	private static final List<Preset> READY = List.of(
			new Preset("PvP", "Keys, clicks, armor, low fire", Setup.of("""
					fps enabled=1
					ping enabled=1
					cps enabled=1
					keystrokes enabled=1
					items enabled=1
					coordinates enabled=0
					clock enabled=0
					armor enabled=1
					effects enabled=1
					sprint_toggle enabled=1
					clear_view enabled=1
					no_fog enabled=1
					fog enabled=0
					motion_blur enabled=0
					"""), false),
			new Preset("Survival", "Coordinates, time, food, armor", Setup.of("""
					fps enabled=1
					coordinates enabled=1
					clock enabled=1
					cps enabled=0
					keystrokes enabled=0
					items enabled=0
					armor enabled=1
					effects enabled=1
					saturation enabled=1
					shulker_tooltip enabled=1
					zoom enabled=1
					"""), false),
			new Preset("Max FPS", "Every speedup, no extras", Setup.of("""
					fast_world_load enabled=1
					smooth_motion enabled=1
					low_latency enabled=1
					fewer_freezes enabled=1
					quick_start enabled=1
					crowds enabled=1
					fast_drawing enabled=1
					fast_worlds enabled=1
					background_fps enabled=1
					particles enabled=1 amount=25
					motion_blur enabled=0
					capes enabled=0
					skin_layers enabled=0
					fps enabled=1
					ping enabled=0
					tps enabled=0
					cps enabled=0
					coordinates enabled=0
					clock enabled=0
					keystrokes enabled=0
					items enabled=0
					"""), false),
			new Preset("Clean", "Nothing on the screen, for videos", Setup.of("""
					fps enabled=0
					ping enabled=0
					tps enabled=0
					cps enabled=0
					coordinates enabled=0
					clock enabled=0
					keystrokes enabled=0
					items enabled=0
					armor enabled=0
					effects enabled=0
					sprint_toggle status=0
					"""), false));

	private static final PresetStore STORE = new PresetStore(FabricLoader.getInstance().getConfigDir().resolve("pneumono-presets.json"));

	private Presets() {}

	/** Reads the file again. Returns whether that worked. */
	public static boolean load() {
		try {
			STORE.load();
			return true;
		} catch (IOException e) {
			PneumonoClient.LOGGER.warn("Presets", e);
			return false;
		}
	}

	public static List<Preset> all() {
		List<Preset> all = new ArrayList<>(READY);
		STORE.all().forEach((name, setup) -> all.add(new Preset(name, "Saved by you", setup, true)));
		return all;
	}

	/** The one that the player saved under this name, or null. */
	public static Setup saved(String name) {
		return STORE.all().get(name);
	}

	public static Setup now() {
		return Setup.of(Modules.ALL);
	}

	public static boolean inUse(Setup setup) {
		return setup.changes(Modules.ALL).isEmpty();
	}

	/** Takes over a setup, and remembers what was there before. */
	public static void use(Setup setup) {
		try {
			STORE.remember(now());
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save the setup to go back to", e);
		}
		apply(setup);
	}

	private static void apply(Setup setup) {
		setup.apply(Modules.ALL);
		Modules.SPRINT_TOGGLE.settle();
		PneumonoClient.save();
	}

	public static boolean canUndo() {
		return STORE.canUndo(setup -> !inUse(setup));
	}

	/** Goes back to the setup before the last one. */
	public static void undo() {
		try {
			Setup back = STORE.undo(setup -> !inUse(setup));
			if (back != null) apply(back);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save the presets", e);
		}
	}

	public static void save(String name, Setup setup) throws IOException {
		STORE.put(name, setup);
	}

	public static void delete(String name) throws IOException {
		STORE.remove(name);
	}
}
