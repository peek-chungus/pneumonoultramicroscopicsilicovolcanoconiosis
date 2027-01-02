package dev.pneumono.client.platform;

import dev.pneumono.client.mixin.BlendDensityAccess;
import dev.pneumono.client.mixin.BlendedNoiseAccess;
import dev.pneumono.client.mixin.ImprovedNoiseAccess;
import dev.pneumono.client.mixin.NoiseAccess;
import dev.pneumono.client.mixin.NormalNoiseAccess;
import dev.pneumono.client.mixin.PerlinNoiseAccess;
import dev.pneumono.client.mixin.RangeChoiceAccess;
import dev.pneumono.client.mixin.ShiftedNoiseAccess;
import dev.pneumono.client.mixin.StretchedNoiseAccess;
import dev.pneumono.core.ColumnFormula;
import dev.pneumono.core.ColumnFormula.Change;
import dev.pneumono.core.Noise;
import dev.pneumono.core.Places;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntToDoubleFunction;
import java.util.stream.IntStream;

/**
 * The game works out the numbers for the corners of its boxes one by one, and each goes through the whole formula. Here, all corners above each other are done together. The random numbers in the formula take most
 * of the time, and those share a lot of work then.
 */
public final class GroundColumns {
	private static final DensityFunction NUMBER = DensityFunctions.yClampedGradient(0, 1, 0, 1);
	private static final Object CORNERS = DensityFunctions.interpolated(NUMBER).codec(), BOX = DensityFunctions.cacheAllInCell(NUMBER).codec(), FIXED = DensityFunctions.zero().codec(), HEIGHT = NUMBER.codec(), COLUMN = DensityFunctions.flatCache(NUMBER).codec(), SAME_COLUMN = DensityFunctions.cache2d(NUMBER).codec(),
			ONCE = DensityFunctions.cacheOnce(NUMBER).codec(), SUM = DensityFunctions.add(NUMBER, NUMBER).codec(), PRODUCT = DensityFunctions.mul(NUMBER, NUMBER).codec(),
			LOWER = DensityFunctions.min(NUMBER, NUMBER).codec(), HIGHER = DensityFunctions.max(NUMBER, NUMBER).codec();
	/** The same at every height, and not worth more than asking the game. */
	private static final List<Object> SAME_AT_EVERY_HEIGHT = List.of(DensityFunctions.endIslands(0).codec(), DensityFunctions.shiftA(null).codec(), DensityFunctions.shiftB(null).codec(),
			DensityFunctions.blendAlpha().codec(), DensityFunctions.blendOffset().codec());
	private static final Map<Object, Change> CHANGES = Map.of(NUMBER.abs().codec(), Change.ABSOLUTE, NUMBER.square().codec(), Change.SQUARE, NUMBER.cube().codec(), Change.CUBE,
			NUMBER.halfNegative().codec(), Change.HALF_BELOW_ZERO, NUMBER.quarterNegative().codec(), Change.QUARTER_BELOW_ZERO, NUMBER.invert().codec(), Change.ONE_OVER, NUMBER.squeeze().codec(), Change.SQUEEZE,
			NUMBER.clamp(0, 1).codec(), Change.LIMIT);

	/** Null if only the game can do it. */
	private final @Nullable ColumnFormula[] formulas;
	private final Places[] places;
	private final int[] heights;
	private final int shared;
	/** Where there is rock, for all blocks of a box together. Null if only the game can do it. */
	private final @Nullable ColumnFormula box;
	private final int boxShared;
	private final int[] corners;
	/** The numbers for corners that say where ore veins are. */
	private final List<Integer> oreCorners;

	/** How much a long cave is stretched. */
	public interface Stretch {
		double pneumono$stretch(double number);
	}

	/** This part, or something in it, can't be done here. */
	private static final class Unknown extends RuntimeException {
		Unknown(DensityFunction part) {
			super(part.getClass().getName(), null, false, false);
		}
	}

