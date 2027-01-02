package dev.pneumono.client.platform;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import dev.pneumono.client.BackgroundJobs;
import dev.pneumono.client.Frames;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mixin.PipelineCacheAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * A pipeline is everything the graphics card needs to know for one way of drawing. The game makes most of its own on other
 * threads while it loads its resources. Blur and glowing outlines are not among them, nor is what Sodium draws blocks with, so
 * the picture stopped for those: when the first menu opened, in the first world, and at the first water, boat and glowing mob.
 * This makes them on a background thread. It has to do that again after each time the game loads its resources, also when a
 * server sends some.
 */
public final class Pipelines {
	/** Something the game does to the whole picture. It can be used once all its pipelines are there. */
	private static final class Effect {
		int missing;
		volatile boolean givenUp;
	}

	private record Made(PipelineCache.Key key, Effect effect, CompiledRenderPipeline.Pending pipeline) {}

	private static final BackgroundJobs JOBS = new BackgroundJobs("pipelines");
	private static final Queue<Made> MADE = new ConcurrentLinkedQueue<>();
	private static final Map<Identifier, Effect> NOT_READY = new HashMap<>();
	/** What the pipelines are made from. The game frees it. */
	private static ShaderSource shaders;
	/** Where the game keeps its pipelines, or null while the ones for the newest shaders are not in use yet. */
	private static PipelineCache cache;
	private static boolean effectsLoaded;
	/** What the effect needs that is being loaded, or null. */
	private static List<PipelineCache.Key> needed;
	private static int madeWhileDrawing;
	/** Many threads can make pipelines at the same time, but none may while the game lets go of the graphics card. */
	private static final ReadWriteLock USING_CARD = new ReentrantReadWriteLock();
	private static boolean closed;

	private Pipelines() {}

	/** The game has read its shaders and is about to make its own pipelines. Until it is done, it draws with the old ones. */
	public static void shadersRead(ShaderSource read) {
		forget();
		shaders = read;
		cache = null;
		if (Modules.FEWER_FREEZES.on() && FabricLoader.getInstance().isModLoaded("sodium")) make(sodium(Minecraft.getInstance().options), null);
	}

	/** From now on the game draws with the new pipelines. */
	public static void shadersInUse(PipelineCache now) {
		cache = now;
		NOT_READY.clear();
		effectsLoaded = false;
		for (Made made; (made = MADE.poll()) != null; ) keep(made);
	}

	/** The game is about to free these, with the shaders they are made from. */
	public static void free(PipelineCache old) {
		if (((PipelineCacheAccessor) old).pneumono$shaders() == shaders) forget();
	}

	/**
	 * The graphics card is about to be let go. A game that closes while it loads has threads that still make pipelines, both its own
	 * and ours. Java crashed when one of them was in the middle of that.
	 */
	public static void stop() {
		if (PneumonoClient.BASELINE) return;
		forget();
		USING_CARD.writeLock().lock();
		closed = true;
		USING_CARD.writeLock().unlock();
	}

	/** For the threads on which the game makes its own pipelines. */
	public static Executor untilClosed(Executor threads) {
		return PneumonoClient.BASELINE ? threads : pipeline -> threads.execute(() -> {
			USING_CARD.readLock().lock();
			try {
				if (!closed) pipeline.run();
			} finally {
				USING_CARD.readLock().unlock();
			}
		});
	}

	private static void forget() {
		JOBS.stop();
		for (Made made; (made = MADE.poll()) != null; ) {
			CompiledRenderPipeline pipeline = made.pipeline.finishCompile();
			if (pipeline != null) pipeline.close();
		}
	}

	/** Called on the render thread in every tick, also on the title screen. */
	public static void tick() {
		if (cache == null) return;
		// On OpenGL most of the work is still to come here, so there may be time for one only
		long end = System.nanoTime() + 1_000_000;
		for (Made made; System.nanoTime() < end && (made = MADE.poll()) != null; ) keep(made);
		if (effectsLoaded || Game.loading() || !Frames.calm()) return;
		effectsLoaded = true;
		if (!Modules.FEWER_FREEZES.on()) return;
		if (Minecraft.getInstance().options.getMenuBackgroundBlurriness() > 0) makeEffect(Identifier.withDefaultNamespace("blur"), LevelTargetBundle.MAIN_TARGETS);
		makeEffect(GlassPass.ID, LevelTargetBundle.MAIN_TARGETS);
		makeEffect(Identifier.withDefaultNamespace("entity_outline"), LevelTargetBundle.OUTLINE_TARGETS);
	}

