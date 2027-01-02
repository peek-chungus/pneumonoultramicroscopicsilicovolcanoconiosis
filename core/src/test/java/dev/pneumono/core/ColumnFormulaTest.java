package dev.pneumono.core;

import dev.pneumono.core.ColumnFormula.Change;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Puts formulas together at random, and works each of them out for a whole column and one place after the other. */
class ColumnFormulaTest {
	private static final int SIZE = 24, PARTS = 6;
	private static final double[] ODD = {0, -0.0, Double.NaN, 1, -1, 1e30, -1e30, Double.POSITIVE_INFINITY};

	private final Random random = new Random(11);
	/** The numbers from outside, for each part and place. Those of every second part are the same at every height. */
	private final double[][] given = new double[PARTS][SIZE];
	private final int[][] asked = new int[PARTS][SIZE];
	private final double[] table = random.doubles(SIZE, -2, 2).toArray();
	private int shared;

	/** A formula, and the same thing for a single place. */
	private record Both(ColumnFormula column, Single single) {}

	private interface Single {
		double at(int place);
	}

	private double number() {
		return switch (random.nextInt(8)) {
			case 0 -> ODD[random.nextInt(ODD.length)];
			case 1, 2, 3 -> quarter();
			default -> random.nextDouble() * 4 - 2;
		};
	}

	/** The limits in the formulas are such numbers too, so some numbers are exactly at a limit. */
	private double quarter() {
		return random.nextInt(-4, 5) / 4.0;
	}

	private Both formula(int depth) {
		if (depth == 0 || random.nextInt(6) == 0) {
			switch (random.nextInt(4)) {
				case 0 -> {
					double number = number();
					return new Both(ColumnFormula.fixed(number), place -> number);
				}
				case 1 -> {
					return new Both(ColumnFormula.table(table), place -> table[place]);
				}
				default -> {
					int part = random.nextInt(PARTS);
					return new Both(ColumnFormula.outside(part, part % 2 == 0), place -> given[part][place]);
				}
			}
		}
		Both a = formula(depth - 1), b = formula(depth - 1);
		double limit = quarter(), more = limit + random.nextInt(0, 5) / 4.0;
		return switch (random.nextInt(8)) {
			case 0, 1 -> {
				Change change = Change.values()[random.nextInt(Change.values().length)];
				yield new Both(ColumnFormula.change(change, limit, more, a.column), place -> change.of(a.single.at(place), limit, more));
			}
			case 2 -> new Both(ColumnFormula.sum(a.column, b.column), place -> a.single.at(place) + b.single.at(place));
			case 3 -> new Both(ColumnFormula.product(a.column, b.column), place -> a.single.at(place) == 0 ? 0 : a.single.at(place) * b.single.at(place));
			case 4 -> new Both(ColumnFormula.lower(a.column, b.column, limit), place -> a.single.at(place) < limit ? a.single.at(place) : Math.min(a.single.at(place), b.single.at(place)));
			case 5 -> new Both(ColumnFormula.higher(a.column, b.column, limit), place -> a.single.at(place) > limit ? a.single.at(place) : Math.max(a.single.at(place), b.single.at(place)));
			case 6 -> {
				Both c = formula(depth - 1);
				yield new Both(ColumnFormula.choice(a.column, limit, more, b.column, c.column), place -> a.single.at(place) >= limit && a.single.at(place) < more ? b.single.at(place) : c.single.at(place));
			}
			default -> {
				// The same part in two places of the formula
				Both twice = new Both(ColumnFormula.shared(shared++, a.column), a.single);
				Both x = new Both(ColumnFormula.choice(b.column, limit, more, twice.column, ColumnFormula.fixed(limit)), place -> b.single.at(place) >= limit && b.single.at(place) < more ? a.single.at(place) : limit);
				yield new Both(ColumnFormula.sum(x.column, twice.column), place -> x.single.at(place) + a.single.at(place));
			}
		};
	}

	private Places some() {
		Places places = new Places(SIZE);
		int share = random.nextInt(1, 6);
		for (int i = 0; i < SIZE; i++) if (random.nextInt(share) == 0) places.add(i);
		return places;
	}