	/**
	 * @param corners the numbers of the parts that this is about
	 * @param bottom the layer of boxes to start with
	 * @param height how high a box is
	 */
	GroundColumns(GroundRecipe recipe, int[] corners, int bottom, int height, int layers) {
		this.corners = corners;
		heights = new int[layers + 1];
		places = new Places[heights.length + 1];
		for (int i = 0; i < heights.length; i++) heights[i] = (bottom + i) * height;
		for (int i = 0; i < places.length; i++) places[i] = Places.all(i);
		Reader reader = new Reader(recipe, heights, false), boxReader = new Reader(recipe, heights, true);
		formulas = new ColumnFormula[corners.length];
		for (int part : corners) reader.count(inside(recipe, part));
		for (int n = 0; n < corners.length; n++) formulas[n] = reader.tryToRead(inside(recipe, corners[n]));
		shared = reader.shared;
		NoiseRouter formula = recipe.formula();
		boxReader.count(formula.finalDensity());
		boolean walls = recipe.partsForBlocks(formula.barrierNoise()).stream().map(recipe::kind).noneMatch(kind -> kind == CORNERS || kind == ONCE || kind == BOX);
		box = walls ? boxReader.tryToRead(formula.finalDensity()) : null;
		boxShared = boxReader.shared;
		Set<Integer> ore = recipe.partsForBlocks(formula.veinToggle(), formula.veinRidged(), formula.veinGap());
		oreCorners = IntStream.range(0, corners.length).filter(n -> ore.contains(corners[n])).boxed().toList();
	}

	private static DensityFunction inside(GroundRecipe recipe, int part) {
		return ((DensityFunctions.MarkerOrMarked) recipe.part(part)).wrapped();
	}

	/** Room for the numbers of one chunk. */
	public ColumnFormula.Column column(DensityFunction[] parts) {
		return new ColumnFormula.Column(heights.length, shared, (column, part, which, numbers) -> {
			for (int s = 0; s < which.spans(); s++) for (int i = which.from(s); i < which.to(s); i++) numbers[i] = parts[part].compute(new DensityFunction.SinglePointContext(column.x(), heights[i], column.z()));
		});
	}

	/** @return false if the game has to do it */
	public boolean fill(int number, ColumnFormula.Column column, double[] numbers) {
		if (formulas[number] == null) return false;
		formulas[number].fill(column, places[numbers.length], numbers);
		return true;
	}

	public @Nullable ColumnFormula box() {
		return box;
	}

	/** Room for the numbers of a box. */
	ColumnFormula.Column box(int size, ColumnFormula.Outside corners) {
		return new ColumnFormula.Column(size, boxShared, corners);
	}

	List<Integer> oreCorners() {
		return oreCorners;
	}

	/** Which of the numbers for corners this part is, or -1. */
	int corner(int part) {
		return Math.max(Arrays.binarySearch(corners, part), -1);
	}

	/** Turns the game's formula into ours. */
	private static final class Reader {
		private final GroundRecipe recipe;
		private final int[] heights;
		/** How often each part comes up. */
		private final int[] uses;
		private final ColumnFormula[] done;
		/** For the blocks of a box, after the corners were worked out. */
		private final boolean box;
		private int shared;

		Reader(GroundRecipe recipe, int[] heights, boolean box) {
			this.recipe = recipe;
			this.heights = heights;
			this.box = box;
			uses = new int[recipe.size()];
			done = new ColumnFormula[recipe.size()];
		}

		void count(DensityFunction part) {
			if (part instanceof GroundRecipe.Slot slot) use(slot);
			else GroundRecipe.inside(part, this::use);
		}

		private void use(GroundRecipe.Slot slot) {
			if (uses[slot.number()]++ == 0) count(recipe.part(slot.number()));
		}

		@Nullable ColumnFormula tryToRead(DensityFunction part) {
			try {
				return read(part);
			} catch (Unknown e) {
				return null;
			}
		}

