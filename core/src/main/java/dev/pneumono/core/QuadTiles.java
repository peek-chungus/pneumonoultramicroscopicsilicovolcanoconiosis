package dev.pneumono.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * A wide and flat layer of faces with four corners each, such as clouds, put in order by square tiles. Then only the tiles in view
 * have to be drawn, and neighbours in one go.
 */
public final class QuadTiles {
	/** Blocks. Tiles that are this little out of view still count as in view, so that rounding never takes one away. */
	private static final float SLACK = 0.5f;

	/** The first face of each tile, and after the last tile the number of all faces. */
	private final int[] first;
	/** For each tile the lowest x, y and z of its corners and then the highest. */
	private final float[] boxes;
	/** The sides of the view: left, right, bottom, top and the plane through the camera. Four numbers each. */
	private final float[] sides = new float[5 * 4];
	/** The first face of each group of tiles in view, and the one after its last. */
	private final int[] groups;
	private int found;

	private QuadTiles(int[] first, float[] boxes) {
		this.first = first;
		this.boxes = boxes;
		groups = new int[first.length + 1];
	}

	/**
	 * Puts the faces in order, right where they are. Faces of the same tile keep their order.
	 *
	 * @param faces every corner starts with its place, as three floats
	 * @param cornerBytes how much memory one corner takes
	 * @param size blocks along each side of a tile
	 */
	public static QuadTiles sort(ByteBuffer faces, int cornerBytes, float size) {
		IntBuffer memory = faces.duplicate().order(ByteOrder.nativeOrder()).asIntBuffer();
		int corner = cornerBytes / 4;
		int face = corner * 4;
		int count = memory.remaining() / face;
		int[] data = new int[count * face];
		memory.get(0, data);

		float[] x = new float[count];
		float[] z = new float[count];
		float lowX = Float.MAX_VALUE, lowZ = Float.MAX_VALUE, highX = -Float.MAX_VALUE, highZ = -Float.MAX_VALUE;
		for (int i = 0; i < count; i++) {
			x[i] = lowest(data, i * face, corner);
			z[i] = lowest(data, i * face + 2, corner);
			lowX = Math.min(lowX, x[i]);
			lowZ = Math.min(lowZ, z[i]);
			highX = Math.max(highX, x[i]);
			highZ = Math.max(highZ, z[i]);
		}
		int columns = count == 0 ? 0 : (int) ((highX - lowX) / size) + 1;
		int rows = count == 0 ? 0 : (int) ((highZ - lowZ) / size) + 1;
		int[] tile = new int[count];
		int[] first = new int[columns * rows + 1];
		for (int i = 0; i < count; i++) {
			tile[i] = (int) ((x[i] - lowX) / size) * rows + (int) ((z[i] - lowZ) / size);
			first[tile[i] + 1]++;
		}
		for (int i = 1; i < first.length; i++) first[i] += first[i - 1];

		float[] boxes = new float[columns * rows * 6];
		for (int i = 0; i < boxes.length; i += 6) {
			Arrays.fill(boxes, i, i + 3, Float.MAX_VALUE);
			Arrays.fill(boxes, i + 3, i + 6, -Float.MAX_VALUE);
		}
		int[] next = first.clone();
		for (int i = 0; i < count; i++) {
			memory.put(next[tile[i]]++ * face, data, i * face, face);
			for (int c = 0; c < face; c += corner) {
				for (int axis = 0; axis < 3; axis++) {
					float place = Float.intBitsToFloat(data[i * face + c + axis]);
					int box = tile[i] * 6 + axis;
					boxes[box] = Math.min(boxes[box], place);
					boxes[box + 3] = Math.max(boxes[box + 3], place);
				}
			}
		}
		return new QuadTiles(first, boxes);
	}

	private static float lowest(int[] data, int at, int corner) {
		float low = Float.intBitsToFloat(data[at]);
		for (int c = 1; c < 4; c++) low = Math.min(low, Float.intBitsToFloat(data[at + c * corner]));
		return low;
	}

	/**
	 * Finds the tiles in view.
	 *
	 * @param view what turns a corner's place into one on the screen: sixteen floats, column after column, as for the graphics card
	 * @return how many groups of neighbours there are to draw
	 */
	public int look(ByteBuffer view) {
		for (int i = 0; i < 4; i++) {
			int column = view.position() + i * 16;
			float right = view.getFloat(column), up = view.getFloat(column + 4), ahead = view.getFloat(column + 12);
			sides[i] = ahead + right;
			sides[4 + i] = ahead - right;
			sides[8 + i] = ahead + up;
			sides[12 + i] = ahead - up;
			sides[16 + i] = ahead;
		}
		found = 0;
		for (int tile = 0; tile < first.length - 1; tile++) {
			int from = first[tile];
			int to = first[tile + 1];
			if (from == to || !inView(tile * 6)) continue;
			if (found > 0 && groups[found * 2 - 1] == from) groups[found * 2 - 1] = to;
			else {
				groups[found * 2] = from;
				groups[found++ * 2 + 1] = to;
			}
		}
		return found;
	}

	/** Takes everything, in view or not. It is one group, or none if there are no faces. */
	public int takeAll() {
		groups[0] = 0;
		groups[1] = faces();
		return found = faces() == 0 ? 0 : 1;
	}

	/** Not in view if all of it is on the wrong side of one of the sides. Can say yes for a tile near a corner of the view that is not. */
	private boolean inView(int box) {
		for (int s = 0; s < sides.length; s += 4) {
			float x = sides[s], y = sides[s + 1], z = sides[s + 2];
			float most = x * boxes[x > 0 ? box + 3 : box] + y * boxes[y > 0 ? box + 4 : box + 1] + z * boxes[z > 0 ? box + 5 : box + 2] + sides[s + 3];
			if (most < -SLACK) return false;
		}
		return true;
	}

	/** The first face of a group that the last look has found. */
	public int from(int group) {
		return groups[group * 2];
	}

	/** The one after the last face of that group. */
	public int to(int group) {
		return groups[group * 2 + 1];
	}

	/** All of them, also those out of view. */
	public int faces() {
		return first[first.length - 1];
	}
}
