package dev.pneumono.client.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Something that a player can wear: flat pieces with four corners, all from one picture. Lengths are in blocks. */
final class Shape {
	private static final int CORNER = 5, PIECE = 4 * CORNER + 3;
	private static final String[] SIDES = {"north", "south", "west", "east", "up", "down"};
	/** For each side the corners of a box, from the top left one on around to the left: 1 stands for the far end of that direction. */
	private static final int[][] CORNERS = {
			{1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0}, {0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1}, {0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1},
			{1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0}, {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0}, {0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1}};

	final Identifier picture;
	/** For each piece four times x, y, z, u and v, then the direction that it faces. */
	private float[] pieces = new float[64 * PIECE];
	private int length;

	private Shape(Identifier picture) {
		this.picture = picture;
	}

	static Identifier picture(String name) {
		return Identifier.fromNamespaceAndPath("pneumono", "textures/" + name + ".png");
	}

	/**
	 * A picture as a thin plate, like an item in the hand: every dot that is not see-through has a front, a back, and a side where nothing is next to it.
	 * @param from the first column of it, which is where x is 0
	 * @param to the column after the last one
	 * @param middle the row where y is 0
	 * @param dot how big a dot of the picture is
	 */
	static Shape plate(String name, int from, int to, int middle, float dot, float thick) {
		Shape shape = new Shape(picture(name));
		BufferedImage image;
		try (InputStream file = open("textures/" + name + ".png")) {
			image = ImageIO.read(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		float w = image.getWidth(), h = image.getHeight(), z = thick / 2, right = (to - from) * dot, top = -middle * dot, low = (h - middle) * dot;
		// Both faces are lit from above, like grass and flowers, or white wings would be gray whenever the sun is on the other side.
		shape.add(0, top, z, from / w, 0, 0, low, z, from / w, 1, right, low, z, to / w, 1, right, top, z, to / w, 0, 0, -1, 0);
		shape.add(0, top, -z, from / w, 0, 0, low, -z, from / w, 1, right, low, -z, to / w, 1, right, top, -z, to / w, 0, 0, -1, 0);
		for (int y = 0; y < h; y++) {
			for (int x = from; x < to; x++) {
				if (!solid(image, x, y)) continue;
				float l = (x - from) * dot, r = l + dot, t = (y - middle) * dot, b = t + dot, u = (x + 0.5F) / w, v = (y + 0.5F) / h;
				if (!solid(image, x - 1, y)) shape.flat(l, t, l, b, z, u, v, -1, 0);
				if (!solid(image, x + 1, y)) shape.flat(r, t, r, b, z, u, v, 1, 0);
				if (!solid(image, x, y - 1)) shape.flat(l, t, r, t, z, u, v, 0, -1);
				if (!solid(image, x, y + 1)) shape.flat(l, b, r, b, z, u, v, 0, 1);
			}
		}
		for (int i = 0; i < shape.length; i += PIECE) shape.faceOut(i, i == 0 ? 1 : i == PIECE ? -1 : 0);
		return shape.done();
	}

	/** The game wants to see the corners from the outside in one direction. From the other one it takes a piece for its own back, and lights it from behind. */
	private void faceOut(int piece, float back) {
		float[] p = pieces;
		float ax = p[piece + 5] - p[piece], ay = p[piece + 6] - p[piece + 1], az = p[piece + 7] - p[piece + 2];
		float bx = p[piece + 10] - p[piece], by = p[piece + 11] - p[piece + 1], bz = p[piece + 12] - p[piece + 2];
		float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx;
		if (back != 0 ? z * back < 0 : x * p[piece + 20] + y * p[piece + 21] < 0) turn(piece);
	}

	/** Swaps the second corner with the fourth. */
	private void turn(int piece) {
		for (int i = piece + CORNER; i < piece + 2 * CORNER; i++) {
			float kept = pieces[i];
			pieces[i] = pieces[i + 2 * CORNER];
			pieces[i + 2 * CORNER] = kept;
		}
	}

	private static boolean solid(BufferedImage image, int x, int y) {
		return x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight() && image.getRGB(x, y) >>> 24 > 127;
	}

	/** The side of one dot, in the dot's own color. */
	private void flat(float x1, float y1, float x2, float y2, float z, float u, float v, float nx, float ny) {
		add(x1, y1, -z, u, v, x1, y1, z, u, v, x2, y2, z, u, v, x2, y2, -z, u, v, nx, ny, 0);
	}

	/** Boxes in the format of the game's own block models, all in one picture. */
	static Shape boxes(String model, String picture) {
		Shape shape = new Shape(picture(picture));
		JsonObject json;
		try (InputStreamReader in = new InputStreamReader(open(model), StandardCharsets.UTF_8)) {
			json = JsonParser.parseReader(in).getAsJsonObject();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		for (JsonElement element : json.getAsJsonArray("elements")) shape.box(element.getAsJsonObject());
		return shape.done();
	}

	private void box(JsonObject box) {
		Vector3f[] ends = {vector(box.getAsJsonArray("from")), vector(box.getAsJsonArray("to"))};
		Matrix4f turn = new Matrix4f();
		if (box.get("rotation") instanceof JsonObject rotation) {
			Vector3f around = vector(rotation.getAsJsonArray("origin"));
			String axis = rotation.get("axis").getAsString();
			turn.translate(around).rotate((float) Math.toRadians(rotation.get("angle").getAsFloat()), axis.equals("x") ? 1 : 0, axis.equals("y") ? 1 : 0, axis.equals("z") ? 1 : 0).translate(-around.x, -around.y, -around.z);
		}
		for (int side = 0; side < SIDES.length; side++) {
			if (!(box.getAsJsonObject("faces").get(SIDES[side]) instanceof JsonObject face)) continue;
			JsonArray uv = face.getAsJsonArray("uv");
			int turned = face.has("rotation") ? face.get("rotation").getAsInt() / 90 : 0;
			float[] piece = new float[PIECE];
			Vector3f[] at = new Vector3f[4];
			for (int i = 0; i < 4; i++) {
				int[] c = CORNERS[side];
				at[i] = turn.transformPosition(new Vector3f(ends[c[i * 3]].x, ends[c[i * 3 + 1]].y, ends[c[i * 3 + 2]].z));
				int corner = (i + turned) % 4;
				piece[i * CORNER] = at[i].x / 16;
				piece[i * CORNER + 1] = at[i].y / 16;
				piece[i * CORNER + 2] = at[i].z / 16;
				piece[i * CORNER + 3] = uv.get(corner < 2 ? 0 : 2).getAsFloat() / 16;
				piece[i * CORNER + 4] = uv.get(corner == 0 || corner == 3 ? 1 : 3).getAsFloat() / 16;
			}
			Vector3f faces = at[1].sub(at[0], new Vector3f()).cross(at[2].sub(at[0], new Vector3f()));
			// A box without any depth has sides without any area.
			if (faces.lengthSquared() < 1e-6F) continue;
			faces.normalize();
			piece[PIECE - 3] = faces.x;
			piece[PIECE - 2] = faces.y;
			piece[PIECE - 1] = faces.z;
			add(piece);
		}
	}

	private static Vector3f vector(JsonArray from) {
		return new Vector3f(from.get(0).getAsFloat(), from.get(1).getAsFloat(), from.get(2).getAsFloat());
	}

	private static InputStream open(String name) throws IOException {
		InputStream file = Shape.class.getResourceAsStream("/assets/pneumono/" + name);
		if (file == null) throw new IOException(name + " is missing");
		return file;
	}

	private void add(float... piece) {
		if (length + PIECE > pieces.length) pieces = Arrays.copyOf(pieces, pieces.length * 2);
		System.arraycopy(piece, 0, pieces, length, PIECE);
		length += PIECE;
	}

	private Shape done() {
		pieces = Arrays.copyOf(pieces, length);
		return this;
	}

	/** The same for the other side of the body. A pose that turns things around would turn the light around as well. */
	Shape mirrored() {
		Shape other = new Shape(picture);
		other.pieces = pieces.clone();
		for (int i = 0; i < pieces.length; i += PIECE) {
			for (int corner = 0; corner < 4; corner++) other.pieces[i + corner * CORNER] *= -1;
			other.pieces[i + 4 * CORNER] *= -1;
			other.turn(i);
		}
		return other;
	}

	void draw(PoseStack.Pose pose, VertexConsumer to, int light, int overlay) {
		float[] p = pieces;
		for (int i = 0; i < p.length; i += PIECE) {
			int faces = i + 4 * CORNER;
			for (int at = i; at < faces; at += CORNER) {
				to.addVertex(pose, p[at], p[at + 1], p[at + 2]).setColor(-1).setUv(p[at + 3], p[at + 4]).setOverlay(overlay).setLight(light).setNormal(pose, p[faces], p[faces + 1], p[faces + 2]);
			}
		}
	}
}
