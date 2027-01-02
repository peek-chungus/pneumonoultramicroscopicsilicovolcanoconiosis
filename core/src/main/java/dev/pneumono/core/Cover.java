package dev.pneumono.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * Turns rock into grass, sand, snow, deepslate and so on. Minecraft has a long list of rules for that, and asks all of them for every single block of rock. Most of
 * them can't say anything about it, though: there is no snow in a desert, and no grass deep in the rock. This finds out once which rules are left for which blocks,
 * and asks only those. The answer is always the one that the whole list gives.
 *
 * <p>There are three kinds of blocks. The ones close to a gap in the rock get the rules that are left for the biomes around them. For the ones inside of the rock,
 * and for those so far below the surface that the game doesn't look for grass there, nearly everything depends on the height alone, so every layer has a list of its
 * own. In most layers a single answer is left, or none.
 *
 * @param <B> the game's class for a kind of block
 */
public final class Cover<B> {
	/** The height of the water above a block that has none. */
	public static final int DRY = Integer.MIN_VALUE;

	private final int lowest;
	private final Rule<B> all, close;
	private final Rule<B>[] inside, deep;
	/** What decides if a block is close to a gap. */
	private final Close[] gaps;
	private boolean deepLooksAround, deepAsksForBiomes;

	/**
	 * @param rules the whole list
	 * @param biomes all biomes that the blocks can be in, none if nobody knows
	 */
	@SuppressWarnings("unchecked")
	public Cover(Rule<B> rules, Set<?> biomes, int lowest, int highest) {
		this.lowest = lowest;
		all = rules.left(new Place(biomes, Integer.MIN_VALUE, Integer.MAX_VALUE, Answer.DEPENDS, false));
		close = left(all, new Place(biomes, Integer.MIN_VALUE, Integer.MAX_VALUE, Answer.YES, false));
		inside = new Rule[highest - lowest + 1];
		deep = new Rule[inside.length];
		Set<Close> gaps = new LinkedHashSet<>();
		TreeSet<Integer> steps = new TreeSet<>();
		if (all != null) {
			all.checks(check -> {
				if (check instanceof Close gap) gaps.add(gap);
			});
			all.steps(lowest, highest, steps::add);
		}
		this.gaps = gaps.toArray(Close[]::new);
		for (int n = 0; n < inside.length; n++) {
			int y = lowest + n;
			if (n > 0 && !steps.contains(y)) {
				inside[n] = inside[n - 1];
				deep[n] = deep[n - 1];
				continue;
			}
			inside[n] = left(all, new Place(biomes, y, y, Answer.YES, true));
			deep[n] = left(all, new Place(biomes, y, y, Answer.NO, false));
			if (deep[n] != null) deep[n].checks(check -> {
				if (check instanceof InBiome || check == COLD) deepAsksForBiomes = true;
				else if (!(check instanceof Fading || check instanceof Noise || check instanceof High high && !high.plusAbove || check == STEEP || check == BARE)) deepLooksAround = true;
			});
		}
	}

	private static <B> Rule<B> left(Rule<B> rule, Place place) {
		return rule == null ? null : rule.left(place);
	}

	/** Call this once for every column of blocks, when its numbers are filled in. */
	public void start(Rock<B> rock) {
		int floor = 0, ceiling = 0;
		for (Close gap : gaps) {
			int reach = gap.reach(rock);
			if (gap.ceiling) ceiling = Math.max(ceiling, reach);
			else floor = Math.max(floor, reach);
		}
		rock.floor = floor;
		rock.ceiling = ceiling;
	}

	/** What a block of rock becomes, or null if no rule says anything about it. */
	public B ask(Rock<B> rock) {
		int layer = rock.y - lowest;
		Rule<B> rule;
		if (layer < 0 || layer >= inside.length) rule = all;
		else if (rock.y < rock.surface) rule = deep[layer];
		else rule = rock.above > rock.floor && rock.below > rock.ceiling ? inside[layer] : close;
		return rule == null ? null : rule.ask(rock);
	}

	/** The rules that are left at this height far below the surface, null if there are none. */
	public Rule<B> deep(int y) {
		return deep[y - lowest];
	}

	/** Whether it matters far below the surface how much rock there is above and below a block, or water above it. */
	public boolean deepLooksAround() {
		return deepLooksAround;
	}

	public boolean deepAsksForBiomes() {
		return deepAsksForBiomes;
	}

	/** Whether the game stops looking for grass and the like at some height, in these rules. */
	public static boolean hasSurface(Rule<?> rules) {
		boolean[] found = new boolean[1];
		rules.checks(check -> found[0] |= check == NEAR_SURFACE);
		return found[0];
	}

	/** A block of rock that the rules get asked about. The game's side fills in the numbers. */
	public abstract static class Rock<B> {
		public int y;
		/** How many blocks of rock are between the next gap above and the next one below, both with this block. */
		public int above, below;
		/** The height at which the water above this block ends, or {@link #DRY}. */
		public int water;
		/** How thick the layer of dirt is in this column. */
		public int depth;
		/** The game looks for grass and the like only from this height on. */
		public int surface;
		private int floor, ceiling;

