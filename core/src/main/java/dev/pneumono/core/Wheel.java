package dev.pneumono.core;

/**
 * The mouse wheel for lists that move row by row. Touchpads and some wheels send many small steps instead of whole ones, and a finger
 * that clicks sends a few more, also backwards. So small steps only move the list once they add up to a whole one.
 */
public final class Wheel {
	private double turned;

	/** @param amount one for each step of a normal wheel, less than zero in the other direction
	 *  @return how many rows to move, in the same direction */
	public int turn(double amount) {
		if (amount * turned < 0) turned = 0;
		turned += amount;
		// Ten times a tenth is a little less than one.
		int rows = (int) (turned + Math.copySign(1e-6, turned));
		turned -= rows;
		return rows;
	}

	/** Forgets the small steps so far. */
	public void stop() {
		turned = 0;
	}
}
