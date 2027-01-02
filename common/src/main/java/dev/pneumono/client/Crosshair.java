package dev.pneumono.client;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.CrosshairShape;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Draws a crosshair of the player's own in place of the game's. All sizes are in real screen pixels. */
public final class Crosshair extends Module {
	/** The height and width the preview has in the menu. */
	private static final int PREVIEW = 26;

	public final Setting.Choice<CrosshairShape> shape = add(new Setting.Choice<>("shape", "Shape", CrosshairShape.CROSS));
	public final Setting.Num size = add(new Setting.Num("size", "Size", 4, 1, 24, 1));
	public final Setting.Num thickness = add(new Setting.Num("thickness", "Thickness", 2, 1, 8, 1));
	public final Setting.Num gap = add(new Setting.Num("gap", "Gap in the middle", 1, 0, 16, 1));
	public final Setting.Bool dot = add(new Setting.Bool("dot", "Dot in the middle", false));
	public final Setting.Num outline = add(new Setting.Num("outline_size", "Black outline (0 is none)", 0, 0, 4, 1));
	public final Setting.Bool dynamic = add(new Setting.Bool("dynamic", "Dynamic color, like Minecraft's", false));
	public final Setting.Num red = add(new Setting.Num("red", "Red", 0, 0, 255, 5));
	public final Setting.Num green = add(new Setting.Num("green", "Green", 255, 0, 255, 5));
	public final Setting.Num blue = add(new Setting.Num("blue", "Blue", 0, 0, 255, 5));
	public final Setting.Num opacity = add(new Setting.Num("opacity", "Opacity (%)", 100, 10, 100, 5));

	private List<CrosshairShape.Part> parts = List.of();
	/** The settings the parts were made from. */
	private int look = -1;

	Crosshair() {
		super("crosshair", "Crosshair", "Your own shape, size and color for the aiming cross", Category.VISUAL, false);
	}

	/** In the middle of the screen, on a Draw at the game's own GUI size. */
	public void drawOnScreen(Draw draw) {
		var window = Minecraft.getInstance().getWindow();
		draw.push(0, 0, 1F / window.getGuiScale());
		draw(draw, window.getWidth() / 2, window.getHeight() / 2);
		draw.pop();
	}

	/** Around a point of one of the client's screens, at the size it has in the game unless that is too big for its place. */
	public void drawPreview(Draw draw, int x, int y) {
		int reach = 1;
		for (CrosshairShape.Part p : parts()) reach = Math.max(reach, Math.max(Math.max(-p.x1(), p.x2()), Math.max(-p.y1(), p.y2())));
		float real = 1F / (Minecraft.getInstance().getWindow().getGuiScale() * Game.uiScale());
		draw.push(x, y, Math.min(real, PREVIEW / 2F / reach));
		draw(draw, 0, 0);
		draw.pop();
	}

	private void draw(Draw draw, int x, int y) {
		int visible = (int) Math.round(opacity.get() * 2.55), alpha = visible << 24;
		int color = alpha | red.asInt() << 16 | green.asInt() << 8 | blue.asInt();
		for (CrosshairShape.Part p : parts()) {
			int x1 = x + p.x1(), y1 = y + p.y1(), x2 = x + p.x2(), y2 = y + p.y2();
			if (p.outline()) draw.fill(x1, y1, x2, y2, alpha);
			else if (dynamic.get()) draw.invert(x1, y1, x2, y2, 0xFF000000 | visible * 0x010101);
			else draw.fill(x1, y1, x2, y2, color);
		}
	}

	/** Worked out again only when a setting changed. */
	private List<CrosshairShape.Part> parts() {
		int now = shape.get().ordinal() << 20 | size.asInt() << 15 | thickness.asInt() << 10 | gap.asInt() << 5 | outline.asInt() << 1 | (dot.get() ? 1 : 0);
		if (now != look) {
			look = now;
			parts = shape.get().parts(size.asInt(), thickness.asInt(), gap.asInt(), dot.get(), outline.asInt());
		}
		return parts;
	}

	/** The circle has no arms, so no gap. The dot is all middle. A dynamic color comes from what is behind it. */
	@Override
	public List<Setting<?>> shownSettings() {
		return settings().stream().filter(s -> switch (shape.get()) {
			case CROSS, T_SHAPE -> true;
			case CIRCLE -> s != gap;
			case DOT -> s != gap && s != thickness && s != dot;
		}).filter(s -> !dynamic.get() || s != red && s != green && s != blue).toList();
	}
}
