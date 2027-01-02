package dev.pneumono.client.vulkan;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.pneumono.client.BackgroundJobs;
import dev.pneumono.client.Frames;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Pipelines;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.RenderPipelines;
import net.vulkanmod.interfaces.shader.ExtendedRenderPipeline;
import net.vulkanmod.render.engine.VkCommandEncoder;
import net.vulkanmod.render.shader.PipelineManager;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.PipelineState;
import org.lwjgl.opengl.GL11;
import org.lwjgl.vulkan.VK10;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A pipeline is everything the graphics card needs to know for one way of drawing. Making one takes milliseconds, and VulkanMod
 * does that in the middle of a frame, the first time something is drawn that way. This makes them on a background thread instead,
 * each time the game has loaded its shaders.
 */
public final class VulkanPipelines {
	/** Added to VulkanMod's own pipelines, which hold one Vulkan pipeline for each state they were drawn with. */
	public interface Access {
		boolean pneumono$has(PipelineState state);

		void pneumono$put(PipelineState state, long handle);

		/** Makes a pipeline without keeping it. The one method here that other threads may call. Returns 0 if VulkanMod has freed the shaders. */
		long pneumono$make(PipelineState state);

		boolean pneumono$freed();

		/** Remembers the shaders this was made from, as they are in the resource packs. */
		void pneumono$setMadeFrom(String vertex, String fragment);

		boolean pneumono$isMadeFrom(String vertex, String fragment);
	}

	/** Stands in for any picture with these formats, which is all a pipeline has to know. VulkanModPipelineStateMixin sees to that. */
	private static final class Picture extends Framebuffer {
		Picture(int color, int depth) {
			format = color;
			depthFormat = depth;
		}

		RenderPass pass() {
			return new RenderPass(this, null, null);
		}
	}

	private record Made(GraphicsPipeline pipeline, PipelineState state, long handle) {}

	/** Whether the shader mod is there, which swaps VulkanMod's shaders for its own and draws the world on other pictures first. */
	public static final boolean BERYL = FabricLoader.getInstance().isModLoaded("beryl");
	private static final BackgroundJobs JOBS = new BackgroundJobs("Vulkan pipelines");
	private static final Queue<Made> MADE = new ConcurrentLinkedQueue<>();
	/** Which time the game loaded its shaders these were done for. */
	private static int loads;
	private static int effectLoads;
	private static int madeWhileDrawing;

	private VulkanPipelines() {}

	/** Whether VulkanMod has the shaders for this. */
	public static boolean has(RenderPipeline type) {
		return ExtendedRenderPipeline.of(type).getPipeline() != null;
	}

	/** Whether pipelines stay when the game loads the same shaders again. The shader mod Beryl swaps them for its own, so not next to that. */
	public static boolean keepsSame() {
		return Modules.FEWER_FREEZES.on() && !BERYL;
	}

	/** The game will not draw with this one again. VulkanMod waits until the frames that are on their way don't need it either. */
	public static void free(RenderPipeline type) {
		ExtendedRenderPipeline mod = ExtendedRenderPipeline.of(type);
		GraphicsPipeline pipeline = mod.getPipeline();
		if (pipeline == null || PneumonoClient.BASELINE) return;
		mod.setPipeline(null);
		pipeline.scheduleCleanUp();
	}

	/** Called on the render thread, before anything is drawn. */
	public static void newFrame() {
		for (Made made; (made = MADE.poll()) != null; ) keep(made);
		if (effectLoads == Pipelines.loads() || !Frames.calm()) return;
		if (loads != Pipelines.loads()) {
			loads = Pipelines.loads();
			if (Modules.FEWER_FREEZES.on()) JOBS.add(blocksMobsAndMenus());
		}
		if (Pipelines.passes() != null) {
			effectLoads = Pipelines.loads();
			if (Modules.FEWER_FREEZES.on()) JOBS.add(blurAndOutlines());
		}
	}

	private static void keep(Made made) {
		Access pipeline = (Access) made.pipeline;
		if (pipeline.pneumono$freed() || pipeline.pneumono$has(made.state)) VK10.vkDestroyPipeline(Vulkan.getVkDevice(), made.handle, null);
		else pipeline.pneumono$put(made.state, made.handle);
	}

