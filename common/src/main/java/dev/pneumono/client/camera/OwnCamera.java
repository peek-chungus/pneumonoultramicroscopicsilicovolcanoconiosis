package dev.pneumono.client.camera;

import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Modules;
import dev.pneumono.client.OwnKeys;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.ServerWarning;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.CameraFlight;
import dev.pneumono.core.Module;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The camera of {@link Freelook} and {@link Freecam}. It only changes from where the world is drawn. The player keeps their place and
 * keeps facing the same way, so the server hears what it hears from anyone who lets go of the mouse, and with Freecam of the keys too.
 * Render thread only.
 */
public final class OwnCamera {
	private enum Mode { OFF, LOOK, FLY }

	/** Half as wide as this is as close as the camera gets to a block. The game draws nothing that is closer than 5 cm. */
	private static final double SIZE = 0.3;
	private static final double SLOWEST = 1, FASTEST = 100;

	private static final ServerWarning LOOK_WARNING = new ServerWarning("Some servers do not allow Freelook. Check the rules of this one before you use it.");
	private static final ServerWarning FLY_WARNING = new ServerWarning("Many servers do not allow Freecam. Check the rules of this one before you use it.");

	private static final CameraFlight FLIGHT = new CameraFlight();
	private static Mode mode = Mode.OFF;
	/** Who the camera belongs to. Dying and going to another dimension make a new one. */
	private static LocalPlayer player;
	/** What F5 was on. */
	private static CameraType before;
	private static float yaw, pitch;
	/** Where the camera is after this tick and where it was after the last one. */
	private static Vec3 place = Vec3.ZERO, lastPlace = Vec3.ZERO;
	/** What the mouse wheel made of the speed. */
	private static double wheel = 1;
	private static int hurtTime;
	/** Sneaking and sprinting that was switched on with the game's Toggle options before Freecam started. */
	private static boolean sneaked, sprinted;

	private OwnCamera() {}

	/** Runs before the game reads its keys. */
	public static void tick(Minecraft mc) {
		boolean fly = pressed(PneumonoClient.FREECAM_KEY), look = pressed(PneumonoClient.FREELOOK_KEY);
		boolean possible = mc.player != null && mc.level != null && mc.player.isAlive() && mc.getCameraEntity() == mc.player && !Benchmark.running();
		if (mode != Mode.OFF && (!possible || mc.player != player)) stop(mc);
		if (!possible) return;

		if (mode == Mode.FLY) {
			boolean hurt = mc.player.hurtTime > hurtTime && Modules.FREECAM.hurt.get();
			hurtTime = mc.player.hurtTime;
			if (fly || hurt || !Modules.FREECAM.on()) stop(mc);
			else fly(mc);
			return;
		}
		if (fly && Modules.FREECAM.on()) {
			stop(mc);
			startFlying(mc);
			return;
		}
		boolean looks = Modules.FREELOOK.on() && (Modules.FREELOOK.toggle.get() ? look != (mode == Mode.LOOK)
				: PneumonoClient.FREELOOK_KEY.isDown() && OwnKeys.takenBy(PneumonoClient.FREELOOK_KEY) == null);
		if (looks && mode == Mode.OFF) {
			start(mc, Mode.LOOK);
			LOOK_WARNING.show(mc);
		} else if (!looks) {
			stop(mc);
		}
		if (mode == Mode.LOOK) drain(mc.options.keyTogglePerspective);
	}

	/** Whether the key was pressed since the last tick. */
	private static boolean pressed(KeyMapping key) {
		return drain(key) && OwnKeys.takenBy(key) == null;
	}

	private static boolean drain(KeyMapping key) {
		boolean any = false;
		while (key.consumeClick()) any = true;
		return any;
	}

	private static void start(Minecraft mc, Mode next) {
		mode = next;
		player = mc.player;
		before = mc.options.getCameraType();
		yaw = player.getYRot();
		pitch = player.getXRot();
		if (before.isMirrored()) {
			yaw += 180;
			pitch = -pitch;
		}
		// From behind, the game draws the player, and no hand, crosshair or edges of a helmet.
		if (before != CameraType.THIRD_PERSON_BACK) Game.setView(CameraType.THIRD_PERSON_BACK);
	}

	private static void stop(Minecraft mc) {
		if (mode == Mode.OFF) return;
		// The game lets go of both when a player dies or changes worlds.
		if (mode == Mode.FLY && mc.player == player && player.isAlive()) {
			toggled(mc.options.keyShift, mc.options.toggleCrouch().get(), sneaked);
			toggled(mc.options.keySprint, mc.options.toggleSprint().get(), sprinted);
		}
		mode = Mode.OFF;
		player = null;
		if (mc.options.getCameraType() != before) Game.setView(before);
	}

