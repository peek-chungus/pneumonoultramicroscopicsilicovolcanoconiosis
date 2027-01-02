package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Compares the numbers for whole columns with the formula the way it is in the books, one number after the other. */
class NoiseTest {
	private static final int PLACES = 40;
	private final Random random = new Random(3);

	/** Ken Perlin's own way to write down where the corners point to. */
	private static double along(int hash, double x, double y, double z) {
		int h = hash & 15;
		double u = h < 8 ? x : y, v = h < 4 ? y : h == 12 || h == 14 ? x : z;
		return ((h & 1) == 0 ? u : -u) + ((h & 2) == 0 ? v : -v);
	}

	private static double fade(double t) {
		return t * t * t * (t * (t * 6 - 15) + 10);
	}

	private static double mix(double t, double a, double b) {
		return a + t * (b - a);
	}

	private static double number(byte[] order, double x, double y, double z, double lower) {
		int[] p = IntStream.range(0, 512).map(i -> order[i & 255] & 255).toArray();
		int cubeX = (int) Math.floor(x) & 255, cubeY = (int) Math.floor(y) & 255, cubeZ = (int) Math.floor(z) & 255;
		x -= Math.floor(x);
		y -= Math.floor(y);
		z -= Math.floor(z);
		double u = fade(x), v = fade(y), w = fade(z);
		y -= lower;
		int a = p[cubeX] + cubeY, aa = p[a & 255] + cubeZ, ab = p[a + 1 & 255] + cubeZ, b = p[cubeX + 1] + cubeY, ba = p[b & 255] + cubeZ, bb = p[b + 1 & 255] + cubeZ;
		return mix(w, mix(v, mix(u, along(p[aa], x, y, z), along(p[ba], x - 1, y, z)), mix(u, along(p[ab], x, y - 1, z), along(p[bb], x - 1, y - 1, z))),
				mix(v, mix(u, along(p[aa + 1], x, y, z - 1), along(p[ba + 1], x - 1, y, z - 1)), mix(u, along(p[ab + 1], x, y - 1, z - 1), along(p[bb + 1], x - 1, y - 1, z - 1))));
	}

	private static double wrap(double place) {
		return place - Math.floor(place / 33554432 + 0.5) * 33554432;
	}

	private byte[] order() {
		byte[] order = new byte[256];
		for (int i = 0; i < 256; i++) order[i] = (byte) i;
		for (int i = 0; i < 256; i++) {
			int other = i + random.nextInt(256 - i);
			byte number = order[i];
			order[i] = order[other];
			order[other] = number;
		}
		return order;
	}

	private Noise.Layer layer(double cubes, double weight) {
		return new Noise.Layer(order(), random.nextDouble() * 256, random.nextDouble() * 256, random.nextDouble() * 256, cubes, random.nextBoolean() ? 1 : random.nextDouble() * 2, weight);
	}

	/** Mostly the usual heights of a world, but some places are far away, where the formula starts over. */
	private double place() {
		return switch (random.nextInt(6)) {
			case 0 -> (random.nextDouble() - 0.5) * 0x1p28;
			case 1 -> (random.nextInt(9) - 4) * 0x1p23 + random.nextInt(3) - 1;
			case 2 -> 0;
			default -> (random.nextDouble() - 0.5) * 60_000;
		};
	}

	private double[] column(double step) {
		double from = random.nextInt(4) == 0 ? place() : -64 * step;
		return IntStream.range(0, PLACES).mapToDouble(i -> from + i * step).toArray();
	}

	/** One layer and also several of them, up to some thousand cubes per step or only a tiny part of one. */
	private Noise.Layer[] layers() {
		return IntStream.range(0, random.nextInt(1, 4)).mapToObj(i -> layer(Math.pow(2, random.nextInt(-10, 3)), Math.pow(2, random.nextInt(-5, 5)))).toArray(Noise.Layer[]::new);
	}

	private void compare(double size, double step) {
		Noise.Layer[] layers = layers();
		double x = place(), z = place();
		double[] places = column(size), sums = random.doubles(PLACES, -1, 1).toArray(), expected = sums.clone();
		int from = random.nextInt(PLACES), to = random.nextInt(from, PLACES + 1);
		new Noise(layers, places, step).add(x, z, from, to, sums);
		for (Noise.Layer layer : layers) {
			for (int i = from; i < to; i++) {
				double at = wrap(places[i] * layer.cubes()) + layer.y(), lower = 0;
				if (step != 0) {
					double inside = at - Math.floor(at), up = places[i] * layer.cubes();
					lower = Math.floor((up >= 0 && up < inside ? up : inside) / (step * layer.cubes()) + 1e-7F) * (step * layer.cubes());
				}
				expected[i] += layer.height() * number(layer.order(), wrap(x * layer.cubes()) + layer.x(), at, wrap(z * layer.cubes()) + layer.z(), lower) * layer.weight();
			}
		}
		assertEquals(Arrays.toString(expected), Arrays.toString(sums));
	}

	@Test
	void columnsAreLikeSingleNumbers() {
		for (int n = 0; n < 20_000; n++) compare(random.nextInt(3) == 0 ? 0 : random.nextDouble() * 8, 0);
	}

	@Test
	void cliffs() {
		for (int n = 0; n < 20_000; n++) compare(random.nextDouble() * 8, random.nextDouble() * 8 + 0.001);
	}
}
