package dev.pneumono.client.waypoint;

import dev.pneumono.client.OwnKeys;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.camera.OwnCamera;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Waypoint;
import dev.pneumono.core.Waypoint.Spot;
import dev.pneumono.core.Waypoints;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.util.List;

/**
 * Waypoints that are the blocks themselves: the player marks what they look at, and it lights up. Nothing of this goes to the server. The
 * idea is from the mod Cube Waypoints, the code is not.
 */
public final class WaypointMarks extends Module {
	public static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether", END = "minecraft:the_end";
	/** Far enough for the top of a big tree or the other side of a hole. */
	private static final double REACH = 64;
	/** While the key is held, a fast turn must not leave gaps. So this many degrees are between two looks, and this many looks are in one tick. */
	private static final double LOOK_STEP = 0.7;
	private static final int MOST_LOOKS = 64;
	/** The key that deletes everything has to be pressed twice in this many ticks. */
	private static final int SURE = 60;

	public final Setting.Bool throughWalls = add(new Setting.Bool("through_walls", "Show through walls", true));

	private final WaypointFiles files = new WaypointFiles();
	/** The ones of this world, or null outside of one. */
	private Waypoints points;
	private ClientLevel level;
	private String dimension = "";
	/** What {@link #here} found, and after which change. */
	private List<Waypoint> here = List.of();
	private int hereAfter;
	private boolean marking;
	private Vec3 lastLook;
	private int sure;

	public WaypointMarks() {
		super("waypoints", "Waypoints", "Look at a block and press a key to light it up. Hold the key to light up everything you look at", Category.GAMEPLAY, true);
	}

	public Waypoints points() {
		return points;
	}

	/** Such as minecraft:overworld, or nothing outside of a world. */
	public String dimension() {
		return dimension;
	}

	/** The waypoints of the dimension that the player is in. */
	public List<Waypoint> here() {
		if (points == null) return List.of();
		if (hereAfter != points.changes()) find();
		return here;
	}

	private void find() {
		here = points == null ? List.of() : points.in(dimension);
		hereAfter = points == null ? 0 : points.changes();
	}

	/** At the end of every tick. */
	public void tick(Minecraft mc) {
		if (PneumonoClient.BASELINE) return;
		if (mc.level != level) {
			if (marking) release();
			level = mc.level;
			Path file = level == null || mc.player == null ? null : WaypointFiles.of(mc);
			if (level != null && mc.player == null) level = null; // not there yet
			files.save();
			points = files.open(file);
			dimension = level == null ? "" : level.dimension().identifier().toString();
			sure = 0;
			find();
		}
		boolean clicked = false, clear = false;
		while (PneumonoClient.WAYPOINT_KEY.consumeClick()) clicked = true;
		while (PneumonoClient.CLEAR_WAYPOINTS_KEY.consumeClick()) clear = true;
		boolean possible = on() && points != null && mc.player != null && Game.screen() == null;
		boolean down = PneumonoClient.WAYPOINT_KEY.isDown();
		if (possible && (marking ? down : clicked) && OwnKeys.takenBy(PneumonoClient.WAYPOINT_KEY) == null) mark(mc);
		// A press can be over within the tick that it began in.
		if (marking && !(possible && down)) release();
		if (sure > 0) sure--;
		if (possible && clear && OwnKeys.takenBy(PneumonoClient.CLEAR_WAYPOINTS_KEY) == null) clear();
		files.save();
	}

	private void release() {
		points.release();
		marking = false;
		lastLook = null;
	}

	private void mark(Minecraft mc) {
		// Where the camera is, also with Freecam. But F5 looks from behind, and there it is what the crosshair of the player is on.
		boolean eyes = mc.options.getCameraType() == CameraType.FIRST_PERSON || OwnCamera.flying();
		Entity body = mc.getCameraEntity() == null ? mc.player : mc.getCameraEntity();
		Vec3 from = eyes ? Game.cameraPlace() : body.getEyePosition(), look = eyes ? Game.cameraLook() : body.getViewVector(1);
		Vec3 before = marking && lastLook != null ? lastLook : look;
		int looks = Math.clamp((int) Math.ceil(Math.toDegrees(Math.acos(Math.clamp(before.dot(look), -1, 1))) / LOOK_STEP), 1, MOST_LOOKS);
		for (int i = 1; i <= looks; i++) points.mark(dimension, lookedAt(from, before.lerp(look, i / (double) looks).normalize(), body));
		marking = true;
		lastLook = look;
	}

	private Spot lookedAt(Vec3 from, Vec3 look, Entity body) {
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(look.scale(REACH)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, body));
		if (hit.getType() == HitResult.Type.MISS) return null;
		BlockPos at = hit.getBlockPos();
		return new Spot(at.getX(), at.getY(), at.getZ());
	}

	/** Nobody wants to lose all of them because of one wrong key. */
	private void clear() {
		int count = points.all().size();
		if (count == 0) return;
		if (sure == 0) {
			sure = SURE;
			Game.showStatus("Press " + PneumonoClient.CLEAR_WAYPOINTS_KEY.getTranslatedKeyMessage().getString() + " again to delete all " + count + " waypoints here");
			return;
		}
		sure = 0;
		points.delete(List.copyOf(points.all()));
		Game.showStatus("Waypoints deleted. The Waypoints page can bring them back");
	}

	/** The game is about to close. */
	public void stop() {
		if (marking) release();
		files.save();
		files.finish();
	}
}
