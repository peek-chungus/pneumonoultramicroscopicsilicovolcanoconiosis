package dev.pneumono.client.waypoint;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Waypoint;
import dev.pneumono.core.WaypointShape;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the waypoints of the world that the player is in: see-through sides and bright edges. Far ones come closer on a straight line to
 * the camera and get smaller on the way, so they look the same but are never behind the fog or the end of the view. Render thread only.
 */
public final class WaypointDrawing {
	/** From here on they come closer. */
	private static final double FAR = 48;
	/** How big the smallest one looks there, in blocks. */
	private static final double SMALLEST = 1;
	private static final int SIDE_ALPHA = 72;

	private static final List<Waypoint> SHOWN = new ArrayList<>();
	private static Vec3 camera = Vec3.ZERO;
	private static float lineWidth;
	/** How the waypoint that is being drawn gets to the screen: times this, plus that. */
	private static double scale, addX, addY, addZ;

	private WaypointDrawing() {}

	public static boolean throughWalls() {
		return Modules.WAYPOINTS.throughWalls.get();
	}

	/** Finds out what there is to draw in this frame, and returns whether that is anything. */
	public static boolean prepare() {
		SHOWN.clear();
		if (!Modules.WAYPOINTS.on() || Game.hudHidden()) return false;
		for (Waypoint w : Modules.WAYPOINTS.here()) if (w.shown()) SHOWN.add(w);
		if (SHOWN.isEmpty()) return false;
		camera = Game.cameraPlace();
		lineWidth = Math.max(2, Minecraft.getInstance().getWindow().getHeight() / 400F);
		return true;
	}

	private static double away(double at, double low, double high) {
		return at < low ? low - at : at > high ? at - high : 0;
	}

	private static void aim(WaypointShape s) {
		scale = 1;
		double grow = 1;
		if (throughWalls()) {
			double x = away(camera.x, s.lowX, s.highX), y = away(camera.y, s.lowY, s.highY), z = away(camera.z, s.lowZ, s.highZ), distance = Math.sqrt(x * x + y * y + z * z);
			if (distance > FAR) {
				scale = FAR / distance;
				int widest = Math.max(s.highX - s.lowX, Math.max(s.highY - s.lowY, s.highZ - s.lowZ));
				grow = Math.max(1, SMALLEST / (widest * scale));
			}
		}
		// It grows around its middle.
		addX = ((s.lowX + s.highX) / 2.0 * (1 - grow) - camera.x) * scale;
		addY = ((s.lowY + s.highY) / 2.0 * (1 - grow) - camera.y) * scale;
		addZ = ((s.lowZ + s.highZ) / 2.0 * (1 - grow) - camera.z) * scale;
		scale *= grow;
	}

	/** Where the camera is from this coordinate: above 0 if it is further up the axis. */
	private static boolean above(int axis, int at) {
		return at * scale + (axis == 0 ? addX : axis == 1 ? addY : addZ) < 0;
	}

	public static void sides(PoseStack.Pose pose, VertexConsumer out) {
		for (Waypoint w : SHOWN) {
			WaypointShape shape = w.shape();
			aim(shape);
			int color = SIDE_ALPHA << 24 | w.tint().rgb;
			int[] all = shape.sides;
			for (int i = 0; i < all.length; i += WaypointShape.SIDE) {
				int axis = all[i], x = all[i + 2], y = all[i + 3], z = all[i + 4], length = all[i + 5];
				// Only the sides that look at the player, or the color would be there twice.
				if (above(axis, axis == 0 ? x : axis == 1 ? y : z) != (all[i + 1] == 1)) continue;
				int alongX = axis == 2 ? length : 0, alongY = axis == 0 ? length : 0, alongZ = axis == 1 ? length : 0;
				int widthX = axis == 1 ? 1 : 0, widthY = axis == 2 ? 1 : 0, widthZ = axis == 0 ? 1 : 0;
				corner(pose, out, x, y, z).setColor(color);
				corner(pose, out, x + alongX, y + alongY, z + alongZ).setColor(color);
				corner(pose, out, x + alongX + widthX, y + alongY + widthY, z + alongZ + widthZ).setColor(color);
				corner(pose, out, x + widthX, y + widthY, z + widthZ).setColor(color);
			}
		}
	}

	public static void edges(PoseStack.Pose pose, VertexConsumer out) {
		for (Waypoint w : SHOWN) {
			WaypointShape shape = w.shape();
			aim(shape);
			int color = 0xFF000000 | w.tint().rgb;
			int[] all = shape.edges;
			for (int i = 0; i < all.length; i += WaypointShape.EDGE) {
				int axis = all[i], x = all[i + 1], y = all[i + 2], z = all[i + 3], length = all[i + 4], next = all[i + 5];
				boolean first = above((axis + 1) % 3, axis == 0 ? y : axis == 1 ? z : x), second = above((axis + 2) % 3, axis == 0 ? z : axis == 1 ? x : y);
				// Not the ones at the back.
				if ((next & (first ? WaypointShape.FIRST_UP : WaypointShape.FIRST_DOWN)) == 0 && (next & (second ? WaypointShape.SECOND_UP : WaypointShape.SECOND_DOWN)) == 0) continue;
				int dx = axis == 0 ? 1 : 0, dy = axis == 1 ? 1 : 0, dz = axis == 2 ? 1 : 0;
				corner(pose, out, x, y, z).setColor(color).setNormal(pose, dx, dy, dz).setLineWidth(lineWidth);
				corner(pose, out, x + dx * length, y + dy * length, z + dz * length).setColor(color).setNormal(pose, dx, dy, dz).setLineWidth(lineWidth);
			}
		}
	}

	private static VertexConsumer corner(PoseStack.Pose pose, VertexConsumer out, int x, int y, int z) {
		return out.addVertex(pose, (float) (x * scale + addX), (float) (y * scale + addY), (float) (z * scale + addZ));
	}
}
