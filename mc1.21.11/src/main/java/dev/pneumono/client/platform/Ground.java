package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.Buildings;
import dev.pneumono.client.early.Lakes;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.client.mixin.BlendDensityAccess;
import dev.pneumono.client.mixin.NoiseAccess;
import dev.pneumono.client.mixin.RangeChoiceAccess;
import dev.pneumono.client.mixin.ShiftedNoiseAccess;
import dev.pneumono.core.Range;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The game makes the ground in boxes of 4x8x4 blocks. A formula gives a number for every corner, which takes a lot of noises. For each
 * of the 128 blocks in a box the game mixes the numbers of the corners, and that tells if there is rock or air. But often the result is
 * clear before all that work:
 *
 * <p>High above the land there is nothing but air. The formula says so with the few numbers that are the same for a whole column of
 * blocks, whatever the noises are.
 *
 * <p>Deep in the rock and close to the ground, the corners of a box can already tell that it is all rock or all air, however they are
 * mixed.
 *
 * <p>Both are found here, and then the game skips the rest. What it makes stays the same, block for block.
 */
public final class Ground {
	/** Numbers this close to zero don't count as clear. That is far more than what gets lost when the game rounds. */
	private static final double UNCLEAR = 1e-9;
	/** Below this, the game never puts one of its big ore veins into the rock. */
	private static final double VEIN = 0.4F;
	/** The noise that gives the land its shape is a mix of sums of two numbers, and none of those is higher than one, except for a bit of rounding. */
	private static final double LAND_NOISE = 2.001;
	private static final Class<?> END_ISLANDS = DensityFunctions.endIslands(0).getClass();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private final Aquifer water;
	private final int waterUpTo;
	private final boolean oldChunksAround;
	private final Range rock;
	private final @Nullable Range veins;
	private final Answer answer = new Answer();
	/** Where the blocks are that this is about right now. */
	private int x, y, z, width, height;
	/** The formula that is looked at gives numbers for corners, and the numbers themselves are not known yet. */
	private boolean corners;

	/** The game keeps what its formula is made of to itself. These are the parts with one and with two numbers. */
	public interface OneNumber {
		DensityFunction pneumono$number();

		double pneumono$change(double number);
	}

	public interface TwoNumbers {
		DensityFunction pneumono$first();

		DensityFunction pneumono$second();
	}

	/** One of the numbers that the game works out for the eight corners. */
	public interface Corners {
		double pneumono$lowest();

		double pneumono$highest();

		/** With fewer layers than before. */
		void pneumono$makeRoom(int layers, int boxes);

		/** Goes to another box. */
		void pneumono$select(int layer, int z);

		/** Works out the number for one place in the box. */
		void pneumono$mix(double x, double y, double z);

		/** The same for all blocks of the box, starting with the highest ones. */
		void pneumono$mixBlocks(double[] numbers, int width, int height);

		/** What the formula for the ground gets, which the game mixes in another order. The last digits are different. */
		void pneumono$mixBox(double[] numbers, int width, int height);

		/** The numbers for all corners above each other, on the left or on the right side of the boxes. */
		double[] pneumono$column(boolean left, int z);
	}

	public interface Layers {
		int pneumono$layers();
	}

	/** What is known about a box before any of its blocks. */
	public enum Inside {
		ROCK, ROCK_AND_ORE, AIR,
		/** No rock, but maybe walls between different water levels. */
		GAP,
		MIXED
	}

	/** The box that the game works out numbers for right now. */
	public interface Box {
		void pneumono$add(Buildings buildings, double[] numbers);
	}

	private enum Kind {
		SUM(DensityFunctions.add(Sample.NUMBER, Sample.NUMBER)), PRODUCT(DensityFunctions.mul(Sample.NUMBER, Sample.NUMBER)),
		MIN(DensityFunctions.min(Sample.NUMBER, Sample.NUMBER)), MAX(DensityFunctions.max(Sample.NUMBER, Sample.NUMBER)),
		ABSOLUTE(Sample.NUMBER.abs()),
		RISING(Sample.NUMBER.cube(), Sample.NUMBER.halfNegative(), Sample.NUMBER.quarterNegative(), Sample.NUMBER.squeeze(), Sample.NUMBER.clamp(0, 1)),
		HEIGHT(Sample.NUMBER), COLUMN(DensityFunctions.flatCache(Sample.NUMBER)),
		REMEMBERED(DensityFunctions.cache2d(Sample.NUMBER), DensityFunctions.cacheOnce(Sample.NUMBER)),
		CORNERS(DensityFunctions.interpolated(Sample.NUMBER)), OLD_CHUNKS(DensityFunctions.blendDensity(Sample.NUMBER)),
		LAND(BlendedNoise.createUnseeded(1, 1, 1, 1, 1)), OTHER;

