package dev.pneumono.core;

/**
 * Where the flames are on the screen of a burning player. The game holds two pictures of fire in front of the camera, one more to the left
 * and one more to the right, each turned a little. This is the same, for a picture of it in the menu.
 */
public final class FireView {
	/** How far up and to the side one can see at a distance of 1. The game shows this with a field of view of 70 degrees, whatever the player's own is. */
	private static final double UP = Math.tan(Math.toRadians(35));
	private static final double SIDE = 0.24, DOWN = 0.3, AWAY = 0.5, TURN = Math.toRadians(10);
	/** How much of the height of the screen a totem takes that saves the player, when it is the closest: 0.8 blocks big, 1 block away. */
	public static final double TOTEM = 0.8 / (2 * UP);

	private FireView() {}

	/** A point of a picture on the screen, from 0 at the left to 1 at the right. {@code u} goes the same way through the picture. */
	public static double x(boolean right, double u, double aspect) {
		return 0.5 + (moved(right, u) + (right ? SIDE : -SIDE)) / distance(right, u) / UP / aspect / 2;
	}

	/** From 0 at the top of the screen to 1 at its bottom. {@code v} is 0 at the top of the picture. */
	public static double y(boolean right, double u, double v, double drop) {
		return 0.5 - (0.5 - v - DOWN - drop) / distance(right, u) / UP / 2;
	}

	private static double moved(boolean right, double u) {
		return (u - 0.5) * Math.cos(TURN) + (right ? 1 : -1) * AWAY * Math.sin(TURN);
	}

	private static double distance(boolean right, double u) {
		return AWAY * Math.cos(TURN) - (right ? 1 : -1) * (u - 0.5) * Math.sin(TURN);
	}
}
