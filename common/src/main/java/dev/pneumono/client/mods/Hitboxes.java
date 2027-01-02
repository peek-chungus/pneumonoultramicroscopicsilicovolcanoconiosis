package dev.pneumono.client.mods;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the game's own hitboxes, the ones of F3 and B, the way the mod Combat Hitboxes+ draws them. That mod's own settings open only
 * with Mod Menu, which our packs don't have, so the useful ones are here. As with the switch, ours are used at the start of the game, and
 * a change in the mod's own settings changes ours.
 */
public final class Hitboxes extends OwnSwitchMod {
	public enum Color {
		WHITE(0xFFFFFFFF), RED(0xFFFF0000), ORANGE(0xFFFFCF40), YELLOW(0xFFFFFF00), GREEN(0xFF00FF00), CYAN(0xFF00FFFF), BLUE(0xFF0055FF), PURPLE(0xFFAA00FF), PINK(0xFFFF55CC), BLACK(0xFF000000);

		private final int argb;

		Color(int argb) {
			this.argb = argb;
		}
	}

	/** Off, unlike in the mod itself (the owner's wish). */
	public final Setting.Bool look = add(new Setting.Bool("look", "Arrow that shows where they look", false));
	private final Setting.Bool lookLine = add(new Setting.Bool("look_line", "Thin line instead of that arrow", false));
	private final Setting.Choice<Color> color = add(new Setting.Choice<>("color", "Color", Color.WHITE));
	private final Setting.Choice<Color> target = add(new Setting.Choice<>("target_color", "Color when a hit would count", Color.RED));
	private final Setting.Bool shield = add(new Setting.Bool("shield", "Other color behind a shield", true));
	private final Setting.Choice<Color> shieldColor = add(new Setting.Choice<>("shield_color", "Color behind a shield", Color.ORANGE));
	private final Setting.Num width = add(new Setting.Num("width", "Line width", 2.5, 0.5, 10, 0.5));
	private final Setting.Num farWidth = add(new Setting.Num("far_width", "Line width from far away", 2.5, 0.5, 10, 0.5));
	private final Setting.Bool outline = add(new Setting.Bool("outline", "Black outline", false));
	private final Setting.Bool eyes = add(new Setting.Bool("eyes", "Line at eye height", true));
	private final Setting.Num distance = add(new Setting.Num("distance", "How far away (blocks)", 72, 8, 256, 8));
	private final Setting.Bool pearls = add(new Setting.Bool("pearls", "Ender pearls", true));
	private final Setting.Bool noFireworks = add(new Setting.Bool("no_fireworks", "Hide boxes of fireworks", true));
	private final Setting.Bool weapon = add(new Setting.Bool("weapon", "Only with a weapon in your hand", false));

	private final List<Link> links = new ArrayList<>();
	/** Whether the player had the game's own boxes on before this went on. They stay then when it goes off. */
	private boolean before;

	Hitboxes() {
		super("hitboxes", "Hitboxes", "Shows a box around players and mobs, red when a hit would count and orange behind a shield. F3 and B hide it too. Made by the mod Combat Hitboxes+",
				Category.VISUAL, "combat-hitboxes", "me.truewulf.box.Config", "enabled", type -> type.getMethod("getInstance").invoke(null));
	}

	@Override
	public List<Setting<?>> shownSettings() {
		return settings().stream().filter(s -> (s != lookLine || look.get()) && (s != shieldColor || shield.get())).toList();
	}

	@Override
	public void tick(Minecraft mc) {
		super.tick(mc);
		if (!loaded || PneumonoClient.BASELINE) return;
		try {
			if (links.isEmpty()) link();
			for (Link link : links) link.sync();
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("This version of Combat Hitboxes+ has other settings than we know", e);
		}
	}

	private void link() throws ReflectiveOperationException {
		link(look, "renderLookDir");
		link(lookLine, "lineLookDir");
		link(color, "hitBoxColor");
		link(target, "targetBoxColor");
		link(shield, "shieldColorEnabled");
		link(shieldColor, "shieldColor");
		link(width, "line1");
		link(farWidth, "line2");
		link(outline, "outlineEnabled");
		link(eyes, "renderEyeHeight");
		link(distance, "renderDistance");
		link(pearls, "pearlsEnabled");
		link(noFireworks, "hideFireworks");
		link(weapon, "weaponFilterEnabled");
	}

	private void link(Setting<?> setting, String name) throws ReflectiveOperationException {
		links.add(new Link(setting, object.getClass().getField(name), object));
	}

	@Override
	void switched(Minecraft mc, boolean first) {
		super.switched(mc, first);
		// The game remembers its hitboxes itself.
		if (first) return;
		if (on()) before = Game.hitboxes();
		Game.showHitboxes(on() || before);
	}

	/** One of our settings and the field of the mod with the same meaning. */
	private static final class Link {
		private final Setting<?> setting;
		private final Field field;
		private final Object mod;
		/** What both were when they were last the same. */
		private Object ours, theirs;

		Link(Setting<?> setting, Field field, Object mod) {
			this.setting = setting;
			this.field = field;
			this.mod = mod;
		}

		void sync() throws IllegalAccessException {
			Object now = field.get(mod);
			if (theirs != null && !now.equals(theirs)) {
				theirs = now;
				take(now);
				ours = setting.get();
			} else if (!setting.get().equals(ours)) {
				ours = setting.get();
				field.set(mod, give());
				theirs = field.get(mod);
			}
		}

		private Object give() {
			return switch (setting) {
				case Setting.Num n -> field.getType() == float.class ? (Object) n.get().floatValue() : n.get();
				case Setting.Choice<?> c -> ((Color) c.get()).argb;
				default -> setting.get();
			};
		}

		/** A color that we don't have stays what the player picked in the mod. */
		@SuppressWarnings("unchecked")
		private void take(Object value) {
			switch (setting) {
				case Setting.Bool b -> b.set((Boolean) value);
				case Setting.Num n -> n.set(((Number) value).doubleValue());
				case Setting.Choice<?> c -> {
					for (Color one : Color.values()) if (one.argb == (Integer) value) ((Setting.Choice<Color>) c).set(one);
				}
				default -> {}
			}
		}
	}
}
