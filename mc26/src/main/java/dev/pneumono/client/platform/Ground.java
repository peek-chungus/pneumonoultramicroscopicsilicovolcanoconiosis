package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.early.Buildings;
import dev.pneumono.client.early.Lakes;
import dev.pneumono.client.early.OnlyTheGame;
import dev.pneumono.core.Range;
import net.minecraft.core.Direction;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.TilingMode;
import net.minecraft.world.level.levelgen.densityfunction.generator.ConstantFunction;
import net.minecraft.world.level.levelgen.densityfunction.generator.GradientFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BinaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.BlendDensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.CacheFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.ClampFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.LerpFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.PowFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.RangeChoiceFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.UnaryFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.upscale.UpscaleFunction;

import java.util.BitSet;

/**
 * The game makes the ground with a formula that gives a number for every block, and that tells if there is rock or air. High above the
 * land there is nothing but air, though, and that is clear with a few numbers that are the same for a whole column of blocks, whatever
 * the noises in the formula are. This finds out where the sky starts, and then the game skips the rest. What it makes stays the same,
 * block for block.
 */
public final class Ground {
	/** Numbers this close to zero don't count as clear. */
	private static final double UNCLEAR = 1e-6;
	/** The game works out the noises for every eighth block at most, and mixes the numbers for those in between. */
	private static final int LAYER = 8;

	private final DensityVolume blocks;
	private final DensitySamplerSet numbers;
	private final Aquifer water;
	private final int waterUpTo;
	private final boolean oldChunksAround;
	private final Buildings buildings;
	/** The layer that this is about right now, from its lowest block to the lowest one of the next layer. */
	private int y, nextY;
	/** How far apart the corners are for which the formula is worked out, or 0 for a part that is about every block. */
	private int cornersX, cornersZ;

	private Ground(DensityVolume blocks, DensitySamplerSet numbers, SamplerContext context, Aquifer water, int waterUpTo) {
		this.blocks = blocks;
		this.numbers = numbers;
		this.water = water;
		this.waterUpTo = waterUpTo;
		Blender old = context.getField(Blender.CONTEXT_KEY);
		oldChunksAround = old != null && !old.isEmpty();
		buildings = ((Buildings.Keeper) context.getFieldOrDefault(Beardifier.CONTEXT_KEY, Beardifier.EMPTY)).pneumono$buildings();
	}

	/** The heights at which a formula may give something else than zero or a number below. */
	static BitSet aboveZero(DensityFunction formula, RandomState random, int lowest, int highest) {
		Ground ground = new Ground(null, random.samplersWithContext(SamplerContext.EMPTY_UNCACHED), SamplerContext.EMPTY_UNCACHED, null, 0);
		Range range = ground.range(formula);
		BitSet heights = new BitSet();
		for (int y = lowest; y <= highest; y++) {
			ground.y = ground.nextY = y;
			range.update();
			heights.set(y - lowest, range.maybeNaN() || !range.isNeverAbove(0));
		}
		return heights;
	}

	/** Leaves out the layers at the top that have nothing but air. */
	public static DensityVolume withoutSky(DensityVolume blocks, DensityFunction rock, DensitySamplerSet numbers, SamplerContext context, Aquifer water) {
		if (!Modules.FAST_WORLD_LOAD.on() || !OnlyTheGame.MAKES_LAND) return blocks;
		int waterUpTo;
		if (water instanceof Lakes lakes) waterUpTo = lakes.waterUpTo();
		else if (water.getClass().isAnonymousClass() && water.getClass().getEnclosingClass() == Aquifer.class) waterUpTo = Integer.MIN_VALUE;
		else return blocks;
		int height = new Ground(blocks, numbers, context, water, waterUpTo).heightWithoutSky(rock);
		return height == blocks.sizeY() ? blocks : new DensityVolume(blocks.sizeX(), height, blocks.sizeZ(), blocks.minBlockX(), blocks.minBlockY(), blocks.minBlockZ());
	}

	private int heightWithoutSky(DensityFunction rock) {
		Range all = range(rock);
		int height = blocks.sizeY();
		for (y = Math.floorDiv(blocks.maxBlockY(), LAYER) * LAYER; y > blocks.minBlockY(); y -= LAYER) {
			nextY = y + LAYER;
			if (y <= waterUpTo || water.computeSubstance(blocks.minBlockX(), y, blocks.minBlockZ(), -1) != NoiseColumn.AIR) break;
			all.update();
			if (!all.isNeverAbove(-UNCLEAR)) break;
			height = y - blocks.minBlockY();
		}
		return height;
	}

