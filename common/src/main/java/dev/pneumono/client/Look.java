package dev.pneumono.client;

import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;

import java.util.List;

/** The title screen, the menus of the game, and the theme that every client menu uses even when the rest is off. */
public final class Look extends Module {
	/** Which letters the client's menus are written with. */
	public enum Font { SMOOTH, MINECRAFT }

	public final Setting.Choice<Theme> theme = add(new Setting.Choice<>("theme", "Theme for every client menu", Theme.OBSIDIAN));
	public final Setting.Choice<Font> font = add(new Setting.Choice<>("font", "Letters in client menus", Font.SMOOTH));
	public final Setting.Bool gameButtons = add(new Setting.Bool("game_buttons", "Same buttons in Minecraft's menus", true));
	public final Setting.Bool animated = add(new Setting.Bool("animated", "Animations", true));
	public final Setting.Bool moving = add(new Setting.Bool("moving", "Moving background", true));
	/** For the theme {@link Theme#CUSTOM}. They are on the page Themes. */
	public final Setting.Num hue = add(new Setting.Num("own_color", "Color", Theme.Own.DEFAULT.hue(), 0, 359, 1));
	public final Setting.Num strength = add(new Setting.Num("own_strength", "Strength", Theme.Own.DEFAULT.strength() * 100, 0, 100, 1));
	public final Setting.Num brightness = add(new Setting.Num("own_brightness", "Brightness", Theme.Own.DEFAULT.brightness() * 100, 0, 100, 1));
	public final Setting.Num tint = add(new Setting.Num("own_tint", "Tint", Theme.Own.DEFAULT.tint() * 100, 0, 100, 1));
	/** What they were the last time somebody asked. */
	private Double lastHue, lastStrength, lastBrightness, lastTint, lastDarkness;
	private Theme last;

	Look() {
		super("title_screen", "Title screen and theme", "A volcano title screen, and the look of the menus", Category.VISUAL, true);
		Theme.follow(this::colored);
	}

	private Theme colored() {
		Theme now = theme.get();
		// The values are the same objects until someone changes them.
		if (now == Theme.CUSTOM && (hue.get() != lastHue || strength.get() != lastStrength || brightness.get() != lastBrightness || tint.get() != lastTint)) {
			lastHue = hue.get();
			lastStrength = strength.get();
			lastBrightness = brightness.get();
			lastTint = tint.get();
			Theme.custom(own());
			last = null;
		}
		Double darkness = Modules.GLASS == null ? null : Modules.GLASS.darkness.get();
		if (darkness != null && (now != last || darkness != lastDarkness)) {
			last = now;
			lastDarkness = darkness;
			now.overGlass(darkness / 100);
		}
		return now;
	}

	public Theme.Own own() {
		return new Theme.Own(hue.get(), strength.get() / 100, brightness.get() / 100, tint.get() / 100);
	}

	@Override
	public List<Setting<?>> shownSettings() {
		return settings().stream().filter(s -> s != hue && s != strength && s != brightness && s != tint).toList();
	}

	/** Whether Minecraft's own buttons, sliders and text boxes are drawn like the client's. */
	public boolean buttons() {
		return on() && gameButtons.get();
	}

	public boolean smooth() {
		return font.get() == Font.SMOOTH;
	}
}
