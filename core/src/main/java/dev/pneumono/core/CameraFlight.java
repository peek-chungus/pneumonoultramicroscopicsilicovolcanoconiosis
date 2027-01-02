package dev.pneumono.core;

/** How fast a camera without a body flies, worked out once per game tick. As in creative mode, forward stays level however steep the view is. */
public final class CameraFlight {
	/** How much of the way to the wanted speed it gets in a tick. All of it at once would jerk. */
	private static final double CATCH_UP = 0.5;
	private static final double STILL = 1e-3;

	/** Blocks per tick. */
	public double x, y, z;

	/** The three directions are 1, 0 or -1. The yaw is the game's: 0 looks along z, and x is to the left then. */
	public void steer(int forward, int left, int up, float yaw, double speed) {
		double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
		// Not faster while going forward and sideways at once.
		double level = forward != 0 && left != 0 ? speed / Math.sqrt(2) : speed;
		x = towards(x, level * (left * cos - forward * sin));
		y = towards(y, speed * up);
		z = towards(z, level * (forward * cos + left * sin));
	}

	private static double towards(double now, double wanted) {
		double next = now + CATCH_UP * (wanted - now);
		return wanted == 0 && Math.abs(next) < STILL ? 0 : next;
	}

	public void stop() {
		x = y = z = 0;
	}
}