	private ColumnFormula.Column column() {
		return new ColumnFormula.Column(SIZE, shared, (column, part, which, numbers) -> {
			for (int s = 0; s < which.spans(); s++) {
				for (int i = which.from(s); i < which.to(s); i++) {
					asked[part][i]++;
					numbers[i] = given[part][i];
				}
			}
		});
	}

	private void newNumbers() {
		for (int part = 0; part < PARTS; part++) {
			for (int i = 0; i < SIZE; i++) given[part][i] = part % 2 == 0 && i > 0 ? given[part][0] : number();
			Arrays.fill(asked[part], 0);
		}
	}

	private void compare(Both formula, ColumnFormula.Column column, Places which) {
		double[] numbers = random.doubles(SIZE).toArray(), expected = numbers.clone();
		for (int s = 0; s < which.spans(); s++) for (int i = which.from(s); i < which.to(s); i++) expected[i] = formula.single.at(i);
		formula.column.fill(column, which, numbers);
		assertEquals(Arrays.toString(expected), Arrays.toString(numbers));
	}

	@Test
	void columnsAreLikeSinglePlaces() {
		for (int n = 0; n < 20_000; n++) {
			shared = 0;
			Both formula = formula(random.nextInt(1, 6));
			ColumnFormula.Column column = column();
			for (int turn = 0; turn < 3; turn++) {
				newNumbers();
				column.moveTo(turn, -turn);
				// Different places of the same column, too
				compare(formula, column, some());
				compare(formula, column, Places.all(SIZE));
			}
		}
	}

	@Test
	void flatPartsAreOnlyAskedOnce() {
		newNumbers();
		ColumnFormula.outside(0, true).fill(column(), Places.all(SIZE), new double[SIZE]);
		assertEquals(1, Arrays.stream(asked[0]).sum());
	}

	@Test
	void sharedPartsAreOnlyAskedOnce() {
		newNumbers();
		shared = 1;
		ColumnFormula part = ColumnFormula.shared(0, ColumnFormula.outside(1, false));
		ColumnFormula.Column column = column();
		for (int turn = 1; turn < 4; turn++) {
			column.moveTo(turn, 0);
			for (int again = 0; again < 3; again++) part.fill(column, some(), new double[SIZE]);
			part.fill(column, Places.all(SIZE), new double[SIZE]);
			for (int times : asked[1]) assertEquals(turn, times);
		}
	}

	@Test
	void nobodyAsksForNumbersThatDoNotMatter() {
		newNumbers();
		ColumnFormula any = ColumnFormula.outside(1, false);
		double[] numbers = new double[SIZE];
		for (ColumnFormula formula : List.of(ColumnFormula.product(ColumnFormula.fixed(0), any), ColumnFormula.lower(ColumnFormula.fixed(-5), any, -4), ColumnFormula.higher(ColumnFormula.fixed(5), any, 4),
				ColumnFormula.choice(ColumnFormula.fixed(1), 0, 2, ColumnFormula.fixed(3), any))) formula.fill(column(), Places.all(SIZE), numbers);
		assertEquals(0, Arrays.stream(asked[1]).sum());
	}

	private Noise.Layer[] layers(int count) {
		return IntStream.range(0, count).mapToObj(i -> {
			byte[] order = new byte[256];
			for (int n = 0; n < 256; n++) order[n] = (byte) (n * 77 + i);
			return new Noise.Layer(order, random.nextDouble() * 256, random.nextDouble() * 256, random.nextDouble() * 256, Math.pow(2, i), 1, Math.pow(2, -i));
		}).toArray(Noise.Layer[]::new);
	}

	private static double single(Noise.Layer[] layers, double x, double y, double z, double step) {
		double[] sum = {0};
		new Noise(layers, new double[] {y}, step).add(x, z, 0, 1, sum);
		return sum[0];
	}

	/** Two noises, and the second one is a bit smaller. */
	private static double both(Noise.Layer[] first, Noise.Layer[] second, double height, double x, double y, double z) {
		double smaller = 1.0181268882175227;
		return (single(first, x, y, z, 0) + single(second, x * smaller, y * smaller, z * smaller, 0)) * height;
	}

