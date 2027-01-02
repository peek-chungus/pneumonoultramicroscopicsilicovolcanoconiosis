package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiddenLandTest {
	private static final long MILLIS = 1_000_000;
	private static final int DISTANCE = 2;
	/** What is closer to the eyes than this many blocks isn't drawn. */
	private static final double NEAR = 0.09;

	/** What the client does with it: it loads the parts around the player, and makes lists of what to draw. */
	private static final class Player {
		final Queue<Runnable> helper = new ArrayDeque<>();
		/** The world, and what of it is drawn by now. */
		final TestWorld world, land;
		final HiddenLand hidden;
		final BitSet loaded = new BitSet(), list = new BitSet();
		double x, y, z, sway;
		long now;
		int lists;
		boolean newLand;

		Player(TestWorld world, double x, double y, double z) {
			this(world, x, y, z, null);
		}

		/** Without a thread, the helper only works when it is told to. */
		Player(TestWorld world, double x, double y, double z, ExecutorService thread) {
			this.world = world;
			land = new TestWorld(world.width, world.height);
			hidden = new HiddenLand(DISTANCE, 0, world.height, look -> {
				if (thread == null) {
					helper.add(look);
				} else {
					Future<?> done = thread.submit(look);
					helper.add(() -> {
						try {
							done.get();
						} catch (InterruptedException | ExecutionException e) {
							throw new AssertionError(e);
						}
					});
				}
			}, now);
			this.x = x;
			this.y = y;
			this.z = z;
		}

		boolean around(int part) {
			return Math.abs(part % world.width - ((int) x >> 4)) <= DISTANCE && Math.abs(part / world.width / world.height - ((int) z >> 4)) <= DISTANCE;
		}

		void leave(int part) {
			hidden.gone(part % world.width, part / world.width % world.height, part / world.width / world.height);
			loaded.clear(part);
			land.solid[part] = new long[64];
			land.drawn[part] = new long[64];
			land.finish(part);
		}

		/** Makes new faces for this part. */
		void build(int part) {
			land.solid[part] = world.solid[part].clone();
			land.drawn[part] = world.drawn[part].clone();
			land.finish(part);
			hidden.put(land.parts[part]);
			if (!loaded.get(part)) newLand = true;
			loaded.set(part);
		}

		void buildAll() {
			for (int part = 0; part < world.parts.length; part++) if (around(part)) build(part);
		}

		void frame(long millis) {
			now += millis * MILLIS;
			boolean search = hidden.frame(new double[] {x, y, z}, new double[] {sway, sway, sway}, new double[] {NEAR, NEAR, NEAR}, now);
			if (!search && !newLand) return;
			newLand = false;
			hidden.leaveOutNothing();
			hidden.list();
			lists++;
			list.clear();
			list.or(loaded);
			for (int part = loaded.nextSetBit(0); part >= 0; part = loaded.nextSetBit(part + 1)) {
				if (hidden.hides(part % world.width, part / world.width % world.height, part / world.width / world.height)) list.clear(part);
			}
		}

		void help() {
			while (!helper.isEmpty()) helper.poll().run();
		}

		void rest() {
			for (int i = 0; i < 40; i++) {
				frame(10);
				help();
			}
		}

		/** Whether a block is so close to the eyes that they can look into it. */
		boolean touchesBlock() {
			double more = sway + NEAR;
			for (int i = 0; i < 8; i++) {
				if (land.is(land.solid, (int) Math.floor(x + (i & 1) * 2 * more - more), (int) Math.floor(y + (i >> 1 & 1) * 2 * more - more), (int) Math.floor(z + (i >> 2) * 2 * more - more))) return true;
			}
			return false;
		}

		boolean draws(int x, int y, int z) {
			return list.get((z * world.height + y) * world.width + x);
		}
	}

	@Test
	void whatIsInSightIsDrawnInEveryFrame() {
		play(new Random(9), null);
	}

	/** The same with a real helper, that looks while the blocks change. */
	@Test
	void whatIsInSightIsDrawnWhileTheHelperLooks() {
		try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
			play(new Random(10), thread);
		}
	}

	/** Somebody walks, jumps, flies and builds while the world loads. Whatever is in sight has to be in the list in every single frame. */
	private static void play(Random random, ExecutorService thread) {
		long drawn = 0, loaded = 0;
		for (int kind = 1; kind < 5; kind++) {
			TestWorld world = TestWorld.random(random, 8, 3, kind);
			Player player = new Player(world, 64 + random.nextInt(-20, 20), 0, 64 + random.nextInt(-20, 20), thread);
			player.y = ground(world, player.x, player.z);
			double speedX = 0, speedY = 0, speedZ = 0;
			int helps = random.nextInt(1, 8), builds = random.nextInt(1, 30), changes = random.nextInt(1, 40);
			long[] found = new long[3];
			double[] from = new double[3], to = new double[3];
			for (int frame = 0; frame < 150; frame++) {
				if (random.nextInt(helps) == 0) player.help();
				for (int part = 0; part < world.parts.length; part++) {
					if (player.loaded.get(part) && !player.around(part)) player.leave(part);
					else if (!player.loaded.get(part) && player.around(part) && random.nextInt(builds) == 0) player.build(part);
				}
				if (random.nextInt(changes) == 0) {
					int x = (int) player.x + random.nextInt(-9, 10), y = (int) player.y + random.nextInt(-6, 7), z = (int) player.z + random.nextInt(-9, 10);
					for (int i = random.nextInt(1, 5); i > 0; i--) {
						if (!world.has(x, y, z)) continue;
						int block = random.nextInt(5);
						if (block < 3) world.clear(x, y, z);
						else world.put(block == 3 ? world.solid : world.drawn, x, y, z);
						if (player.loaded.get(world.part(x, y, z))) player.build(world.part(x, y, z));
						x += random.nextInt(-1, 2);
						z += random.nextInt(-1, 2);
					}
				}
				int millis = random.nextInt(1, 25);
				switch (random.nextInt(60)) {
					case 0, 1 -> speedX = speedY = speedZ = 0;
					case 2 -> {
						speedX = random.nextGaussian() * 5;
						speedZ = random.nextGaussian() * 5;
					}
					case 3 -> speedY = 8;
					case 4, 5, 6 -> {
						player.y = ground(world, player.x, player.z);
						speedY = 0;
					}
					case 7 -> speedX = speedY = speedZ = random.nextGaussian() * 15;
					default -> {
					}
				}
				player.x = Math.clamp(player.x + speedX * millis / 1000, 40, 88);
				player.y = Math.clamp(player.y + speedY * millis / 1000, -5, 60);
				player.z = Math.clamp(player.z + speedZ * millis / 1000, 40, 88);
				player.sway = speedX == 0 ? 0 : random.nextDouble() * 0.1;
				player.frame(millis);

				BitSet lacks = (BitSet) player.loaded.clone();
				lacks.andNot(player.list);
				if (player.touchesBlock()) {
					assertTrue(lacks.isEmpty(), "land " + kind + ", frame " + frame + ": " + lacks + " left out while the eyes look into a block");
					continue;
				}
				from[0] = player.x + player.sway * random.nextDouble(-1, 1);
				from[1] = player.y + player.sway * random.nextDouble(-1, 1);
				from[2] = player.z + player.sway * random.nextDouble(-1, 1);
				Arrays.fill(found, 0);
				for (int line = 0; line < 300; line++) {
					for (int a = 0; a < 3; a++) to[a] = random.nextGaussian();
					player.land.along(from, to, found);
				}
				lacks.and(BitSet.valueOf(found));
				assertTrue(lacks.isEmpty(), "land " + kind + ", frame " + frame + ": " + lacks + " in sight from " + player.x + " " + player.y + " " + player.z);
				drawn += player.list.cardinality();
				loaded += player.loaded.cardinality();
			}
		}
		// Much of these small worlds is in sight, and something changes all the time. But if nothing was left out, this test would be worth nothing.
		assertTrue(drawn < loaded * 0.95, drawn + " of " + loaded + " parts were drawn");
	}

	/** Where the eyes are if you stand there. */
	private static double ground(TestWorld world, double x, double z) {
		int y = world.blocks[1] - 1;
		while (y >= 0 && !world.is(world.solid, (int) x, y, (int) z)) y--;
		return y + 2.62;
	}

	/** Flat stone with a cave under it. */
	private static Player onStone() {
		TestWorld world = new TestWorld(5, 3);
		for (int z = 0; z < 80; z++) for (int x = 0; x < 80; x++) for (int y = 0; y < 30; y++) if (y != 8) world.put(world.solid, x, y, z);
		Player player = new Player(world, 40.5, 33, 40.5);
		player.buildAll();
		return player;
	}

	@Test
	void afterAShortRestOneCloseLookIsEnough() {
		Player player = onStone();
		player.frame(1);
		assertTrue(player.draws(2, 0, 2), "nothing is known yet");
		player.rest();
		assertFalse(player.draws(2, 0, 2));
		assertTrue(player.draws(2, 1, 2));

		int lists = player.lists;
		for (int i = 0; i < 1000; i++) {
			player.frame(10);
			assertTrue(player.helper.isEmpty(), "looks again although nothing happened");
		}
		assertEquals(lists, player.lists);
	}

	@Test
	void aNewHoleInTheGroundIsSeenAtOnce() {
		Player player = onStone();
		player.rest();
		for (int y = 9; y < 30; y++) player.world.clear(40, y, 40);
		player.build(player.world.part(40, 20, 40));
		player.frame(1);
		assertTrue(player.draws(2, 0, 2));
		assertTrue(player.draws(0, 0, 0), "nobody knows yet how far you can look");
		player.rest();
		assertTrue(player.draws(2, 0, 2));
		assertFalse(player.draws(0, 0, 0));
	}

	/** The game does not draw what is right in front of the eyes. Whoever touches a wall with them looks through it. */
	@Test
	void eyesThatTouchABlockSeeEverything() {
		Player player = onStone();
		player.rest();
		assertFalse(player.draws(2, 0, 2));
		player.y = 30 + NEAR + 0.01;
		player.rest();
		assertFalse(player.draws(2, 0, 2));
		player.y = 30 + NEAR - 0.01;
		player.frame(1);
		assertTrue(player.draws(2, 0, 2));
		player.rest();
		assertTrue(player.draws(2, 0, 2));
	}

	/** Water, redstone and plants change all the time. That must not cost anything. */
	@Test
	void changesThatHideNothingDoNotMatter() {
		Player player = onStone();
		player.world.put(player.world.drawn, 30, 8, 30);
		player.build(player.world.part(30, 8, 30));
		player.rest();
		int lists = player.lists;
		for (int i = 0; i < 100; i++) {
			// The same lines of blocks have something in them before and after.
			if (i % 2 == 0) player.world.clear(20, 5, 20);
			else player.world.put(player.world.solid, 20, 5, 20);
			player.build(player.world.part(20, 5, 20));
			if (i % 2 == 0) player.world.clear(38, 30, 42);
			else player.world.put(player.world.drawn, 38, 30, 42);
			player.build(player.world.part(38, 30, 42));
			player.frame(10);
			assertTrue(player.helper.isEmpty());
			assertFalse(player.draws(1, 0, 1));
		}
		assertEquals(lists, player.lists);
	}

	/** A piston in the wall that you look at. With every push the land behind it could come into sight. */
	@Test
	void nobodyHidesBehindBlocksThatComeAndGo() {
		Player player = onStone();
		player.rest();
		int looks = 0, lists = player.lists;
		for (int i = 0; i < 400; i++) {
			if (i % 10 == 0) player.world.clear(40, 29, 40);
			else if (i % 10 == 5) player.world.put(player.world.solid, 40, 29, 40);
			player.build(player.world.part(40, 29, 40));
			player.frame(10);
			looks += player.helper.size();
			player.help();
			if (i > 50) assertTrue(player.draws(2, 0, 2), "the stone above it could be gone");
			if (i > 50) assertFalse(player.draws(0, 0, 0), "nobody can look that far through one part");
		}
		assertTrue(looks <= 20, looks + " looks in 4 seconds");
		assertTrue(player.lists - lists <= 20, player.lists - lists + " lists in 4 seconds");

		for (int i = 0; i < 60; i++) {
			player.frame(100);
			player.help();
		}
		player.world.put(player.world.solid, 20, 30, 20);
		player.build(player.world.part(20, 30, 20));
		player.rest();
		assertFalse(player.draws(2, 0, 2), "it is quiet again");
	}

	@Test
	void walkingOnStoneNeverShowsTheCave() {
		Player player = onStone();
		player.rest();
		int seen = 0, looks = 0;
		for (int i = 0; i < 200; i++) {
			player.x += 0.043 * (i < 100 ? 1 : -1);
			player.frame(10);
			looks += player.helper.size();
			player.help();
			if (player.draws(2, 0, 2)) seen++;
		}
		assertTrue(seen <= 10, "in " + seen + " of 200 frames");
		assertTrue(looks <= 14, looks + " looks in 2 seconds");
	}
}
