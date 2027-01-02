package dev.pneumono.core;

/**
 * How the panels of the menus look over the game. Everything goes from 0 to 1, only the corners go up to 2.
 *
 * @param darkness how little shows through a panel
 * @param shadow around it
 * @param radius of its corners, 1 for how they were made
 * @param shine light on its edges, and a thin white veil
 * @param bend how far its edges bend what is behind them
 * @param dim how dark the game around it is
 * @param blur how blurred everything behind it is
 */
public record GlassLook(double darkness, double shadow, double radius, double shine, double bend, double dim, double blur) {
	/** The ones to pick from. */
	public enum Ready {
		DEFAULT("Default", "dark frosted", 72, 100, 100, 0, 0, 25, 50),
		LIQUID("Liquid", "bends and shines", 38, 70, 150, 70, 80, 15, 15),
		FROSTED("Frosted", "soft and milky", 42, 60, 120, 45, 0, 10, 85),
		CLEAR("Clear", "see the game", 45, 50, 100, 10, 15, 0, 0),
		SMOKE("Smoke", "dark and soft", 58, 40, 130, 0, 0, 45, 100),
		SOLID("Solid", "no glass", 100, 100, 100, 0, 0, 25, 50);

		public final String label;
		public final String about;
		public final GlassLook look;

		Ready(String label, String about, int darkness, int shadow, int radius, int shine, int bend, int dim, int blur) {
			this.label = label;
			this.about = about;
			look = new GlassLook(darkness / 100.0, shadow / 100.0, radius / 100.0, shine / 100.0, bend / 100.0, dim / 100.0, blur / 100.0);
		}
	}

	/** How wide the edge is that bends, and how far the shadow reaches and falls. In units of the menu. */
	public static final float EDGE = 15, SHADOW = 24, FALL = 5;
	/** How dark the shadow is next to the panel, and how white the veil gets. */
	public static final float DARKEST = 0.5F, VEIL = 0.09F;

	/** How much of what is bright behind dark glass is taken away, and of what is dark behind light glass. Texts could not be read otherwise. */
	public static final float CALM = 0.42F;

	/** The width of the blur in dots of the monitor, for a window this high. So it looks the same on every monitor. */
	public double sigma(int height) {
		return blur * 20 * height / 1440;
	}
}
