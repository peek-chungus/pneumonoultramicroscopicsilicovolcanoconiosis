package dev.pneumono.core;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuadTilesTest {
	private static final int CORNER = 16;

	/** Clouds of 12 blocks with a bottom and one side each, around the camera, some of them left out. Every corner carries the number of its face. */
	private static ByteBuffer clouds(Random random, int reach, double share) {
		ByteBuffer buffer = ByteBuffer.allocateDirect(4 * reach * reach * 2 * 4 * CORNER).order(ByteOrder.nativeOrder());
		int face = 0;
		for (int x = -reach; x < reach; x++) {
			for (int z = -reach; z < reach; z++) {
				if (random.nextDouble() > share) continue;
				float fromX = x * 12, fromZ = z * 12;
				corners(buffer, face++, fromX, 0, fromZ + 12, fromX, 0, fromZ, fromX + 12, 0, fromZ, fromX + 12, 0, fromZ + 12);
				corners(buffer, face++, fromX + 12, 4, fromZ + 12, fromX + 12, 0, fromZ + 12, fromX + 12, 0, fromZ, fromX + 12, 4, fromZ);
			}
		}
		return buffer.flip();
	}

	private static void corners(ByteBuffer buffer, int face, float... places) {
		for (int i = 0; i < 12; i += 3) buffer.putFloat(places[i]).putFloat(places[i + 1]).putFloat(places[i + 2]).putInt(face);
	}

	/** Turns, then moves the camera, then a normal view of so many degrees up and down. The way the game's own matrices are. */
	private static ByteBuffer view(double turn, double tilt, float x, float y, float z, double degrees, double wide) {
		double focus = 1 / Math.tan(Math.toRadians(degrees) / 2);
		double sy = Math.sin(turn), cy = Math.cos(turn), sx = Math.sin(tilt), cx = Math.cos(tilt);
		double[][] turned = {{cy, 0, sy}, {sx * sy, cx, -sx * cy}, {-cx * sy, sx, cx * cy}};
		double[] moved = {-x, -y, -z};
		float[] rows = new float[16];
		for (int row = 0; row < 3; row++) {
			double by = row == 0 ? focus / wide : row == 1 ? focus : -1;
			int to = row == 2 ? 3 : row;
			double last = 0;
			for (int c = 0; c < 3; c++) {
				rows[c * 4 + to] = (float) (by * turned[row][c]);
				last += turned[row][c] * moved[c];
			}
			rows[12 + to] = (float) (by * last);
		}
		ByteBuffer buffer = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
		for (float f : rows) buffer.putFloat(f);
		return buffer.flip();
	}

	private static boolean cornerOnScreen(ByteBuffer view, ByteBuffer faces, int corner) {
		float x = faces.getFloat(corner), y = faces.getFloat(corner + 4), z = faces.getFloat(corner + 8);
		float[] out = new float[4];
		for (int i = 0; i < 4; i++) out[i] = view.getFloat(i * 4) * x + view.getFloat(16 + i * 4) * y + view.getFloat(32 + i * 4) * z + view.getFloat(48 + i * 4);
		return out[3] > 0 && Math.abs(out[0]) <= out[3] && Math.abs(out[1]) <= out[3];
	}

	@Test
	void nothingIsLostAndNothingMoves() {
		Random random = new Random(1);
		for (int reach : new int[] {0, 1, 5, 40}) {
			ByteBuffer faces = clouds(random, reach, 0.5);
			List<List<Float>> before = byNumber(faces);
			QuadTiles tiles = QuadTiles.sort(faces, CORNER, 96);
			assertEquals(faces.remaining() / 4 / CORNER, tiles.faces());
			assertEquals(before, byNumber(faces));
		}
	}

	/** The places of the corners of each face, by the number that it had at first. */
	private static List<List<Float>> byNumber(ByteBuffer faces) {
		int count = faces.remaining() / 4 / CORNER;
		List<List<Float>> places = new ArrayList<>();
		for (int i = 0; i < count; i++) places.add(null);
		for (int i = 0; i < count; i++) {
			List<Float> face = new ArrayList<>();
			for (int c = 0; c < 4; c++) {
				int at = (i * 4 + c) * CORNER;
				assertEquals(faces.getInt(i * 4 * CORNER + 12), faces.getInt(at + 12), "the corners of a face were torn apart");
				face.addAll(List.of(faces.getFloat(at), faces.getFloat(at + 4), faces.getFloat(at + 8)));
			}
			assertEquals(null, places.set(faces.getInt(i * 4 * CORNER + 12), face), "a face is there twice");
		}
		return places;
	}

	@Test
	void everythingInViewIsFound() {
		Random random = new Random(2);
		for (int round = 0; round < 40; round++) {
			ByteBuffer faces = clouds(random, 5 + random.nextInt(40), 0.2 + random.nextDouble() * 0.6);
			QuadTiles tiles = QuadTiles.sort(faces, CORNER, 12 * (1 + random.nextInt(20)));
			for (int look = 0; look < 20; look++) {
				ByteBuffer view = view(random.nextDouble() * 7, (random.nextDouble() - 0.5) * Math.PI, random.nextFloat() * 100 - 50, random.nextFloat() * 300 - 200,
						random.nextFloat() * 100 - 50, 5 + random.nextInt(140), 0.3 + random.nextDouble() * 2);
				boolean[] drawn = new boolean[tiles.faces()];
				int groups = tiles.look(view);
				for (int g = 0; g < groups; g++) {
					assertTrue(tiles.from(g) < tiles.to(g) && (g == 0 || tiles.from(g) > tiles.to(g - 1)), "groups overlap, or two could have been one");
					Arrays.fill(drawn, tiles.from(g), tiles.to(g), true);
				}
				for (int corner = 0; corner < tiles.faces() * 4; corner++) {
					assertTrue(drawn[corner / 4] || !cornerOnScreen(view, faces, corner * CORNER), "a face in view is not drawn");
				}
			}
		}
	}

	@Test
	void littleIsLeftWhenLookingUp() {
		ByteBuffer faces = clouds(new Random(3), 94, 0.4);
		QuadTiles tiles = QuadTiles.sort(faces, CORNER, 192);
		// From the ground straight up, in a window of 854 by 480
		int groups = tiles.look(view(0, -Math.PI / 2, 5, -100, 5, 70, 854 / 480.0));
		int drawn = 0;
		for (int g = 0; g < groups; g++) drawn += tiles.to(g) - tiles.from(g);
		assertTrue(drawn > 0 && drawn < tiles.faces() / 15, drawn + " of " + tiles.faces());
		assertEquals(0, tiles.look(view(0, Math.PI / 2, 5, -100, 5, 70, 854 / 480.0)), "clouds while looking at the ground");
	}
}
