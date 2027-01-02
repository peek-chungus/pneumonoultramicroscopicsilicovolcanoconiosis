package dev.pneumono.core.skin;

/** Draws a whole character from a skin, seen a little from the side and from above. It needs no graphics card, so many can be made at once in the background. */
public final class SkinDrawing {
	/** How high the character is, in pixels of its skin, and the room that the turned boxes need. */
	private static final float HEIGHT = 35.5F, MIDDLE = 15.6F;
	private static final float TURN = (float) Math.toRadians(28), TILT = (float) Math.toRadians(12);
	/** The game throws away what is less visible than this. */
	private static final int SHOWS = 26;
	/** In each direction, for smooth edges. */
	private static final int SAMPLES = 2;
	/** From the front. The light comes from there and from above. */
	private static final float[] LIGHT = {0.72F, 0.86F, 1, 0.8F, 1.08F, 0.6F};
	private static final int WEST = 0, EAST = 1, SOUTH = 2, NORTH = 3, UP = 4, DOWN = 5;

	/** A box in the space of the character: to the viewer's right, up, and to the viewer. {@code u} and {@code v} is where its picture starts in the skin. */
	private record Box(float x, float y, float z, int width, int height, int depth, int u, int v, float more) {}

	private SkinDrawing() {}

	private static Box[] boxes(boolean slim) {
		int arm = slim ? 3 : 4;
		float in = 0.25F, hat = 0.5F;
		return new Box[] {
				new Box(-4, 24, -4, 8, 8, 8, 0, 0, 0), new Box(-4, 12, -2, 8, 12, 4, 16, 16, 0),
				// The right arm of the character is on the left.
				new Box(-4 - arm, 12, -2, arm, 12, 4, 40, 16, 0), new Box(4, 12, -2, arm, 12, 4, 32, 48, 0),
				new Box(-4, 0, -2, 4, 12, 4, 0, 16, 0), new Box(0, 0, -2, 4, 12, 4, 16, 48, 0),
				new Box(-4, 24, -4, 8, 8, 8, 32, 0, hat), new Box(-4, 12, -2, 8, 12, 4, 16, 32, in),
				new Box(-4 - arm, 12, -2, arm, 12, 4, 40, 32, in), new Box(4, 12, -2, arm, 12, 4, 48, 48, in),
				new Box(-4, 0, -2, 4, 12, 4, 0, 32, in), new Box(0, 0, -2, 4, 12, 4, 0, 48, in)};
	}

	/** Dots from the top left one on, each as opacity, blue, green and red. */
	public static int[] draw(SkinImage skin, boolean slim, int width, int height) {
		Box[] boxes = boxes(slim);
		int[] out = new int[width * height];
		float size = Math.min(height / HEIGHT, width / (HEIGHT * 0.55F));
		double sinTurn = Math.sin(TURN), cosTurn = Math.cos(TURN), sinTilt = Math.sin(TILT), cosTilt = Math.cos(TILT);
		// The way that the viewer looks, in the space of the character.
		float[] way = {(float) (-sinTurn * cosTilt), (float) -sinTilt, (float) (-cosTurn * cosTilt)}, from = new float[3];
		for (int row = 0; row < height; row++) {
			for (int column = 0; column < width; column++) {
				int alpha = 0, red = 0, green = 0, blue = 0;
				for (int s = 0; s < SAMPLES * SAMPLES; s++) {
					double x = (column + (s % SAMPLES + 0.5) / SAMPLES - width / 2.0) / size, y = (height / 2.0 - row - (s / SAMPLES + 0.5) / SAMPLES) / size;
					// A point on the picture, and then 50 steps back to the viewer.
					double back = 50, up = y * cosTilt + back * sinTilt, front = back * cosTilt - y * sinTilt;
					from[0] = (float) (x * cosTurn + front * sinTurn);
					from[1] = (float) up + MIDDLE;
					from[2] = (float) (front * cosTurn - x * sinTurn);
					int color = hit(skin, boxes, from, way);
					if (color >>> 24 == 0) continue;
					alpha++;
					red += color >> 16 & 255;
					green += color >> 8 & 255;
					blue += color & 255;
				}
				if (alpha > 0) out[row * width + column] = 255 * alpha / (SAMPLES * SAMPLES) << 24 | blue / alpha << 16 | green / alpha << 8 | red / alpha;
			}
		}
		return out;
	}

	/** The color of what is in front here. Half see-through pixels count as solid. */
	private static int hit(SkinImage skin, Box[] boxes, float[] from, float[] way) {
		float nearest = Float.MAX_VALUE;
		int color = 0;
		for (Box box : boxes) {
			float enter = -Float.MAX_VALUE, leave = Float.MAX_VALUE;
			int in = 0, out = 0;
			for (int axis = 0; axis < 3; axis++) {
				float low = (axis == 0 ? box.x : axis == 1 ? box.y : box.z) - box.more, high = low + 2 * box.more + (axis == 0 ? box.width : axis == 1 ? box.height : box.depth);
				float one = (low - from[axis]) / way[axis], two = (high - from[axis]) / way[axis];
				if (Math.min(one, two) > enter) {
					enter = Math.min(one, two);
					in = side(axis, two < one);
				}
				if (Math.max(one, two) < leave) {
					leave = Math.max(one, two);
					out = side(axis, two > one);
				}
			}
			if (enter > leave) continue;
			// Through a gap in the outer layer, its far side shows from within.
			for (int pass = 0; pass < (box.more > 0 ? 2 : 1); pass++) {
				float at = pass == 0 ? enter : leave;
				if (at >= nearest) break;
				int side = pass == 0 ? in : out, pixel = pixel(skin, box, side, from[0] + way[0] * at, from[1] + way[1] * at, from[2] + way[2] * at);
				if (pixel >>> 24 < SHOWS) continue;
				nearest = at;
				color = lit(pixel, LIGHT[side]);
				break;
			}
		}
		return color;
	}

	private static int side(int axis, boolean high) {
		return axis == 0 ? high ? EAST : WEST : axis == 1 ? high ? UP : DOWN : high ? SOUTH : NORTH;
	}

	private static int pixel(SkinImage skin, Box box, int side, float x, float y, float z) {
		float whole = 2 * box.more;
		int right = part(x - box.x + box.more, box.width + whole, box.width), down = box.height - 1 - part(y - box.y + box.more, box.height + whole, box.height), front = part(z - box.z + box.more, box.depth + whole, box.depth);
		int d = box.depth, w = box.width;
		return switch (side) {
			case WEST -> skin.pixel(box.u + front, box.v + d + down);
			case SOUTH -> skin.pixel(box.u + d + right, box.v + d + down);
			case EAST -> skin.pixel(box.u + d + w + d - 1 - front, box.v + d + down);
			case NORTH -> skin.pixel(box.u + d + w + d + w - 1 - right, box.v + d + down);
			case UP -> skin.pixel(box.u + d + right, box.v + front);
			default -> skin.pixel(box.u + d + w + right, box.v + front);
		};
	}

	private static int part(float at, float length, int parts) {
		return Math.clamp((int) (at / length * parts), 0, parts - 1);
	}

	private static int lit(int color, float light) {
		return 0xFF000000 | Math.min(255, (int) ((color >> 16 & 255) * light)) << 16 | Math.min(255, (int) ((color >> 8 & 255) * light)) << 8 | Math.min(255, (int) ((color & 255) * light));
	}
}
