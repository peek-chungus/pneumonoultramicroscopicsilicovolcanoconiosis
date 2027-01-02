package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.platform.Pipelines;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** The video settings of 1.21.11 are VulkanMod's own. They have to show what is set, and keep what the player changes. */
public final class VideoSettingsTest implements FabricClientGameTest {
	private static final String DISTANCE = "options.renderDistance", SMOOTH_LIGHTING = "options.ao", PRESET = "options.graphics.preset", FULLSCREEN_SIZE = "options.fullscreen.resolution", FULLSCREEN_RATE = "vulkanmod.options.refreshRate";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || !FabricLoader.getInstance().isModLoaded("vulkanmod")) return;
		int width = context.computeOnClient(mc -> mc.getWindow().getScreenWidth()), height = context.computeOnClient(mc -> mc.getWindow().getScreenHeight());
		context.getInput().resizeWindow(854, 480);
		smoothLighting(context);
		presets(context);
		closing(context);
		undo(context);
		sliders(context);
		scrollBar(context);
		search(context);
		otherSize(context);
		longNames(context);
		fullscreenSize(context);
		context.getInput().resizeWindow(width, height);
		context.setScreen(TitleScreen::new);
	}

	/** The game's setting counts, VulkanMod's own doesn't. */
	private static void smoothLighting(ClientGameTestContext context) {
		for (boolean on : new boolean[] {false, true}) {
			context.runOnClient(mc -> mc.options.ambientOcclusion().set(on));
			open(context);
			Object shown = context.computeOnClient(mc -> shown(SMOOTH_LIGHTING));
			if (!shown.equals(on ? 1 : 0)) throw new AssertionError("smooth lighting is " + on + ", the video settings show " + shown);
		}
	}

	/** A preset changes many other settings, but not one that the player changes together with it. */
	private static void presets(ClientGameTestContext context) {
		int distance = context.computeOnClient(mc -> mc.options.renderDistance().get());
		for (GraphicsPreset preset : new GraphicsPreset[] {GraphicsPreset.FAST, GraphicsPreset.FANCY}) {
			// Another one than now, or it is not a change
			int wanted = context.computeOnClient(mc -> mc.options.renderDistance().get() == 6 ? 5 : 6);
			open(context);
			context.runOnClient(mc -> {
				change(PRESET, preset);
				change(DISTANCE, wanted);
			});
			click(context, "vulkanmod.options.buttons.apply");
			ready(context);
			int kept = context.computeOnClient(mc -> mc.options.renderDistance().get());
			if (kept != wanted) throw new AssertionError("the player chose a preset and a render distance of " + wanted + ", but it is " + kept);
			context.runOnClient(mc -> rows().forEach((name, row) -> {
				Object set = ((Supplier<?>) get(row, "valueSupplier")).get(), shown = call(row, "getNewValue");
				if (!set.equals(shown)) throw new AssertionError("after a preset, " + name + " is " + set + ", but the video settings show " + shown);
			}));
			context.takeScreenshot("video-settings-" + preset.getSerializedName());
		}
		context.runOnClient(mc -> mc.options.renderDistance().set(distance));
	}

	/** With Done and with Escape, both without Apply. */
	private static void closing(ClientGameTestContext context) {
		for (boolean done : new boolean[] {true, false}) {
			int wanted = context.computeOnClient(mc -> mc.options.renderDistance().get()) == 5 ? 6 : 5;
			open(context);
			context.runOnClient(mc -> change(DISTANCE, wanted));
			if (done) click(context, "gui.done");
			else context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitForScreen(OptionsScreen.class);
			int set = context.computeOnClient(mc -> mc.options.renderDistance().get());
			if (set != wanted) throw new AssertionError("changed the render distance to " + wanted + " and closed the video settings, but it is " + set);
			try {
				List<String> file = Files.readAllLines(FabricLoader.getInstance().getGameDir().resolve("options.txt"));
				if (!file.contains("renderDistance:" + wanted)) throw new AssertionError("the changed render distance is not in the settings file");
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
	}

	private static void undo(ClientGameTestContext context) {
		int before = context.computeOnClient(mc -> mc.options.renderDistance().get());
		open(context);
		context.runOnClient(mc -> change(DISTANCE, before + 1));
		click(context, "vulkanmod.options.buttons.undo");
		click(context, "gui.done");
		context.waitForScreen(OptionsScreen.class);
		int after = context.computeOnClient(mc -> mc.options.renderDistance().get());
		if (after != before) throw new AssertionError("the render distance was " + before + ", and after Undo it is " + after);
	}

	/** People often let go of a slider when the mouse has left it. */
	private static void sliders(ClientGameTestContext context) {
		open(context);
		page(context, 1);
		double[] slider = context.computeOnClient(mc -> {
			Object widget = call(rows().get(DISTANCE), "getWidget");
			return onScreen((int) get(widget, "controlX") + 20, (int) call(widget, "getY") + 10);
		});
		context.getInput().setCursorPos(slider[0], slider[1]);
		context.waitTick();
		context.getInput().holdMouse(0);
		context.waitTick();
		for (double y : new double[] {slider[1], 470}) {
			context.getInput().setCursorPos(slider[0] + 30, y);
			context.waitTick();
		}
		context.getInput().releaseMouse(0);
		context.waitTick();
		Object held = context.computeOnClient(mc -> call(list(), "getHoveredWidget", -1.0, -1.0));
		if (held != null) throw new AssertionError("a slider is still held after the mouse was let go below the list");
	}

	private static void scrollBar(ClientGameTestContext context) {
		open(context);
		page(context, 1);
		double[] bar = context.computeOnClient(mc -> onScreen((int) call(list(), "getX") + (int) call(list(), "getWidth") + 1, (int) call(list(), "getY") + 5));
		context.getInput().setCursorPos(bar[0], bar[1]);
		context.waitTick();
		context.getInput().holdMouse(0);
		context.waitTick();
		context.getInput().setCursorPos(bar[0], bar[1] + 60);
		context.waitTick();
		context.getInput().releaseMouse(0);
		context.waitTick();
		context.takeScreenshot("video-settings-scrolled");
		float moved = context.computeOnClient(mc -> (float) call(list(), "getScrollAmount"));
		if (moved < 20) throw new AssertionError("pulled the scroll bar down, but the list moved by " + moved);
	}

	private static void search(ClientGameTestContext context) {
		open(context);
		double[] field = context.computeOnClient(mc -> onScreen((int) call(get(Game.screen(), "searchField"), "getX") + 20, 14));
		context.getInput().setCursorPos(field[0], field[1]);
		context.waitTick();
		context.getInput().pressMouse(0);
		context.waitTick();
		for (int key : new int[] {InputConstants.KEY_R, InputConstants.KEY_E, InputConstants.KEY_N, InputConstants.KEY_D, InputConstants.KEY_E, InputConstants.KEY_R, InputConstants.KEY_SPACE, InputConstants.KEY_D, InputConstants.KEY_I}) {
			context.getInput().pressKey(key);
			context.waitTick();
		}
		context.takeScreenshot("video-settings-search");
		found(context, "render di");
		// The search stays when the window gets another size, and shows rows that still count
		context.getInput().resizeWindow(900, 500);
		context.waitTicks(3);
		found(context, "render di, in a window of another size");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(3);
	}

	private static void found(ClientGameTestContext context, String text) {
		context.runOnClient(mc -> {
			Map<String, Object> found = new LinkedHashMap<>();
			addRows(get(Game.screen(), "searchResultsPage"), found);
			if (!(boolean) get(Game.screen(), "isSearchActive") || found.get(DISTANCE) == null || found.get(DISTANCE) != rows().get(DISTANCE)) {
				throw new AssertionError("searched for \"" + text + "\", found " + found.keySet());
			}
		});
	}

	/** When the window gets another size, or goes to fullscreen, what the player has changed stays. */
	private static void otherSize(ClientGameTestContext context) {
		open(context);
		context.runOnClient(mc -> change(DISTANCE, 9));
		context.getInput().resizeWindow(900, 500);
		context.waitTicks(3);
		Object shown = context.computeOnClient(mc -> shown(DISTANCE));
		boolean canApply = context.computeOnClient(mc -> (boolean) get(get(Game.screen(), "applyButton"), "active"));
		if (!shown.equals(9) || !canApply) throw new AssertionError("changed the render distance to 9, then the size of the window. Now it shows " + shown + (canApply ? "" : " and can't be applied"));
		click(context, "vulkanmod.options.buttons.undo");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(3);
	}

	/** In a small window, names that are too long may not run into the buttons next to them. */
	private static void longNames(ClientGameTestContext context) {
		context.getInput().resizeWindow(640, 480);
		open(context);
		int pages = context.computeOnClient(mc -> ((List<?>) get(Game.screen(), "optionPages")).size());
		int tooLong = 0;
		for (int i = 0; i < pages; i++) {
			page(context, i);
			context.getInput().setCursorPos(1, 1);
			context.waitTicks(3);
			BufferedImage picture = read(context.takeScreenshot("video-settings-small-" + i));
			tooLong += context.computeOnClient(mc -> {
				int seen = 0;
				double scale = mc.getWindow().getGuiScale();
				int top = (int) call(list(), "getY"), bottom = top + (int) call(list(), "getHeight");
				Map<String, Object> rows = new LinkedHashMap<>();
				addRows(((List<?>) get(Game.screen(), "optionPages")).get((int) get(Game.screen(), "currentListIdx")), rows);
				for (Map.Entry<String, Object> row : rows.entrySet()) {
					Object widget = call(row.getValue(), "getWidget");
					int x = (int) get(widget, "controlX"), y = (int) call(widget, "getY");
					if (y < top || y + 20 > bottom || mc.font.width((Component) call(widget, "getName")) < x - (int) call(widget, "getX") - 8) continue;
					seen++;
					for (int py = (int) (y * scale); py < (y + 14) * scale; py++) {
						for (int px = (int) ((x - 3) * scale); px < x * scale; px++) {
							if ((picture.getRGB(px, py) & 255) > 150) throw new AssertionError("in a small window, the name of " + row.getKey() + " runs into its buttons");
						}
					}
				}
				return seen;
			});
		}
		if (tooLong == 0) throw new AssertionError("no name was too long for a small window, so this checked nothing");
		context.getInput().resizeWindow(854, 480);
	}

	/** Until the player chooses something else, fullscreen has the resolution and refresh rate that the monitor is set to, and not the highest that it knows. */
	@SuppressWarnings("unchecked")
	private static void fullscreenSize(ClientGameTestContext context) {
		open(context);
		String manager = "net.vulkanmod.config.video.VideoModeManager", size = "net.vulkanmod.config.video.VideoModeSet";
		long monitor = context.computeOnClient(mc -> (long) get(manager, "selectedMonitor"));
		Map<Long, Object[]> known = context.computeOnClient(mc -> (Map<Long, Object[]>) get(manager, "monitorToVideoModeSets"));
		Map<Long, Object> current = context.computeOnClient(mc -> (Map<Long, Object>) get(manager, "osVideoModes"));
		Object now = context.computeOnClient(mc -> current.get(monitor));
		Object config = context.computeOnClient(mc -> get("net.vulkanmod.Initializer", "CONFIG")), chosen = get(config, "videoMode");
		Object[] real = known.get(monitor), more = Arrays.copyOf(real, 2);
		int rate = (int) get(now, "refreshRate");
		String expected = get(now, "width") + " x " + get(now, "height") + " at " + rate;
		try {
			Constructor<?> make = Class.forName(size).getConstructor(int.class, int.class, int.class);
			more[0] = make.newInstance(get(now, "width"), get(now, "height"), get(now, "bitDepth"));
			call(more[0], "addRefreshRate", rate);
			call(more[0], "addRefreshRate", rate + 60);
			more[1] = make.newInstance(8192, 4320, 8);
			call(more[1], "addRefreshRate", 60);
			// As if the player had changed it in Windows since the game started
			Object before = Class.forName(size + "$VideoMode").getConstructor(int.class, int.class, int.class, int.class).newInstance(640, 480, 8, 30);
			context.runOnClient(mc -> {
				known.put(monitor, more);
				current.put(monitor, before);
				set(config, "videoMode", call(call(size, "getDummy"), "getVideoMode"));
			});
			open(context);
			String shown = context.computeOnClient(mc -> shown(FULLSCREEN_SIZE) + " at " + shown(FULLSCREEN_RATE));
			if (!shown.equals(expected)) throw new AssertionError("the monitor is set to " + expected + ", but fullscreen would have " + shown);
			context.runOnClient(mc -> change(FULLSCREEN_SIZE, more[1]));
			click(context, "gui.done");
			open(context);
			shown = context.computeOnClient(mc -> shown(FULLSCREEN_SIZE).toString());
			if (!shown.equals("8192 x 4320")) throw new AssertionError("chose 8192 x 4320 for fullscreen, but it would have " + shown);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		} finally {
			context.runOnClient(mc -> {
				known.put(monitor, real);
				current.put(monitor, now);
				set(config, "videoMode", chosen);
				call(config, "write");
			});
		}
	}

	/** Opens them the way a player does. */
	private static void open(ClientGameTestContext context) {
		context.setScreen(() -> new OptionsScreen(new TitleScreen(), net.minecraft.client.Minecraft.getInstance().options));
		context.clickScreenButton("options.video");
		context.waitTicks(2);
		String screen = context.computeOnClient(mc -> Game.screen().getClass().getSimpleName());
		if (!screen.equals("VOptionScreen")) throw new AssertionError("the video settings are not VulkanMod's any more but " + screen + ". If that is right, this test can go");
	}

	private static void ready(ClientGameTestContext context) {
		context.waitTicks(3);
		context.waitFor(mc -> !Game.loading() && Pipelines.done(), 1200);
	}

	private static void page(ClientGameTestContext context, int number) {
		click(context, () -> ((List<?>) get(Game.screen(), "pageButtons")).get(number));
	}

	private static void click(ClientGameTestContext context, String button) {
		click(context, () -> {
			for (Object b : (List<?>) get(Game.screen(), "buttons")) if (((Component) get(b, "message")).getContents() instanceof TranslatableContents name && name.getKey().equals(button)) return b;
			throw new AssertionError("no button " + button);
		});
	}

	private static void click(ClientGameTestContext context, Supplier<Object> widget) {
		double[] place = context.computeOnClient(mc -> {
			Object found = widget.get();
			return onScreen((int) call(found, "getX") + (int) call(found, "getWidth") / 2, (int) call(found, "getY") + (int) call(found, "getHeight") / 2);
		});
		context.getInput().setCursorPos(place[0], place[1]);
		context.waitTick();
		context.getInput().pressMouse(0);
		context.waitTicks(2);
	}

	private static double[] onScreen(double x, double y) {
		double scale = net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
		return new double[] {x * scale, y * scale};
	}

	/** The list of the page that is open. */
	private static Object list() {
		return call(((List<?>) get(Game.screen(), "optionPages")).get((int) get(Game.screen(), "currentListIdx")), "getOptionList");
	}

	/** The rows of all pages, by the name of their setting. */
	private static Map<String, Object> rows() {
		Map<String, Object> rows = new LinkedHashMap<>();
		for (Object page : (List<?>) get(Game.screen(), "optionPages")) addRows(page, rows);
		return rows;
	}

	private static void addRows(Object page, Map<String, Object> rows) {
		Object blocks = get(page, "optionBlocks");
		for (int i = 0; i < Array.getLength(blocks); i++) {
			Object options = call(Array.get(blocks, i), "options");
			for (int j = 0; j < Array.getLength(options); j++) {
				Object row = Array.get(options, j);
				Component name = (Component) get(row, "name");
				rows.put(name.getContents() instanceof TranslatableContents text ? text.getKey() : name.getString(), row);
			}
		}
	}

	private static Object shown(String row) {
		return call(rows().get(row), "getNewValue");
	}

	/** As if the player had moved the slider or pressed the arrows. */
	private static void change(String row, Object value) {
		call(rows().get(row), "setNewValue", value);
		call(Game.screen(), "updateState");
	}

	private static BufferedImage read(Path picture) {
		try {
			return ImageIO.read(picture.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** With the name of a class instead of an object, for what is static. */
	private static Object get(Object from, String name) {
		for (Class<?> type = type(from); type != null; type = type.getSuperclass()) {
			try {
				Field field = type.getDeclaredField(name);
				field.setAccessible(true);
				return field.get(from);
			} catch (NoSuchFieldException e) {
				// Maybe it is in the class above
			} catch (IllegalAccessException e) {
				throw new AssertionError(e);
			}
		}
		throw new AssertionError("VulkanMod's " + type(from).getSimpleName() + " has no " + name + " any more, so check that our fixes for its video settings still work");
	}

	private static void set(Object on, String name, Object value) {
		try {
			type(on).getField(name).set(on, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Object call(Object on, String name, Object... with) {
		for (Class<?> type = type(on); type != null; type = type.getSuperclass()) {
			for (Method method : type.getDeclaredMethods()) {
				if (!method.getName().equals(name) || method.getParameterCount() != with.length || method.isBridge()) continue;
				try {
					method.setAccessible(true);
					return method.invoke(on, with);
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(name + " of VulkanMod's " + type.getSimpleName() + " went wrong", e);
				}
			}
		}
		throw new AssertionError("VulkanMod's " + type(on).getSimpleName() + " has no " + name + " any more, so check that our fixes for its video settings still work");
	}

	private static Class<?> type(Object of) {
		try {
			return of instanceof String name ? Class.forName(name) : of.getClass();
		} catch (ClassNotFoundException e) {
			throw new AssertionError("VulkanMod has no " + of + " any more, so check that our fixes for its video settings still work");
		}
	}
}
