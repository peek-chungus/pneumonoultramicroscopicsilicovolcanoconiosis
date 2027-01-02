package dev.pneumono.client.platform;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.early.OnlyTheGame;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * The formula for the ground has hundreds of parts, and some of them remember numbers of one chunk. So the game puts the whole formula together again for every chunk. To work out a part only once when it
 * comes up in several places, it also compares each part with all others, down to the last number in them.
 *
 * <p>The result is always the same parts in the same order, though. This finds them once for a world. For a chunk it then only makes those that remember something, and those that such a part is in.
 */
public final class GroundRecipe {
	private static final Object CORNERS = DensityFunctions.interpolated(DensityFunctions.zero()).codec(), COLUMN = DensityFunctions.flatCache(DensityFunctions.zero()).codec();

	private final NoiseRouter formula;
	/** One after the other, so that each part comes after those that are in it. */
	private final DensityFunction[] steps;
	/** The parts that are the same in every chunk. Null for the others. */
	private final @Nullable DensityFunction[] ready;
	/** The parts that the game only works out for the corners of its boxes. */
	private final int[] corners;
	private final Map<Shape, GroundColumns> columns = new ConcurrentHashMap<>();
	private volatile boolean failed;
	private static volatile boolean told;

	/** Which layers of boxes there are. */
	private record Shape(int bottom, int height, int layers) {}

	/** The formula for one chunk, and all parts of it. */
	public record Made(NoiseRouter formula, DensityFunction[] parts) {}

	/** Where the recipe of a dimension is kept. */
	public interface Keeper {
		GroundRecipe pneumono$recipe();
	}

	/** The chunk that the parts are for. */
	public interface Chunk {
		/** Makes the chunk's own version of a part that remembers something. */
		DensityFunction pneumono$own(DensityFunction part);
	}

	/** Stands for a part that was made before. */
	record Slot(int number, boolean own, double minValue, double maxValue) implements DensityFunction {
		@Override
		public DensityFunction mapAll(Visitor visitor) {
			return visitor instanceof Slots slots ? slots.get(this) : visitor.apply(this);
		}

		@Override
		public double compute(FunctionContext place) {
			Place known = (Place) place;
			return known.made[number].compute(known.at);
		}

		@Override
		public void fillArray(double[] numbers, ContextProvider places) {
			places.fillAllDirectly(numbers, this);
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			throw new UnsupportedOperationException();
		}
	}

	private interface Slots extends DensityFunction.Visitor {
		DensityFunction get(Slot slot);
	}

	private record Place(DensityFunction.FunctionContext at, DensityFunction[] made) implements DensityFunction.FunctionContext {
		@Override
		public int blockX() {
			return at.blockX();
		}

		@Override
		public int blockY() {
			return at.blockY();
		}

		@Override
		public int blockZ() {
			return at.blockZ();
		}

		@Override
		public Blender getBlender() {
			return at.getBlender();
		}
	}

	/** The curves for the big shape of the land have hundreds of points. All that changes from chunk to chunk is where their numbers come from. */
	private record Curve(DensityFunctions.Spline curve, DensityFunction[] made) implements DensityFunction {
		@Override
		public double compute(FunctionContext place) {
			return curve.spline().apply(new DensityFunctions.Spline.Point(new Place(place, made)));
		}

		@Override
		public void fillArray(double[] numbers, ContextProvider places) {
			places.fillAllDirectly(numbers, this);
		}

		@Override
		public DensityFunction mapAll(Visitor visitor) {
			return curve.mapAll(new Maker(null, made)).mapAll(visitor);
		}

		@Override
		public double minValue() {
			return curve.minValue();
		}

		@Override
		public double maxValue() {
			return curve.maxValue();
		}

		@Override
		public KeyDispatchDataCodec<? extends DensityFunction> codec() {
			return curve.codec();
		}
	}

	/** Puts the parts that are made already where they belong. */
	private record Maker(@Nullable Chunk chunk, DensityFunction[] made) implements Slots {
		@Override
		public DensityFunction get(Slot slot) {
			return made[slot.number];
		}

		@Override
		public DensityFunction apply(DensityFunction part) {
			return chunk != null && remembers(part) ? chunk.pneumono$own(part) : part;
		}
	}

	/** Goes through the formula like the game does for every chunk, and writes the steps down. */
	private static final class Finder implements Slots {
		private final Map<DensityFunction, DensityFunction> known = new HashMap<>();
		private final List<DensityFunction> steps = new ArrayList<>(), ready = new ArrayList<>();
		private boolean own;

		@Override
		public DensityFunction get(Slot slot) {
			own |= slot.own;
			return slot;
		}

