package dev.pneumono.core;

import dev.pneumono.core.Cover.Check;
import dev.pneumono.core.Cover.Rule;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoverTest {
	private static final int LOWEST = -12, HIGHEST = 15;

	private static final class Block extends Cover.Rock<String> {
		private final double[] noises = new double[3], chances = new double[3];
		private final String[] others = new String[4];
		private double extra;
		private int biome, asked;
		private boolean steep, cold;

		@Override
		protected double noise(int number) {
			return noises[number];
		}

		@Override
		protected double extraDepth() {
			return extra;
		}

		@Override
		protected double chance(int number) {
			return chances[number];
		}

		@Override
		protected Object biome() {
			asked++;
			return biome;
		}

		@Override
		protected boolean isSteep() {
			return steep;
		}

		@Override
		protected boolean isCold() {
			return cold;
		}

		@Override
		protected String other(int number) {
			return others[number];
		}
	}

	@Test
	void everyAnswerIsThatOfTheWholeList() {
		Random random = new Random(3);
		int answers = 0, inside = 0;
		for (int round = 0; round < 3000; round++) {
			int[] limits = {random.nextInt(LOWEST, HIGHEST), random.nextInt(LOWEST, HIGHEST)};
			IntPredicate heights = y -> y >= limits[0] && y <= limits[1];
			Rule<String> rules = rule(random, 5, heights);
			Set<Integer> biomes = new HashSet<>(IntStream.range(0, random.nextInt(4)).mapToObj(n -> random.nextInt(5)).toList());
			Cover<String> cover = new Cover<>(rules, biomes, LOWEST, HIGHEST);
			for (int column = 0; column < 10; column++) {
				Block block = new Block();
				block.depth = random.nextInt(-1, 6);
				block.extra = random.nextDouble() * 2.4 - 1.2;
				block.steep = random.nextBoolean();
				block.surface = Cover.hasSurface(rules) ? random.nextInt(LOWEST - 3, HIGHEST + 3) : Integer.MIN_VALUE;
				cover.start(block);
				for (int n = 0; n < 30; n++) {
					block.y = random.nextInt(LOWEST - 1, HIGHEST + 2);
					block.above = 1 + random.nextInt(random.nextInt(1, 40));
					block.below = 1 + random.nextInt(random.nextInt(1, 40));
					block.water = random.nextBoolean() ? Cover.DRY : block.y + block.above + random.nextInt(12);
					block.biome = biomes.isEmpty() ? random.nextInt(5) : List.copyOf(biomes).get(random.nextInt(biomes.size()));
					block.cold = random.nextBoolean();
					for (int i = 0; i < 3; i++) {
						block.noises[i] = random.nextDouble() * 2 - 1;
						block.chances[i] = random.nextDouble();
					}
					block.others[0] = random.nextBoolean() ? "bands" : null;
					block.others[1] = "always";
					block.others[2] = heights.test(block.y) && random.nextBoolean() ? "vein" : null;
					String all = rules.ask(block);
					assertEquals(all, cover.ask(block));
					if (all != null) answers++;
					if (block.above > 20 && block.below > 20) inside++;
				}
			}
		}
		assertTrue(answers > 100_000 && inside > 10_000, answers + " answers, " + inside + " of them inside of the rock");
	}

	private static Rule<String> rule(Random random, int depth, IntPredicate heights) {
		return switch (depth == 0 ? random.nextInt(5) : random.nextInt(5, 9)) {
			case 0, 1 -> Cover.block(String.valueOf((char) ('a' + random.nextInt(26))));
			case 2 -> Cover.other(0, false, y -> true);
			case 3 -> Cover.other(1, true, y -> true);
			case 4 -> Cover.other(2, false, heights);
			case 5 -> Cover.first(IntStream.range(0, random.nextInt(1, 6)).mapToObj(n -> rule(random, random.nextInt(depth), heights)).toList());
			default -> Cover.when(check(random), rule(random, random.nextInt(depth), heights));
		};
	}

	private static Check check(Random random) {
		int y = random.nextInt(LOWEST - 1, HIGHEST + 2), perDepth = random.nextInt(3) == 0 ? random.nextInt(-2, 3) : 0;
		return switch (random.nextInt(14)) {
			case 0, 1, 2 -> Cover.close(random.nextInt(-1, 3), random.nextBoolean(), random.nextInt(3) == 0 ? random.nextInt(1, 20) : 0, random.nextInt(3) == 0);
			case 3, 4 -> Cover.inBiome(new HashSet<>(IntStream.range(0, random.nextInt(1, 4)).mapToObj(n -> random.nextInt(5)).toList()));
			case 5 -> Cover.fading(random.nextInt(3), y, y + random.nextInt(1, 6));
			case 6 -> Cover.high(y, perDepth, random.nextInt(3) == 0);
			case 7 -> Cover.outOfWater(random.nextInt(-6, 1), perDepth, random.nextBoolean());
			case 8 -> Cover.noise(random.nextInt(3), -0.5, 0.3);
			case 9 -> Cover.STEEP;
			case 10 -> Cover.COLD;
			case 11 -> Cover.BARE;
			case 12 -> Cover.NEAR_SURFACE;
			default -> Cover.not(check(random));
		};
	}

	/** A small overworld: grass and dirt in the plains, sand in the desert, and deepslate below. */
	@Test
	void onlyTheRulesThatMatterAreLeft() {
		Check floor = Cover.close(0, false, 0, false), underFloor = Cover.close(0, true, 0, false);
		Rule<String> rules = Cover.first(List.of(
				Cover.when(Cover.fading(0, -12, -10), Cover.block("bedrock")),
				Cover.when(Cover.NEAR_SURFACE, Cover.first(List.of(
						Cover.when(Cover.inBiome(Set.of("desert")), Cover.when(underFloor, Cover.block("sand"))),
						Cover.when(floor, Cover.block("grass")),
						Cover.when(underFloor, Cover.block("dirt"))))),
				Cover.when(Cover.fading(1, -2, 2), Cover.block("deepslate"))));
		Cover<String> plains = new Cover<>(rules, Set.of("plains"), LOWEST, HIGHEST);
		assertNull(plains.deep(5));
		assertEquals("deepslate", plains.deep(-5).only());
		assertEquals("bedrock", plains.deep(-12).only());
		assertSame(plains.deep(-5), plains.deep(-6));
		assertNull(plains.deep(0).only());

		Block block = new Block();
		block.depth = 3;
		block.surface = 4;
		block.water = Cover.DRY;
		plains.start(block);
		StringBuilder column = new StringBuilder();
		for (block.y = 10; block.y > 0; block.y--) {
			block.above = 11 - block.y;
			block.below = 20;
			block.chances[1] = 1;
			column.append(plains.ask(block)).append(' ');
		}
		assertEquals("grass dirt dirt dirt null null null null null null ", column.toString());
		assertEquals(0, block.asked, "Nobody has to know the biome where there is only one");
		assertTrue(Cover.hasSurface(rules));
	}
}
