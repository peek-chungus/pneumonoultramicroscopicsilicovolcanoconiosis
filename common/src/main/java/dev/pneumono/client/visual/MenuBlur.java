package dev.pneumono.client.visual;

import dev.pneumono.core.GlassLook;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;

/** How blurred the game is behind the client's menus. Nothing is blurred while no menu is open. */
public final class MenuBlur extends Module {
	public final Setting.Num amount = add(new Setting.Num("amount", "How blurred (%)", Math.round(GlassLook.Ready.DEFAULT.look.blur() * 100), 0, 100, 1));

	public MenuBlur() {
		super("menu_blur", "Menu blur", "How blurred the game is behind this menu. Costs no FPS while you play", Category.VISUAL, true);
	}

	/** From 0 for not at all to 1. */
	public double amount() {
		return on() ? amount.get() / 100 : 0;
	}
}
