package dev.pneumono.client.shaders;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.Module;
import dev.pneumono.core.OnDemandMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

import java.io.IOException;

/**
 * One switch for the shader mod next to the client: Iris, which runs shader packs, or Beryl, which gives VulkanMod one look of
 * its own. In our install packs the mod waits in its own folder and is only loaded for players who use shaders. In the 1.21.11
 * pack Iris comes with Sodium, and the two take the place of VulkanMod, which can't run shader packs.
 */
public final class Shaders extends Module {
	private static final ShaderMod MOD = ShaderMod.find();

	private final OnDemandMod nextStart = new OnDemandMod(FabricLoader.getInstance().getGameDir());
	private final boolean onDemand = nextStart.available(System.getProperty("fabric.addMods"));
	/** Whether the mod ran shaders, or was asked for, when this switch and the mod were last compared. */
	private boolean agreed;

	public Shaders() {
		super("shaders", "Shaders", MOD == null ? "Better light, shadows and water, for less FPS. They start after you restart the game" : MOD.description(),
				Category.VISUAL, false);
	}

	/** Without a shader mod there is nothing to switch. */
	@Override
	public boolean hasTile() {
		return MOD != null || onDemand;
	}

	/** It decides which mods the next start loads, and that is up to the player of this game alone. */
	@Override
	public boolean shared() {
		return false;
	}

	/** Whether the shader mod is running, so its own screen can open. */
	public boolean loaded() {
		return MOD != null;
	}

	/** Whether shaders are drawing now, also after the mod's own key was used. */
	public boolean running() {
		sync();
		return MOD != null && on();
	}

	public Screen screen(Screen parent) {
		try {
			return MOD.screen(parent);
		} catch (ReflectiveOperationException e) {
			PneumonoClient.LOGGER.error("Could not open the shader mod's screen", e);
			return parent;
		}
	}

	/**
	 * The mod has a key and a screen that switch shaders too, so the switch that was used last wins. Returns what the player has
	 * to know now, or nothing. Switching on takes a moment while the graphics card gets ready, as it does with the mod's own key.
	 */
	public String sync() {
		try {
			boolean before = MOD == null ? agreed : MOD.on();
			if (before != agreed) enabled.set(before);
			agreed = before;
			boolean wanted = on();
			if (wanted == before) return "";
			if (MOD == null) {
				String clash = wanted ? ModSwap.clash(nextStart.jars(), nextStart.jarsOtherwise()) : null;
				if (clash != null) {
					enabled.set(false);
					return "Shaders can't run with " + shortened(clash) + ". Remove it first";
				}
				nextStart.loadNext(wanted);
				agreed = wanted;
				return wanted ? "Shaders start the next time you open the game" : "";
			}
			MOD.set(wanted);
			agreed = MOD.on();
			if (agreed == wanted) return wanted || !onDemand || nextStart.jarsOtherwise().isEmpty() ? "" : afterRestart();
			enabled.set(agreed);
			return "Right-click the tile and choose a shader pack that works";
		} catch (ReflectiveOperationException | IOException e) {
			enabled.set(agreed);
			PneumonoClient.LOGGER.error("Could not switch shaders", e);
			return "Could not switch shaders. The game's log says why";
		}
	}

	private String afterRestart() {
		String clash = ModSwap.clash(nextStart.jarsOtherwise(), nextStart.jars());
		return clash == null ? "The game draws with VulkanMod again after you restart it" : "The game stays on Sodium, because of " + shortened(clash);
	}

	private static String shortened(String mod) {
		return mod.length() > 30 ? mod.substring(0, 27) + "..." : mod;
	}

	/** For a change from somewhere else than the tile, such as the button that turns everything off, or a server that locks shaders. */
	public void tick() {
		if (on() != agreed) sync();
	}

	public void gameStarted() {
		try {
			agreed = MOD != null && MOD.on();
		} catch (ReflectiveOperationException e) {
			PneumonoClient.LOGGER.error("Could not ask the shader mod if shaders are on", e);
		}
		// A mod that this switch asked for does what the switch says. In all other starts the mod decides, or there is none, as
		// after a crash.
		if (MOD == null || !onDemand) enabled.set(agreed);
		sync();
	}

	/** Shaders that are off now are not loaded in the next start, so they cost nothing there. */
	public void gameStops() {
		if (MOD == null) return;
		sync();
		try {
			MOD.save();
			// Baseline mode turns shaders off for one game and keeps the player's settings, so the start after it needs the mod again.
			if (!onDemand) return;
			if (enabled.get() || PneumonoClient.BASELINE) nextStart.loadNext(true);
			else ModSwap.loadWithoutShaders(nextStart);
		} catch (ReflectiveOperationException | IOException e) {
			PneumonoClient.LOGGER.error("Could not keep shaders for the next start", e);
		}
	}

	/** Tells Iris that this is a way to draw lines. It would not know what to do with it otherwise. */
	public static void drawsLines(RenderPipeline pipeline) {
		assign(pipeline, "LINES");
	}

	/** The same for filled shapes that have only a color. */
	public static void drawsShapes(RenderPipeline pipeline) {
		assign(pipeline, "BASIC");
	}

	private static void assign(RenderPipeline pipeline, String as) {
		if (!FabricLoader.getInstance().isModLoaded("iris")) return;
		try {
			Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi"), program = Class.forName("net.irisshaders.iris.api.v0.IrisProgram");
			api.getMethod("assignPipeline", RenderPipeline.class, program).invoke(api.getMethod("getInstance").invoke(null), pipeline, program.getField(as).get(null));
		} catch (ReflectiveOperationException | RuntimeException e) {
			PneumonoClient.LOGGER.warn("This Iris works differently, so hidden edges and waypoints may not show with shaders", e);
		}
	}
}
