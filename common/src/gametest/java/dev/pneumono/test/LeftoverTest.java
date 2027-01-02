package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Frames;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudModule;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Snapshot;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Turned off, a feature must leave the game exactly as it was. In a scene where nothing moves, this switches every feature on and
 * off again, and changes every setting and changes it back, and compares pictures and what the game remembers. It goes through
 * {@link Modules#ALL} by itself, so new features are covered too.
 */
public final class LeftoverTest implements FabricClientGameTest {
	private static final int W = 640, H = 360;
	/** Two pictures of this scene without any feature are the same down to the last pixel, except for what other mods round. */
	private static final int SAME = 3;
	/** The strongest motion blur comes to rest a few steps next to the color it should reach. */
	private static final int CLOSE = 12;
	/** Zoom may take a second to end, which nobody would call a leftover. */
	private static final int PATIENCE = 60;
	/** Another mod draws the shaders, and {@link ShadersTest} checks the switch for it. */
	private static final List<Module> FEATURES = Modules.ALL.stream().filter(m -> m != Modules.SHADERS || !Modules.SHADERS.loaded()).toList();

	private final List<String> problems = new ArrayList<>();
	private ClientGameTestContext context;
	private Path pictures;
	/** The game without any feature. */
	private Scene normal;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		ZoomKey.onC(context);
		this.context = context;
		Modules.ALL.forEach(m -> m.enabled.set(false));
		boolean vignette = context.computeOnClient(mc -> mc.options.vignette().get());
		// Not in the world: VulkanMod crashes when the size changes just as the game takes the picture for its list of worlds.
		context.getInput().resizeWindow(W, H);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			pictures = Files.createTempDirectory("leftover");
			scene(world);
			if (still() && everyFeature()) twice(this::everythingAtOnce);
			benchmark(world);
			samples();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} finally {
			context.getInput().releaseKey(PneumonoClient.ZOOM_KEY);
			context.runOnClient(mc -> {
				mc.options.vignette().set(vignette);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			context.getInput().resizeWindow(854, 480);
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				Snapshot.reset(m);
			}
		}
		if (!problems.isEmpty()) throw new AssertionError(problems.size() + " things were left behind:\n" + String.join("\n", problems));
	}

	/** Half in the dark and half in the open, with something for most features to change, and nothing that moves. */
	private void scene(TestSingleplayerContext world) {
		// Its darkness follows the light so slowly that it never comes to rest.
		context.runOnClient(mc -> mc.options.vignette().set(false));
		for (String command : List.of("gamemode creative @a", "time set noon", "fill -8 99 -8 8 106 8 stone", "fill -7 100 -7 7 105 7 air", "fill -8 100 8 0 105 8 air",
				"setblock 0 101 3 stone", "tp @a 0.5 100 0.5 0 5", "scoreboard objectives add side dummy \"Sidebar\"", "scoreboard objectives setdisplay sidebar side",
				"scoreboard players set One side 3", "scoreboard players set Two side 2", "scoreboard players set Three side 1",
				"item replace entity @a weapon.mainhand with cooked_beef 5", "item replace entity @a hotbar.1 with arrow 40", "effect give @a haste infinite 0 true")) {
			world.getServer().runCommand(command);
		}
		context.waitTicks(20);
		Chunks.waitFor(world);
		// Long enough for the light, the name of the held item and the advancement pop-up.
		context.waitTicks(120);
		world.getServer().runCommand("tick freeze");
		context.waitTicks(10);
	}

	private record Scene(BufferedImage own, BufferedImage behind, Map<String, String> state) {}

	/** Remembers the game without any feature, and checks that two pictures of it are the same. */
	private boolean still() throws IOException {
		context.getInput().holdKey(PneumonoClient.ZOOM_KEY);
		play();
		normal = new Scene(settled(false), settled(true), state());
		check(normal.own != null && normal.behind != null, "the scene never comes to rest, so nothing can be compared");
		if (!problems.isEmpty()) return false;
		int noise = 0;
		for (int i = 0; i < 4; i++) {
			context.waitTicks(10);
			noise = Math.max(noise, Math.max(different(normal.own, picture(false), 0), different(normal.behind, picture(true), 0)));
			sameState("nothing", state());
		}
		PneumonoClient.LOGGER.info("Leftovers: two pictures without any feature differ in at most {} pixels", noise);
		return problems.isEmpty();
	}

	private interface Check {
		void run() throws IOException;
	}

	/** The clock may go on by a minute between two pictures, for example. A real leftover is there both times. */
	private void twice(Check check) throws IOException {
		int before = problems.size();
		check.run();
		List<String> found = problems.subList(before, problems.size());
		if (found.isEmpty()) return;
		PneumonoClient.LOGGER.info("Leftovers: checking {} once more", found);
		found.clear();
		check.run();
	}

	/** Stops at the first feature that leaves something, because the ones after it would get the blame as well. */
	private boolean everyFeature() throws IOException {
		long start = System.nanoTime();
		Set<String> unseen = new TreeSet<>();
		for (Module m : FEATURES) {
			int before = problems.size();
			twice(() -> {
				if (!feature(m)) unseen.add(m.id);
			});
			if (problems.size() == before) continue;
			problem("the features after " + m.name + " were not checked");
			return false;
		}
		PneumonoClient.LOGGER.info("Leftovers: went through {} features in {} s. These change no picture of this scene: {}", FEATURES.size(), (System.nanoTime() - start) / 1_000_000_000, unseen);
		return true;
	}

	/** Returns whether the feature changes a picture of this scene at all. */
	private boolean feature(Module m) throws IOException {
		inMenu(() -> m.enabled.set(true));
		play();
		BufferedImage on = settled(false);
		boolean seen = on == null || different(normal.own, on, SAME) > 0;
		for (Setting<?> s : m.settings()) {
			inMenu(() -> far(s));
			context.waitTick();
			inMenu(s::reset);
			if (on != null) same(m.name + ": changing \"" + s.name + "\" and changing it back", on, false);
		}
		inMenu(() -> far(m));
		play();
		BufferedImage far = settled(false);
		seen |= far == null || different(normal.own, far, SAME) > 0 || different(normal.behind, picture(true), SAME) > 0;
		inMenu(() -> m.enabled.set(false));
		same(m.name + ": switching it off", normal.own, false);
		same(m.name + ": switching it off", normal.behind, true);
		sameState(m.name + ": switching it off", state());
		Snapshot.reset(m);
		return seen;
	}

	/** The buttons that change every feature at once, and their Undo. */
	private void everythingAtOnce() throws IOException {
		context.getInput().releaseKey(PneumonoClient.ZOOM_KEY);
		inMenu(() -> FEATURES.forEach(m -> {
			m.enabled.set(true);
			far(m);
		}));
		play();
		BufferedImage all = settled(false);
		if (all == null) PneumonoClient.LOGGER.info("Leftovers: with every feature on the picture never comes to rest, so what Undo brings back was not compared");
		for (String button : List.of("All off", "Reset all")) {
			press(button, "Undo");
			if (all != null) same(button + " and Undo", all, false, CLOSE);
		}
		press("Reset all");
		press("All off");
		context.getInput().holdKey(PneumonoClient.ZOOM_KEY);
		same("All off", normal.own, false);
		same("All off", normal.behind, true);
		sameState("All off", state());
	}

	private void press(String... buttons) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		for (String button : buttons) context.clickScreenButton(button);
		context.setScreen(() -> null);
	}

	/** The benchmark turns the camera around and lifts the FPS limit. Nothing of that may stay, whatever ends it. */
	private void benchmark(TestSingleplayerContext world) throws IOException {
		int limit = context.computeOnClient(mc -> mc.options.framerateLimit().get());
		context.runOnClient(mc -> mc.options.framerateLimit().set(100));
		afterBenchmark("Esc", () -> context.getInput().pressKey(InputConstants.KEY_ESCAPE));
		afterBenchmark("the menu key", () -> context.getInput().pressKey(PneumonoClient.MENU_KEY));
		afterBenchmark("closing the game", () -> context.runOnClient(mc -> ClientLifecycleEvents.CLIENT_STOPPING.invoker().onClientStopping(mc)));
		afterBenchmark("its last second", () -> context.runOnClient(mc -> write(Benchmark.class, "start", null, System.nanoTime() - 40_000_000_000L)));
		afterBenchmark("death", () -> world.getServer().runCommand("kill @a"));
		context.runOnClient(mc -> mc.player.respawn());
		context.waitTicks(20);
		context.setScreen(() -> null);
		world.getServer().runCommand("tp @a 0.5 100 0.5");
		context.waitTicks(20);
		afterBenchmark("a trip to the nether", () -> {
			world.getServer().runCommand("execute in the_nether run tp @a 0.5 100 0.5");
			context.waitFor(mc -> mc.level.dimension() == Level.NETHER && Game.screen() == null, 1200);
		});
		world.getServer().runCommand("execute in overworld run tp @a 0.5 100 0.5");
		context.waitFor(mc -> mc.level.dimension() == Level.OVERWORLD && Game.screen() == null, 1200);
		context.waitTicks(20);
		context.runOnClient(mc -> mc.options.framerateLimit().set(limit));
	}

	private void afterBenchmark(String end, Runnable stop) throws IOException {
		context.runOnClient(mc -> {
			look(mc);
			check(Benchmark.start(mc) == null, "the benchmark did not start");
		});
		context.waitTicks(20);
		float turned = context.computeOnClient(mc -> ((Camera) read(GameRenderer.class, "mainCamera", mc.gameRenderer)).yRot());
		check(Math.abs(turned) > 10, "the benchmark turns the camera by " + turned + " degrees in a second");
		context.runOnClient(mc -> mc.options.save()); // As the game does when the player presses F11.
		stop.run();
		context.waitTicks(3);
		context.runOnClient(mc -> {
			check(!Benchmark.running(), end + " does not stop the benchmark");
			check(mc.player.getYRot() == 0 && mc.player.getXRot() == 5, String.format("the benchmark, stopped by %s, left the view at %.0f/%.0f, and it was 0/5",
					end, mc.player.getYRot(), mc.player.getXRot()));
			check(mc.options.framerateLimit().get() == 100, "the benchmark, stopped by " + end + ", left the FPS limit at " + mc.options.framerateLimit().get());
			check(Files.readString(mc.options.getFile().toPath()).contains("maxFps:100"), "the benchmark, stopped by " + end + ", left its FPS limit in options.txt");
		});
		context.setScreen(() -> null);
		context.waitTicks(3);
	}

	/** The HUD editor fills empty boxes with samples. Right after it closes, the game must not show them any more. */
	private void samples() {
		for (boolean far : new boolean[] {false, true}) {
			// The boxes look again ten times a second.
			context.waitTicks(4);
			context.runOnClient(mc -> {
				for (HudItem box : Modules.HUD) {
					if (far) box.settings().forEach(LeftoverTest::far);
					box.prepare(false);
					int width = box.width(), height = box.height();
					box.prepare(true);
					box.prepare(false);
					check(width == 0 ? box.width() == 0 : box.width() == width && box.height() == height, box.name + ": the game still shows the sample from the HUD editor");
				}
			});
		}
		Modules.HUD.forEach(Snapshot::reset);
	}

	/** Features and settings are only ever changed in a menu, and the game lets go of all keys when one opens. */
	private void inMenu(Runnable change) {
		context.runOnClient(mc -> {
			Game.setScreen(new MenuScreen(null));
			change.run();
			Game.setScreen(null);
		});
	}

	/** As far from how it came as it goes, with a HUD box in another place too. */
	private static void far(Module m) {
		m.settings().forEach(LeftoverTest::far);
		if (m instanceof HudModule box) box.position.moveTo(W / 2, H / 2, W, H, 20, 20, 0, 0);
	}

	private static void far(Setting<?> setting) {
		// The game's own option, which stays as it is when the rest of the feature goes off.
		if (setting == Modules.SPRINT_TOGGLE.sneak) return;
		switch (setting) {
			case Setting.Bool b -> b.set(!b.defaultValue);
			case Setting.Text t -> t.set("Someone else");
			case Setting.Choice<?> c -> c.cycle(-1);
			case Setting.Num n -> n.set(n.max - n.defaultValue >= n.defaultValue - n.min ? n.max : n.min);
		}
	}

	/** Gives every feature something to do: keys that stay on, a lot of chat, and a turn right before the next picture. */
	private void play() {
		context.getInput().pressKey(o -> o.keySprint);
		context.getInput().pressKey(o -> o.keyShift);
		context.runOnClient(mc -> fillChat());
		turn(200);
	}

	/** The game keeps 100 lines. */
	private static void fillChat() {
		for (int i = 0; i < 150; i++) Game.showMessage("line " + i);
	}

	/** The game ignores the first movement of the mouse after a screen closed. */
	private void turn(int pixels) {
		context.getInput().moveCursor(1, 0);
		context.waitTick();
		context.runOnClient(LeftoverTest::look);
		context.getInput().moveCursor(pixels, 0);
		context.waitTick();
	}

	private static void look(Minecraft mc) {
		mc.player.setSharedFlagOnFire(true);
		mc.player.setYRot(0);
		mc.player.setXRot(5);
		mc.player.yRotO = 0;
		mc.player.xRotO = 5;
		mc.player.yBob = mc.player.yBobO = 0;
		mc.player.xBob = mc.player.xBobO = 5;
	}

	/** The chat fades and the player breathes, so both start over for every picture. The FPS box always gets the same number, and no low one. */
	private BufferedImage picture(boolean behind) throws IOException {
		context.runOnClient(mc -> {
			mc.options.setCameraType(behind ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
			look(mc);
			mc.player.tickCount = 100;
			Game.chat().clearMessages(false);
			for (int i = 0; i < 3; i++) Game.showMessage("chat line " + i);
			write(Minecraft.class, "fps", null, 60);
			Frames.LOW.clear();
		});
		Path file = context.takeScreenshot(TestScreenshotOptions.of("leftover").disableCounterPrefix().withDestinationDir(pictures));
		BufferedImage image = ImageIO.read(file.toFile());
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		return image;
	}

	/** A picture once the view has come to rest, for example after zooming in, or null when it never does. */
	private BufferedImage settled(boolean behind) throws IOException {
		BufferedImage last = picture(behind);
		for (int waited = 0; waited < PATIENCE; waited += 3) {
			context.waitTicks(3);
			BufferedImage next = picture(behind);
			if (different(last, next, SAME) == 0) return next;
			last = next;
		}
		return null;
	}

	/** What the game remembers that no picture shows. */
	private Map<String, String> state() throws IOException {
		// A feature with shaders of its own, such as motion blur, brings new ones for VulkanMod. This saves them for the next start after three seconds, and ends.
		context.waitFor(mc -> Thread.getAllStackTraces().keySet().stream().noneMatch(thread -> thread.getName().equals("pneumono shaders")), 1200);
		context.runOnClient(mc -> fillChat());
		int chat = context.computeOnClient(mc -> ((List<?>) read(ChatComponent.class, "allMessages", Game.chat())).size());
		turn(100);
		Map<String, String> state = context.computeOnClient(mc -> {
			Map<String, String> now = new TreeMap<>();
			mc.options.save();
			for (String line : Files.readAllLines(mc.options.getFile().toPath())) {
				String[] parts = line.split(":", 2);
				now.put("options.txt " + parts[0], parts[1]);
			}
			now.put("lines of chat", Integer.toString(chat));
			now.put("keys held down", Arrays.stream(mc.options.keyMappings).filter(KeyMapping::isDown).map(KeyMapping::getName).toList().toString());
			now.put("degrees that the mouse turns the view", String.format("%.1f", mc.player.getYRot()));
			look(mc);
			now.put("field of view", String.format("%.1f", Game.fov()));
			now.put("FPS limit", Integer.toString(mc.getFramerateLimitTracker().getFramerateLimit()));
			Focus.set(mc, false);
			now.put("FPS limit in the background", Integer.toString(mc.getFramerateLimitTracker().getFramerateLimit()));
			Focus.set(mc, true);
			mc.particleEngine.clearParticles();
			mc.level.addDestroyBlockEffect(mc.player.blockPosition(), Blocks.STONE.defaultBlockState());
			mc.particleEngine.tick();
			now.put("particles of a broken block", mc.particleEngine.countParticles());
			mc.particleEngine.clearParticles();
			now.put("description of a steak", new ItemStack(Items.COOKED_BEEF).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)
					.stream().map(l -> l.getString()).toList().toString());
			now.put("threads", new TreeSet<>(Thread.getAllStackTraces().keySet().stream().map(Thread::getName).filter(n -> n.contains("pneumono")).toList()).toString());
			return now;
		});
		context.waitTick();
		return state;
	}

	private static Object read(Class<?> owner, String name, Object from) {
		try {
			return field(owner, name).get(from);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void write(Class<?> owner, String name, Object to, Object value) {
		try {
			field(owner, name).set(to, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
		Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private void sameState(String what, Map<String, String> after) {
		Map<String, String> before = normal.state;
		for (String key : before.keySet()) {
			if (!before.get(key).equals(after.get(key))) problem(what + " left " + key + " at " + after.get(key) + ", and it was " + before.get(key));
		}
		for (String key : after.keySet()) if (!before.containsKey(key)) problem(what + " left " + key + " at " + after.get(key) + ", which was not there before");
	}

	private void same(String what, BufferedImage before, boolean behind) throws IOException {
		same(what, before, behind, SAME);
	}

	private void same(String what, BufferedImage before, boolean behind, int step) throws IOException {
		BufferedImage after = picture(behind);
		for (int waited = 0; different(before, after, step) > 0 && waited < PATIENCE; waited += 2) {
			context.waitTicks(2);
			after = picture(behind);
		}
		int different = different(before, after, step);
		if (different == 0) return;
		String name = "leftover-" + problems.size();
		Path folder = context.takeScreenshot(name + "-screen").getParent();
		ImageIO.write(before, "png", folder.resolve(name + "-before.png").toFile());
		ImageIO.write(after, "png", folder.resolve(name + "-after.png").toFile());
		problem(what + " left " + different + " changed pixels" + (behind ? " in the view from behind" : "") + ". See " + name + "-before.png and -after.png");
	}

	/** Pixels where a color differs by more than this many of its 255 steps. */
	private static int different(BufferedImage a, BufferedImage b, int step) {
		if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return Integer.MAX_VALUE;
		int count = 0;
		for (int y = 0; y < a.getHeight(); y++) {
			for (int x = 0; x < a.getWidth(); x++) {
				int p = a.getRGB(x, y), q = b.getRGB(x, y);
				if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) > step || Math.abs((p >> 8 & 255) - (q >> 8 & 255)) > step || Math.abs((p & 255) - (q & 255)) > step) count++;
			}
		}
		return count;
	}

	private void check(boolean ok, String problem) {
		if (!ok) problem(problem);
	}

	private void problem(String problem) {
		PneumonoClient.LOGGER.error("Left behind: {}", problem);
		problems.add(problem);
	}
}
