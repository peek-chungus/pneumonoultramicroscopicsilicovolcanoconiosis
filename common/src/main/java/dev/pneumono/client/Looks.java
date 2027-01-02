package dev.pneumono.client;

import dev.pneumono.core.GlassLook;
import dev.pneumono.core.Module;
import dev.pneumono.core.PresetStore;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Setup;
import dev.pneumono.core.Theme;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The looks of the menus that the player saved: the glass, its blur and the colors. */
public final class Looks {
	private static final PresetStore STORE = new PresetStore(FabricLoader.getInstance().getConfigDir().resolve("pneumono-looks.json"));
	private static final List<Module> PARTS = List.of(Modules.LOOK, Modules.GLASS, Modules.MENU_BLUR);

	private Looks() {}

	/** Reads the file again. Returns whether that worked. */
	public static boolean load() {
		try {
			STORE.load();
			return true;
		} catch (IOException e) {
			PneumonoClient.LOGGER.warn("Looks", e);
			return false;
		}
	}

	public static Map<String, Setup> all() {
		return STORE.all();
	}

	/** Saves how it is now. Returns the name it got, or null if that did not work. */
	public static String save() {
		Map<String, Setup> all = STORE.all();
		int number = 1;
		while (all.containsKey("My look " + number)) number++;
		String name = "My look " + number;
		try {
			STORE.put(name, now());
			return name;
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save the look", e);
			return null;
		}
	}

	public static void rename(String name, String next) {
		try {
			STORE.rename(name, next);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save the looks", e);
		}
	}

	public static void delete(String name) {
		try {
			STORE.remove(name);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save the looks", e);
		}
	}

	private static Setup now() {
		Map<String, Map<String, String>> parts = new LinkedHashMap<>(Setup.of(PARTS).features());
		// The letters and the other settings of the title screen are no part of it.
		Map<String, String> colors = new LinkedHashMap<>(parts.get(Modules.LOOK.id));
		boolean own = Modules.LOOK.theme.get() == Theme.CUSTOM;
		colors.keySet().removeIf(id -> !id.equals(Modules.LOOK.theme.id) && !(own && id.startsWith("own_")));
		parts.put(Modules.LOOK.id, colors);
		return new Setup(parts);
	}

	public static boolean inUse(Setup look) {
		return look.changes(PARTS).isEmpty();
	}

	public static void use(Setup look) {
		look.apply(PARTS);
	}

	/** The glass in a saved look, for showing it. */
	public static GlassLook glass(Setup look) {
		var glass = Modules.GLASS;
		boolean blurred = !"0".equals(look.features().getOrDefault(Modules.MENU_BLUR.id, Map.of()).get(Modules.MENU_BLUR.enabled.id));
		return new GlassLook(value(look, glass, glass.darkness) / 100, value(look, glass, glass.shadow) / 100, value(look, glass, glass.radius) / 100, value(look, glass, glass.shine) / 100,
				value(look, glass, glass.bend) / 100, value(look, glass, glass.dim) / 100, blurred ? value(look, Modules.MENU_BLUR, Modules.MENU_BLUR.amount) / 100 : 0);
	}

	public static Theme theme(Setup look) {
		String name = look.features().getOrDefault(Modules.LOOK.id, Map.of()).get(Modules.LOOK.theme.id);
		for (Theme theme : Theme.values()) if (theme.name().equals(name)) return theme;
		return Theme.OBSIDIAN;
	}

	/** The player's own color in it. */
	public static Theme.Own own(Setup look) {
		Look parts = Modules.LOOK;
		return new Theme.Own(value(look, parts, parts.hue), value(look, parts, parts.strength) / 100, value(look, parts, parts.brightness) / 100, value(look, parts, parts.tint) / 100);
	}

	private static double value(Setup look, Module part, Setting.Num setting) {
		return setting.in(look.features().getOrDefault(part.id, Map.of()).get(setting.id));
	}
}
