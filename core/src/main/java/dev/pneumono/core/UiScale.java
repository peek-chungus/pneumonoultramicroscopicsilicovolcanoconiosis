package dev.pneumono.core;

/**
 * How big the client draws its menus and HUD. The game's automatic GUI scale fills the screen with as few as 320 by 240
 * units, which is 6 real pixels per unit at 1440p. The client aims for about 360 units of height, always in whole pixels
 * so that text stays sharp, and never draws bigger than the player's own GUI scale.
 */
public final class UiScale {
	private static final int HEIGHT = 360;
	private static final int WIDTH = 480;
	private static final int SMALLEST = 2;

	private UiScale() {}

	/** What to multiply game GUI units by: 1 draws at the game's size, and less draws smaller. */
	public static float of(int guiScale, int windowWidth, int windowHeight) {
		int fits = Math.min(Math.round(windowHeight / (float) HEIGHT), windowWidth / WIDTH);
		return Math.min(guiScale, Math.max(SMALLEST, fits)) / (float) guiScale;
	}

	/**
	 * The size for a screen that needs this many units for everything on it. The game promises at least 320 by 240 of its own, but only half as
	 * many with "Force Unicode Font", which never draws with single pixels. Then the screen is drawn smaller, so that nothing on it is out of reach.
	 */
	public static float fitting(float scale, int gameWidth, int gameHeight, int neededWidth, int neededHeight) {
		return Math.min(scale, Math.min(gameWidth / (float) neededWidth, gameHeight / (float) neededHeight));
	}

	/** Units across, when the game has this many. */
	public static int units(int gameUnits, float scale) {
		return (int) Math.ceil(gameUnits / scale);
	}
}
