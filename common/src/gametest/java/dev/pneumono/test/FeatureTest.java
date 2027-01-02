package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Clicks;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Blocks;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Checks that features do what they say while playing, and leave nothing behind. */
public final class FeatureTest implements FabricClientGameTest {
	private final List<String> problems = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		ZoomKey.onC(context);
		for (Module m : Modules.ALL) m.enabled.set(false);
		try {
			frameQueue();
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				for (String command : List.of("time set noon", "gamemode creative @a", "fill -5 99 -5 5 106 5 stone", "fill -2 100 -2 2 104 2 air", "tp @a 0.5 100 0.5 0 60")) {
					world.getServer().runCommand(command);
				}
				context.waitTicks(40);
				Chunks.waitFor(world);
				fullbright(context);
				zoomScroll(context);
				outline(context);
				darkness(context, world);
				blockParticles(context);
				firework(context, world);
				clicks(context);
				benchmark(context);
			}
			context.waitTicks(5);
			context.runOnClient(mc -> limitIsBack(mc, "quitting the world"));
		} finally {
			bind(context, "key.mouse.left", "key.mouse.right");
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				m.settings().forEach(Setting::reset);
			}
		}
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	/** A setting that does nothing with this graphics setup must not be offered. */
	private void frameQueue() {
		boolean works = !FabricLoader.getInstance().isModLoaded("vulkanmod")
				&& (PneumonoClient.MINECRAFT.contains("1.21.11") || System.getProperty("os.name").startsWith("Windows"));
		check(Modules.LOW_LATENCY.settings().isEmpty() == !works, "the frame queue setting is " + (works ? "missing" : "shown, but does nothing here"));
	}

	/** Attack can be on a keyboard key, and use on the left mouse button. */
	private void clicks(ClientGameTestContext context) {
		bind(context, "key.keyboard.g", "key.mouse.left");
		context.waitTicks(25);
		for (int i = 0; i < 3; i++) {
			context.getInput().pressKey(o -> o.keyAttack);
			context.waitTick();
		}
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		long now = System.nanoTime();
		int attack = Clicks.LEFT.perSecond(now), use = Clicks.RIGHT.perSecond(now);
		check(attack == 3 && use == 1, "3 attacks on G and 1 use on the left button were counted as " + attack + " and " + use);
		bind(context, "key.mouse.left", "key.mouse.right");
		context.waitTicks(25);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		check(Clicks.LEFT.perSecond(System.nanoTime()) == 1, "a normal left click was not counted");
	}

	private static void bind(ClientGameTestContext context, String attack, String use) {
		context.runOnClient(mc -> {
			mc.options.keyAttack.setKey(InputConstants.getKey(attack));
			mc.options.keyUse.setKey(InputConstants.getKey(use));
			KeyMapping.resetMapping();
		});
	}

	/** BadOptimizations, which is in the packs, keeps the old light until it hears that something changed. */
	private void fullbright(ClientGameTestContext context) {
		double dark = brightness(context, "feature-dark");
		Modules.FULLBRIGHT.enabled.set(true);
		double full = brightness(context, "feature-fullbright");
		Modules.FULLBRIGHT.strength.set(30.0);
		double some = brightness(context, "feature-fullbright-30");
		Modules.FULLBRIGHT.enabled.set(false);
		double after = brightness(context, "feature-dark-again");
		Modules.FULLBRIGHT.strength.reset();
		check(full > dark + 20 && some < full - 10 && Math.abs(after - dark) < 3, "Fullbright in a dark room at 0, 100, 30 and 0%: brightness " + dark + ", " + full + ", " + some + ", " + after);
	}

	private void zoomScroll(ClientGameTestContext context) {
		Modules.ZOOM.enabled.set(true);
		Modules.ZOOM.smooth.set(0.0);
		context.waitTicks(20);
		context.getInput().holdKey(PneumonoClient.ZOOM_KEY);
		context.waitTicks(3);
		for (int direction : new int[] {-1, 1}) {
			for (int i = 0; i < 40; i++) context.getInput().scroll(direction);
			context.waitTicks(3);
			float end = context.computeOnClient(mc -> Game.fov());
			context.getInput().scroll(-direction);
			context.waitTicks(3);
			float back = context.computeOnClient(mc -> Game.fov());
			check(Math.abs(back - end) > 0.05 * end, "scrolling back after the end of the zoom did nothing: " + end + " -> " + back);
		}
		context.getInput().releaseKey(PneumonoClient.ZOOM_KEY);
		context.waitTicks(3);
		Modules.ZOOM.enabled.set(false);
	}

	private void outline(ClientGameTestContext context) {
		Modules.BLOCK_OUTLINE.red.set(255.0);
		Modules.BLOCK_OUTLINE.green.set(0.0);
		Modules.BLOCK_OUTLINE.blue.set(0.0);
		Modules.BLOCK_OUTLINE.alpha.set(255.0);
		Modules.FULLBRIGHT.enabled.set(true);
		Modules.BLOCK_OUTLINE.enabled.set(true);
		for (boolean contrast : new boolean[] {false, true}) {
			context.runOnClient(mc -> mc.options.highContrastBlockOutline().set(contrast));
			context.waitTicks(5);
			BufferedImage image = read(context, "feature-outline-" + contrast);
			int red = 0;
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					int c = image.getRGB(x, y);
					if ((c >> 16 & 255) > 200 && (c >> 8 & 255) < 60 && (c & 255) < 60) red++;
				}
			}
			check(red > 100, "no red outline with high contrast " + contrast + ": " + red + " red pixels");
		}
		context.runOnClient(mc -> mc.options.highContrastBlockOutline().set(false));
		Modules.BLOCK_OUTLINE.enabled.set(false);
		Modules.FULLBRIGHT.enabled.set(false);
	}

	/** Darkness makes everything darker and lighter in a slow pulse of 80 ticks. */
	private void darkness(ClientGameTestContext context, TestSingleplayerContext world) {
		Modules.FULLBRIGHT.enabled.set(true);
		for (String other : new String[] {"", "night_vision"}) {
			world.getServer().runCommand("effect give @a darkness 100 0 true");
			if (!other.isEmpty()) world.getServer().runCommand("effect give @a " + other + " 100 0 true");
			context.waitTicks(60);
			double low = 255, high = 0;
			for (int i = 0; i < 11; i++) {
				double now = brightness(read(context, "feature-darkness-" + other));
				low = Math.min(low, now);
				high = Math.max(high, now);
				context.waitTicks(8);
			}
			check(high - low > 10, "Fullbright hides the pulse of the Darkness effect " + other + ": brightness stays between " + low + " and " + high);
			world.getServer().runCommand("effect clear @a");
			context.waitTicks(30);
		}
		Modules.FULLBRIGHT.enabled.set(false);
		context.waitTicks(10);
	}

	private static double brightness(ClientGameTestContext context, String name) {
		context.waitTicks(20);
		return brightness(read(context, name));
	}

	/** Average brightness left and above the middle, away from the crosshair and the HUD. */
	private static double brightness(BufferedImage image) {
		int w = image.getWidth(), h = image.getHeight();
		long sum = 0;
		int count = 0;
		for (int y = h / 4; y < h / 2 - 20; y++) {
			for (int x = w / 4; x < w / 2 - 20; x++) {
				sum += image.getRGB(x, y) >> 8 & 255;
				count++;
			}
		}
		return (double) sum / count;
	}

	private void blockParticles(ClientGameTestContext context) {
		Modules.PARTICLES.amount.set(0.0);
		Modules.PARTICLES.enabled.set(true);
		context.runOnClient(mc -> {
			mc.particleEngine.clearParticles();
			String before = mc.particleEngine.countParticles();
			mc.level.addDestroyBlockEffect(mc.player.blockPosition(), Blocks.STONE.defaultBlockState());
			mc.particleEngine.tick();
			String after = mc.particleEngine.countParticles();
			check(before.equals(after), "breaking a block shows particles at 0%: " + after);
		});
	}

	private void firework(ClientGameTestContext context, TestSingleplayerContext world) {
		Modules.PARTICLES.amount.set(50.0);
		world.getServer().runCommand("execute at @a run summon firework_rocket ~ ~2 ~ {LifeTime:0,FireworksItem:{id:\"minecraft:firework_rocket\",count:1,"
				+ "components:{\"minecraft:fireworks\":{explosions:[{shape:\"small_ball\",colors:[I;16711680]}]}}}}");
		context.waitTicks(10);
		context.takeScreenshot("feature-firework");
		Modules.PARTICLES.enabled.set(false);
	}

	/** The game saves its options whenever the player presses F11, also while the benchmark runs. If it crashed then, they would stay like that. */
	private void benchmark(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			mc.options.framerateLimit().set(100);
			check(Benchmark.start(mc) == null, "the benchmark did not start");
			mc.options.save();
			check(mc.getFramerateLimitTracker().getFramerateLimit() == Benchmark.NO_LIMIT, "the FPS limit still counts in a benchmark");
			limitIsBack(mc, "the first moment");
			ClientLifecycleEvents.CLIENT_STOPPING.invoker().onClientStopping(mc);
			limitIsBack(mc, "closing the game");
			check(mc.getFramerateLimitTracker().getFramerateLimit() == 100, "the FPS limit does not count again after a benchmark");
			if (Benchmark.running()) return;
			check(Benchmark.start(mc) == null, "the benchmark did not start again");
			mc.options.save();
		});
		context.waitTicks(5);
		check(context.computeOnClient(mc -> Benchmark.running()), "the benchmark stopped by itself");
	}

	private void limitIsBack(Minecraft mc, String after) {
		check(mc.options.framerateLimit().get() == 100, after + " during a benchmark left the FPS limit at " + mc.options.framerateLimit().get());
		try {
			check(Files.readString(mc.options.getFile().toPath()).contains("maxFps:100"), after + " during a benchmark left its FPS limit in options.txt");
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static BufferedImage read(ClientGameTestContext context, String name) {
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void check(boolean ok, String problem) {
		if (ok) return;
		PneumonoClient.LOGGER.error("Feature check failed: {}", problem);
		problems.add(problem);
	}
}