		private ColumnFormula read(DensityFunction part) {
			if (!(part instanceof GroundRecipe.Slot slot)) return read(part, -1);
			int number = slot.number();
			if (done[number] == null) {
				ColumnFormula formula = read(recipe.part(number), number);
				done[number] = uses[number] > 1 && !formula.isCheap() ? ColumnFormula.shared(shared++, formula) : formula;
			}
			return done[number];
		}

		private ColumnFormula read(DensityFunction part, int number) {
			Object kind = part.codec();
			if (kind == FIXED) return ColumnFormula.fixed(part.minValue());
			if (kind == HEIGHT && !box) return ColumnFormula.table(Arrays.stream(heights).mapToDouble(y -> part.compute(new DensityFunction.SinglePointContext(0, y, 0))).toArray());
			if (part instanceof Ground.OneNumber one) {
				ColumnFormula input = read(one.pneumono$number());
				// Adding or multiplying with a fixed number
				if (part instanceof Ground.TwoNumbers fixed) return ColumnFormula.change(kind == SUM ? Change.ADD : Change.MULTIPLY, fixed.pneumono$first().minValue(), 0, input);
				if (CHANGES.containsKey(kind)) return ColumnFormula.change(CHANGES.get(kind), part.minValue(), part.maxValue(), input);
			}
			if (part instanceof Ground.TwoNumbers two) {
				ColumnFormula first = read(two.pneumono$first()), second = read(two.pneumono$second());
				if (kind == SUM) return ColumnFormula.sum(first, second);
				if (kind == PRODUCT) return ColumnFormula.product(first, second);
				if (kind == LOWER) return ColumnFormula.lower(first, second, two.pneumono$second().minValue());
				if (kind == HIGHER) return ColumnFormula.higher(first, second, two.pneumono$second().maxValue());
			}
			if (part instanceof RangeChoiceAccess choice) {
				return ColumnFormula.choice(read(choice.pneumono$number()), choice.pneumono$from(), choice.pneumono$to(), read(choice.pneumono$inside()), read(choice.pneumono$outside()));
			}
			// There are no old chunks around, so this changes nothing
			if (part instanceof BlendDensityAccess same) return read(same.pneumono$number());
			if (box) {
				int[] inside = {0};
				GroundRecipe.inside(part, slot -> inside[0]++);
				if (kind == CORNERS || kind == COLUMN || inside[0] == 0) return ColumnFormula.outside(number, false);
				throw new Unknown(part);
			}
			if (part instanceof NoiseAccess noise) return noise(noise.pneumono$noise(), noise.pneumono$size(), null, null, y -> y * noise.pneumono$height());
			if (part instanceof ShiftedNoiseAccess noise && recipe.look(noise.pneumono$shiftY()).codec() == FIXED) {
				ColumnFormula shiftX = read(noise.pneumono$shiftX()), shiftZ = read(noise.pneumono$shiftZ());
				double up = noise.pneumono$shiftY().minValue();
				if (shiftX.flat && shiftZ.flat) return noise(noise.pneumono$noise(), noise.pneumono$size(), shiftX, shiftZ, y -> y * noise.pneumono$height() + up);
			}
			if (part instanceof StretchedNoiseAccess noise) return stretched(part, noise);
			if (part instanceof BlendedNoise noise) return land((BlendedNoiseAccess) noise);
			if (kind == ONCE) return read(((DensityFunctions.MarkerOrMarked) part).wrapped());
			if (kind == SAME_COLUMN) {
				ColumnFormula inside = read(((DensityFunctions.MarkerOrMarked) part).wrapped());
				if (inside.flat) return inside;
			}
			if (kind == COLUMN || SAME_AT_EVERY_HEIGHT.contains(kind)) return ColumnFormula.outside(number, true);
			if (part instanceof DensityFunctions.Spline) {
				boolean[] flat = {true};
				GroundRecipe.inside(part, slot -> flat[0] &= read(slot).flat);
				return ColumnFormula.outside(number, flat[0]);
			}
			throw new Unknown(part);
		}