	/** Asks Sodium for its ways to draw blocks, just like Sodium itself does before it draws with them. */
	private static List<PipelineCache.Key> sodium(Options options) {
		List<PipelineCache.Key> all = new ArrayList<>();
		try {
			String sodium = "net.caffeinemc.mods.sodium.client.";
			Constructor<?> parameters = Class.forName(sodium + "render.chunk.shader.ShaderCompilationParameters").getConstructors()[0];
			Method pipeline = Class.forName(sodium + "render.chunk.shader.SodiumTerrainPipelines").getMethod("compileProgram", parameters.getDeclaringClass());
			Object vertices = Class.forName(sodium + "render.chunk.vertex.format.ChunkMeshFormats").getMethod("getCurrent").invoke(null);
			Object settings = Class.forName(sodium + "SodiumClientMod").getMethod("options").invoke(null);
			Object performance = settings.getClass().getField("performance").get(settings);
			boolean roundFog = performance.getClass().getField("useSphericalRenderFog").getBoolean(performance);
			boolean fog = options.improvedFog().get();
			boolean inLayers = options.improvedTransparency().get();
			Object[] passes = (Object[]) Class.forName(sodium + "render.chunk.terrain.DefaultTerrainRenderPasses").getField("ALL").get(null);
			// With a boat in sight it draws everything another way, which keeps the water out of the boat
			for (boolean boat : new boolean[] {false, true}) {
				for (Object pass : passes) {
					if (inLayers && (boolean) pass.getClass().getMethod("isTranslucent").invoke(pass)) {
						for (OitStage stage : OitStage.values()) {
							all.add(new PipelineCache.Key((RenderPipeline) pipeline.invoke(null, parameters.newInstance(pass, stage, fog, true, boat, roundFog, vertices)), stage.subpass()));
						}
					} else {
						all.add(new PipelineCache.Key((RenderPipeline) pipeline.invoke(null, parameters.newInstance(pass, null, fog, inLayers, boat, roundFog, vertices)), RenderPassLayouts.COLOR_DEPTH.subpass(0)));
					}
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// Then Sodium makes them when it draws, as it does without this
			PneumonoClient.LOGGER.debug("This Sodium works differently", e);
		}
		return all;
	}

	/** Lets the game load an effect, but without waiting for its pipelines. */
	private static void makeEffect(Identifier id, Set<Identifier> targets) {
		needed = new ArrayList<>();
		try {
			if (Minecraft.getInstance().getShaderManager().getPostChain(id, targets) == null || needed.isEmpty()) return;
			Effect effect = new Effect();
			effect.missing = needed.size();
			NOT_READY.put(id, effect);
			make(needed, effect);
		} finally {
			needed = null;
		}
	}

	/** Whether the game is loading an effect that it does not need yet, only because of this. */
	public static boolean loadingAhead() {
		return needed != null;
	}

	/** The game is loading an effect and wants this pipeline. Returns true if it can go on without. */
	public static boolean later(RenderPipeline pipeline, RenderPassLayout.Subpass subpass) {
		return needed != null && needed.add(new PipelineCache.Key(pipeline, subpass));
	}

	/**
	 * The game wants to use an effect. Returns true if it is one that is not ready or did not work out. The game then has to load
	 * it again, which makes what is missing right away and also deals with errors, such as those from a broken resource pack.
	 */
	public static boolean loadAgain(Identifier id) {
		Effect effect = NOT_READY.remove(id);
		if (effect == null) return false;
		effect.givenUp = true;
		return true;
	}

	private static void make(List<PipelineCache.Key> keys, Effect effect) {
		ShaderSource from = shaders;
		List<Runnable> jobs = new ArrayList<>();
		for (PipelineCache.Key key : keys) {
			jobs.add(() -> {
				if (effect == null || !effect.givenUp) MADE.add(new Made(key, effect, RenderSystem.getPipelineBuilder().compilePipeline(key.pipeline(), key.subpass(), from)));
			});
		}
		JOBS.add(jobs);
	}

	private static void keep(Made made) {
		CompiledRenderPipeline pipeline = made.pipeline.finishCompile();
		if (pipeline == null) return;
		Effect effect = made.effect;
		// The game may have been faster
		if (effect != null && effect.givenUp || ((PipelineCacheAccessor) cache).pneumono$pipelines().containsKey(made.key)) {
			pipeline.close();
			return;
		}
		cache.insert(made.key, pipeline);
		if (effect != null && --effect.missing == 0) NOT_READY.values().remove(effect);
	}

	public static void madeWhileDrawing(RenderPipeline pipeline) {
		if (cache == null) return;
		madeWhileDrawing++;
		PneumonoClient.LOGGER.debug("Made the pipeline {} in the middle of a frame", pipeline.getLocation());
	}

	/** For tests: pipelines the game had to stop for, and whether the background thread is done. */
	public static int stops() {
		return madeWhileDrawing;
	}

	public static boolean done() {
		return cache != null && effectsLoaded && JOBS.done() && MADE.isEmpty();
	}
}
