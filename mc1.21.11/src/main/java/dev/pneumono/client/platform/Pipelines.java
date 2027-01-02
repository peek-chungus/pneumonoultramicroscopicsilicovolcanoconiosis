package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pneumono.client.Frames;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mixin.PostChainAccessor;
import dev.pneumono.client.mixin.PostPassAccessor;
import dev.pneumono.client.vulkan.KnownVersionOnly;
import dev.pneumono.client.vulkan.PackFog;
import dev.pneumono.client.vulkan.VulkanPipelines;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A pipeline is everything the graphics card needs to know for one way of drawing. The game makes its own while it loads, but
 * not the ones for blur and glowing outlines. So the picture stopped for those when the first menu opened and when the first
 * glowing mob came on screen. This makes them on the title screen, one in each tick. When a server sends its own resources, the
 * game loads everything again just before it enters the world, so then this waits until the world is there and moves smoothly.
 */
public final class Pipelines {
	/** One step of blur or outlines, and whether it draws to the screen or to a picture that the next step needs. */
	public record Pass(RenderPipeline pipeline, boolean onScreen) {}

	private static final boolean KNOWN = KnownVersionOnly.MATCHES || !FabricLoader.getInstance().isModLoaded("vulkanmod");
	private static final List<Pass> PASSES = new ArrayList<>();
	private static int made;
	private static boolean loadingAhead;
	private static boolean shadersLoaded;
	private static int loads;

	private Pipelines() {}

	/** The game has made its own pipelines. It does that each time it loads its resources. */
	public static void shadersLoaded() {
		if (KnownVersionOnly.MATCHES && !PneumonoClient.BASELINE) PackFog.load();
		shadersLoaded = true;
		loads++;
	}

	/** Called on the render thread in every tick, also on the title screen. */
	public static void tick() {
		if (!KNOWN || Game.loading() || !Frames.calm()) return;
		if (shadersLoaded) {
			shadersLoaded = false;
			made = 0;
			PASSES.clear();
			if (!Modules.FEWER_FREEZES.on()) return;
			loadingAhead = true;
			try {
				if (Minecraft.getInstance().options.getMenuBackgroundBlurriness() > 0) add(Identifier.withDefaultNamespace("blur"), LevelTargetBundle.MAIN_TARGETS);
				add(GlassPass.ID, LevelTargetBundle.MAIN_TARGETS);
				add(Identifier.withDefaultNamespace("entity_outline"), LevelTargetBundle.OUTLINE_TARGETS);
			} finally {
				loadingAhead = false;
			}
		} else if (made < PASSES.size()) {
			make(PASSES.get(made++).pipeline);
		}
	}

	private static void add(Identifier effect, Set<Identifier> targets) {
		PostChain chain = Minecraft.getInstance().getShaderManager().getPostChain(effect, targets);
		if (chain == null) return;
		for (PostPass pass : ((PostChainAccessor) chain).pneumono$passes()) {
			PostPassAccessor step = (PostPassAccessor) pass;
			PASSES.add(new Pass(step.pneumono$pipeline(), step.pneumono$target().equals(PostChain.MAIN_TARGET_ID)));
		}
	}

	/** One that can't be made now fails again when the game draws with it, so that is where the error belongs. */
	private static void make(RenderPipeline pipeline) {
		if (KnownVersionOnly.MATCHES && VulkanPipelines.has(pipeline)) return;
		try {
			RenderSystem.getDevice().precompilePipeline(pipeline);
		} catch (RuntimeException e) {
			PneumonoClient.LOGGER.debug("Could not make the pipeline {} ahead of time", pipeline.getLocation(), e);
		}
	}

	/** Whether the game is loading an effect that it does not need yet, only because of this. */
	public static boolean loadingAhead() {
		return loadingAhead;
	}

	/** How often the game has made its own pipelines. */
	public static int loads() {
		return loads;
	}

	/** What the game needs for blur and outlines, or null while that is not known or not made yet. */
	public static List<Pass> passes() {
		return shadersLoaded || made < PASSES.size() ? null : PASSES;
	}

	/** For tests: pipelines the game had to stop for, as far as we can tell, and whether nothing is left to do. */
	public static int stops() {
		return KnownVersionOnly.MATCHES ? VulkanPipelines.stops() : 0;
	}

	public static boolean done() {
		return passes() != null && (!KnownVersionOnly.MATCHES || VulkanPipelines.done());
	}
}
