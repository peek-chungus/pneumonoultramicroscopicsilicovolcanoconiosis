package dev.pneumono.core;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleUnaryOperator;

/**
 * A formula that gets worked out for many places above each other at once. The formulas for the land have about a hundred parts. The game goes through all of them for one place, then for the next one, and
 * so on. Here every part does its work for the whole column before the next one starts, and the noises only have to find out once where the column is.
 *
 * <p>Each part does exactly the same sums as in the game and in the same order, also where it could stop early, because the results have to be the same down to the last bit.
 */
public abstract class ColumnFormula {
	/** Two noises that are almost the same size hide where the cubes of a noise are. */
	private static final double SECOND = 1.0181268882175227;

	/** The number is the same at every height. */
	public final boolean flat;

	private ColumnFormula(boolean flat) {
		this.flat = flat;
	}

	/** Knows numbers that this can't work out. */
	public interface Outside {
		/** Fills in the numbers for these places. */
		void fill(Column column, int part, Places which, double[] numbers);
	}

	/** What to do with a number. */
	public enum Change {
		ADD, MULTIPLY, ABSOLUTE, SQUARE, CUBE, HALF_BELOW_ZERO, QUARTER_BELOW_ZERO, ONE_OVER, SQUEEZE, LIMIT;

		/** @param first what to add or to multiply with, or the lower limit */
		public double of(double number, double first, double second) {
			return switch (this) {
				case ADD -> number + first;
				case MULTIPLY -> number * first;
				case ABSOLUTE -> Math.abs(number);
				case SQUARE -> number * number;
				case CUBE -> number * number * number;
				case HALF_BELOW_ZERO -> number > 0 ? number : number * 0.5;
				case QUARTER_BELOW_ZERO -> number > 0 ? number : number * 0.25;
				case ONE_OVER -> 1 / number;
				case SQUEEZE -> {
					double near = limit(number, -1, 1);
					yield near / 2 - near * near * near / 24;
				}
				case LIMIT -> limit(number, first, second);
			};
		}

		private static double limit(double number, double lowest, double highest) {
			return number < lowest ? lowest : Math.min(number, highest);
		}
	}

	/** Where the column is, and room for the numbers in between. One thread can use it at a time. */
	public static final class Column {
		private final Outside outside;
		private final int size;
		private int x, z, turn;
		private double[][] numbers = new double[8][];
		private Places[] places = new Places[8];
		private int numbersInUse, placesInUse;
		/** The numbers of the parts that come up more than once, and in which turn they were worked out. */
		private final double[][] known;
		private final int[][] knownSince;

		public Column(int size, int shared, Outside outside) {
			this.size = size;
			this.outside = outside;
			known = new double[shared][];
			knownSince = new int[shared][];
		}

		public void moveTo(int x, int z) {
			this.x = x;
			this.z = z;
			turn++;
		}

		public int x() {
			return x;
		}

		public int z() {
			return z;
		}

		private double[] take() {
			if (numbersInUse == numbers.length) numbers = Arrays.copyOf(numbers, numbers.length * 2);
			double[] free = numbers[numbersInUse];
			if (free == null) free = numbers[numbersInUse] = new double[size];
			numbersInUse++;
			return free;
		}

		private Places takePlaces() {
			if (placesInUse == places.length) places = Arrays.copyOf(places, places.length * 2);
			Places free = places[placesInUse];
			if (free == null) free = places[placesInUse] = new Places(size);
			placesInUse++;
			free.clear();
			return free;
		}
	}

	/** Fills in the numbers for these places, and leaves the others as they are. */
	public final void fill(Column column, Places which, double[] numbers) {
		if (which.spans() == 0) return;
		int numbersInUse = column.numbersInUse, placesInUse = column.placesInUse;
		if (!flat || which == Places.FIRST) {
			work(column, which, numbers);
		} else {
			double[] one = column.take();
			work(column, Places.FIRST, one);
			for (int s = 0; s < which.spans(); s++) Arrays.fill(numbers, which.from[s], which.to[s], one[0]);
		}
		column.numbersInUse = numbersInUse;
		column.placesInUse = placesInUse;
	}

	abstract void work(Column column, Places which, double[] numbers);

	/** Working it out again takes less than remembering it. */
	public boolean isCheap() {
		return false;
	}

	/** Always the same number. */
	public static ColumnFormula fixed(double number) {
		return new ColumnFormula(true) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				numbers[0] = number;
			}

