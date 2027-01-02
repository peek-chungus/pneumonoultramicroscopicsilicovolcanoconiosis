package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.ScreenshotPopup;
import dev.pneumono.client.gui.ScreenshotScreen;
import dev.pneumono.client.gui.ScreenshotViewScreen;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.shots.PictureReader;
import dev.pneumono.client.shots.Shot;
import dev.pneumono.client.shots.ShotPictures;
import dev.pneumono.client.shots.Shots;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.network.chat.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/** Takes screenshots with the key as a player does, uses the popup and its buttons, and goes through the menu with all of them. */
public final class ScreenshotTest implements FabricClientGameTest {
	/** The popup, in the client's units: its size, how far it is from the edges, and its buttons. */
	private static final int WIDTH = 132, HEIGHT = 91, EDGE = 8, SIDE = 20, GAP = 6;
	private static final int COPY = 0, FAVORITE = 1, DELETE = 2;
	private static final int MANY = 60;

	private ClientGameTestContext context;
	private final List<String> sounds = new ArrayList<>();
	private final List<Path> ours = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		SoundEventListener listener = Listening.to(sounds::add);
		context.getInput().resizeWindow(1920, 1080);
		context.runOnClient(mc -> {
			Modules.SCREENSHOTS.enabled.set(true);
			mc.getSoundManager().addListener(listener);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			world.getServer().runCommand("time set 1000");
			context.waitTicks(40);
			noFreeze();
			popup();
			notInTheNextOne();
			withoutHud();
			belowTheGamesOwn(world);
			buttons();
			opensFromInventory();
			off();
			views(world);
			menu();
			clientSettings();
			context.setScreen(() -> new PauseScreen(true));
			context.waitTicks(5);
			context.takeScreenshot("screenshots-pause-menu");
			context.clickScreenButton("Screenshots");
			context.waitForScreen(ScreenshotScreen.class);
			context.setScreen(() -> null);
		} finally {
			context.runOnClient(mc -> {
				mc.getSoundManager().removeListener(listener);
				Modules.SCREENSHOTS.settings().forEach(Setting::reset);
				Modules.SCREENSHOTS.enabled.reset();
				for (Shot shot : Shots.all()) if (Shots.favorite(shot)) Shots.toggleFavorite(shot);
			});
			for (Path file : ours) delete(file);
			context.getInput().resizeWindow(854, 480);
		}
		context.setScreen(TitleScreen::new);
		context.waitTicks(5);
		context.clickScreenButton("Screenshots");
		context.waitForScreen(ScreenshotScreen.class);
		context.setScreen(TitleScreen::new);
	}

	private Shot take() {
		Shot before = context.computeOnClient(mc -> ScreenshotPopup.shown());
		context.getInput().pressKey(options -> options.keyScreenshot);
		context.waitFor(mc -> ScreenshotPopup.shown() != null && !ScreenshotPopup.shown().equals(before), 200);
		Shot shot = context.computeOnClient(mc -> ScreenshotPopup.shown());
		ours.add(shot.file());
		return shot;
	}

	/** The picture is read on another thread, and is the same as the one the game reads itself. */
	private void noFreeze() {
		// This one takes its screenshots from another picture, so the game does it as always
		if (FabricLoader.getInstance().isModLoaded("beryl")) return;
		CompletableFuture<int[]> expected = new CompletableFuture<>(), read = new CompletableFuture<>();
		boolean ours = context.computeOnClient(mc -> {
			Screenshot.takeScreenshot(Frames.target(mc), picture -> expected.complete(pixels(picture)));
			Thread render = Thread.currentThread();
			return PictureReader.read(Frames.target(mc), picture -> read.complete(Thread.currentThread() == render ? null : pixels(picture)));
		});
		check(ours, "the game reads the picture of a screenshot itself");
		context.waitFor(mc -> expected.isDone() && read.isDone(), 200);
		check(read.join() != null, "the picture is read on the render thread");
		check(Arrays.equals(expected.join(), read.join()), "the picture is not the one the game reads itself");
	}

	/** Also closes it. */
	private static int[] pixels(NativeImage picture) {
		try (picture) {
			int[] size = {picture.getWidth(), picture.getHeight()};
			return IntStream.concat(Arrays.stream(size), Arrays.stream(picture.getPixels())).toArray();
		}
	}

