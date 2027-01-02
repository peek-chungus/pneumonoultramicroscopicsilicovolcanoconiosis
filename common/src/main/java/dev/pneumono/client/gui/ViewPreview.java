package dev.pneumono.client.gui;

import dev.pneumono.client.ClearView;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.FireView;

/** A small screen of a burning player with a totem at its biggest, which shows what the settings of {@link ClearView} do. */
final class ViewPreview {
	static final float SHAPE = 16 / 9F;
	/** The flames are drawn in upright strips, because the game shows them turned a little. */
	private static final int STRIPS = 48;

	private ViewPreview() {}

	/** Shows what is picked, also while the feature is off. */
	static void draw(Draw draw, int x, int y, int width, int height, ClearView view) {
		float drop = view.lowFire.get() ? view.drop.get().floatValue() : 0;
		Scenery.SHARED.window(draw, x, y, width, height);
		draw.clip(x, y, x + width, y + height);
		// In dots of the monitor, or the steps would be too big.
		float dots = draw.dots();
		draw.push(x, y, 1 / dots);
		float w = width * dots, h = height * dots;
		for (int side = 0; side < 2; side++) {
			boolean right = side == 1;
			for (int i = 0; i < STRIPS; i++) {
				double from = i / (double) STRIPS, to = (i + 1) / (double) STRIPS, middle = (from + to) / 2;
				int x1 = (int) Math.round(FireView.x(right, from, SHAPE) * w), x2 = (int) Math.round(FireView.x(right, to, SHAPE) * w);
				int y1 = (int) Math.round(FireView.y(right, middle, 0, drop) * h), y2 = (int) Math.round(FireView.y(right, middle, 1, drop) * h);
				if (x2 > x1) draw.fire(x1, y1, x2, y2, (float) from, (float) to);
			}
		}
		draw.pop();
		float totem = (float) (height * FireView.TOTEM * view.totem.get() / 100);
		draw.push(x + (width - totem) / 2, y + (height - totem) / 2, totem / 16);
		draw.totem(0, 0, 16);
		draw.pop();
		draw.unclip();
	}
}