	private Range range(DensityFunction part) {
		if (cornersX != 0 && (part.domainAxes() & DensityFunction.AXIS_Y) == 0) return columns(part);
		return switch (part) {
			case DensityFunctions.HolderHolder other -> range(other.function().value());
			case CacheFunction(DensityFunction input) -> range(input);
			case ConstantFunction(float value) -> Range.of(value);
			case GradientFunction gradient when gradient.axis() == Direction.Axis.Y && gradient.tiling() == TilingMode.CLAMP_TO_EDGE -> height(gradient);
			case BinaryFunction(BinaryFunction.Type type, DensityFunction left, DensityFunction right) when type != BinaryFunction.Type.DIV -> {
				Range first = range(left), second = range(right);
				yield switch (type) {
					case ADD -> Range.sum(first, second);
					case SUB -> Range.difference(first, second);
					case MUL -> Range.product(first, second);
					case MIN -> Range.min(first, second);
					case MAX, DIV -> Range.max(first, second);
				};
			}
			case UnaryFunction(UnaryFunction.Type type, DensityFunction input) -> switch (type) {
				case ABS -> Range.absolute(range(input));
				case CUBE, HALF_NEGATIVE, QUARTER_NEGATIVE, SQUEEZE -> Range.rising(range(input), number -> new UnaryFunction(type, new ConstantFunction((float) number)).range().min());
				default -> limits(part);
			};
			case ClampFunction(DensityFunction input, float min, float max) -> Range.rising(range(input), number -> Math.clamp(number, min, max));
			case LerpFunction(DensityFunction alpha, DensityFunction first, DensityFunction second) -> Range.mix(range(alpha), range(first), range(second));
			case RangeChoiceFunction(DensityFunction number, float from, float to, DensityFunction inside, DensityFunction outside) -> Range.choice(range(number), from, to, range(inside), range(outside));
			case BlendDensityFunction(DensityFunction input) -> oldChunksAround ? Range.unknown() : range(input);
			case UpscaleFunction corners when blocks != null && cornersX == 0 && known(corners.x()) && known(corners.y()) && known(corners.z()) && LAYER % corners.y().cellSize() == 0 -> {
				cornersX = corners.x().cellSize();
				cornersZ = corners.z().cellSize();
				Range range = range(corners.input());
				cornersX = 0;
				yield range;
			}
			default -> part == DensityFunctions.beardifier() ? buildings() : limits(part);
		};
	}

	private static boolean known(UpscaleFunction.Axis axis) {
		return axis.mode() == UpscaleFunction.Mode.INTERPOLATE_LINEAR;
	}

	/** What the game itself says about a part that is not worth a closer look. */
	private static Range limits(DensityFunction part) {
		Interval limits = part.range();
		return limits.isNaI() ? Range.unknown() : Range.between(limits.min(), limits.max(), canGiveNaN(part));
	}

	/** A root or a division doesn't always give a number, and the game's limits leave that out. */
	private static boolean canGiveNaN(DensityFunction part) {
		if (part instanceof PowFunction || part instanceof BinaryFunction pair && pair.type() == BinaryFunction.Type.DIV) return true;
		if (part instanceof UnaryFunction one && (one.type() == UnaryFunction.Type.SQRT || one.type() == UnaryFunction.Type.LOG || one.type() == UnaryFunction.Type.RECIPROCAL)) return true;
		boolean[] found = {false};
		part.rewriteChildren(child -> {
			found[0] |= canGiveNaN(child);
			return child;
		});
		return found[0];
	}

	/** Rises or falls with the height, and nothing else. */
	private Range height(GradientFunction gradient) {
		DensitySampler.Bound values = numbers.get(gradient);
		return new Range() {
			@Override
			public void update() {
				float bottom = values.sampleValue(0, y, 0), top = values.sampleValue(0, nextY, 0);
				set(Math.min(bottom, top), Math.max(bottom, top));
			}
		};
	}

	/** The same at every height, so it can be worked out for all corners. The game remembers these numbers, and needs them again right after this. */
	private Range columns(DensityFunction part) {
		int x = Math.floorDiv(blocks.minBlockX(), cornersX) * cornersX, z = Math.floorDiv(blocks.minBlockZ(), cornersZ) * cornersZ;
		DensityVolume corners = new DensityVolume(Math.ceilDiv(blocks.maxBlockX() - x, cornersX) + 1, 1, Math.ceilDiv(blocks.maxBlockZ() - z, cornersZ) + 1, x, 0, z, cornersX, LAYER, cornersZ);
		double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
		try (ScopedDensityBuffer values = numbers.get(part).sampleVolume(corners)) {
			for (int i = 0; i < values.size(); i++) {
				low = Math.min(low, values.get(i));
				high = Math.max(high, values.get(i));
			}
		}
		return Range.between(low, high);
	}

	/** Around buildings the game adds and takes away ground. */
	private Range buildings() {
		return new Range() {
			@Override
			public void update() {
				boolean near = buildings.reach(blocks.minBlockX(), y, blocks.minBlockZ(), blocks.maxBlockX(), nextY - 1, blocks.maxBlockZ());
				set(near ? Double.NEGATIVE_INFINITY : 0, near ? Double.POSITIVE_INFINITY : 0);
			}
		};
	}
}