	private void popup() {
		int lines = chatLines();
		sounds.clear();
		Shot shot = take();
		check(Files.exists(shot.file()), "the popup says that a screenshot is saved, but it is not there");
		check(sounds.contains("pneumono:screenshot"), "no camera sound, only " + sounds);
		check(chatLines() == lines, "the line in chat is still there");
		context.waitTicks(15);
		BufferedImage with = Pictures.take(context, "screenshots-popup"), without = read(shot.file());
		check(difference(with, without) > 20, "there is no popup in the corner");
		check(IntStream.range(0, without.getHeight()).map(y -> without.getRGB(200, y)).distinct().count() > 50, "the screenshot shows nothing but the sky");
		context.runOnClient(mc -> Modules.SCREENSHOTS.sound.set(false));
		sounds.clear();
		take();
		check(!sounds.contains("pneumono:screenshot"), "the camera sound can't be turned off");
		context.runOnClient(mc -> Modules.SCREENSHOTS.sound.reset());
	}

	/** One right after another. The first popup is still there when the key is pressed. */
	private void notInTheNextOne() {
		BufferedImage first = read(take().file());
		context.waitTicks(15);
		check(context.computeOnClient(mc -> ScreenshotPopup.shown() != null), "the popup is gone too soon");
		double difference = difference(first, read(take().file()));
		check(difference < 8, "the popup of the last screenshot is in the next one, which is " + difference + " different");
	}

	private void withoutHud() {
		context.getInput().pressKey(options -> options.keyToggleGui);
		Shot shot = take();
		context.waitTicks(15);
		check(difference(Pictures.take(context, "screenshots-popup-without-hud"), read(shot.file())) > 20, "no popup while the HUD is hidden");
		context.getInput().pressKey(options -> options.keyToggleGui);
		context.waitFor(mc -> ScreenshotPopup.shown() == null, 200);
	}

	/** Icons of effects and the game's notices are in the same corner. */
	private void belowTheGamesOwn(TestSingleplayerContext world) {
		context.runOnClient(mc -> {
			Listening.notices(mc).clear();
			// At less than 10 frames per second, which shaders need on a test machine, it would be gone before the end of this.
			Modules.SCREENSHOTS.seconds.set(10.0);
		});
		world.getServer().runCommand("effect give @a minecraft:speed 100");
		world.getServer().runCommand("effect give @a minecraft:slowness 100");
		context.waitTicks(10);
		take();
		context.waitTicks(15);
		context.takeScreenshot("screenshots-popup-effects");
		check(top() >= 51, "the popup covers the icons of effects");
		world.getServer().runCommand("effect clear @a");
		context.runOnClient(mc -> SystemToast.add(Listening.notices(mc), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("A notice"), Component.literal("of the game")));
		context.waitTicks(20);
		context.takeScreenshot("screenshots-popup-notice");
		check(top() >= 32, "the popup covers a notice, it is at " + top());
		context.runOnClient(mc -> Listening.notices(mc).clear());
		context.waitTicks(20);
		check(context.computeOnClient(mc -> ScreenshotPopup.shown() != null), "the popup was gone before this was through");
		check(top() < 20, "the popup does not go back to the corner, it is at " + top());
		context.runOnClient(mc -> Modules.SCREENSHOTS.seconds.reset());
		context.waitFor(mc -> ScreenshotPopup.shown() == null, 300);
	}

	/** In the units of the game. */
	private float top() {
		return context.computeOnClient(mc -> ScreenshotPopup.top() * Game.uiScale());
	}

	private void buttons() {
		Shot shot = take();
		context.setScreen(() -> new ChatScreen("", false));
		context.waitTicks(10);
		toPopup(FAVORITE);
		context.waitTicks(5);
		context.takeScreenshot("screenshots-popup-buttons");
		click();
		check(context.computeOnClient(mc -> Shots.favorite(shot)), "the star does nothing");
		check(context.computeOnClient(mc -> Game.screen() instanceof ChatScreen), "the click on the popup closed the chat");
		toPopup(COPY);
		click();
		context.waitTicks(5);
		context.takeScreenshot("screenshots-popup-copied");
		check(context.computeOnClient(mc -> mc.keyboardHandler.getClipboard()).endsWith(shot.name()), "nothing was copied");
		// It waits for the mouse. Normally it is gone after 4 seconds.
		context.waitTicks(100);
		check(context.computeOnClient(mc -> shot.equals(ScreenshotPopup.shown())), "the popup went away under the mouse");
		toPopup(DELETE);
		click();
		context.waitTicks(3);
		context.takeScreenshot("screenshots-popup-delete");
		check(Files.exists(shot.file()), "one click deleted the screenshot");
		click();
		check(!Files.exists(shot.file()), "the second click did not delete the screenshot");
		check(context.computeOnClient(mc -> ScreenshotPopup.shown() == null && !Shots.favorite(shot)), "something of the deleted screenshot is left");
		context.setScreen(() -> null);
	}

