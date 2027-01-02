package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.FogEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.visual.Capes;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Checks fog, motion blur and capes on real screenshots. */
public final class VisualTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false)
				.adjustSettings(s -> s.setSeed("8675309")).create()) {
			Chunks.waitFor(world);
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("tp @a 0 110 0 0 10");
			context.waitTicks(40);
			Chunks.waitFor(world);
			motionBlur(context);
			fog(context, world);
			capes(context, world);
		} finally {
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				m.settings().forEach(Setting::reset);
			}
		}
	}

	private static void fog(ClientGameTestContext context, TestSingleplayerContext world) {
		BufferedImage normal = shot(context, "fog-off");
		Modules.FOG.color.set(true);
		Modules.FOG.red.set(200.0);
		Modules.FOG.green.set(130.0);
		Modules.FOG.blue.set(230.0);
		Modules.FOG.distance.set(90.0);
		Modules.FOG.enabled.set(true);
		world.getServer().runCommand("tp @a 0 78 0 90 5");
		context.waitTicks(20);
		context.takeScreenshot("fog-purple");
		world.getServer().runCommand("tp @a 0 110 0 90 10");
		context.waitTicks(20);
		Modules.FOG.distance.set(40.0);
		Modules.FOG.red.set(255.0);
		Modules.FOG.green.set(0.0);
		Modules.FOG.blue.set(0.0);
		double[] red = average(shot(context, "fog-red"));
		check(red[0] > 2 * red[1] && red[0] > 2 * red[2], "the fog is not red");
		openEditorFromMenu(context);
		Modules.FOG.enabled.set(false);
		BufferedImage after = shot(context, "fog-off-again");
		// Leaves out the screen edges and the chat, which the game fades by itself.
		int w = after.getWidth();
		int h = after.getHeight();
		check(difference(normal, after, w * 30 / 100, h * 15 / 100, w * 70 / 100, h * 78 / 100) < 4, "turning fog off did not bring the normal fog back");

		Modules.FOG.distance.set(300.0);
		Modules.FOG.start.set(95.0);
		Modules.FOG.thinner.set(true);
		Modules.FOG.color.set(false);
		world.getServer().runCommand("effect give @a blindness 1000 0 true");
		unchangedByFog(context, world, "blindness");
		world.getServer().runCommand("effect clear @a");
		// Without walls, lava flows on and throws sparks and smoke that can pass right in front of the camera.
		world.getServer().runCommand("fill -5 105 -5 5 115 5 barrier");
		for (String fluid : new String[] {"lava", "water", "powder_snow"}) {
			world.getServer().runCommand("fill -4 106 -4 4 114 4 " + fluid);
			world.getServer().runCommand("tp @a 0 110 0 0 10");
			unchangedByFog(context, world, fluid);
		}
		world.getServer().runCommand("fill -12 100 -12 12 120 12 air");
		context.waitTicks(40);
	}

	/** Opens the live editor with the same clicks a player makes. */
	private static void openEditorFromMenu(ClientGameTestContext context) {
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitForScreen(MenuScreen.class);
		context.getInput().typeChars("fog editor");
		context.waitTick();
		MenuTest.click(context, "Fog editor", InputConstants.MOUSE_BUTTON_RIGHT);
		MenuTest.settle(context);
		check(shows(context, "Red"), "the settings of the fog have no color sliders");
		Modules.FOG.color.set(false);
		context.waitTick();
		check(!shows(context, "Red"), "the settings of the fog have color sliders that do nothing");
		Modules.FOG.color.set(true);
		MenuTest.click(context, "Edit in world", InputConstants.MOUSE_BUTTON_LEFT);
		context.waitForScreen(FogEditorScreen.class);
		context.takeScreenshot("fog-editor");
		// Moving the red slider switches on the fog and the custom color, because nothing would change without them.
		Modules.FOG.enabled.set(false);
		Modules.FOG.color.set(false);
		double[] slider = context.computeOnClient(mc -> {
			double scale = Game.uiScale() * mc.getWindow().getGuiScale();
			return new double[] {180 * scale, 110 * scale};
		});
		context.getInput().setCursorPos(slider[0], slider[1]);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		check(Modules.FOG.on() && Modules.FOG.color.get() && Modules.FOG.red.get() == 255, "moving a fog slider did nothing");
		context.clickScreenButton("Done");
		context.waitForScreen(MenuScreen.class);
		context.setScreen(() -> null);
	}

	private static boolean shows(ClientGameTestContext context, String text) {
		return context.computeOnClient(mc -> Drawn.onScreen().stream().anyMatch(t -> t.text().equals(text)));
	}

	/** The fog editor may not help anyone see through these. */
	private static void unchangedByFog(ClientGameTestContext context, TestSingleplayerContext world, String what) {
		context.waitTicks(60);
		Chunks.waitFor(world);
		double[] off = average(shot(context, "fog-" + what + "-off"));
		Modules.FOG.enabled.set(true);
		double[] on = average(shot(context, "fog-" + what + "-on"));
		Modules.FOG.enabled.set(false);
		// Compares averages, because lava and water textures move.
		double difference = Math.max(Math.abs(off[0] - on[0]), Math.max(Math.abs(off[1] - on[1]), Math.abs(off[2] - on[2])));
		check(difference < 4, "the fog editor changed the view in " + what + " from " + Arrays.toString(off) + " to " + Arrays.toString(on));
	}

	private static void motionBlur(ClientGameTestContext context) {
		Modules.MOTION_BLUR.strength.set(90.0);
		Modules.MOTION_BLUR.enabled.set(true);
		turn(context, 0);
		context.waitTicks(20);
		long before = Modules.MOTION_BLUR.frames();
		turn(context, 90);
		context.waitTick();
		BufferedImage moving = read(context, "blur-moving");
		context.waitTicks(40);
		BufferedImage still = shot(context, "blur-still");
		boolean stayedOn = Modules.MOTION_BLUR.on();
		Modules.MOTION_BLUR.enabled.set(false);
		BufferedImage sharp = shot(context, "blur-off");
		check(stayedOn, "motion blur switched itself off");
		check(Modules.MOTION_BLUR.frames() > before, "motion blur did not run");
		// Beryl's screenshots come a few frames late, and by then the blur is almost gone.
		if (!FabricLoader.getInstance().isModLoaded("beryl")) check(difference(sharp, moving) > 2, "turning did not blur: " + difference(sharp, moving));
		check(difference(sharp, still) < 2, "blur stayed after turning: " + difference(sharp, still));
	}

	private static void turn(ClientGameTestContext context, float yaw) {
		context.runOnClient(mc -> {
			mc.player.setYRot(yaw);
			mc.player.yRotO = yaw;
		});
	}

	/** Shows what every cape looks like, and takes the one that is clicked. */
	private static void capeSettings(ClientGameTestContext context) {
		int width = context.computeOnClient(mc -> mc.getWindow().getScreenWidth()), height = context.computeOnClient(mc -> mc.getWindow().getScreenHeight());
		context.setScreen(() -> new MenuScreen(null));
		context.getInput().typeChars("capes");
		context.waitTick();
		MenuTest.click(context, "Capes", InputConstants.MOUSE_BUTTON_RIGHT);
		MenuTest.settle(context);
		for (int[] size : new int[][] {{640, 480}, {854, 480}, {1920, 1080}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(3);
			for (Capes.Design design : new Capes.Design[] {Capes.Design.FROST, Capes.Design.EMBER}) {
				double[] at = context.computeOnClient(mc -> {
					Button back = Game.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals("< Back")).map(Button.class::cast).findFirst().orElseThrow();
					double unit = (double) mc.getWindow().getGuiScale() * Game.uiScale(), all = Math.min(Game.screen().width - 16, 396) - 20;
					return new double[] {(back.getX() + all * (design.ordinal() + 0.5) / Capes.Design.values().length) * unit, (back.getY() + 23 + 3 * 17 + 40) * unit};
				});
				context.getInput().setCursorPos(at[0], at[1]);
				context.waitTick();
				context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
				context.waitTicks(2);
				check(Modules.CAPES.design.get() == design, "a click on the picture of the " + design + " cape chose " + Modules.CAPES.design.get());
				check(Modules.CAPES.on(), "a click on the picture of a cape does not put it on");
			}
			context.takeScreenshot("cape-settings-" + size[0] + "x" + size[1]);
		}
		Modules.CAPES.design.reset();
		Modules.CAPES.enabled.set(false);
		context.setScreen(() -> null);
		context.getInput().resizeWindow(width, height);
		context.waitTicks(3);
	}

	private static void capes(ClientGameTestContext context, TestSingleplayerContext world) {
		capeSettings(context);
		world.getServer().runCommand("gamemode creative @a");
		world.getServer().runCommand("fill -5 109 -5 5 109 5 stone");
		world.getServer().runCommand("tp @a 0 110 0 0 0");
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(40);
		BufferedImage plain = shot(context, "cape-off");
		Modules.CAPES.enabled.set(true);
		for (Capes.Design design : Capes.Design.values()) {
			Modules.CAPES.design.set(design);
			context.waitTicks(3);
			BufferedImage worn = shot(context, "cape-" + design.name().toLowerCase(Locale.ROOT));
			check(middle(plain, worn) > 5, "no " + design + " cape on the player");
			moves(context, design);
		}
		world.getServer().runCommand("item replace entity @a armor.chest with elytra");
		context.waitTicks(20);
		context.takeScreenshot("cape-elytra");
		Modules.CAPES.enabled.set(false);
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
	}

	/** Every picture of the cape is there, and they come one after the other. */
	private static void moves(ClientGameTestContext context, Capes.Design design) {
		context.runOnClient(mc -> {
			for (int i = 0; i < Capes.FRAMES; i++) {
				Identifier picture = Identifier.fromNamespaceAndPath("pneumono", "textures/cape/" + design.name().toLowerCase(Locale.ROOT) + "/" + i + ".png");
				check(mc.getResourceManager().getResource(picture).isPresent(), picture + " is missing");
			}
		});
		Set<Identifier> seen = new HashSet<>();
		for (int i = 0; i < 20; i++) {
			seen.add(context.computeOnClient(mc -> mc.player.getSkin().cape().id()));
			context.waitTick();
		}
		check(seen.size() > 2, "the " + design + " cape does not move: " + seen);
		Modules.CAPES.animated.set(false);
		check(context.computeOnClient(mc -> mc.player.getSkin().cape().id().getPath()).equals("cape/" + design.name().toLowerCase(Locale.ROOT)), "the " + design + " cape still moves with Animated off");
		Modules.CAPES.animated.reset();
	}

	private static BufferedImage shot(ClientGameTestContext context, String name) {
		context.waitTicks(5);
		return read(context, name);
	}

	private static BufferedImage read(ClientGameTestContext context, String name) {
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Average red, green and blue of the upper half. */
	private static double[] average(BufferedImage image) {
		double[] sum = new double[3];
		int height = image.getHeight() / 2;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int rgb = image.getRGB(x, y);
				for (int i = 0; i < 3; i++) sum[i] += rgb >> 16 - 8 * i & 255;
			}
		}
		for (int i = 0; i < 3; i++) sum[i] /= (double) image.getWidth() * height;
		return sum;
	}

	/** Average difference per color channel, from 0 to 255. */
	private static double difference(BufferedImage a, BufferedImage b) {
		return difference(a, b, 0, 0, a.getWidth(), a.getHeight());
	}

	/** The part of the screen where the player's back is in third person. */
	private static double middle(BufferedImage a, BufferedImage b) {
		int w = a.getWidth();
		int h = a.getHeight();
		return difference(a, b, w * 47 / 100, h * 45 / 100, w * 53 / 100, h * 65 / 100);
	}

	private static double difference(BufferedImage a, BufferedImage b, int left, int top, int right, int bottom) {
		long sum = 0;
		for (int y = top; y < bottom; y++) {
			for (int x = left; x < right; x++) {
				int p = a.getRGB(x, y);
				int q = b.getRGB(x, y);
				for (int shift = 0; shift <= 16; shift += 8) sum += Math.abs((p >> shift & 255) - (q >> shift & 255));
			}
		}
		return sum / (3.0 * (right - left) * (bottom - top));
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
