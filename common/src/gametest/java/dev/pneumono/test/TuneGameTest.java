package dev.pneumono.test;

import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.TuneScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.tune.AutoTune;
import dev.pneumono.core.tune.Hardware;
import dev.pneumono.core.tune.Hardware.GpuType;
import dev.pneumono.core.tune.Tuner.Level;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Tunes the real game, turns low-end mode on and off, and checks that undo brings every setting back. */
public final class TuneGameTest implements FabricClientGameTest {
	private static final boolean VULKANMOD = FabricLoader.getInstance().isModLoaded("vulkanmod");
	private static final Hardware SLOW_PC = new Hardware("Intel(R) UHD Graphics 620", GpuType.INTEGRATED, "OpenGL", 4, 8_000, 2_048, 1280 * 720);
	private static final Hardware FAST_PC = new Hardware("NVIDIA GeForce RTX 3060", GpuType.DISCRETE, "OpenGL", 20, 32_000, 4_096, 1280 * 720);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		context.waitForScreen(TitleScreen.class);
		context.runOnClient(mc -> AutoTune.askOnce());
		context.waitForScreen(TuneScreen.class);
		context.waitTicks(5);
		context.takeScreenshot("tune-first-start");
		List<Object> untouched = settings(context);
		// This one is about the real PC. When there is nothing to turn down, the button says "Done".
		context.clickScreenButton(hasButton(context, "Not now") ? "Not now" : "Done");
		context.waitForScreen(MenuScreen.class);
		same(untouched, settings(context), "saying no at the first start");
		MenuTest.settle(context);
		context.clickScreenButton("Done");
		context.waitForScreen(TitleScreen.class);
		context.runOnClient(mc -> AutoTune.askOnce());
		context.waitTicks(5);
		context.waitForScreen(TitleScreen.class);

		context.runOnClient(mc -> {
			mc.options.renderDistance().set(12);
			mc.options.cloudStatus().set(CloudStatus.FANCY);
		});
		List<Object> original = settings(context);
		context.setScreen(() -> new TuneScreen(null, FAST_PC));
		context.waitTicks(5);
		context.takeScreenshot("tune-0-fast-pc");
		check(hasButton(context, "Done") && !hasButton(context, "Use these settings"), "a fast PC has nothing to turn down");
		context.setScreen(() -> new TuneScreen(null, SLOW_PC));
		context.waitTicks(5);
		context.takeScreenshot("tune-1-suggestion");
		for (String label : List.of("Details", "Hide details", "Use these settings")) doubleClick(context, label);
		check(context.computeOnClient(mc -> AutoTune.tuned()), "the button did nothing");
		context.takeScreenshot("tune-1a-tuned");
		for (String label : List.of("Details", "Hide details")) doubleClick(context, label);
		context.clickScreenButton("Undo everything");
		same(original, settings(context), "undo after a double click");
		context.clickScreenButton("Details");
		context.waitTicks(2);
		context.takeScreenshot("tune-1b-details");

		for (Level level : Level.values()) {
			context.runOnClient(mc -> AutoTune.tune(level));
			check(context.computeOnClient(mc -> AutoTune.planned(level)).isEmpty(), level + " was not fully applied");
			context.runOnClient(mc -> AutoTune.undoAll());
			same(original, settings(context), "undo after " + level);
		}

		context.clickScreenButton("Low-end mode: Off");
		context.waitTicks(5);
		check(context.computeOnClient(mc -> mc.options.renderDistance().get()) == 6, "low-end mode did not lower the render distance");
		context.takeScreenshot("tune-2-low-end");
		context.runOnClient(mc -> Game.screen().mouseScrolled(0, 0, 0, -99));
		context.waitTicks(2);
		context.takeScreenshot("tune-2b-scrolled");
		resizeKeepsTheList(context);
		context.clickScreenButton("Low-end mode: On");
		same(original, settings(context), "switching low-end mode off");
		context.clickScreenButton("Low-end mode: Off");
		context.clickScreenButton("Undo everything");
		same(original, settings(context), "undo after low-end mode");

		smallestWindow(context, original);
		damagedUndoFile(context, original);
		valuesOutOfRange(context, original);
		presetComesBack(context);
		undoReloadsTextures(context);