		@Override
		public DensityFunction apply(DensityFunction part) {
			if (part instanceof DensityFunctions.HolderHolder holder) return holder.function().value();
			// The game takes a shortcut where it adds or multiplies with a fixed number, so it has to see that it is one
			if (part.codec() == DensityFunctions.zero().codec()) return part;
			DensityFunction slot = known.get(part);
			if (slot == null) known.put(part, slot = add(part));
			return slot;
		}

		private Slot add(DensityFunction part) {
			own = remembers(part);
			inside(part, this::get);
			Slot slot = new Slot(steps.size(), own, part.minValue(), part.maxValue());
			ready.add(own ? null : part.mapAll(new Maker(null, ready.toArray(DensityFunction[]::new))));
			steps.add(part);
			return slot;
		}
	}

	private GroundRecipe(NoiseRouter formula) {
		Finder finder = new Finder();
		this.formula = formula.mapAll(finder);
		steps = finder.steps.toArray(DensityFunction[]::new);
		ready = finder.ready.toArray(DensityFunction[]::new);
		corners = IntStream.range(0, steps.length).filter(n -> steps[n].codec() == CORNERS).toArray();
	}

	/** The recipe for a dimension. If its formula has something in it that we can't read, the game makes its ground. */
	public static GroundRecipe read(NoiseRouter formula) {
		try {
			return new GroundRecipe(formula);
		} catch (RuntimeException e) {
			GroundRecipe none = new GroundRecipe(formula.mapAll(part -> DensityFunctions.zero()));
			none.leaveToTheGame(e);
			return none;
		}
	}

	/** Nothing if the game has to do it. Next to chunks from an old version of the game, some parts are different ones. */
	public static @Nullable GroundRecipe of(RandomState random, Blender oldChunks) {
		if (!Modules.FAST_WORLD_LOAD.on() || !OnlyTheGame.MAKES_LAND || oldChunks != Blender.empty()) return null;
		GroundRecipe recipe = ((Keeper) (Object) random).pneumono$recipe();
		return recipe.failed ? null : recipe;
	}

	/** Something went wrong. From now on, the game makes the ground of this dimension in its own way. A chunk that can't be made at all would stop the whole world. */
	public void leaveToTheGame(RuntimeException reason) {
		failed = true;
		tell(reason);
	}

	public static void tell(RuntimeException reason) {
		if (!told) PneumonoClient.LOGGER.error("Could not make the ground of a chunk, so the game does it in its own way", reason);
		told = true;
	}

	/** Goes through the parts that are directly in this one. */
	static void inside(DensityFunction part, Consumer<Slot> parts) {
		part.mapAll(new Slots() {
			@Override
			public DensityFunction get(Slot slot) {
				parts.accept(slot);
				return slot;
			}

			@Override
			public DensityFunction apply(DensityFunction any) {
				return any;
			}
		});
	}

	int size() {
		return steps.length;
	}

	/** With slots for what is in it. */
	DensityFunction part(int number) {
		return steps[number];
	}

	/** The part itself, also if it was made before. */
	DensityFunction look(DensityFunction part) {
		return part instanceof Slot slot ? steps[slot.number] : part;
	}

	Object kind(int number) {
		return steps[number].codec();
	}

	/** With slots for its parts. */
	NoiseRouter formula() {
		return formula;
	}

	/** The parts that the game works out for a single block. It asks for some others only at the corners of a box, or once per column. */
	Set<Integer> partsForBlocks(DensityFunction... parts) {
		Set<Integer> all = new HashSet<>();
		for (DensityFunction part : parts) addParts(part, all);
		return all;
	}

	private void addParts(DensityFunction part, Set<Integer> all) {
		if (!(part instanceof Slot slot)) inside(part, one -> addParts(one, all));
		else if (all.add(slot.number) && kind(slot.number) != CORNERS && kind(slot.number) != COLUMN) addParts(steps[slot.number], all);
	}

	/** Works out the corners of all boxes in a chunk. */
	public GroundColumns columns(int bottom, int height, int layers) {
		return columns.computeIfAbsent(new Shape(bottom, height, layers), shape -> new GroundColumns(this, corners, bottom, height, layers));
	}

	private static boolean remembers(DensityFunction part) {
		return part instanceof DensityFunctions.MarkerOrMarked || part instanceof DensityFunctions.BeardifierOrMarker;
	}

	/** The formula for one chunk. */
	public Made make(Chunk chunk) {
		DensityFunction[] made = ready.clone();
		Maker maker = new Maker(chunk, made);
		for (int n = 0; n < made.length; n++) {
			if (made[n] == null) made[n] = steps[n] instanceof DensityFunctions.Spline curve ? new Curve(curve, made) : steps[n].mapAll(maker);
		}
		return new Made(formula.mapAll(maker), made);
	}
}