		private static final Map<Object, Kind> KINDS = new IdentityHashMap<>();
		private final DensityFunction[] samples;

		static {
			for (Kind kind : values()) for (DensityFunction sample : kind.samples) KINDS.put(sample.codec(), kind);
		}

		private interface Sample {
			DensityFunction NUMBER = DensityFunctions.yClampedGradient(0, 1, 0, 1);
		}

		Kind(DensityFunction... samples) {
			this.samples = samples;
		}

		static Kind of(DensityFunction part) {
			return KINDS.getOrDefault(part.codec(), OTHER);
		}
	}

	/** The same for all blocks of a box. */
	private final class Answer implements NoiseChunk.BlockStateFiller {
		boolean rock;

		@Override
		public @Nullable BlockState calculate(DensityFunction.FunctionContext block) {
			return water.computeSubstance(block, rock ? 1 : -1);
		}
	}

	private Ground(DensityFunction rock, @Nullable DensityFunction veins, Aquifer water, int waterUpTo, boolean oldChunksAround) {
		this.water = water;
		this.waterUpTo = waterUpTo;
		this.oldChunksAround = oldChunksAround;
		this.rock = range(rock);
		this.veins = veins == null ? null : range(veins);
	}

	/** Nothing if this kind of world is not known well enough. */
	public static @Nullable Ground of(DensityFunction rock, @Nullable DensityFunction veins, Aquifer water, boolean oldChunksAround) {
		if (!Modules.FAST_WORLD_LOAD.on() || !OnlyTheGame.MAKES_LAND) return null;
		if (water instanceof Lakes lakes) return new Ground(rock, veins, water, lakes.waterUpTo(), oldChunksAround);
		return water.getClass().isAnonymousClass() && water.getClass().getEnclosingClass() == Aquifer.class ? new Ground(rock, veins, water, Integer.MIN_VALUE, oldChunksAround) : null;
	}

	/** Counts the layers of boxes from the ground up to where the sky starts. Above that there is nothing but air. */
	public int layersWithoutSky(DensityFunction rock, int x, int z, int width, int lowest, int height, int layers) {
		this.x = x;
		this.z = z;
		this.width = width;
		this.height = height;
		corners = false;
		knowCorners = false;
		Range all = range(rock);
		knowCorners = true;
		for (int layer = layers - 1; layer > 0; layer--) {
			y = (lowest + layer) * height;
			if (y <= waterUpTo || water.computeSubstance(new DensityFunction.SinglePointContext(x, y, z), -1) != AIR) return layer + 1;
			all.update();
			if (!all.isNeverAbove(-UNCLEAR)) return layer + 1;
		}
		return 1;
	}

