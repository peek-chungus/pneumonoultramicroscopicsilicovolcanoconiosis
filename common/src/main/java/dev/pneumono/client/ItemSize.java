package dev.pneumono.client;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * How high a dropped item floats depends on its size. For that, the game turns every corner of its model in every frame, which is more than
 * 200 for a sword. Only the outermost ones matter, and they are the same as long as the model is turned the same way. Render thread only.
 */
public final class ItemSize {
	private record Known(Matrix4f turn, Vector3fc[] outermost) {}

	/** Models go away when the game loads its resources again. */
	private static final Map<Vector3fc[], Known> KNOWN = new WeakHashMap<>();

	/** The parts of an item that the game has gone through, and those of them that have a size nobody knows. For {@link Displays}. */
	public static int parts, unknown;

	private ItemSize() {}

	/** The corners that are the farthest to one of the six sides. */
	public static Vector3fc[] outermost(Vector3fc[] corners, Matrix4fc turn) {
		if (corners.length <= 6) return corners;
		Known known = KNOWN.get(corners);
		if (known == null || !known.turn.equals(turn)) KNOWN.put(corners, known = new Known(new Matrix4f(turn), find(corners, turn)));
		return known.outermost;
	}

	private static Vector3fc[] find(Vector3fc[] corners, Matrix4fc turn) {
		int[] low = new int[3], high = new int[3];
		Vector3f[] turned = Arrays.stream(corners).map(corner -> corner.mulPosition(turn, new Vector3f())).toArray(Vector3f[]::new);
		for (int i = 0; i < corners.length; i++) {
			for (int axis = 0; axis < 3; axis++) {
				if (turned[i].get(axis) < turned[low[axis]].get(axis)) low[axis] = i;
				if (turned[i].get(axis) > turned[high[axis]].get(axis)) high[axis] = i;
			}
		}
		Vector3fc[] outermost = new Vector3fc[6];
		for (int axis = 0; axis < 3; axis++) {
			outermost[axis] = corners[low[axis]];
			outermost[axis + 3] = corners[high[axis]];
		}
		return outermost;
	}
}