		private ColumnFormula noise(DensityFunction.NoiseHolder holder, double size, @Nullable ColumnFormula shiftX, @Nullable ColumnFormula shiftZ, IntToDoubleFunction height) {
			if (holder.noise() == null) return ColumnFormula.fixed(0);
			NormalNoiseAccess noise = (NormalNoiseAccess) holder.noise();
			return ColumnFormula.noise(layers(noise.pneumono$first()), layers(noise.pneumono$second()), noise.pneumono$height(), size, shiftX, shiftZ, Arrays.stream(heights).mapToDouble(height).toArray());
		}

		private ColumnFormula stretched(DensityFunction part, StretchedNoiseAccess access) {
			if (access.pneumono$noise().noise() == null) return ColumnFormula.fixed(0);
			NormalNoiseAccess noise = (NormalNoiseAccess) access.pneumono$noise().noise();
			return ColumnFormula.stretchedNoise(layers(noise.pneumono$first()), layers(noise.pneumono$second()), noise.pneumono$height(), read(access.pneumono$number()), stretch(part)::pneumono$stretch, heights);
		}

		/** The type of this field is closed, also for our mixins. */
		private static Stretch stretch(DensityFunction part) {
			try {
				for (var field : part.getClass().getDeclaredFields()) {
					if (!field.getType().isEnum()) continue;
					field.setAccessible(true);
					return (Stretch) field.get(part);
				}
			} catch (ReflectiveOperationException e) {
				// Then only the game knows it
			}
			throw new Unknown(part);
		}

		private static Noise.Layer[] layers(PerlinNoise noise) {
			PerlinNoiseAccess access = (PerlinNoiseAccess) noise;
			List<Noise.Layer> layers = new ArrayList<>();
			double cubes = access.pneumono$cubes(), weight = access.pneumono$weight();
			for (int i = 0; i < access.pneumono$layers().length; i++, cubes *= 2, weight /= 2) {
				ImprovedNoise layer = access.pneumono$layers()[i];
				if (layer != null) layers.add(layer(layer, cubes, access.pneumono$heights().getDouble(i), weight));
			}
			return layers.toArray(Noise.Layer[]::new);
		}

		private static Noise.Layer layer(ImprovedNoise layer, double cubes, double height, double weight) {
			return new Noise.Layer(((ImprovedNoiseAccess) (Object) layer).pneumono$order(), layer.xo, layer.yo, layer.zo, cubes, height, weight);
		}

		private ColumnFormula land(BlendedNoiseAccess noise) {
			double height = noise.pneumono$height(), step = height * noise.pneumono$cliffs();
			double[] places = Arrays.stream(heights).mapToDouble(y -> y * height).toArray(), choicePlaces = Arrays.stream(places).map(y -> y / noise.pneumono$choiceHeight()).toArray();
			return ColumnFormula.land(new Noise(octaves(noise.pneumono$low(), 16), places, step), new Noise(octaves(noise.pneumono$high(), 16), places, step),
					new Noise(octaves(noise.pneumono$choice(), 8), choicePlaces, step / noise.pneumono$choiceHeight()), noise.pneumono$size(), noise.pneumono$choiceSize());
		}

		/** This noise starts with the smallest cubes and gives more and more weight to the bigger ones. */
		private static Noise.Layer[] octaves(PerlinNoise noise, int count) {
			List<Noise.Layer> layers = new ArrayList<>();
			double cubes = 1;
			for (int i = 0; i < count; i++, cubes /= 2) {
				ImprovedNoise layer = noise.getOctaveNoise(i);
				if (layer != null) layers.add(layer(layer, cubes, 1, 1 / cubes));
			}
			return layers.toArray(Noise.Layer[]::new);
		}
	}
}
