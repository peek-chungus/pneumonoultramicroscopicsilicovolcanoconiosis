package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.WideView;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.platform.Pipelines;
import dev.pneumono.core.Module;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.network.chat.Component;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;

/** Checks our fixes for VulkanMod, so it only runs next to it. */
public final class VulkanModTest implements FabricClientGameTest {
	private static final int GL_FRAMEBUFFER = 0x8D40;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || !FabricLoader.getInstance().isModLoaded("vulkanmod")) return;
		unreadableSettings(context);
		frameWhileResizing(context);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			terrainThreadHearsSignals(context);
			fadedIn(context);
			closedMenu(context);
			fullUploadBuffer(context);
			clearedTextures(context);
			goesOnDrawing(context);
			improvedTransparency(context);
			glowOutline(context, world);
			bannersInOneColor(context, world);
			waterUnderIce(context, world);
			solidTrees(context, world);
			spectatorInsideBlock(context, world);
			betweenTwoWalls(context, world);
			seenPastWalls(context, world);
			borderAllAlong(context, world);
			pictureOfAnotherSize(context);
			spectatorView(context, world);
			clouds(context, world);
			mipmapsAreBack(context, world);
			anotherWorld(context, world);
			landMemory(context, world);
			changesWithoutSearch(context, world);
			pipelines(context, world);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("VulkanMod changed inside, so check that our fixes for it are still needed and still work", e);
		}
	}

	/** A PC that goes down right after the settings were saved leaves a file with nothing or only zeros in it. */
	private static void unreadableSettings(ClientGameTestContext context) {
		Path file = FabricLoader.getInstance().getGameDir().resolve("vulkanmod_settings.json"), old = file.resolveSibling("vulkanmod_settings.json.broken");
		context.runOnClient(mc -> {
			try {
				Method load = Class.forName("net.vulkanmod.config.Config").getMethod("load", Path.class);
				for (String text : new String[] {"", "\0\0\0\0\0\0\0\0", "{\"device\": "}) {
					Files.writeString(file, text);
					if (load.invoke(null, file) == null || Files.size(file) < 100 || !Files.readString(old).equals(text)) throw new AssertionError("VulkanMod did not start over with settings that it can't read: " + text);
				}
				// It remembers where to save them
				load.invoke(null, FabricLoader.getInstance().getConfigDir().resolve("vulkanmod_settings.json"));
			} catch (ReflectiveOperationException | IOException e) {
				throw new AssertionError("the game does not start when VulkanMod can't read its settings", e);
			}
		});
	}

	/**
	 * Draws a frame before the game has heard that the window changed size, as when it goes fullscreen while a world starts. There is
	 * no picture to draw on then, and VulkanMod crashed or waited forever.
	 */
	private static void frameWhileResizing(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			int width = mc.getWindow().getWidth();
			int height = mc.getWindow().getHeight();
			for (int i = 0; i < 4; i++) {
				// Back to the first size in the end, because the test tool keeps its own idea of the size.
				resize(mc.getWindow().handle(), i % 2 == 0 ? width + 100 + i : width, i % 2 == 0 ? height + 50 : height);
				mc.setScreenAndShow(new GenericMessageScreen(Component.literal("Resizing")));
			}
		});
		context.setScreen(TitleScreen::new);
		context.waitTicks(5);
		keepsDrawingPrograms(context);
	}

	/** Every size change built all drawing programs again and kept the old ones, a few megabytes each time. */
	private static void keepsDrawingPrograms(ClientGameTestContext context) {
		waitForPipelines(context);
		int before = context.computeOnClient(mc -> drawingPrograms());
		int width = context.computeOnClient(mc -> mc.getWindow().getWidth());
		int height = context.computeOnClient(mc -> mc.getWindow().getHeight());
		for (int i = 0; i < 4; i++) {
			// Back to the first size in the end here too, or the screenshots of later tests are garbled.
			int extra = i % 2 == 0 ? 60 : 0;
			context.runOnClient(mc -> resize(mc.getWindow().handle(), width + extra, height));
			context.waitTicks(5);
		}
		int after = context.computeOnClient(mc -> drawingPrograms());
		if (before == 0 || after != before) throw new AssertionError("VulkanMod had " + before + " drawing programs, and after changing the window size " + after);
	}

	private static int drawingPrograms() {
		int programs = 0;
		try {
			for (Object pipeline : (List<?>) field(Class.forName("net.vulkanmod.vulkan.shader.Pipeline"), "PIPELINES").get(null)) {
				if (pipeline.getClass().getSimpleName().equals("GraphicsPipeline")) programs += ((Map<?, ?>) field(pipeline.getClass(), "graphicsPipelines").get(pipeline)).size();
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("VulkanMod changed inside, so check that its memory fix is still needed and still works", e);
		}
		return programs;
	}

	/** Straight through the window library, which 26.4.1 does not have. */
	private static void resize(long window, int width, int height) {
		try {
			Class.forName("org.lwjgl.glfw.GLFW").getMethod("glfwSetWindowSize", long.class, int.class, int.class).invoke(null, window, width, height);
			// The desktop needs a moment to do it.
			Thread.sleep(150);
		} catch (ReflectiveOperationException | InterruptedException e) {
			throw new AssertionError("could not change the window size", e);
		}
	}

	/**
	 * A terrain thread looks for work and then goes to sleep. It missed signals that came between the two. Then the game waited
	 * forever for a thread that should stop. That is rare, so this sends both signals at exactly that moment.
	 */
	private static void terrainThreadHearsSignals(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			try {
				Class<?> renderer = Class.forName("net.vulkanmod.render.chunk.WorldRenderer");
				Object threads = renderer.getMethod("getTaskDispatcher").invoke(renderer.getMethod("getInstance").invoke(null));
				Class<?> taskType = Class.forName("net.vulkanmod.render.chunk.build.task.ChunkTask");
				Object task = Arrays.stream(taskType.getMethods()).filter(m -> m.getName().equals("createSortTask")).findFirst().orElseThrow().invoke(null, null, null);
				taskType.getMethod("cancel").invoke(task); // So it ends at once.
				Call schedule = () -> threads.getClass().getMethod("schedule", taskType).invoke(threads, task);
				Call stop = () -> threads.getClass().getMethod("stopThreads").invoke(threads);
				Field work = field(threads.getClass(), "lowPriorityTasks");
				Object before = work.get(threads);
				stop.run();
				EmptyMoment queue = new EmptyMoment();
				work.set(threads, queue);

				queue.whenEmpty = schedule;
				threads.getClass().getMethod("createThreads", int.class).invoke(threads, 1);
				boolean worked = soon(() -> queue.whenEmpty == null && queue.isEmpty());

				Thread stopping = new Thread(() -> queue.run(stop), "Stops the terrain thread");
				queue.whenEmpty = () -> {
					stopping.start();
					while (stopping.isAlive() && stopping.getState() != Thread.State.WAITING) Thread.sleep(1);
				};
				schedule.run();
				boolean stopped = soon(() -> queue.whenEmpty == null && !stopping.isAlive());
				if (!stopped) {
					synchronized (threads) {
						threads.notifyAll();
					}
					stopping.join(5000);
				}
				work.set(threads, before);
				threads.getClass().getMethod("createThreads").invoke(threads);
				if (queue.problem != null) throw queue.problem;
				if (!worked) throw new AssertionError("a terrain thread went to sleep although there was work");
				if (!stopped) throw new AssertionError("a terrain thread went to sleep although it should stop, and the game would wait for it forever");
			} catch (Exception e) {
				throw new AssertionError("VulkanMod changed inside, so check that the fix for its terrain threads is still needed and still works", e);
			}
		});
	}

	private static boolean soon(BooleanSupplier done) throws InterruptedException {
		for (int i = 0; i < 300 && !done.getAsBoolean(); i++) Thread.sleep(10);
		return done.getAsBoolean();
	}

	private interface Call {
		void run() throws Exception;
	}

	/** Runs something in the moment in which a terrain thread has just found nothing to do. */
	private static final class EmptyMoment extends ConcurrentLinkedQueue<Object> {
		volatile Call whenEmpty;
		volatile Exception problem;

		@Override
		public Object poll() {
			Object task = super.poll();
			Call now = whenEmpty;
			if (task == null && now != null) {
				run(now);
				whenEmpty = null;
			}
			return task;
		}

		void run(Call call) {
			try {
				call.run();
			} catch (Exception e) {
				problem = e;
			}
		}
	}

	/**
	 * Once a menu is closed, its blur may not remember any texture: after the window changed size, that texture is gone and the
	 * next menu would crash the game. The crash itself comes only now and then, so this looks at the cause.
	 */
	private static void closedMenu(ClientGameTestContext context) {
		// An odd and an even number of frames, because VulkanMod takes turns between two sets of textures.
		for (int ticks = 5; ticks < 9; ticks++) {
			context.setScreen(() -> new PauseScreen(true));
			context.waitTicks(ticks);
			context.setScreen(() -> null);
			context.waitTicks(ticks);
			context.runOnClient(mc -> checkForgotten());
		}
	}

	/**
	 * A sharp texture pack fills VulkanMod's upload buffer. Then it starts a new list of commands in the middle of a frame, and the texture
	 * sheets that came next were drawn without a pipeline, which crashed the game. This draws a sheet twice, and in between the buffer is full.
	 */
	private static void fullUploadBuffer(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			try {
				Object buffer = Class.forName("net.vulkanmod.vulkan.Vulkan").getMethod("getStagingBuffer").invoke(null);
				Class<?> type = Class.forName("net.vulkanmod.vulkan.memory.buffer.Buffer");
				Method draw = TextureAtlas.class.getDeclaredMethod("uploadInitialContents");
				draw.setAccessible(true);
				Object sheet = mc.getTextureManager().getTexture(Sheets.CHEST_SHEET);
				draw.invoke(sheet);
				field(type, "usedBytes").set(buffer, type.getMethod("getBufferSize").invoke(buffer));
				draw.invoke(sheet);
				if ((long) type.getMethod("getUsedBytes").invoke(buffer) > 1 << 24) throw new AssertionError("the upload buffer was not emptied");
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("VulkanMod changed inside, so check that the fix for its upload buffer is still needed and still works", e);
			}
		});
		context.waitTicks(3);
	}

	/** Clears a texture when the one that was cleared before it is gone, as FancyMenu does after the window changed its size. That crashed. */
	private static void clearedTextures(ClientGameTestContext context) {
		Object first = context.computeOnClient(mc -> Textures.clearOne());
		context.waitFor(mc -> {
			try {
				Object image = first.getClass().getMethod("getVulkanImage").invoke(first);
				return (long) image.getClass().getMethod("getId").invoke(image) == 0;
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("VulkanMod changed inside, so check that the fix for cleared textures is still needed and still works", e);
			}
		});
		context.runOnClient(mc -> Textures.clearOne());
	}

	/** ImmediatelyFast tells the game to draw on the screen at the end of every frame. It did so already, so nothing must start over. Beryl draws in passes of its own, so there nothing is left out. */
	private static void goesOnDrawing(ClientGameTestContext context) {
		if (FabricLoader.getInstance().isModLoaded("beryl")) return;
		context.runOnClient(mc -> {
			try {
				Method drawOn = Class.forName("net.vulkanmod.gl.VkGlFramebuffer").getMethod("bindFramebuffer", int.class, int.class);
				drawOn.invoke(null, GL_FRAMEBUFFER, 0);
				int before = Sent.now.passes;
				drawOn.invoke(null, GL_FRAMEBUFFER, 0);
				if (before == 0) throw new AssertionError("nothing gets drawn on the screen now, so this shows nothing");
				if (Sent.now.passes != before) throw new AssertionError("the graphics card has to finish and start over for nothing");
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("VulkanMod changed inside, so check that VkGlFramebufferMixin is still needed and still works", e);
			}
		});
	}

	/** VulkanMod can't draw this, and the game crashed. It can be on when the settings come from another game folder. */
	private static void improvedTransparency(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.options.improvedTransparency().set(true));
		context.waitTicks(10);
		context.takeScreenshot("vulkan-improved-transparency");
		context.runOnClient(mc -> mc.options.improvedTransparency().set(false));
	}

	/**
	 * In a minimized window VulkanMod's picture has another size than the game thinks. A screenshot was garbled then, and so was the
	 * picture for the world list, which is only taken once. The desktop here can't minimize, so this makes only the window smaller.
	 */
	private static void pictureOfAnotherSize(ClientGameTestContext context) {
		int width = context.computeOnClient(mc -> mc.getWindow().getWidth());
		int height = context.computeOnClient(mc -> mc.getWindow().getHeight());
		context.runOnClient(mc -> resize(mc.getWindow().handle(), width - 200, height - 100));
		context.waitTicks(5);
		BufferedImage image = read(context.takeScreenshot("vulkan-picture-of-another-size"));
		if (image.getWidth() != width - 200 || image.getHeight() != height - 100) throw new AssertionError("the screenshot does not have the size of the picture: " + image.getWidth() + "x" + image.getHeight());
		if (takesWorldPicture(context)) throw new AssertionError("the picture for the world list was taken in a minimized window");
		context.runOnClient(mc -> resize(mc.getWindow().handle(), width, height));
		context.waitTicks(5);
		if (!takesWorldPicture(context)) throw new AssertionError("no picture for the world list");
	}

	private static boolean takesWorldPicture(ClientGameTestContext context) {
		try {
			Path file = Files.createTempDirectory("pneumono").resolve("icon.png");
			context.runOnClient(mc -> {
				Method take = GameRenderer.class.getDeclaredMethod("takeAutoScreenshot", Path.class);
				take.setAccessible(true);
				take.invoke(mc.gameRenderer, file);
			});
			context.waitTicks(10);
			return Files.exists(file);
		} catch (IOException | ReflectiveOperationException e) {
			throw new AssertionError("could not take the picture for the world list", e);
		}
	}

	/** A mob in the red team has to glow red. It was blue. */
	private static void glowOutline(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("tp @a 0 150 0 0 10");
		world.getServer().runCommand("team add red");
		world.getServer().runCommand("team modify red color red");
		world.getServer().runCommand("summon cow 0 150 4 {NoAI:1b,NoGravity:1b,Silent:1b,Glowing:1b,Tags:[\"glow\"]}");
		world.getServer().runCommand("team join red @e[tag=glow]");
		context.waitTicks(20);
		Path screenshot = context.takeScreenshot("vulkan-glow-outline");
		int red = count(screenshot, rgb -> (rgb >> 16 & 255) > 200 && (rgb >> 8 & 255) < 120 && (rgb & 255) < 120);
		int blue = count(screenshot, rgb -> (rgb >> 16 & 255) < 120 && (rgb >> 8 & 255) < 120 && (rgb & 255) > 200);
		if (red < 100 || blue > red / 10) throw new AssertionError("the outline of the red team is not red: " + red + " red and " + blue + " blue pixels");
		world.getServer().runCommand("kill @e[tag=glow]");
	}

	/** The white cloth of a banner showed through its color as stripes. */
	private static void bannersInOneColor(ClientGameTestContext context, TestSingleplayerContext world) {
		List<String> colors = List.of("red", "black", "green", "brown", "blue", "purple", "gray", "cyan");
		world.getServer().runCommand("gamemode creative @a");
		// The slot of the item in the hand stays empty, because its frame is white.
		for (int i = 0; i < colors.size(); i++) world.getServer().runCommand("item replace entity @a hotbar." + (i + 1) + " with " + colors.get(i) + "_banner");
		context.waitTicks(10);
		int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
		BufferedImage image = read(context.takeScreenshot("vulkan-banners"));
		for (int i = 0; i < colors.size(); i++) {
			int left = image.getWidth() / 2 + (20 * (i + 1) - 88) * scale;
			int white = 0;
			int other = 0;
			for (int rgb : image.getRGB(left, image.getHeight() - 19 * scale, 16 * scale, 16 * scale, null, 0, 16 * scale)) {
				if (Math.min(rgb >> 16 & 255, Math.min(rgb >> 8 & 255, rgb & 255)) > 150) white++;
				else other++;
			}
			if (white > other / 100) throw new AssertionError("the " + colors.get(i) + " banner has " + white + " white pixels");
		}
		world.getServer().runCommand("clear @a");
	}

	/** The water surface under ice was nearly black, because of smooth lighting. The game never uses that for water. */
	private static void waterUnderIce(ClientGameTestContext context, TestSingleplayerContext world) {
		for (String command : List.of("gamemode spectator @a", "fill 20 149 20 30 153 30 white_concrete", "fill 21 150 21 29 152 29 water",
				"fill 21 153 21 29 153 29 ice", "tp @a 25.5 150 25.5 0 -90")) world.getServer().runCommand(command);
		context.waitTicks(20);
		double[] brightness = new double[2];
		for (int smooth = 0; smooth < 2; smooth++) {
			boolean on = smooth == 1;
			context.runOnClient(mc -> mc.options.ambientOcclusion().set(on));
			context.waitTicks(5);
			Chunks.waitFor(world);
			brightness[smooth] = middleBrightness(context.takeScreenshot("vulkan-water-under-ice-" + (on ? "smooth" : "flat")));
		}
		if (brightness[1] < 0.9 * brightness[0]) throw new AssertionError("water under ice has a brightness of " + brightness[1] + ", but without smooth lighting " + brightness[0]);
		world.getServer().runCommand("fill 20 149 20 30 153 30 air");
	}

	/** With "See-through leaves" off there were still holes in them, and nothing behind the holes, so whole trees could be looked through. */
	private static void solidTrees(ClientGameTestContext context, TestSingleplayerContext world) {
		for (String command : List.of("gamemode spectator @a", "fill 34 148 43 46 158 43 oak_leaves[persistent=true]", "fill 34 148 46 46 158 46 red_concrete", "tp @a 40.5 151.4 40.5 0 0")) world.getServer().runCommand(command);
		context.waitTicks(20);
		for (boolean seeThrough : new boolean[] {true, false}) {
			context.runOnClient(mc -> mc.options.cutoutLeaves().set(seeThrough));
			context.waitTicks(5);
			Chunks.waitFor(world);
			int red = count(context.takeScreenshot("vulkan-leaves-" + (seeThrough ? "see-through" : "solid")), rgb -> (rgb >> 16 & 255) > 2 * (rgb >> 8 & 255) && (rgb >> 16 & 255) > 60);
			if (seeThrough ? red < 5000 : red > 0) throw new AssertionError(red + " pixels of the wall behind the leaves are in view, although see-through leaves are " + (seeThrough ? "on" : "off"));
		}
		for (String command : List.of("fill 34 148 43 46 158 43 air", "fill 34 148 46 46 158 46 air")) world.getServer().runCommand(command);
	}

	/** Chests and everything like them, here a shulker box, vanished while a spectator's eyes were inside a block. */
	private static void spectatorInsideBlock(ClientGameTestContext context, TestSingleplayerContext world) {
		for (String command : List.of("gamemode spectator @a", "setblock 40 151 40 stone", "setblock 40 151 43 lime_shulker_box", "tp @a 40.5 149.9 40.5 0 0")) world.getServer().runCommand(command);
		context.waitTicks(20);
		int lime = count(context.takeScreenshot("vulkan-spectator-inside-block"), VulkanModTest::isLime);
		if (lime < 5000) throw new AssertionError("a spectator inside a block does not see the shulker box: " + lime + " lime pixels");
		world.getServer().runCommand("fill 40 151 40 40 151 43 air");
	}
	/**
	 * The green wall is in view over a lower wall and under an upper one. VulkanMod came to the part of the world with the upper wall from
	 * the side where that wall is in the way first, and then never thought of looking in from below.
	 */
	private static void betweenTwoWalls(ClientGameTestContext context, TestSingleplayerContext world) {
		for (String command : List.of("gamemode spectator @a", "fill 28 144 0 28 159 15 stone", "fill 20 160 0 20 175 15 stone", "fill 40 160 0 40 175 15 lime_concrete", "tp @a 8.5 150.4 8.5 -90 -28")) world.getServer().runCommand(command);
		context.waitTicks(20);
		Chunks.waitFor(world);
		int lime = count(context.takeScreenshot("vulkan-between-two-walls"), VulkanModTest::isLime);
		if (lime < 5000) throw new AssertionError("a wall that is in view between two others is not drawn: " + lime + " green pixels");
		for (String command : List.of("fill 28 144 0 28 159 15 air", "fill 20 160 0 20 175 15 air", "fill 40 160 0 40 175 15 air")) world.getServer().runCommand(command);
	}

	/**
	 * The names of players and the outline of who glows are seen through walls. VulkanMod left out everything with its middle in a hidden
	 * part of the world. So behind a thick wall both were gone, and a big mob that looks over the top of a wall was not there either.
	 */
	private static void seenPastWalls(ClientGameTestContext context, TestSingleplayerContext world) {
		for (Module m : Modules.ALL) m.enabled.set(false);
		List<String> problems = new ArrayList<>();
		// As thick as a part of the world, and three of them wide and high
		for (String command : List.of("gamerule send_command_feedback false", "gamemode spectator @a", "fill 48 128 -16 63 159 31 stone", "fill 48 160 -16 63 175 31 stone")) world.getServer().runCommand(command);
		bothSides(context, world, "44 150 8.5 -90 0");
		for (String who : List.of("name armor_stand 68 150 8.5 {CustomName:\"The name of somebody\",CustomNameVisible:1b,NoGravity:1b}", "outline armor_stand 68 150 8.5 {Glowing:1b,NoGravity:1b}")) {
			if (appears(context, world, who) < 40) problems.add("a wall hides the " + who.substring(0, who.indexOf(' ')) + " of somebody, which is seen through walls in the normal game");
		}
		for (String command : List.of("fill 48 160 -16 63 175 31 air", "fill 48 128 -16 63 159 31 air", "fill 47 128 -16 47 159 31 stone")) world.getServer().runCommand(command);
		bothSides(context, world, "30 156.38 8.5 -90 -4");
		if (appears(context, world, "head happy_ghast 51 157.9 8.5 {NoAI:1b,NoGravity:1b}") < 400) problems.add("a big mob that looks over a wall is not drawn");
		world.getServer().runCommand("fill 47 128 -16 47 159 31 air");
		for (Module m : Modules.ALL) m.enabled.reset();
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	/** The game only shows mobs in parts of the world that it has drawn once, so this looks at the place behind the wall first. */
	private static void bothSides(ClientGameTestContext context, TestSingleplayerContext world, String front) {
		for (String place : List.of("90 156 8.5 90 0", front)) {
			world.getServer().runCommand("tp @a " + place);
			context.waitTicks(10);
			Chunks.waitFor(world);
			context.waitTicks(20);
		}
	}

	/** How many pixels in the middle of the picture are different when somebody is there: the name of the picture, who, where and how. */
	private static int appears(ClientGameTestContext context, TestSingleplayerContext world, String who) {
		String[] parts = who.split(" ", 6);
		BufferedImage without = middle(context.takeScreenshot("vulkan-past-a-wall-" + parts[0] + "-without"));
		world.getServer().runCommand("summon " + String.join(" ", Arrays.asList(parts).subList(1, 6)));
		context.waitTicks(20);
		BufferedImage with = middle(context.takeScreenshot("vulkan-past-a-wall-" + parts[0]));
		world.getServer().runCommand("kill @e[type=" + parts[1] + "]");
		// Who dies is still there for a second
		context.waitTicks(30);
		return (int) Math.round(differentPixels(without, with) * with.getWidth() * with.getHeight());
	}

	private static BufferedImage middle(Path screenshot) {
		BufferedImage image = read(screenshot);
		return image.getSubimage(image.getWidth() / 3, image.getHeight() / 3, image.getWidth() / 3, image.getHeight() / 3);
	}

	/** The wall of a world border was only drawn where the player first saw it. Further along it still stopped the player, but nobody could see it. */
	private static void borderAllAlong(ClientGameTestContext context, TestSingleplayerContext world) {
		int far = 16 * context.computeOnClient(mc -> mc.options.getEffectiveRenderDistance()) + 48;
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("worldborder set " + 4 * far);
		for (int along : new int[] {0, far}) {
			world.getServer().runCommand("tp @a " + (2 * far - 6) + " 150 " + along + " -90 0");
			context.waitTicks(10);
			Chunks.waitFor(world);
			context.waitTicks(20);
		}
		BufferedImage with = middle(context.takeScreenshot("vulkan-border-further-along"));
		world.getServer().runCommand("worldborder set 59999968");
		context.waitTicks(10);
		double seen = differentPixels(with, middle(context.takeScreenshot("vulkan-border-gone")));
		if (seen < 0.2) throw new AssertionError("the wall of the world border is not drawn " + far + " blocks from where the player first saw it: " + seen + " of the picture");
	}

	private static boolean isLime(int rgb) {
		return 4 * (rgb >> 8 & 255) > 5 * (rgb >> 16 & 255) && (rgb >> 8 & 255) > 2 * (rgb & 255);
	}

	private static int count(Path screenshot, IntPredicate color) {
		BufferedImage image = read(screenshot);
		return (int) Arrays.stream(image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth())).filter(color).count();
	}

	private static BufferedImage read(Path screenshot) {
		try {
			return ImageIO.read(screenshot.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** New land fades in for most of a second. If nothing told VulkanMod in the end that it is all there, it would stay a bit too bright. */
	private static void fadedIn(ClientGameTestContext context) {
		context.waitTicks(40);
		context.runOnClient(mc -> {
			int parts = 0;
			try {
				Class<?> renderer = Class.forName("net.vulkanmod.render.chunk.WorldRenderer");
				Object graph = field(renderer, "sectionGraph").get(renderer.getMethod("getInstance").invoke(null));
				Object areas = graph.getClass().getMethod("getChunkAreaQueue").invoke(graph);
				for (Iterator<?> area = (Iterator<?>) areas.getClass().getMethod("iterator").invoke(areas); area.hasNext(); ) {
					Object next = area.next(), buffers = field(next.getClass(), "drawBuffers").get(next);
					if (field(buffers.getClass(), "lastFadeUpdate").getLong(buffers) < 0) continue;
					Object values = field(buffers.getClass(), "sectionDataBuffer").get(buffers);
					long address = (long) values.getClass().getMethod("getPointer").invoke(values) + 512 * Integer.BYTES;
					for (int i = 0; i < 512; i++, parts++) {
						float there = MemoryUtil.memGetFloat(address + i * Float.BYTES);
						if (there != 1) throw new AssertionError("land that came into view two seconds ago is only " + there * 100 + "% there");
					}
				}
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("VulkanMod changed inside, so check that new land still fades in right", e);
			}
			if (parts == 0) throw new AssertionError("no land was drawn");
		});
	}

	/** A spectator in powder snow sees no sky, and with our HUD and the command messages off nothing else either. This view was black. */
	private static void spectatorView(ClientGameTestContext context, TestSingleplayerContext world) {
		for (Module m : Modules.ALL) m.enabled.set(false);
		world.getServer().runCommand("gamerule send_command_feedback false");
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("tp @a 0 110 0 0 10");
		world.getServer().runCommand("fill -4 106 -4 4 114 4 powder_snow");
		context.waitTicks(20);
		for (int i = 0; i < 5; i++) {
			context.waitTicks(3);
			double brightness = middleBrightness(context.takeScreenshot("vulkan-spectator-in-powder-snow"));
			if (brightness < 20) throw new AssertionError("the view of a spectator in powder snow is black: " + brightness);
		}
		for (Module m : Modules.ALL) m.enabled.reset();
	}

	/**
	 * Clouds that were made in the background, for a camera a few clouds away, have to look like the ones that VulkanMod makes for
	 * the right place. Looks at them from below, from inside and from above. Nothing moves meanwhile, because time stands still.
	 */
	private static void clouds(ClientGameTestContext context, TestSingleplayerContext world) {
		if (!(boolean) ours("KnownVersionOnly", "MATCHES")) throw new AssertionError("this is a new VulkanMod, so check that our fixes in mixin/vulkan are still right for it");
		CloudStatus clouds = context.computeOnClient(mc -> mc.options.cloudStatus().get());
		for (Module m : Modules.ALL) m.enabled.set(false);
		Modules.FEWER_FREEZES.enabled.set(true);
		// Tests start without clouds.
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.FANCY));
		context.getInput().pressKey(InputConstants.KEY_F1);
		world.getServer().runCommand("fill -4 106 -4 4 114 4 air");
		world.getServer().runCommand("tick freeze");
		int[][] views = {{150, -25}, {194, 5}, {230, 30}};
		Object list = listOfCorners();
		int before = (int) ours("VulkanClouds", "used");
		List<BufferedImage> kept = cloudPictures(context, world, views, "kept");
		int used = (int) ours("VulkanClouds", "used") - before;
		if (used < views.length) throw new AssertionError("clouds from the background were used only " + used + " times");
		if (listOfCorners() != list) throw new AssertionError("VulkanMod had to make a longer list of corners for these clouds, and everything else that uses it gets slower");
		cloudDistance(context, world, kept.get(kept.size() - 1));
		Modules.FEWER_FREEZES.enabled.set(false);
		// New clouds, only for the place where the player is.
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.FAST));
		context.waitTicks(5);
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.FANCY));
		List<BufferedImage> normal = cloudPictures(context, world, views, "normal");
		double empty = differentPixels(normal.get(0), normal.get(normal.size() - 1));
		if (empty < 0.05) throw new AssertionError("no clouds in the pictures");
		for (int i = 0; i < normal.size(); i++) {
			double different = differentPixels(normal.get(i), kept.get(i));
			PneumonoClient.LOGGER.info("Cloud picture {}: {}% of it is different", i, String.format("%.3f", different * 100));
			if (different > 0.002) throw new AssertionError("clouds from the background look different in picture " + i + ": " + different);
		}
		world.getServer().runCommand("tick unfreeze");
		context.runOnClient(mc -> mc.options.cloudStatus().set(clouds));
		context.getInput().pressKey(InputConstants.KEY_F1);
		for (Module m : Modules.ALL) m.enabled.reset();
	}

	/** Clouds out of view are left out. Looks around, up and down, once with all of them and once without. Beryl can draw them from other places than the camera, so there all of them stay. */
	private static void cloudsInView(ClientGameTestContext context, String place) {
		if (FabricLoader.getInstance().isModLoaded("beryl")) return;
		int[][] directions = {{0, -90}, {40, -35}, {130, -10}, {220, 5}, {310, 20}, {0, 60}};
		int most = 0;
		for (int[] direction : directions) {
			context.runOnClient(mc -> {
				mc.player.setYRot(direction[0]);
				mc.player.setXRot(direction[1]);
			});
			String name = "vulkan-clouds-" + place + "-" + direction[0] + "-" + direction[1];
			// Land far below still comes in at first, and then the pictures are different too.
			for (int tries = 5; ; tries--) {
				context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(false));
				context.waitTicks(2);
				BufferedImage all = read(context.takeScreenshot(name + "-all"));
				int faces = (int) ours("VulkanClouds", "drawn");
				context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(true));
				context.waitTicks(2);
				double different = differentPixels(all, read(context.takeScreenshot(name + "-in-view")));
				int left = (int) ours("VulkanClouds", "drawn");
				PneumonoClient.LOGGER.info("{}: {} of {} faces drawn, {}% of the picture is different", name, left, faces, String.format("%.3f", different * 100));
				if (left > faces / 2) throw new AssertionError("clouds out of view are drawn: " + left + " of " + faces + " in " + name);
				most = Math.max(most, faces);
				if (different == 0) break;
				if (tries == 0) throw new AssertionError("clouds in view are missing: " + different + " of the picture is different in " + name);
				context.waitTicks(20);
			}
		}
		if (most == 0) throw new AssertionError("no clouds were drawn");
		context.runOnClient(mc -> Modules.FAST_DRAWING.enabled.set(false));
	}

	/**
	 * VulkanMod looks at the cloud distance in its settings when it makes new clouds, which is when the wind has moved by one of them.
	 * We keep the old ones for five, and that is more than a minute. The player must not have to wait that long to see what they chose.
	 */
	private static void cloudDistance(ClientGameTestContext context, TestSingleplayerContext world, BufferedImage far) {
		int distance = context.computeOnClient(mc -> mc.options.cloudRange().get());
		context.runOnClient(mc -> mc.options.cloudRange().set(4));
		// There and back, for new clouds that are only made for the place around the player.
		for (int x : new int[] {0, 2000}) {
			world.getServer().runCommand("tp @a " + x + " 230 60 30 30");
			context.waitTicks(10);
			Chunks.waitFor(world);
			context.waitTicks(20);
		}
		double near = differentPixels(far, read(context.takeScreenshot("vulkan-clouds-near")));
		context.runOnClient(mc -> mc.options.cloudRange().set(distance));
		context.waitTicks(20);
		double different = differentPixels(far, read(context.takeScreenshot("vulkan-clouds-far-again")));
		if (near < 0.05 || different > 0.002) throw new AssertionError("a new cloud distance is not used: " + near + " of the picture is different with a small one, " + different + " after going back");
	}

	/**
	 * Without smaller copies of the textures, land that is far away flickers. VulkanMod looked only once how many copies there are. So after a
	 * start with none, because of a pack or the setting for them, it went on without them when they were there.
	 */
	private static void mipmapsAreBack(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		int levels = context.computeOnClient(mc -> mc.options.mipmapLevels().get());
		context.getInput().pressKey(InputConstants.KEY_F1);
		for (String command : List.of("gamemode spectator @a", "tp @a 0 148 0 0 10")) world.getServer().runCommand(command);
		context.waitTicks(10);
		// The ground can only be made where the land is there
		Chunks.waitFor(world);
		for (String command : List.of("fill -40 146 0 40 146 70 cobblestone", "tick freeze")) world.getServer().runCommand(command);
		context.waitTicks(10);
		List<BufferedImage> pictures = new ArrayList<>();
		for (int now : new int[] {levels, 0, levels}) {
			CompletableFuture<?> done = context.computeOnClient(mc -> {
				mc.options.mipmapLevels().set(now);
				mc.updateMaxMipLevel(now);
				return mc.reloadResourcePacks();
			});
			context.waitFor(mc -> done.isDone() && !Game.loading() && Pipelines.done(), 1200);
			// As after a start with this setting
			if (now == 0) context.runOnClient(mc -> {
				Object renderer = Class.forName("net.vulkanmod.render.chunk.WorldRenderer").getMethod("getInstance").invoke(null);
				renderer.getClass().getMethod("resetSampler").invoke(renderer);
			});
			Chunks.waitFor(world);
			context.waitTicks(20);
			pictures.add(read(context.takeScreenshot("vulkan-mipmaps-" + pictures.size() + "-" + now)));
		}
		for (String command : List.of("tick unfreeze", "fill -40 146 0 40 146 70 air")) world.getServer().runCommand(command);
		context.getInput().pressKey(InputConstants.KEY_F1);
		double none = differentPixels(pictures.get(0), pictures.get(1)), again = differentPixels(pictures.get(0), pictures.get(2));
		if (none < 0.02) throw new AssertionError("the land looks the same without smaller copies of its textures, so this place can't show whether they are used: " + none);
		if (again > none / 10) throw new AssertionError("smaller copies of the textures are not used after a start without them: " + again + " of the picture is different, " + none + " without them");
	}

	/** The one that blocks, menus and clouds share. */
	private static Object listOfCorners() {
		try {
			Object drawer = Class.forName("net.vulkanmod.vulkan.Renderer").getMethod("getDrawer").invoke(null);
			Object list = drawer.getClass().getMethod("getQuadsIndexBuffer").invoke(drawer);
			return list.getClass().getMethod("getIndexBuffer").invoke(list);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Moves in steps of about three clouds, and then far away. The first picture at each height is of new clouds, the ones after that may not be. */
	private static List<BufferedImage> cloudPictures(ClientGameTestContext context, TestSingleplayerContext world, int[][] views, String name) {
		List<BufferedImage> pictures = new ArrayList<>();
		for (int[] view : views) {
			for (int step = 0; step < 5; step++) {
				world.getServer().runCommand("tp @a " + (step < 4 ? step * 40 : 2000) + " " + view[0] + " " + step * 15 + " 30 " + view[1]);
				context.waitTicks(10);
				Chunks.waitFor(world);
				context.waitTicks(20);
				pictures.add(read(context.takeScreenshot("vulkan-clouds-" + view[0] + "-" + step + "-" + name)));
			}
			if (Modules.FEWER_FREEZES.on()) cloudsInView(context, "at-" + view[0]);
		}
		return pictures;
	}

	/** On the way to another world, VulkanMod made its grid for all chunks twice. Ours gives the next world the lists of the last one. */
	private static void anotherWorld(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		AtomicInteger grids = new AtomicInteger();
		Runnable count = grids::incrementAndGet;
		context.runOnClient(mc -> {
			Object renderer = Class.forName("net.vulkanmod.render.chunk.WorldRenderer").getMethod("getInstance").invoke(null);
			renderer.getClass().getMethod("addOnAllChangedCallback", Runnable.class).invoke(renderer, count);
			Modules.FEWER_FREEZES.enabled.set(false);
			byte[] normal = newList();
			Modules.FEWER_FREEZES.enabled.reset();
			// The second one is the first one again
			for (int i = 0; i < 2; i++) if (!Arrays.equals(normal, newList())) throw new AssertionError("a new list of what to draw is not empty");
		});
		for (String there : List.of("execute in the_nether run tp @a 0 100 0", "execute in overworld run tp @a 0 150 0")) {
			int before = grids.get();
			Object last = context.computeOnClient(mc -> mc.level);
			world.getServer().runCommand(there);
			context.waitFor(mc -> mc.level != last && !(Game.screen() instanceof LevelLoadingScreen), 400);
			if (grids.get() != before + 1) throw new AssertionError("VulkanMod made its grid " + (grids.get() - before) + " times on the way to another world");
		}
		Chunks.waitFor(world);
		context.runOnClient(mc -> {
			Object renderer = Class.forName("net.vulkanmod.render.chunk.WorldRenderer").getMethod("getInstance").invoke(null);
			((List<?>) field(renderer.getClass(), "onAllChangedCallbacks").get(renderer)).remove(count);
		});
	}

	/**
	 * Walks to and fro over the border of a chunk and puts up and removes glass. VulkanMod did not free the memory on the graphics card
	 * of what left the view or was removed, so there were more pieces of memory in use than parts of the world with something in them.
	 */
	private static void landMemory(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("fill 2 149 20 5 150 20 glass");
		for (int i = 0; i < 6; i++) {
			world.getServer().runCommand("tp @a 8 150 " + (i % 2 == 0 ? 8 : 24) + " 0 40");
			context.waitTicks(10);
			Chunks.waitFor(world);
		}
		world.getServer().runCommand("fill 2 149 20 5 150 20 air");
		context.waitTicks(10);
		Chunks.waitFor(world);
		context.waitTicks(5); // Memory is freed once no frame uses it any more.
		context.runOnClient(mc -> {
			Object renderer = Class.forName("net.vulkanmod.render.chunk.WorldRenderer").getMethod("getInstance").invoke(null);
			Object areas = renderer.getClass().getMethod("getChunkAreaManager").invoke(renderer);
			Object[] kinds = Class.forName("net.vulkanmod.render.vertex.TerrainRenderType").getEnumConstants();
			Method place = Class.forName("net.vulkanmod.render.chunk.buffer.DrawParametersBuffer").getMethod("getParamsPtr", long.class, int.class, int.class, int.class);
			int inUse = 0, needed = 0;
			for (Object area : (Object[]) field(areas.getClass(), "chunkAreasArr").get(areas)) {
				Object land = area.getClass().getMethod("getDrawBuffers").invoke(area);
				long list = (long) land.getClass().getMethod("getDrawParamsPtr").invoke(land);
				for (int kind = 0; kind < kinds.length; kind++) {
					Object faces = ((Map<?, ?>) land.getClass().getMethod("getVertexBuffers").invoke(land)).get(kinds[kind]);
					if (faces == null) continue;
					inUse += ((Map<?, ?>) field(faces.getClass(), "usedSegments").get(faces)).size();
					for (int part = 0; part < 512; part++) {
						boolean any = false;
						// The third number is where the faces start, or -1.
						for (int side = 0; side < 7; side++) any |= MemoryUtil.memGetInt((long) place.invoke(null, list, part, kind, side) + 8) != -1;
						if (any) needed++;
					}
				}
			}
			if (needed == 0 || inUse != needed) throw new AssertionError(needed + " parts of the world have faces, but " + inUse + " pieces of memory are in use");
		});
	}

	/** Blocks that change in view and behind you get drawn, without a new search of the whole world for each. */
	private static void changesWithoutSearch(ClientGameTestContext context, TestSingleplayerContext world) throws ReflectiveOperationException {
		for (String command : List.of("gamemode spectator @a", "fill 0 144 24 15 159 24 stone", "fill 0 144 -8 15 159 -8 stone", "tp @a 8 150 8 0 0")) world.getServer().runCommand(command);
		context.waitTicks(20);
		Chunks.waitFor(world);
		context.waitTicks(20);
		int before = context.computeOnClient(mc -> searches());
		for (int i = 0; i < 21; i++) {
			String color = i % 2 == 0 ? "lime_concrete" : "stone";
			world.getServer().runCommand("fill 0 144 24 15 159 24 " + color);
			world.getServer().runCommand("fill 0 144 -8 15 159 -8 " + color);
			context.waitTicks(3);
		}
		Chunks.waitFor(world);
		int searches = (short) (context.computeOnClient(mc -> searches()) - before);
		int front = count(context.takeScreenshot("vulkan-changed-in-view"), VulkanModTest::isLime);
		world.getServer().runCommand("tp @a 8 150 8 180 0");
		context.waitTicks(20);
		Chunks.waitFor(world);
		int back = count(context.takeScreenshot("vulkan-changed-behind"), VulkanModTest::isLime);
		if (front < 50000 || back < 50000) throw new AssertionError("changed walls are not drawn: " + front + " green pixels in front, " + back + " behind");
		if (WideView.on() && searches > 5) throw new AssertionError(searches + " searches for 21 changes that can't bring anything new into view");
		world.getServer().runCommand("fill 0 144 24 15 159 24 air");
		world.getServer().runCommand("fill 0 144 -8 15 159 -8 air");
	}

	/** VulkanMod counts its searches. */
	private static int searches() throws ReflectiveOperationException {
		Object renderer = Class.forName("net.vulkanmod.render.chunk.WorldRenderer").getMethod("getInstance").invoke(null);
		return (short) renderer.getClass().getMethod("getLastFrame").invoke(renderer);
	}

	/** What is in a new list. Then writes something else into it and gives it back. */
	private static byte[] newList() throws ReflectiveOperationException {
		Class<?> lists = Class.forName("net.vulkanmod.render.chunk.buffer.DrawParametersBuffer");
		int kinds = ((Object[]) Class.forName("net.vulkanmod.render.vertex.TerrainRenderType").getField("VALUES").get(null)).length;
		byte[] content = new byte[(int) (long) lists.getMethod("getParamsPtr", long.class, int.class, int.class, int.class).invoke(null, 0L, 0, kinds, 0)];
		long list = (long) lists.getMethod("allocateBuffer").invoke(null);
		MemoryUtil.memByteBuffer(list, content.length).get(content);
		MemoryUtil.memSet(list, 7, content.length);
		lists.getMethod("freeBuffer", long.class).invoke(null, list);
		return content;
	}

	/** Once the title screen is up, no menu, item or new window size may make the game stop to make a pipeline. */
	private static void pipelines(ClientGameTestContext context, TestSingleplayerContext world) {
		// They are made each time the game has loaded its shaders. Other tests load them with the client's features off, and then none are made.
		context.runOnClient(Minecraft::reloadResourcePacks);
		context.waitTick();
		context.waitFor(mc -> !Game.loading(), 1200);
		waitForPipelines(context);
		context.waitTicks(20);
		context.takeScreenshot("vulkan-after-reload");
		world.getServer().runCommand("gamemode survival @a");
		context.waitTicks(20);
		int before = (int) ours("VulkanPipelines", "stops");
		world.getServer().runCommand("give @a diamond_sword[enchantments={sharpness:5}]");
		world.getServer().runCommand("give @a diamond_chestplate[enchantments={protection:4}]");
		world.getServer().runCommand("effect give @a poison");
		context.waitTicks(20);
		context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		context.waitTicks(5);
		context.setScreen(() -> new PauseScreen(true));
		context.waitTicks(5);
		context.setScreen(() -> null);
		int width = context.computeOnClient(mc -> mc.getWindow().getScreenWidth());
		int height = context.computeOnClient(mc -> mc.getWindow().getScreenHeight());
		context.getInput().resizeWindow(width + 60, height + 30);
		context.waitTicks(10);
		context.getInput().resizeWindow(width, height);
		context.waitTicks(10);
		int made = (int) ours("VulkanPipelines", "stops") - before;
		if (made > 0) throw new AssertionError("the game stopped " + made + " times to make a pipeline");
	}

	private static void waitForPipelines(ClientGameTestContext context) {
		context.waitFor(mc -> (boolean) ours("VulkanPipelines", "done"), 1200);
	}

	/** Reads a field or calls a method of ours that only this version has. */
	private static Object ours(String type, String name) {
		try {
			Class<?> found = Class.forName("dev.pneumono.client.vulkan." + type);
			for (Field field : found.getFields()) {
				if (field.getName().equals(name)) return field.get(null);
			}
			return found.getMethod(name).invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** The part of the picture, from 0 to 1, that anyone could see a difference in. */
	private static double differentPixels(BufferedImage a, BufferedImage b) {
		int different = 0;
		for (int y = 0; y < a.getHeight(); y++) {
			for (int x = 0; x < a.getWidth(); x++) {
				int p = a.getRGB(x, y), q = b.getRGB(x, y);
				int most = Math.max(Math.abs((p >> 16 & 255) - (q >> 16 & 255)), Math.max(Math.abs((p >> 8 & 255) - (q >> 8 & 255)), Math.abs((p & 255) - (q & 255))));
				if (most > 6) different++;
			}
		}
		return different / (double) (a.getWidth() * a.getHeight());
	}

	/** Average of the middle of the picture, from 0 to 255. */
	private static double middleBrightness(Path screenshot) {
		BufferedImage image = read(screenshot);
		int w = image.getWidth() / 5;
		int h = image.getHeight() / 5;
		long sum = 0;
		for (int rgb : image.getRGB(2 * w, 2 * h, w, h, null, 0, w)) sum += (rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255);
		return sum / (3.0 * w * h);
	}

	private static void checkForgotten() {
		int blurs = 0;
		try {
			Class<?> type = Class.forName("net.vulkanmod.vulkan.shader.Pipeline");
			for (Object pipeline : (List<?>) field(type, "PIPELINES").get(null)) {
				String name = (String) field(type, "name").get(pipeline);
				if (!name.startsWith("blur/")) continue;
				blurs++;
				for (Object sets : (Object[]) field(type, "descriptorSets").get(pipeline)) {
					if (field(sets.getClass(), "currentIdx").getInt(sets) != -1) throw new AssertionError(name + " still remembers a texture");
				}
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("VulkanMod changed inside, so check that its texture fix is still needed and still works", e);
		}
		if (blurs == 0) throw new AssertionError("found no menu blur in VulkanMod");
	}

	private static Field field(Class<?> type, String name) throws NoSuchFieldException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}
}