	/** What is in the box that starts here. */
	public Inside inside(int x, int y, int z, int width, int height) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.width = width;
		this.height = height;
		rock.update();
		if (rock.isAbove(UNCLEAR)) return mayHaveOre() ? Inside.ROCK_AND_ORE : Inside.ROCK;
		if (!rock.isNeverAbove(-UNCLEAR)) return Inside.MIXED;
		// Farther down, whether there is water or air in a cave depends on the exact number.
		return y > waterUpTo ? Inside.AIR : Inside.GAP;
	}

	/** Whether there may be big ore veins in the box from the last question. */
	public boolean mayHaveOre() {
		if (veins == null) return false;
		veins.update();
		return !veins.isAbove(UNCLEAR - VEIN) || !veins.isNeverAbove(VEIN - UNCLEAR);
	}

	/** The answer for all blocks of a box, or nothing if every block has to be asked. */
	public NoiseChunk.@Nullable BlockStateFiller look(int x, int y, int z, int width, int height) {
		return switch (inside(x, y, z, width, height)) {
			case ROCK -> {
				answer.rock = true;
				yield answer;
			}
			case AIR -> air();
			default -> null;
		};
	}

	public NoiseChunk.BlockStateFiller air() {
		answer.rock = false;
		return answer;
	}

	private boolean knowCorners = true;

	private Range range(DensityFunction part) {
		Kind kind = Kind.of(part);
		return switch (kind) {
			case SUM, PRODUCT, MIN, MAX -> {
				Range first = range(((TwoNumbers) part).pneumono$first()), second = range(((TwoNumbers) part).pneumono$second());
				yield kind == Kind.SUM ? Range.sum(first, second) : kind == Kind.PRODUCT ? Range.product(first, second) : kind == Kind.MIN ? Range.min(first, second) : Range.max(first, second);
			}
			case ABSOLUTE -> Range.absolute(range(((OneNumber) part).pneumono$number()));
			case RISING -> Range.rising(range(((OneNumber) part).pneumono$number()), ((OneNumber) part)::pneumono$change);
			case HEIGHT -> height(part);
			case COLUMN -> corners ? columns(part) : limits(part);
			case REMEMBERED -> range(((DensityFunctions.MarkerOrMarked) part).wrapped());
			case CORNERS -> {
				if (knowCorners) yield mixed((Corners) part);
				corners = true;
				Range range = range(((DensityFunctions.MarkerOrMarked) part).wrapped());
				corners = false;
				yield range;
			}
			case OLD_CHUNKS -> oldChunksAround ? Range.unknown() : range(((BlendDensityAccess) part).pneumono$number());
			case LAND -> Range.between(-LAND_NOISE, LAND_NOISE);
			case OTHER -> {
				if (part instanceof RangeChoiceAccess choice) yield Range.choice(range(choice.pneumono$number()), choice.pneumono$from(), choice.pneumono$to(), range(choice.pneumono$inside()), range(choice.pneumono$outside()));
				if (part instanceof Buildings.Keeper keeper) yield buildings(keeper.pneumono$buildings());
				yield corners && part instanceof NoiseAccess noise && noise.pneumono$height() == 0 ? columns(part) : limits(part);
			}
		};
	}

	static boolean isSameAtEveryHeight(DensityFunction part) {
		return part.minValue() == part.maxValue() || Kind.of(part) == Kind.COLUMN || part instanceof NoiseAccess noise && noise.pneumono$height() == 0
				|| part instanceof ShiftedNoiseAccess noise && noise.pneumono$height() == 0
				&& isSameAtEveryHeight(noise.pneumono$shiftX()) && isSameAtEveryHeight(noise.pneumono$shiftY()) && isSameAtEveryHeight(noise.pneumono$shiftZ());
	}

	/** What the game itself says about a part that is not worth a closer look. It leaves out what can give NaN, such as the islands far out in the End. */
	private static Range limits(DensityFunction part) {
		boolean[] maybeNaN = {false};
		part.mapAll(one -> {
			maybeNaN[0] |= one.getClass() == END_ISLANDS || Double.isInfinite(one.minValue()) || Double.isInfinite(one.maxValue());
			return one;
		});
		return Range.between(part.minValue(), part.maxValue(), maybeNaN[0]);
	}

	/** The mix of the numbers for the corners. */
	private static Range mixed(Corners corners) {
		return new Range() {
			@Override
			public void update() {
				set(corners.pneumono$lowest(), corners.pneumono$highest());
			}
		};
	}

	/** Rises or falls with the height, and nothing else. */
	private Range height(DensityFunction part) {
		return new Range() {
			@Override
			public void update() {
				double bottom = part.compute(new DensityFunction.SinglePointContext(0, y, 0)), top = part.compute(new DensityFunction.SinglePointContext(0, y + height, 0));
				double low = Math.min(bottom, top), high = Math.max(bottom, top);
				// If all of it happens in this box, it may start and end at the same height. There the game divides zero by zero.
				set(low, high, low == part.minValue() && high == part.maxValue());
			}
		};
	}

	/** The same at every height, so it can be worked out for all corners. */
	private Range columns(DensityFunction part) {
		double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
		for (int i = 0; i <= width; i += 4) {
			for (int j = 0; j <= width; j += 4) {
				double value = part.compute(new DensityFunction.SinglePointContext(x + i, 0, z + j));
				low = Math.min(low, value);
				high = Math.max(high, value);
			}
		}
		return Range.between(low, high);
	}

	/** Around buildings the game adds and takes away ground. */
	private Range buildings(Buildings buildings) {
		return new Range() {
			@Override
			public void update() {
				boolean near = buildings.reach(x, y, z, x + width - 1, y + height - 1, z + width - 1);
				set(near ? Double.NEGATIVE_INFINITY : 0, near ? Double.POSITIVE_INFINITY : 0);
			}
		};
	}
}