	private static void startFlying(Minecraft mc) {
		Options options = mc.options;
		sneaked = options.toggleCrouch().get() && options.keyShift.isDown();
		sprinted = options.toggleSprint().get() && options.keySprint.isDown();
		toggled(options.keyShift, sneaked, false);
		toggled(options.keySprint, sprinted, false);
		start(mc, Mode.FLY);
		// Not from where F5 had the camera, because that can be closer to a block than this one fits.
		place = lastPlace = player.getEyePosition();
		FLIGHT.stop();
		wheel = 1;
		hurtTime = player.hurtTime;
		FLY_WARNING.show(mc);
		Game.showStatus("Freecam is on. " + PneumonoClient.FREECAM_KEY.getTranslatedKeyMessage().getString() + " brings you back");
		letGo(options);
	}

	private static void fly(Minecraft mc) {
		Options options = mc.options;
		letGo(options);
		double speed = Math.clamp(Modules.FREECAM.speed.get() * wheel, SLOWEST, FASTEST) / 20;
		if (options.keySprint.isDown()) speed *= 2;
		FLIGHT.steer(way(options.keyUp, options.keyDown), way(options.keyLeft, options.keyRight), way(options.keyJump, options.keyShift), yaw, speed);
		Vec3 step = new Vec3(FLIGHT.x, FLIGHT.y, FLIGHT.z);
		if (!throughBlocks()) {
			Vec3 free = Entity.collideBoundingBox((Entity) null, step, AABB.ofSize(place, SIZE, SIZE, SIZE), mc.level, List.of());
			if (free.x != step.x) FLIGHT.x = 0;
			if (free.y != step.y) FLIGHT.y = 0;
			if (free.z != step.z) FLIGHT.z = 0;
			step = free;
		}
		lastPlace = place;
		place = place.add(step);
	}

	private static int way(KeyMapping there, KeyMapping back) {
		return (there.isDown() ? 1 : 0) - (back.isDown() ? 1 : 0);
	}

	/** Whatever the mouse and these keys do is for where the player looks, which is not what is on the screen. */
	private static void letGo(Options options) {
		drain(options.keyTogglePerspective);
		drain(options.keyPickItem);
		drain(options.keyDrop);
		drain(options.keySwapOffhand);
		drain(options.keyAttack);
		drain(options.keyUse);
		toggled(options.keyAttack, options.toggleAttack().get(), false);
		toggled(options.keyUse, options.toggleUse().get(), false);
		options.keyAttack.setDown(false);
		options.keyUse.setDown(false);
	}

	/** Switches a key that the game's Toggle options keep down. A press is the only thing such a key listens to. */
	private static void toggled(KeyMapping key, boolean toggles, boolean down) {
		if (toggles && key.isDown() != down) key.setDown(true);
	}

	public static boolean flying() {
		return mode == Mode.FLY;
	}

	/** Whether the player sneaks on while the camera is away, because the game's own Toggle option was on. */
	public static boolean sneaks() {
		return sneaked;
	}

	/** Whether the camera may be inside of a block, where the game would leave out most of the world. */
	public static boolean throughBlocks() {
		return mode == Mode.FLY && Modules.FREECAM.blocks.get();
	}

	/** Takes a turn of the mouse in the game's own units, and says whether it did. */
	public static boolean turn(double x, double y) {
		if (mode == Mode.OFF) return false;
		yaw += (float) x * 0.15f;
		pitch = Math.clamp(pitch + (float) y * 0.15f, -90, 90);
		return true;
	}

	/** Takes a turn of the wheel, and says whether it did. */
	public static boolean scroll(double x, double y) {
		double amount = y == 0 ? -x : y;
		if (mode != Mode.FLY || amount == 0 || Game.screen() != null) return false;
		double speed = Modules.FREECAM.speed.get();
		wheel = Math.clamp(wheel * Math.pow(1.15, amount), SLOWEST / speed, FASTEST / speed);
		Game.showStatus("Speed: " + Math.round(speed * wheel) + " blocks per second");
		return true;
	}

	public static float yaw(float normal) {
		return mode == Mode.OFF ? normal : yaw;
	}

	public static float pitch(float normal) {
		return mode == Mode.OFF ? normal : pitch;
	}

	/** Where the camera is in this frame. Only while {@link #flying}. */
	public static Vec3 place(float partialTick) {
		return new Vec3(Mth.lerp(partialTick, lastPlace.x, place.x), Mth.lerp(partialTick, lastPlace.y, place.y), Mth.lerp(partialTick, lastPlace.z, place.z));
	}
}