		/** A gap further below than this makes no difference for {@link #below}. */
		public final int looksDown() {
			return ceiling;
		}

		/** A noise at this block. */
		protected abstract double noise(int number);

		/** Makes the layer of dirt thicker in some places, from -1 to 1. */
		protected abstract double extraDepth();

		/** From 0 to 1, always the same for this block. */
		protected abstract double chance(int number);

		protected abstract Object biome();

		protected abstract boolean isSteep();

		protected abstract boolean isCold();

		/** What a rule of the game says that is not known here. */
		protected abstract B other(int number);
	}

	private enum Answer {YES, NO, DEPENDS}

	/** What is known about a group of blocks: their biomes and heights, if they are near the surface, and if they are inside of the rock. */
	private record Place(Set<?> biomes, int lowest, int highest, Answer nearSurface, boolean inside) {}

	/** Says what a block of rock becomes, or nothing. */
	public abstract static class Rule<B> {
		private Rule() {}

		abstract B ask(Rock<B> rock);

		/** What is left of this rule for the blocks of a place, null if it doesn't say anything about them. */
		abstract Rule<B> left(Place place);

		/** Whether it says something about every block. */
		boolean always() {
			return false;
		}

		/** Every check in it, without the "not" in front of some. */
		void checks(Consumer<Check> each) {}

		/** The heights at which something else is left of this rule than right below. */
		void steps(int lowest, int highest, IntConsumer each) {
			checks(check -> check.steps(each));
		}

		/** The only answer that this rule has, or null. */
		public B only() {
			return null;
		}
	}

	/** The block becomes this one. */
	public static <B> Rule<B> block(B block) {
		return new Rule<>() {
			@Override
			B ask(Rock<B> rock) {
				return block;
			}

			@Override
			Rule<B> left(Place place) {
				return this;
			}

			@Override
			boolean always() {
				return true;
			}

			@Override
			public B only() {
				return block;
			}
		};
	}

	/**
	 * A rule that only the game knows.
	 *
	 * @param always whether it says something about every block
	 * @param heights where it may say something at all
	 */
	public static <B> Rule<B> other(int number, boolean always, IntPredicate heights) {
		return new Rule<>() {
			@Override
			B ask(Rock<B> rock) {
				return rock.other(number);
			}

			@Override
			Rule<B> left(Place place) {
				return place.lowest == place.highest && !heights.test(place.lowest) ? null : this;
			}

			@Override
			boolean always() {
				return always;
			}

			@Override
			void steps(int lowest, int highest, IntConsumer each) {
				for (int y = lowest + 1; y <= highest; y++) if (heights.test(y) != heights.test(y - 1)) each.accept(y);
			}
		};
	}

	/** The first of these rules that says something wins. */
	public static <B> Rule<B> first(List<Rule<B>> rules) {
		return new First<>(rules);
	}

	private static final class First<B> extends Rule<B> {
		private final Rule<B>[] rules;

		@SuppressWarnings("unchecked")
		First(List<Rule<B>> rules) {
			this.rules = rules.toArray(Rule[]::new);
		}

		@Override
		B ask(Rock<B> rock) {
			for (Rule<B> rule : rules) {
				B block = rule.ask(rock);
				if (block != null) return block;
			}
			return null;
		}

		@Override
		Rule<B> left(Place place) {
			List<Rule<B>> left = new ArrayList<>();
			for (Rule<B> rule : rules) {
				Rule<B> it = rule.left(place);
				if (it instanceof First<B> more) left.addAll(List.of(more.rules));
				else if (it != null) left.add(it);
				if (it != null && it.always()) break;
			}
			return left.isEmpty() ? null : left.size() == 1 ? left.getFirst() : new First<>(left);
		}

		@Override
		boolean always() {
			for (Rule<B> rule : rules) if (rule.always()) return true;
			return false;
		}

		@Override
		void checks(Consumer<Check> each) {
			for (Rule<B> rule : rules) rule.checks(each);
		}

		@Override
		void steps(int lowest, int highest, IntConsumer each) {
			for (Rule<B> rule : rules) rule.steps(lowest, highest, each);
		}
	}

	/** Says something only where the check says yes. */
	public static <B> Rule<B> when(Check check, Rule<B> then) {
		return new Rule<>() {
			@Override
			B ask(Rock<B> rock) {
				return check.ask(rock) ? then.ask(rock) : null;
			}

			@Override
			Rule<B> left(Place place) {
				Answer answer = check.at(place);
				if (answer == Answer.NO) return null;
				Rule<B> left = then.left(place);
				return left == null || answer == Answer.YES ? left : left == then ? this : when(check, left);
			}

			@Override
			void checks(Consumer<Check> each) {
				Check it = check;
				while (it instanceof Not(Check inner)) it = inner;
				each.accept(it);
				then.checks(each);
			}

			@Override
			void steps(int lowest, int highest, IntConsumer each) {
				check.steps(each);
				then.steps(lowest, highest, each);
			}
		};
	}