		context.setScreen(TitleScreen::new);

		context.runOnClient(mc -> AutoTune.tune(Level.MEDIUM));
		List<Object> tuned = settings(context);
		context.runOnClient(mc -> AutoTune.setLowEnd(true));
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).create()) {
			Chunks.waitFor(world);
			context.takeScreenshot("tune-3-low-end-world");
			// Changing them in a world makes the game rebuild what is on screen.
			context.runOnClient(mc -> AutoTune.setLowEnd(false));
			same(tuned, settings(context), "low-end mode off");
			context.waitTicks(40);
			context.takeScreenshot("tune-4-tuned-world");
			if (VULKANMOD) vulkanSampler(context);
		}
		context.runOnClient(mc -> AutoTune.undoAll());
		same(original, settings(context), "undo everything");
	}

	private static boolean hasButton(ClientGameTestContext context, String label) {
		return context.computeOnClient(mc -> Game.screen().children().stream().anyMatch(c -> c instanceof AbstractWidget w && w.getMessage().getString().equals(label)));
	}

	/** The second click of a double click must not press a button that takes the first one's place. */
	private static void doubleClick(ClientGameTestContext context, String label) {
		double[] at = context.computeOnClient(mc -> Game.screen().children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
				.filter(w -> w.getMessage().getString().equals(label))
				.map(w -> new double[]{w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight()}).findFirst().orElseThrow());
		context.clickScreenButton(label);
		String covers = context.computeOnClient(mc -> Game.screen().children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
				.filter(w -> w.getX() < at[2] && at[0] < w.getX() + w.getWidth() && w.getY() < at[3] && at[1] < w.getY() + w.getHeight())
				.map(w -> w.getMessage().getString()).findFirst().orElse(null));
		check(covers == null, "a double click on \"" + label + "\" would also press \"" + covers + "\"");
	}

	/** "Force Unicode Font" never draws with single pixels, so in a small window there is only half as much room as the game wants. */
	private static void smallestWindow(ClientGameTestContext context, List<Object> original) {
		context.runOnClient(mc -> mc.options.forceUnicodeFont().set(true));
		context.setScreen(() -> new TuneScreen(null, SLOW_PC));
		context.clickScreenButton("Details");
		for (int[] size : new int[][]{{320, 240}, {348, 996}, {640, 480}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			int width = context.computeOnClient(mc -> Game.screen().width);
			check(width == size[0] / 2, "the test expects a screen of half the width, not " + width);
			fits(context, "suggestion");
			context.takeScreenshot("tune-1c-narrow-" + size[0]);
			doubleClick(context, "Use these settings");
			fits(context, "tuned");
			context.clickScreenButton("Low-end mode: Off");
			fits(context, "low-end mode");
			context.clickScreenButton("Undo everything");
			same(original, settings(context), "undo in a small window");
		}
		context.getInput().resizeWindow(854, 480);
		context.runOnClient(mc -> mc.options.forceUnicodeFont().set(false));
		context.waitTicks(2);
		context.clickScreenButton("Hide details");
	}

	private static void fits(ClientGameTestContext context, String what) {
		context.waitTicks(3);
		String problem = context.computeOnClient(mc -> RobotTest.layoutProblem());
		check(problem == null, what + ": " + problem);
	}

	/** Compares the whole options file, so that nothing the preset covers can be missed. */
	private static void presetComesBack(ClientGameTestContext context) {
		GraphicsPreset preset = context.computeOnClient(mc -> mc.options.graphicsPreset().get());
		List<Runnable> restore = new ArrayList<>();
		context.runOnClient(mc -> {
			Options o = mc.options;
			for (OptionInstance<?> option : List.of(o.renderDistance(), o.simulationDistance(), o.cloudStatus(), o.cloudRange(), o.mipmapLevels(),
					o.prioritizeChunkUpdates(), o.textureFiltering(), o.maxAnisotropyBit())) restore.add(keep(option));
			check(preset == GraphicsPreset.CUSTOM, "the test expects its own settings, not a preset");
			o.graphicsPreset().set(GraphicsPreset.FANCY);
		});
		String fancy = optionsFile(context);
		check(fancy.contains("fancy"), "the preset is not in the options file");
		context.runOnClient(mc -> AutoTune.tune(Level.LOW));
		context.runOnClient(mc -> AutoTune.setLowEnd(true));
		check(context.computeOnClient(mc -> mc.options.graphicsPreset().get()) == GraphicsPreset.CUSTOM, "low-end mode kept the preset");
		context.runOnClient(mc -> AutoTune.undoAll());
		String after = optionsFile(context);
		check(after.equals(fancy), "undo did not bring the options file back. Before:\n" + fancy + "\nAfter:\n" + after);

		context.runOnClient(mc -> AutoTune.setLowEnd(true));
		context.runOnClient(mc -> mc.options.mipmapLevels().set(1));
		context.runOnClient(mc -> AutoTune.undoAll());
		check(context.computeOnClient(mc -> mc.options.mipmapLevels().get()) == 1, "undo changed a setting the player picked");
		check(context.computeOnClient(mc -> mc.options.graphicsPreset().get()) == GraphicsPreset.CUSTOM, "a preset with a changed setting must be Custom");
		check(context.computeOnClient(mc -> mc.options.renderDistance().get()) == 16, "undo missed the render distance");
		context.runOnClient(mc -> restore.forEach(Runnable::run));
	}

	private static <T> Runnable keep(OptionInstance<T> option) {
		T value = option.get();
		return () -> option.set(value);
	}

	private static String optionsFile(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			mc.options.save();
			try {
				return Files.readString(mc.gameDirectory.toPath().resolve("options.txt"));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	/** Values that are not settings, in every kind of setting there is, must not stop the screen or undo from working. */
	private static void damagedUndoFile(ClientGameTestContext context, List<Object> original) {
		context.runOnClient(mc -> {
			Path file = FabricLoader.getInstance().getConfigDir().resolve("pneumono-tune.json");
			try {
				Files.writeString(file, "{\"asked\":true,\"LOW_END\":{\"render_distance\":[\"far\",\"12\"],\"clouds\":[\"PUFFY\",\"FANCY\"],"
						+ "\"entity_distance\":[\"\",\"1.0\"],\"vignette\":[\"maybe\",\"true\"]}}");
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			AutoTune.load();
		});
		context.setScreen(() -> new TuneScreen(null));
		context.waitTicks(2);
		context.clickScreenButton("Undo everything");
		same(original, settings(context), "undo with a damaged file");
	}

	/** They look like settings, but the game does not allow them and would use its own default. */
	private static void valuesOutOfRange(ClientGameTestContext context, List<Object> original) {
		context.runOnClient(mc -> {
			try {
				Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("pneumono-tune.json"), "{\"asked\":true,\"LOW_END\":{"
						+ "\"render_distance\":[\"999\",\"12\"],\"entity_distance\":[\"NaN\",\"" + mc.options.entityDistanceScaling().get() + "\"]}}");
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			AutoTune.load();
		});
		context.setScreen(() -> new TuneScreen(null));
		context.waitTicks(2);
		context.clickScreenButton("Undo everything");
		same(original, settings(context), "undo with values out of range");
	}

	/** The list is scrolled to the end here. Building the screen again is what the game does when the window changes size. */
	private static void resizeKeepsTheList(ClientGameTestContext context) {
		double before = scroll(context);
		check(before > 0, "the list does not scroll, so this test checks nothing");
		context.runOnClient(mc -> Game.screen().resize(Game.screen().width, Game.screen().height));
		check(scroll(context) == before, "resizing moved the list");
	}

	private static double scroll(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (Double) read(TuneScreen.class, "scroll", Game.screen()));
	}

	private static Object read(Class<?> type, String name, Object from) {
		try {
			Field field = type.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(from);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Anisotropic filtering needs block textures with a wider edge, so the game has to load them again. */
	private static void undoReloadsTextures(ClientGameTestContext context) {
		TextureFilteringMethod method = context.computeOnClient(mc -> mc.options.textureFiltering().get());
		int anisotropy = context.computeOnClient(mc -> mc.options.maxAnisotropyBit().get());
		filtering(context, TextureFilteringMethod.ANISOTROPIC, 3);
		String wide = layout(context);
		context.runOnClient(mc -> AutoTune.setLowEnd(true));
		// The same as starting the game again with low-end mode on.
		reload(context);
		check(!layout(context).equals(wide), "the test cannot see the wider edge");
		context.runOnClient(mc -> AutoTune.setLowEnd(false));
		settle(context);
		check(context.computeOnClient(mc -> mc.options.textureFiltering().get()) == TextureFilteringMethod.ANISOTROPIC, "undo did not bring the filtering back");
		check(layout(context).equals(wide), "undo brought anisotropic filtering back without the block textures it needs");
		filtering(context, method, anisotropy);
	}

	/** VulkanMod keeps the sampler for block textures until its own settings screen throws it away. */
	private static void vulkanSampler(ClientGameTestContext context) {
		TextureFilteringMethod method = context.computeOnClient(mc -> mc.options.textureFiltering().get());
		int anisotropy = context.computeOnClient(mc -> mc.options.maxAnisotropyBit().get());
		context.runOnClient(mc -> {
			mc.options.maxAnisotropyBit().set(3);
			mc.options.textureFiltering().set(TextureFilteringMethod.ANISOTROPIC);
			Object renderer = vulkanRenderer();
			try {
				renderer.getClass().getMethod("resetSampler").invoke(renderer);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
		context.waitTicks(20);
		long smooth = sampler(context);
		check(smooth != 0, "the test cannot see the sampler");
		context.runOnClient(mc -> AutoTune.setLowEnd(true));
		context.waitTicks(20);
		long plain = sampler(context);
		context.runOnClient(mc -> AutoTune.setLowEnd(false));
		context.waitTicks(20);
		check(!context.computeOnClient(mc -> Game.loading()), "VulkanMod can crash when textures are loaded again in a world");
		check(plain != 0 && plain != smooth, "low-end mode did not turn off anisotropic filtering in VulkanMod");
		check(sampler(context) == smooth, "undo did not turn anisotropic filtering back on in VulkanMod");
		context.runOnClient(mc -> {
			mc.options.textureFiltering().set(method);
			mc.options.maxAnisotropyBit().set(anisotropy);
		});
	}

	private static long sampler(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			Object renderer = vulkanRenderer();
			return (Long) read(renderer.getClass(), "terrainSampler", renderer);
		});
	}

	private static Object vulkanRenderer() {
		try {
			return Class.forName("net.vulkanmod.render.chunk.WorldRenderer").getMethod("getInstance").invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void filtering(ClientGameTestContext context, TextureFilteringMethod method, int anisotropy) {
		context.runOnClient(mc -> {
			mc.options.maxAnisotropyBit().set(anisotropy);
			mc.options.textureFiltering().set(method);
		});
		reload(context);
	}

	private static void reload(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.reloadResourcePacks());
		settle(context);
	}

	private static void settle(ClientGameTestContext context) {
		context.waitTicks(5);
		context.waitFor(mc -> !Game.loading(), 2400);
		context.waitTicks(5);
	}

	/** Where some block textures are on the big texture they are packed into. */
	private static String layout(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			TextureAtlas atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
			return Stream.of("stone", "dirt", "oak_planks", "bricks", "glass")
					.map(name -> atlas.getSprite(Identifier.withDefaultNamespace("block/" + name))).map(t -> t.getX() + "," + t.getY()).toList().toString();
		});
	}

	private static List<Object> settings(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			Options o = mc.options;
			return List.of(o.renderDistance().get(), o.simulationDistance().get(), o.entityDistanceScaling().get(), o.cloudStatus().get(),
					o.particles().get(), o.ambientOcclusion().get(), o.entityShadows().get(), o.cutoutLeaves().get(), o.improvedTransparency().get(),
					o.biomeBlendRadius().get(), o.weatherRadius().get(), o.vignette().get(), o.menuBackgroundBlurriness().get(), o.textureFiltering().get());
		});
	}

	private static void same(List<Object> expected, List<Object> actual, String when) {
		check(expected.equals(actual), when + ": expected " + expected + " but got " + actual);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
