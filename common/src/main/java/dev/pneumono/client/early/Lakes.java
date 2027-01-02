package dev.pneumono.client.early;

import dev.pneumono.client.mixin.NoiseBasedAquiferAccess;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import org.jspecify.annotations.Nullable;

/**
 * Knows what is in the gaps in the ground: air, water or lava. The game divides the ground into boxes of 16x12x16 blocks for that, and each has a point somewhere in it with a water level of its own.
 * A block gets the level of the closest point. Where two levels meet, there is a wall of rock, so that the water doesn't run out.
 *
 * <p>The game compares twelve points for every single block. They are the same ones for all blocks of a box, though, and mostly they have one answer for all of them: high enough above
 * all twelve levels there is nothing but air, and where the twelve levels are the same there are no walls. Only the other blocks take the long way.
 */
public abstract class Lakes implements Aquifer {
	/** This far above the higher one of two levels, the game doesn't build a wall between them anymore. */
	private static final int NO_WALL = 5;
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	/**
	 * @param level what all twelve points have, or null if they are not the same
	 * @param airFrom the height from which on there is nothing but air
	 */
	private record Box(@Nullable FluidStatus level, int airFrom) {}

	private final NoiseBasedAquiferAccess game;
	private final FluidPicker sea;
	private final int waterUpTo, firstX, firstY, firstZ, countX, countZ;
	private final Box[] boxes;

	protected Lakes(NoiseBasedAquiferAccess game) {
		this.game = game;
		sea = game.pneumono$sea();
		waterUpTo = game.pneumono$waterUpTo();
		firstX = game.pneumono$firstX();
		firstY = game.pneumono$firstY();
		firstZ = game.pneumono$firstZ();
		countX = game.pneumono$countX();
		countZ = game.pneumono$countZ();
		boxes = new Box[game.pneumono$points().length];
	}

	/** Above this height there is nothing but air, or the sea. */
	public final int waterUpTo() {
		return waterUpTo;
	}

	/** Goes the long way for a gap. */
	protected abstract @Nullable BlockState ask(int x, int y, int z);

	/** What is in a gap, or null if the game has to look closer. */
	protected final @Nullable BlockState look(int x, int y, int z) {
		BlockState atSea = sea.computeFluid(x, y, z).at(y);
		if (y > waterUpTo) return atSea;
		if (atSea.is(Blocks.LAVA)) return Blocks.LAVA.defaultBlockState();
		int n = ((Math.floorDiv(y + 1, 12) - firstY) * countZ + (z - 5 >> 4) - firstZ) * countX + (x - 5 >> 4) - firstX;
		Box box = boxes[n];
		if (box == null) {
			// Now the game picks the twelve points
			ask(x, y, z);
			box = boxes[n] = box(n);
		}
		if (y >= box.airFrom) return AIR;
		if (box.level == null) return null;
		BlockState fluid = box.level.at(y);
		// Water right on top of the lava at the bottom of the world sometimes has to flow
		return fluid.is(Blocks.WATER) && sea.computeFluid(x, y - 1, z).at(y - 1).is(Blocks.LAVA) ? null : fluid;
	}

	private Box box(int n) {
		FluidStatus first = null;
		boolean same = true;
		int highest = Integer.MIN_VALUE;
		for (int y = -1; y <= 1; y++) {
			for (int z = 0; z <= 1; z++) {
				for (int x = 0; x <= 1; x++) {
					FluidStatus level = game.pneumono$level(n + (y * countZ + z) * countX + x);
					if (first == null) first = level;
					same &= level.equals(first);
					highest = Math.max(highest, level.fluidLevel());
				}
			}
		}
		return new Box(same ? first : null, highest + NO_WALL);
	}
}