			@Override
			public boolean isCheap() {
				return true;
			}
		};
	}

	/** Has the same numbers in every column. */
	public static ColumnFormula table(double[] table) {
		return new ColumnFormula(false) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				for (int s = 0; s < which.spans(); s++) System.arraycopy(table, which.from[s], numbers, which.from[s], which.to[s] - which.from[s]);
			}

			@Override
			public boolean isCheap() {
				return true;
			}
		};
	}

	/** Gets the numbers from outside. */
	public static ColumnFormula outside(int part, boolean flat) {
		return new ColumnFormula(flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				column.outside.fill(column, part, which, numbers);
			}
		};
	}

	/** Remembers the numbers until the next column. */
	public static ColumnFormula shared(int number, ColumnFormula part) {
		return new ColumnFormula(part.flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				double[] known = column.known[number];
				int[] since = column.knownSince[number];
				if (known == null) {
					known = column.known[number] = new double[column.size];
					since = column.knownSince[number] = new int[column.size];
				}
				Places missing = column.takePlaces();
				for (int s = 0; s < which.spans(); s++) {
					for (int i = which.from[s]; i < which.to[s]; i++) {
						if (since[i] == column.turn) continue;
						since[i] = column.turn;
						missing.add(i);
					}
				}
				part.fill(column, flat && missing.spans() > 0 ? Places.FIRST : missing, known);
				for (int s = 0; s < which.spans(); s++) System.arraycopy(known, which.from[s], numbers, which.from[s], which.to[s] - which.from[s]);
			}
		};
	}

	public static ColumnFormula change(Change change, double with, double limit, ColumnFormula part) {
		return new ColumnFormula(part.flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				part.fill(column, which, numbers);
				for (int s = 0; s < which.spans(); s++) {
					int from = which.from[s], to = which.to[s];
					// The ones that come up often get a loop of their own
					switch (change) {
						case ADD -> {
							for (int i = from; i < to; i++) numbers[i] += with;
						}
						case MULTIPLY -> {
							for (int i = from; i < to; i++) numbers[i] *= with;
						}
						case ABSOLUTE -> {
							for (int i = from; i < to; i++) numbers[i] = Math.abs(numbers[i]);
						}
						default -> {
							for (int i = from; i < to; i++) numbers[i] = change.of(numbers[i], with, limit);
						}
					}
				}
			}
		};
	}

	public static ColumnFormula sum(ColumnFormula first, ColumnFormula second) {
		return new ColumnFormula(first.flat && second.flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				first.fill(column, which, numbers);
				double[] more = column.take();
				second.fill(column, which, more);
				for (int s = 0; s < which.spans(); s++) for (int i = which.from[s]; i < which.to[s]; i++) numbers[i] += more[i];
			}
		};
	}

	/** Where the first number is zero, nobody asks for the second one. */
	public static ColumnFormula product(ColumnFormula first, ColumnFormula second) {
		return new ColumnFormula(first.flat && second.flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				first.fill(column, which, numbers);
				Places rest = column.takePlaces();
				for (int s = 0; s < which.spans(); s++) {
					for (int i = which.from[s]; i < which.to[s]; i++) {
						if (numbers[i] == 0) numbers[i] = 0;
						else rest.add(i);
					}
				}
				double[] more = column.take();
				second.fill(column, rest, more);
				for (int s = 0; s < rest.spans(); s++) for (int i = rest.from[s]; i < rest.to[s]; i++) numbers[i] *= more[i];
			}
		};
	}

	/** @param never the second number is never lower than this, so nobody asks for it if the first one is */
	public static ColumnFormula lower(ColumnFormula first, ColumnFormula second, double never) {
		return new ColumnFormula(first.flat && second.flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				first.fill(column, which, numbers);
				Places rest = column.takePlaces();
				for (int s = 0; s < which.spans(); s++) for (int i = which.from[s]; i < which.to[s]; i++) if (!(numbers[i] < never)) rest.add(i);
				double[] more = column.take();
				second.fill(column, rest, more);
				for (int s = 0; s < rest.spans(); s++) for (int i = rest.from[s]; i < rest.to[s]; i++) numbers[i] = Math.min(numbers[i], more[i]);
			}
		};
	}

	/** @param never the second number is never higher than this, so nobody asks for it if the first one is */
	public static ColumnFormula higher(ColumnFormula first, ColumnFormula second, double never) {
		return new ColumnFormula(first.flat && second.flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				first.fill(column, which, numbers);
				Places rest = column.takePlaces();
				for (int s = 0; s < which.spans(); s++) for (int i = which.from[s]; i < which.to[s]; i++) if (!(numbers[i] > never)) rest.add(i);
				double[] more = column.take();
				second.fill(column, rest, more);
				for (int s = 0; s < rest.spans(); s++) for (int i = rest.from[s]; i < rest.to[s]; i++) numbers[i] = Math.max(numbers[i], more[i]);
			}
		};
	}

	/** One of two numbers. The first one if another number is at least {@code from}, and lower than {@code to}. */
	public static ColumnFormula choice(ColumnFormula number, double from, double to, ColumnFormula first, ColumnFormula second) {
		return new ColumnFormula(number.flat && first.flat && second.flat) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				number.fill(column, which, numbers);
				Places inside = column.takePlaces(), others = column.takePlaces();
				for (int s = 0; s < which.spans(); s++) for (int i = which.from[s]; i < which.to[s]; i++) (numbers[i] >= from && numbers[i] < to ? inside : others).add(i);
				first.fill(column, inside, numbers);
				second.fill(column, others, numbers);
			}
		};
	}

	/** Two noises that get added up. */
	private record Pair(Noise first, Noise second, double height) {
		Pair(Noise.Layer[] first, Noise.Layer[] second, double height, double[] places) {
			this(new Noise(first, places, 0), new Noise(second, Arrays.stream(places).map(place -> place * SECOND).toArray(), 0), height);
		}

		void fill(Column column, double x, double z, Places which, double[] numbers) {
			double[] others = column.take();
			for (int s = 0; s < which.spans(); s++) {
				int from = which.from[s], to = which.to[s];
				Arrays.fill(numbers, from, to, 0);
				Arrays.fill(others, from, to, 0);
				first.add(x, z, from, to, numbers);
				second.add(x * SECOND, z * SECOND, from, to, others);
				for (int i = from; i < to; i++) numbers[i] = (numbers[i] + others[i]) * height;
			}
			column.numbersInUse--;
		}
	}

	/**
	 * A noise.
	 *
	 * @param height the numbers get multiplied with this
	 * @param size how many steps of the noise a block is wide
	 * @param shiftX how many steps the column is moved, always the same number for all heights, or null
	 * @param places where the places are in the noise
	 */
	public static ColumnFormula noise(Noise.Layer[] first, Noise.Layer[] second, double height, double size, ColumnFormula shiftX, ColumnFormula shiftZ, double[] places) {
		Pair noise = new Pair(first, second, height, places);
		boolean same = Arrays.stream(places).allMatch(place -> place == places[0]);
		return new ColumnFormula(same) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				double x = column.x * size, z = column.z * size;
				if (shiftX != null) {
					double[] shift = column.take();
					shiftX.fill(column, Places.FIRST, shift);
					x += shift[0];
					shiftZ.fill(column, Places.FIRST, shift);
					z += shift[0];
				}
				noise.fill(column, x, z, which, numbers);
			}
		};
	}

	/**
	 * Long caves: the result is zero along them. Another number says how much the noise is stretched, so how wide they are.
	 *
	 * @param stretch only gives a few different numbers
	 */
	public static ColumnFormula stretchedNoise(Noise.Layer[] first, Noise.Layer[] second, double height, ColumnFormula number, DoubleUnaryOperator stretch, int[] heights) {
		Map<Double, Pair> noises = new ConcurrentHashMap<>();
		return new ColumnFormula(false) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				double[] sizes = column.take();
				number.fill(column, which, sizes);
				Places left = which;
				for (int s = 0; s < which.spans(); s++) for (int i = which.from[s]; i < which.to[s]; i++) sizes[i] = stretch.applyAsDouble(sizes[i]);
				while (left.spans() > 0) {
					double size = sizes[left.from[0]];
					Places these = column.takePlaces(), others = column.takePlaces();
					for (int s = 0; s < left.spans(); s++) for (int i = left.from[s]; i < left.to[s]; i++) (Double.compare(sizes[i], size) == 0 ? these : others).add(i);
					Pair noise = noises.computeIfAbsent(size, any -> new Pair(first, second, height, Arrays.stream(heights).mapToDouble(y -> y / size).toArray()));
					noise.fill(column, column.x / size, column.z / size, these, numbers);
					for (int s = 0; s < these.spans(); s++) for (int i = these.from[s]; i < these.to[s]; i++) numbers[i] = size * Math.abs(numbers[i]);
					left = others;
				}
			}
		};
	}

	/**
	 * The noise that gives the land its shape. It is a mix of two noises, and a third one says how much of each.
	 *
	 * @param size how many steps of the first two noises a block is wide
	 * @param choiceSize the steps of the third one are this many times bigger
	 */
	public static ColumnFormula land(Noise low, Noise high, Noise choice, double size, double choiceSize) {
		return new ColumnFormula(false) {
			@Override
			void work(Column column, Places which, double[] numbers) {
				double x = column.x * size, z = column.z * size;
				Places needLow = column.takePlaces(), needHigh = column.takePlaces();
				double[] lows = column.take(), highs = column.take();
				for (int s = 0; s < which.spans(); s++) {
					int from = which.from[s], to = which.to[s];
					Arrays.fill(numbers, from, to, 0);
					Arrays.fill(lows, from, to, 0);
					Arrays.fill(highs, from, to, 0);
					choice.add(x / choiceSize, z / choiceSize, from, to, numbers);
					for (int i = from; i < to; i++) {
						numbers[i] = (numbers[i] / 10 + 1) / 2;
						if (!(numbers[i] >= 1)) needLow.add(i);
						if (!(numbers[i] <= 0)) needHigh.add(i);
					}
				}
				for (int s = 0; s < needLow.spans(); s++) low.add(x, z, needLow.from[s], needLow.to[s], lows);
				for (int s = 0; s < needHigh.spans(); s++) high.add(x, z, needHigh.from[s], needHigh.to[s], highs);
				for (int s = 0; s < which.spans(); s++) {
					for (int i = which.from[s]; i < which.to[s]; i++) {
						double part = numbers[i], from = lows[i] / 512, to = highs[i] / 512;
						numbers[i] = (part < 0 ? from : part > 1 ? to : from + part * (to - from)) / 128;
					}
				}
			}
		};
	}
}
