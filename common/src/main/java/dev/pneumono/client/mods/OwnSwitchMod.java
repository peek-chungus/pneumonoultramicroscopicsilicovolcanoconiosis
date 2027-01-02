package dev.pneumono.client.mods;

import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;

/**
 * A mod that has a switch in its own settings, which it reads straight from a field. Our tile and that switch are always the same, and
 * the one used last wins. At the start of the game it is the tile.
 */
class OwnSwitchMod extends OtherMod {
	interface Finder {
		Object find(Class<?> settings) throws ReflectiveOperationException;
	}

	private final String settings, key;
	private final Finder owner;
	private Field field;
	/** What has the mod's settings, from the first tick on. */
	Object object;

	/** The owner of the field is an object of the class that has the settings, or null if the field is static. */
	OwnSwitchMod(String id, String name, String description, Category category, String mod, String settings, String field, Finder owner) {
		super(id, name, description, category, mod);
		this.settings = settings;
		this.key = field;
		this.owner = owner;
	}

	@Override
	public void tick(Minecraft mc) {
		if (!loaded || PneumonoClient.BASELINE) return;
		try {
			if (told != null && field.getBoolean(object) != told) enabled.set(!told);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
		super.tick(mc);
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		try {
			if (first) {
				Class<?> type = Class.forName(settings);
				field = type.getField(key);
				object = owner == null ? null : owner.find(type);
			}
			field.setBoolean(object, on());
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("This version of the mod behind " + this.id + " has other settings than we know", e);
		}
	}
}
