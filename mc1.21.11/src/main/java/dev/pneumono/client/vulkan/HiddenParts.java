package dev.pneumono.client.vulkan;

import dev.pneumono.client.BackFaces;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WideView;
import dev.pneumono.client.mixin.FrustumAccessor;
import dev.pneumono.core.HiddenLand;
import dev.pneumono.core.PartBlocks;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.render.chunk.RenderSection;
import org.joml.Matrix4f;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * VulkanMod draws all land in front of you that is loaded, also what is behind hills or deep under the ground. In a forest that was 80% of
 * all the corners that the graphics card had to work out. Now it doesn't get the parts that nobody can see anything of, see
 * {@link HiddenLand}. Render thread only.
 */
public final class HiddenParts {
	private static final ExecutorService HELPER = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("pneumono hidden land")
			.priority(Thread.NORM_PRIORITY).uncaughtExceptionHandler((thread, e) -> PneumonoClient.LOGGER.error("Hidden land gets drawn, because looking for it failed", e)).factory());
	/** For x, y and z, see {@link HiddenLand#frame}. */
	private static final double[] EYES = new double[3], SWAY = new double[3], NEAR = new double[3];
	/** Null if the client changes nothing about how VulkanMod works. */
	private static HiddenLand land;
	/** How many parts the last search left out. */
	private static int leftOut;

	private HiddenParts() {}

	/** Whether to write down the blocks. That goes on while "Faster drawing" is off, so that it can be turned on at any time. */
	public static boolean writesDown() {
		return !PneumonoClient.BASELINE && !BackFaces.SHADERS;
	}

	/** All parts of the world get made anew. */
	public static void newWorld(Level level, int distance) {
		land = writesDown() ? new HiddenLand(distance, level.getMinSectionY(), level.getSectionsCount(), HELPER, System.nanoTime()) : null;
	}

	/** This part gets drawn with these blocks from now on. */
	public static void built(PartBlocks blocks) {
		if (land != null) land.put(blocks);
	}

	/** This part leaves the view. The object is used for another one. */
	public static void leaves(RenderSection part) {
		if (land != null) land.gone(part.xOffset() >> 4, part.yOffset() >> 4, part.zOffset() >> 4);
	}

	/** Call this in every frame before the world is searched. True if a new search is needed. */
	public static boolean frame(Camera camera, Frustum view, boolean spectator) {
		if (land == null) return false;
		Minecraft mc = Minecraft.getInstance();
		if (!WideView.on() || !mc.smartCull) return land.leavesOut();
		measure(camera, view);
		if (!land.frame(EYES, SWAY, NEAR, System.nanoTime())) return false;
		// From inside of a block, VulkanMod draws everything for spectators. It would search again in every frame.
		return land.leavesOut() || !(spectator && mc.level.getBlockState(camera.blockPosition()).isSolidRender());
	}

	/**
	 * Works out where the eyes are and how far they can really be from there, because the game moves the view up and down while you walk.
	 * It also draws nothing that is closer than 5 cm. So if a corner of the picture is inside of a block, the player can look into it.
	 */
	private static void measure(Camera camera, Frustum view) {
		Vec3 place = camera.position();
		EYES[0] = place.x;
		EYES[1] = place.y;
		EYES[2] = place.z;
		Matrix4f m = ((FrustumAccessor) view).pneumono$matrix();
		// How far the picture goes to the side and up, for each block that it is away from the eyes.
		double wide = 1 / Math.sqrt(m.m00() * m.m00() + m.m10() * m.m10() + m.m20() * m.m20()), high = 1 / Math.sqrt(m.m01() * m.m01() + m.m11() * m.m11() + m.m21() * m.m21());
		double bob = 0;
		boolean tilted = false;
		if (camera.entity() instanceof AbstractClientPlayer player) {
			if (Minecraft.getInstance().options.bobView().get()) bob = player.avatarState().getInterpolatedBob(camera.getPartialTickTime());
			tilted = player.hurtTime > 0 || player.isDeadOrDying();
		}
		if (bob < 0.002) bob = 0; // It never quite gets there.
		for (int way = 0; way < 3; way++) {
			double ahead = Math.abs(camera.forwardVector().get(way)), side = Math.abs(camera.leftVector().get(way)), up = Math.abs(camera.upVector().get(way));
			if (tilted) ahead = side = up = 1;
			SWAY[way] = 1.05 * bob * (side / 2 + up);
			NEAR[way] = 1.05 * GameRenderer.PROJECTION_Z_NEAR * (ahead + side * wide + up * high);
		}
	}

	/** The world gets searched. */
	public static void search() {
		leftOut = 0;
		if (land != null) land.leaveOutNothing();
	}

	/**
	 * The world gets searched in the usual way. VulkanMod has another method that draws everything in front of the eyes, for when
	 * {@code smartCull} is off or a spectator is inside of a block. That one never comes here, so nothing is left out then.
	 */
	public static void leaveOut() {
		if (land != null && WideView.on()) land.list();
	}

	/** Whether to leave out this part that the search found. */
	public static boolean hides(RenderSection part) {
		if (land == null || !land.hides(part.xOffset() >> 4, part.yOffset() >> 4, part.zOffset() >> 4)) return false;
		leftOut++;
		return true;
	}

	/** How many parts the last search left out. For the tests. */
	public static int count() {
		return leftOut;
	}
}