	/** A question about a block of rock, with yes or no as the answer. */
	public interface Check {
		boolean ask(Rock<?> rock);

		/** The answer for all blocks of a place. */
		private Answer at(Place place) {
			return switch (this) {
				case Not(Check check) -> switch (check.at(place)) {
					case YES -> Answer.NO;
					case NO -> Answer.YES;
					case DEPENDS -> Answer.DEPENDS;
				};
				case InBiome(Set<?> biomes) -> place.biomes.isEmpty() ? Answer.DEPENDS : biomes.containsAll(place.biomes) ? Answer.YES : place.biomes.stream().noneMatch(biomes::contains) ? Answer.NO : Answer.DEPENDS;
				case Fading(int number, int all, int none) -> place.highest <= all ? Answer.YES : place.lowest >= none ? Answer.NO : Answer.DEPENDS;
				case High(int from, int perDepth, boolean plusAbove) when perDepth == 0 && !plusAbove -> place.lowest >= from ? Answer.YES : place.highest < from ? Answer.NO : Answer.DEPENDS;
				case Close ignored when place.inside -> Answer.NO;
				default -> this == NEAR_SURFACE ? place.nearSurface : Answer.DEPENDS;
			};
		}

		/** The heights at which the answer changes for a whole layer. */
		private void steps(IntConsumer each) {
			switch (this) {
				case Not(Check check) -> check.steps(each);
				case Fading(int number, int all, int none) -> {
					each.accept(all + 1);
					each.accept(none);
				}
				case High(int from, int perDepth, boolean plusAbove) -> each.accept(from);
				default -> {}
			}
		}
	}

	public static Check not(Check check) {
		return new Not(check);
	}

	private record Not(Check check) implements Check {
		@Override
		public boolean ask(Rock<?> rock) {
			return !check.ask(rock);
		}
	}

	public static Check inBiome(Set<?> biomes) {
		return new InBiome(biomes);
	}

	private record InBiome(Set<?> biomes) implements Check {
		@Override
		public boolean ask(Rock<?> rock) {
			return biomes.contains(rock.biome());
		}
	}

	public static Check noise(int number, double from, double to) {
		return new Noise(number, from, to);
	}

	private record Noise(int number, double from, double to) implements Check {
		@Override
		public boolean ask(Rock<?> rock) {
			double noise = rock.noise(number);
			return noise >= from && noise <= to;
		}
	}

	/** Yes up to one height, no from another one on, and by chance in between. */
	public static Check fading(int number, int all, int none) {
		return new Fading(number, all, none);
	}

	private record Fading(int number, int all, int none) implements Check {
		@Override
		public boolean ask(Rock<?> rock) {
			if (rock.y <= all) return true;
			if (rock.y >= none) return false;
			return rock.chance(number) < 1.0 + (rock.y - (double) all) / ((double) none - all) * -1.0;
		}
	}

	/** Whether the block is at least this high. */
	public static Check high(int from, int perDepth, boolean plusAbove) {
		return new High(from, perDepth, plusAbove);
	}

	private record High(int from, int perDepth, boolean plusAbove) implements Check {
		@Override
		public boolean ask(Rock<?> rock) {
			return rock.y + (plusAbove ? rock.above : 0) >= from + rock.depth * perDepth;
		}
	}

	/** Whether there is no water above the block, or not much. */
	public static Check outOfWater(int offset, int perDepth, boolean plusAbove) {
		return new OutOfWater(offset, perDepth, plusAbove);
	}

	private record OutOfWater(int offset, int perDepth, boolean plusAbove) implements Check {
		@Override
		public boolean ask(Rock<?> rock) {
			return rock.water == DRY || rock.y + (plusAbove ? rock.above : 0) >= rock.water + offset + rock.depth * perDepth;
		}
	}

	/** Whether the next gap above the block is close, or the next one below. */
	public static Check close(int offset, boolean plusDepth, int extraDepth, boolean ceiling) {
		return new Close(offset, plusDepth, extraDepth, ceiling);
	}

	private record Close(int offset, boolean plusDepth, int extraDepth, boolean ceiling) implements Check {
		@Override
		public boolean ask(Rock<?> rock) {
			return (ceiling ? rock.below : rock.above) <= reach(rock);
		}

		int reach(Rock<?> rock) {
			return 1 + offset + (plusDepth ? rock.depth : 0) + (extraDepth == 0 ? 0 : (int) ((rock.extraDepth() + 1.0) / 2.0 * extraDepth));
		}
	}

	public static final Check NEAR_SURFACE = rock -> rock.y >= rock.surface;
	public static final Check STEEP = Rock::isSteep;
	public static final Check COLD = Rock::isCold;
	/** Whether the column has no layer of dirt at all. */
	public static final Check BARE = rock -> rock.depth <= 0;
}