	@Test
	void noises() {
		int[] heights = IntStream.range(0, SIZE).map(i -> i * 8 - 64).toArray();
		for (int n = 0; n < 500; n++) {
			Noise.Layer[] first = layers(random.nextInt(1, 4)), second = layers(random.nextInt(1, 4));
			int x = random.nextInt(-30_000, 30_000), z = random.nextInt(-30_000, 30_000);
			double size = random.nextDouble(), up = random.nextInt(3) == 0 ? 0 : random.nextDouble(), height = random.nextDouble() * 3;
			newNumbers();
			ColumnFormula.Column column = column();
			column.moveTo(x, z);
			double[] places = Arrays.stream(heights).mapToDouble(y -> y * up).toArray();
			compare(new Both(ColumnFormula.noise(first, second, height, size, null, null, places), i -> both(first, second, height, x * size, places[i], z * size)), column, some());
			compare(new Both(ColumnFormula.noise(first, second, height, size, ColumnFormula.outside(2, true), ColumnFormula.outside(4, true), places),
					i -> both(first, second, height, x * size + given[2][0], places[i], z * size + given[4][0])), column, some());
			// As in the game, where a cave can be stretched by four different numbers
			compare(new Both(ColumnFormula.stretchedNoise(first, second, height, ColumnFormula.outside(1, false), number -> number < -0.5 ? 0.75 : number < 0 ? 1 : number < 0.5 ? 1.5 : 2, heights), i -> {
				double stretch = given[1][i] < -0.5 ? 0.75 : given[1][i] < 0 ? 1 : given[1][i] < 0.5 ? 1.5 : 2;
				return stretch * Math.abs(both(first, second, height, x / stretch, heights[i] / stretch, z / stretch));
			}), column, some());
		}
	}

	@Test
	void landIsAMixOfTwoNoises() {
		boolean onlyLow = false, onlyHigh = false, mixed = false;
		for (int n = 0; n < 500; n++) {
			Noise.Layer[] low = layers(4), high = layers(4), choice = layers(3);
			int x = random.nextInt(-30_000, 30_000), z = random.nextInt(-30_000, 30_000);
			double size = random.nextDouble() * 4, choiceSize = 1 + random.nextDouble() * 80, step = random.nextDouble() * 8;
			double[] places = IntStream.range(0, SIZE).mapToDouble(i -> i * 8 * size).toArray(), choicePlaces = Arrays.stream(places).map(y -> y / choiceSize).toArray();
			ColumnFormula land = ColumnFormula.land(new Noise(low, places, step), new Noise(high, places, step), new Noise(Arrays.stream(choice)
					.map(layer -> new Noise.Layer(layer.order(), layer.x(), layer.y(), layer.z(), layer.cubes(), 60, layer.weight())).toArray(Noise.Layer[]::new), choicePlaces, step / choiceSize), size, choiceSize);
			double[] parts = new double[SIZE];
			for (int i = 0; i < SIZE; i++) {
				double sum = 0;
				for (Noise.Layer layer : choice) sum += single(new Noise.Layer[] {new Noise.Layer(layer.order(), layer.x(), layer.y(), layer.z(), layer.cubes(), 60, layer.weight())}, x * size / choiceSize, choicePlaces[i], z * size / choiceSize, step / choiceSize);
				parts[i] = (sum / 10 + 1) / 2;
				onlyLow |= parts[i] < 0;
				onlyHigh |= parts[i] > 1;
				mixed |= parts[i] > 0 && parts[i] < 1;
			}
			ColumnFormula.Column column = column();
			column.moveTo(x, z);
			compare(new Both(land, i -> {
				double from = single(low, x * size, places[i], z * size, step) / 512, to = single(high, x * size, places[i], z * size, step) / 512;
				return (parts[i] < 0 ? from : parts[i] > 1 ? to : from + parts[i] * (to - from)) / 128;
			}), column, some());
		}
		assertTrue(onlyLow && onlyHigh && mixed);
	}
}
