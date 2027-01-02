package dev.pneumono.client.visual;

import dev.pneumono.client.Modules;
import dev.pneumono.core.GlassLook;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;

/** How see-through the panels of the client's menus are. It is set on the page Themes, and its blur is {@link MenuBlur}. */
public final class Glass extends Module {
	public final Setting.Num darkness = percent("darkness", "Darkness", GlassLook.Ready.DEFAULT.look.darkness(), 100);
	public final Setting.Num shine = percent("shine", "Shine", GlassLook.Ready.DEFAULT.look.shine(), 100);
	public final Setting.Num shadow = percent("shadow", "Shadow", GlassLook.Ready.DEFAULT.look.shadow(), 100);
	public final Setting.Num bend = percent("bend", "Bend", GlassLook.Ready.DEFAULT.look.bend(), 100);
	public final Setting.Num radius = percent("radius", "Radius", GlassLook.Ready.DEFAULT.look.radius(), 200);
	public final Setting.Num dim = percent("dim", "Dim game", GlassLook.Ready.DEFAULT.look.dim(), 100);

	public Glass() {
		super("glass", "Glass menus", "How see-through the menus are. Set on the Themes page", Category.VISUAL, true);
	}

	private Setting.Num percent(String id, String name, double def, int most) {
		return add(new Setting.Num(id, name, Math.round(def * 100), 0, most, 1));
	}

	@Override
	public boolean hasTile() {
		return false;
	}

	public GlassLook look() {
		return new GlassLook(darkness.get() / 100, shadow.get() / 100, radius.get() / 100, shine.get() / 100, bend.get() / 100, dim.get() / 100, Modules.MENU_BLUR.amount());
	}

	/** Takes over a whole look, also its blur. */
	public void use(GlassLook look) {
		set(darkness, look.darkness());
		set(shadow, look.shadow());
		set(radius, look.radius());
		set(shine, look.shine());
		set(bend, look.bend());
		set(dim, look.dim());
		set(Modules.MENU_BLUR.amount, look.blur());
		Modules.MENU_BLUR.enabled.set(true);
	}

	private static void set(Setting.Num setting, double part) {
		setting.set((double) Math.round(part * 100));
	}
}
