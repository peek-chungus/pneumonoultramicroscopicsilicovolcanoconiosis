package dev.pneumono.client;

import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;

/** The title screen, the menus of the game, and the theme that every client menu uses even when the rest is off. */
public final class Look extends Module {
	/** Which letters the client's menus are written with. */
	public enum Font { SMOOTH, MINECRAFT }

	public final Setting.Choice<Theme> theme = add(new Setting.Choice<>("theme", "Theme for every client menu", Theme.OBSIDIAN));
	public final Setting.Choice<Font> font = add(new Setting.Choice<>("font", "Letters in client menus", Font.SMOOTH));
	public final Setting.Bool gameButtons = add(new Setting.Bool("game_buttons", "Same buttons in Minecraft's menus", true));
	public final Setting.Bool animated = add(new Setting.Bool("animated", "Animations", true));
	public final Setting.Bool moving = add(new Setting.Bool("moving", "Moving background", true));

	Look() {
		super("title_screen", "Title screen and theme", "A volcano title screen, and the look of the menus", Category.VISUAL, true);
		Theme.follow(theme::get);
	}

	/** Whether Minecraft's own buttons, sliders and text boxes are drawn like the client's. */
	public boolean buttons() {
		return on() && gameButtons.get();
	}

	public boolean smooth() {
		return font.get() == Font.SMOOTH;
	}
}