	private static List<Runnable> blocksMobsAndMenus() {
		RenderPass onScreen = screen();
		RenderPass onPicture = picture();
		VkCommandEncoder encoder = (VkCommandEncoder) RenderSystem.getDevice().createCommandEncoder();
		List<Runnable> jobs = new ArrayList<>();
		// The first thing to see in a world. VulkanMod draws these its own way, but with the same settings as the game.
		encoder.applyPipelineState(RenderPipelines.SOLID_TERRAIN);
		add(jobs, PipelineManager.getTerrainDirectShader(null), onScreen);
		encoder.applyPipelineState(RenderPipelines.TRANSLUCENT_TERRAIN);
		add(jobs, PipelineManager.getTerrainDirectShader(null), onScreen);
		addClouds(jobs, onScreen);
		encoder.applyPipelineState(RenderPipelines.LIGHTMAP);
		add(jobs, ExtendedRenderPipeline.of(RenderPipelines.LIGHTMAP).getPipeline(), new Picture(VK10.VK_FORMAT_R8G8B8A8_UNORM, VK10.VK_FORMAT_UNDEFINED).pass());
		for (RenderPipeline type : RenderPipelines.getStaticPipelines()) {
			GraphicsPipeline pipeline = ExtendedRenderPipeline.of(type).getPipeline();
			if (type.getLocation().getPath().contains("debug")) continue;
			encoder.applyPipelineState(type);
			boolean outline = type == RenderPipelines.OUTLINE_CULL || type == RenderPipelines.OUTLINE_NO_CULL;
			if (!outline) add(jobs, pipeline, onScreen);
			if (outline || type.getVertexFormat() == DefaultVertexFormat.NEW_ENTITY || type == RenderPipelines.GLINT) add(jobs, pipeline, onPicture);
		}
		// Every draw sets these again. This is how a frame normally leaves them.
		encoder.applyPipelineState(RenderPipelines.GUI_TEXTURED);
		return jobs;
	}

	private static List<Runnable> blurAndOutlines() {
		RenderPass onScreen = screen();
		RenderPass onPicture = picture();
		VkCommandEncoder encoder = (VkCommandEncoder) RenderSystem.getDevice().createCommandEncoder();
		List<Runnable> jobs = new ArrayList<>();
		for (Pipelines.Pass pass : Pipelines.passes()) {
			encoder.applyPipelineState(pass.pipeline());
			add(jobs, ExtendedRenderPipeline.of(pass.pipeline()).getPipeline(), pass.onScreen() ? onScreen : onPicture);
		}
		encoder.applyPipelineState(RenderPipelines.GUI_TEXTURED);
		return jobs;
	}

	private static RenderPass screen() {
		Framebuffer screen = Renderer.getInstance().getMainPass().getMainFramebuffer();
		// The shader mod Beryl does not say what it draws to
		if (screen == null) screen = Renderer.getInstance().getSwapChain();
		return new Picture(screen.getFormat(), screen.getDepthFormat()).pass();
	}

	/** Items, the player in the inventory, blur and outlines are drawn to a picture first. */
	private static RenderPass picture() {
		return new Picture(VK10.VK_FORMAT_R8G8B8A8_UNORM, VK10.VK_FORMAT_D32_SFLOAT).pass();
	}

	/** VulkanMod draws clouds twice, first only how far away they are, and from inside also the back of each side. */
	private static void addClouds(List<Runnable> jobs, RenderPass onScreen) {
		VRenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
		for (boolean inside : new boolean[] {false, true}) {
			if (inside) VRenderSystem.disableCull();
			else VRenderSystem.enableCull();
			for (boolean color : new boolean[] {false, true}) {
				VRenderSystem.colorMask(color, color, color, color);
				add(jobs, PipelineManager.getCloudsPipeline(), onScreen);
			}
		}
	}

	/** Adds one with the settings that VulkanMod has right now. */
	private static void add(List<Runnable> jobs, GraphicsPipeline pipeline, RenderPass picture) {
		if (pipeline == null) return;
		PipelineState state = PipelineState.getCurrentPipelineState(picture);
		Access access = (Access) pipeline;
		if (access.pneumono$has(state)) return;
		jobs.add(() -> {
			long handle = access.pneumono$make(state);
			if (handle != 0) MADE.add(new Made(pipeline, state, handle));
		});
	}

	/** The graphics card is about to be let go. */
	public static void stop() {
		JOBS.stop();
		MADE.clear();
	}

	public static void madeWhileDrawing(String name) {
		madeWhileDrawing++;
		PneumonoClient.LOGGER.debug("Made the pipeline {} in the middle of a frame", name);
	}

	public static int stops() {
		return madeWhileDrawing;
	}

	public static boolean done() {
		return loads == Pipelines.loads() && effectLoads == loads && JOBS.done() && MADE.isEmpty();
	}
}