	private void opensFromInventory() {
		Shot shot = take();
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitForScreen(InventoryScreen.class);
		toPopup(-1);
		click();
		context.waitForScreen(ScreenshotViewScreen.class);
		check(context.computeOnClient(mc -> ScreenshotPopup.shown() == null && Shots.all().getFirst().equals(shot)), "the popup is still there, or the new screenshot is not the first");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(ScreenshotScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
	}

	/** Exactly as without the client. */
	private void off() {
		context.runOnClient(mc -> Modules.SCREENSHOTS.enabled.set(false));
		int lines = chatLines();
		sounds.clear();
		context.getInput().pressKey(options -> options.keyScreenshot);
		context.waitFor(mc -> chatLines(mc) > lines, 200);
		check(context.computeOnClient(mc -> ScreenshotPopup.shown() == null) && !sounds.contains("pneumono:screenshot"), "it does something while it is off");
		context.getInput().pressKey(PneumonoClient.SCREENSHOTS_KEY);
		context.waitTicks(3);
		check(context.computeOnClient(mc -> Game.screen() == null), "the key opens the menu while it is off");
		context.runOnClient(mc -> {
			Modules.SCREENSHOTS.enabled.set(true);
			Game.chat().clearMessages(true);
		});
	}

	/** Some that look different, and copies of them for a long list. */
	private void views(TestSingleplayerContext world) {
		Path folder = context.computeOnClient(mc -> Shots.folder());
		List<Path> taken = new ArrayList<>();
		int[][] views = {{1000, 0, 10}, {12800, 90, 0}, {6000, 180, 25}, {18000, 270, -20}, {23200, 270, 5}};
		for (int[] view : views) {
			world.getServer().runCommand("time set " + view[0]);
			world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ " + view[1] + " " + view[2]);
			context.waitTicks(30);
			taken.add(take().file());
		}
		world.getServer().runCommand("time set 1000");
		try {
			for (int i = 0; i < MANY; i++) {
				Path copy = folder.resolve("copy-" + i + ".png");
				Files.copy(taken.get(i % taken.size()), copy);
				Files.setLastModifiedTime(copy, FileTime.fromMillis(System.currentTimeMillis() - (i + 1) * 5_000_000L));
				ours.add(copy);
			}
			Path damaged = folder.resolve("damaged.png");
			Files.write(damaged, new byte[1000]);
			ours.add(damaged);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void menu() {
		context.runOnClient(mc -> Shots.toggleFavorite(Shots.all().get(1)));
		context.getInput().pressKey(PneumonoClient.SCREENSHOTS_KEY);
		context.waitForScreen(ScreenshotScreen.class);
		context.waitFor(mc -> Shots.all().size() > MANY && Shots.all().stream().anyMatch(shot -> shot.name().equals("damaged.png")), 200);
		for (int[] size : new int[][] {{854, 480}, {2560, 1440}, {1920, 1080}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(3);
			toCell(0);
			context.waitFor(mc -> ShotPictures.ready() >= 6, 400);
			context.waitTicks(20);
			context.takeScreenshot("screenshots-menu-" + size[0] + "x" + size[1]);
		}
		// So low that a picture is higher than the list.
		context.getInput().resizeWindow(1920, 170);
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_DOWN);
		context.getInput().pressKey(InputConstants.KEY_UP);
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(3);
		int count = context.computeOnClient(mc -> Shots.all().size());
		for (int i = 0; i < 100; i++) context.getInput().scroll(-1);
		context.waitTicks(40);
		context.takeScreenshot("screenshots-menu-end");
		for (int i = 0; i < 100; i++) context.getInput().scroll(1);
		context.waitTicks(20);
		context.clickScreenButton("Favorites");
		context.waitTicks(10);
		context.takeScreenshot("screenshots-menu-favorites");
		context.clickScreenButton("All");
		context.waitTicks(10);
		toCell(1);
		click();
		context.waitForScreen(ScreenshotViewScreen.class);
		context.getInput().setCursorPos(5, 5);
		context.waitTicks(40);
		context.takeScreenshot("screenshots-view");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(20);
		context.takeScreenshot("screenshots-view-854x480");
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(5);
		Shot second = context.computeOnClient(mc -> Shots.all().get(1));
		context.getInput().pressKey(InputConstants.KEY_LEFT);
		context.getInput().pressKey(InputConstants.KEY_RIGHT);
		// A touchpad sends small steps. Together these are one, so the key goes back to the same picture.
		for (int i = 0; i < 4; i++) context.getInput().scroll(-0.25);
		context.getInput().pressKey(InputConstants.KEY_LEFT);
		context.clickScreenButton("Delete");
		context.waitTicks(5);
		context.takeScreenshot("screenshots-view-delete");
		check(Files.exists(second.file()), "one click on Delete was enough");
		context.clickScreenButton("Really delete?");
		context.waitTicks(3);
		check(!Files.exists(second.file()) && context.computeOnClient(mc -> Shots.all().size()) == count - 1, "Delete did not delete the one that was shown");
		check(context.computeOnClient(mc -> Game.screen() instanceof ScreenshotViewScreen), "the next one is not shown after that");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(ScreenshotScreen.class);
		context.getInput().pressKey(PneumonoClient.SCREENSHOTS_KEY);
		context.waitForScreen(null);
	}

	/** The button at the bottom of every tab, where it covers no other one, and back again. */
	private void clientSettings() {
		for (int[] size : new int[][] {{640, 360}, {1920, 1080}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.setScreen(() -> new MenuScreen(null));
			context.waitTicks(2);
			for (String tab : List.of("Quick access", "HUD", "Game", "Boost", "Mods", "Slop")) {
				context.clickScreenButton(tab);
				MenuTest.settle(context);
				if (tab.equals("Game")) {
					// "Undo" comes up beside them, which is the most that can be there.
					context.clickScreenButton("All off");
					MenuTest.settle(context);
				}
				context.waitTicks(8);
				String covered = context.computeOnClient(mc -> {
					List<Button> buttons = new ArrayList<>(Game.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList());
					// Tiles have their settings button on top of them.
					int bottom = buttons.stream().filter(b -> b.getMessage().getString().equals("Screenshots")).mapToInt(Button::getY).max().orElseThrow();
					buttons.removeIf(b -> b.getY() != bottom);
					for (Button a : buttons) for (Button b : buttons) if (a != b && a.getX() < b.getRight() && b.getX() < a.getRight()) return a.getMessage().getString() + " and " + b.getMessage().getString();
					return "";
				});
				check(covered.isEmpty(), tab + ": these cover each other: " + covered);
				context.takeScreenshot("screenshots-settings-" + tab.toLowerCase(Locale.ROOT) + "-" + size[0]);
				if (tab.equals("Game")) {
					context.clickScreenButton("Undo");
					MenuTest.settle(context);
				}
			}
		}
		context.clickScreenButton("Screenshots");
		context.waitForScreen(ScreenshotScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(MenuScreen.class);
		context.setScreen(() -> null);
	}

	private int chatLines() {
		return context.computeOnClient(ScreenshotTest::chatLines);
	}

	private static int chatLines(Minecraft mc) {
		try {
			Field lines = ChatComponent.class.getDeclaredField("allMessages");
			lines.setAccessible(true);
			return ((List<?>) lines.get(Game.chat())).size();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** One of the buttons, or -1 for the picture next to them. */
	private void toPopup(int button) {
		double[] at = context.computeOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale() * (double) Game.uiScale(), left = mc.getWindow().getWidth() / scale - WIDTH - EDGE, top = ScreenshotPopup.top();
			double x = button < 0 ? 15 : (WIDTH - 3 * SIDE - 2 * GAP) / 2.0 + button * (SIDE + GAP) + SIDE / 2.0;
			return new double[] {(left + x) * scale, (top + 39) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
	}

	/** Into the middle of a picture in the first row of the menu. */
	private void toCell(int i) {
		double[] at = context.computeOnClient(mc -> {
			ClientScreen screen = (ClientScreen) Game.screen();
			int room = screen.width - 48, columns = Math.clamp(Math.round(room / 132F), 2, 6);
			double cell = (room - 7.0 * (columns - 1)) / columns;
			return new double[] {(24 + i * (cell + 7) + cell / 2) * screen.dots(), (40 + cell * 9 / 32 + 4) * screen.dots()};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
	}

	private void click() {
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	/** How different the corner with the popup is, from 0 to 255. */
	private double difference(BufferedImage a, BufferedImage b) {
		check(a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight(), "a screenshot has the wrong size");
		float dots = context.computeOnClient(mc -> mc.getWindow().getGuiScale() * Game.uiScale()), bottom = context.computeOnClient(mc -> ScreenshotPopup.top()) + HEIGHT;
		long sum = 0, count = 0;
		// Only the strip with the text, because the picture in the popup can look like what is behind it.
		for (int y = Math.round((bottom - 15) * dots); y < Math.round((bottom - 2) * dots); y++) {
			for (int x = a.getWidth() - Math.round((EDGE + WIDTH - 5) * dots); x < a.getWidth() - Math.round((EDGE + 5) * dots); x++) {
				for (int shift = 0; shift < 24; shift += 8) sum += Math.abs((a.getRGB(x, y) >> shift & 255) - (b.getRGB(x, y) >> shift & 255));
				count += 3;
			}
		}
		return sum / (double) count;
	}

	private static BufferedImage read(Path file) {
		try {
			return ImageIO.read(file.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
