package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.OnDemandMod;
import dev.pneumono.core.Waypoint;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Switches a shader mod with our tile, its own key and its own screen, and checks on pictures that it really draws. */
public final class ShadersTest implements FabricClientGameTest {
	private static final boolean IRIS = FabricLoader.getInstance().isModLoaded("iris");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		if (!Modules.SHADERS.loaded()) {
			askForNextStart(context);
			return;
		}
		int width = context.computeOnClient(mc -> mc.getWindow().getScreenWidth());
		int height = context.computeOnClient(mc -> mc.getWindow().getScreenHeight());
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false)
				.adjustSettings(s -> s.setSeed("8675309")).create()) {
			Chunks.waitFor(world);
			world.getServer().runCommand("time set 2000");
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("tp @a 0 100 0 0 30");
			context.waitTicks(40);
			Chunks.waitFor(world);
			openMenu(context);
			if (IRIS) {
				clickTile(context);
				check(!Modules.SHADERS.on(), "shaders cannot be on without a shader pack");
				choosePack(context);
			}
			context.takeScreenshot("shaders-tile-off");
			context.setScreen(() -> null);
			BufferedImage normal = shot(context, world, "shaders-off");

			openMenu(context);
			clickTile(context);
			check(Modules.SHADERS.on(), "the tile did not turn shaders on");
			// Shader packs and Beryl work out the light themselves.
			check(context.computeOnClient(mc -> TruthTest.describe(Modules.FULLBRIGHT)).contains("while shaders are on"), "the menu does not say that Fullbright does little while shaders are on");
			context.takeScreenshot("shaders-tile-on");
			context.setScreen(() -> null);
			BufferedImage shaded = shot(context, world, "shaders-on");
			check(difference(normal, shaded) > 5, "shaders changed the picture by only " + difference(normal, shaded));

			// Motion blur mixes the finished picture with the ones before it, so it has to find the one with shaders.
			Modules.MOTION_BLUR.strength.set(90.0);
			Modules.MOTION_BLUR.enabled.set(true);
			BufferedImage blurred = shot(context, world, "shaders-on-with-blur");
			check(Modules.MOTION_BLUR.on(), "motion blur does not run with shaders");
			Modules.MOTION_BLUR.enabled.set(false);
			Modules.MOTION_BLUR.strength.reset();
			check(difference(shaded, blurred) < 5, "motion blur changes the picture with shaders while nothing moves: " + difference(shaded, blurred));

			// This pack has no program for lines, and there Iris on 1.21.11 leaves out all lines, also the game's. So the sides have to show.
			boolean marks = Modules.WAYPOINTS.enabled.get();
			Modules.WAYPOINTS.enabled.set(true);
			Waypoint block = context.computeOnClient(mc -> Modules.WAYPOINTS.points().create(Modules.WAYPOINTS.dimension(), "", Waypoint.Tint.WHITE, new Waypoint.Spot(0, 99, 3)));
			BufferedImage marked = shot(context, world, "shaders-on-with-waypoint");
			context.runOnClient(mc -> Modules.WAYPOINTS.points().delete(List.of(block)));
			Modules.WAYPOINTS.enabled.set(marks);
			check(difference(shaded, marked) > 1, "a waypoint changes the picture with shaders by only " + difference(shaded, marked));

			// Many servers send a resource pack, and then the game loads everything again.
			CompletableFuture<Void> reload = context.computeOnClient(Minecraft::reloadResourcePacks);
			context.waitFor(mc -> reload.isDone(), 1200);
			context.waitTicks(40);
			BufferedImage reloaded = shot(context, world, "shaders-on-after-reload");
			check(difference(shaded, reloaded) < 5, "shaders look different after a resource pack: " + difference(shaded, reloaded));

			// Shader mods keep pictures of the window's size, so it changes here with shaders on, and below with shaders off.
			context.getInput().resizeWindow(width + 160, height + 90);
			context.takeScreenshot("shaders-on-after-resize");
			KeyMapping key = context.computeOnClient(mc -> Arrays.stream(mc.options.keyMappings)
					.filter(k -> k.getName().equals(IRIS ? "iris.keybind.toggleShaders" : "beryl.keybind.toggle")).findFirst().orElseThrow());
			context.getInput().pressKey(key);
			context.waitTicks(5);
			context.getInput().resizeWindow(width, height);
			context.waitTicks(5);
			openMenu(context);
			check(!Modules.SHADERS.on(), "the tile does not know that the mod's own key turned shaders off");
			MenuTest.click(context, "Shaders", InputConstants.MOUSE_BUTTON_RIGHT);
			check(!context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "a right click did not open the mod's own screen");
			context.waitTicks(5);
			context.takeScreenshot("shaders-screen");
			if (!IRIS) check(context.computeOnClient(mc -> pageOf("Beryl")), "the shader mod's own page is not the one that opens");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitForScreen(MenuScreen.class);
			context.setScreen(() -> null);
			BufferedImage after = shot(context, world, "shaders-off-again");
			check(difference(normal, after) < 4, "the picture without shaders is not the old one: " + difference(normal, after));

			openMenu(context);
			clickTile(context);
			context.setScreen(() -> null);
			BufferedImage again = shot(context, world, "shaders-on-again");
			check(difference(normal, again) > 5, "shaders do not come back after the window changed size");
			openMenu(context);
			clickTile(context);
			check(!Modules.SHADERS.on(), "the tile did not turn shaders off");
			backToAnotherMod(context);
			context.setScreen(() -> null);
		} finally {
			context.getInput().resizeWindow(width, height);
		}
	}

	/** Without a loaded shader mod the tile decides about the next start, and nothing else. */
	private static void askForNextStart(ClientGameTestContext context) {
		Path list = FabricLoader.getInstance().getGameDir().resolve(OnDemandMod.LIST);
		context.setScreen(() -> new MenuScreen(null));
		context.getInput().typeChars("shaders");
		context.waitTick();
		clickTile(context);
		check(Modules.SHADERS.on() && Files.exists(list), "the tile did not ask for shaders at the next start");
		context.takeScreenshot("shaders-next-start");
		MenuTest.click(context, "Shaders", InputConstants.MOUSE_BUTTON_RIGHT);
		check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "a right click has nothing to open yet");
		clickTile(context);
		check(!Modules.SHADERS.on() && !Files.exists(list), "the tile did not take it back");
		inPlaceOfAnotherMod(context, list);
		context.setScreen(TitleScreen::new);
	}

	/** In the 1.21.11 pack, Sodium and Iris take the place of VulkanMod while shaders are on. */
	private static void inPlaceOfAnotherMod(ClientGameTestContext context, Path list) {
		Path jar = FabricLoader.getInstance().getGameDir().resolve(OnDemandMod.OTHERWISE).resolve("renderer.jar");
		try {
			Files.createDirectories(jar.getParent());
			mod(jar, "a-renderer");
			clickTile(context);
			check(Modules.SHADERS.on() && Files.readString(list).equals(OnDemandMod.FOLDER), "the tile did not ask for shaders in place of the other mod");
			clickTile(context);
			check(!Modules.SHADERS.on() && Files.readString(list).equals(OnDemandMod.OTHERWISE), "the other mod does not come back without shaders");
			// Our own mod needs Fabric API, so a start without it would end in an error of Fabric Loader.
			mod(jar, "fabric-api");
			clickTile(context);
			context.takeScreenshot("shaders-clash");
			check(!Modules.SHADERS.on() && Files.readString(list).equals(OnDemandMod.OTHERWISE), "the tile asks for a start that can't work");
			// Sodium and Iris refuse old versions of many mods. The start works if they refuse other versions than the one that is there.
			mod(jar, "a-renderer");
			Path shaderMod = FabricLoader.getInstance().getGameDir().resolve(OnDemandMod.FOLDER).resolve("refuses.jar");
			mod(shaderMod, "a-shader-mod", ", \"breaks\": {\"fabric-api\": [\"<0.0.1\", \"*\"]}");
			clickTile(context);
			check(!Modules.SHADERS.on() && Files.readString(list).equals(OnDemandMod.OTHERWISE), "the tile asks for a shader mod that refuses a mod which is there");
			mod(shaderMod, "a-shader-mod", ", \"breaks\": {\"fabric-api\": \"<0.0.1\", \"not-there\": \"*\"}");
			clickTile(context);
			check(Modules.SHADERS.on() && Files.readString(list).equals(OnDemandMod.FOLDER), "the tile sees a clash where there is none");
			clickTile(context);
			Files.delete(shaderMod);
			Files.delete(jar);
			Files.delete(jar.getParent());
			Files.delete(list);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** What a start without shaders loads after one with them. A mod that the player added may need one that only comes with shaders. */
	private static void backToAnotherMod(ClientGameTestContext context) {
		Path game = FabricLoader.getInstance().getGameDir(), list = game.resolve(OnDemandMod.LIST);
		Path other = game.resolve(OnDemandMod.OTHERWISE).resolve("renderer.jar"), needed = game.resolve(OnDemandMod.FOLDER).resolve("needed.jar");
		try {
			Files.createDirectories(other.getParent());
			mod(other, "a-renderer");
			context.runOnClient(mc -> Modules.SHADERS.gameStops());
			check(Files.readString(list).equals(OnDemandMod.OTHERWISE), "the other mod does not come back after shaders");
			// Our own mod needs Fabric API.
			mod(needed, "fabric-api");
			clickTile(context);
			clickTile(context);
			context.takeScreenshot("shaders-stays");
			context.runOnClient(mc -> Modules.SHADERS.gameStops());
			check(!Modules.SHADERS.on() && Files.readString(list).equals(OnDemandMod.FOLDER), "the next start can't work, because it lacks a mod that another one needs");
			Files.delete(needed);
			Files.delete(other);
			Files.delete(other.getParent());
			Files.delete(list);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void mod(Path jar, String id) throws IOException {
		mod(jar, id, "");
	}

	private static void mod(Path jar, String id, String more) throws IOException {
		try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jar))) {
			out.putNextEntry(new ZipEntry("fabric.mod.json"));
			out.write("{\"schemaVersion\": 1, \"id\": \"%s\", \"version\": \"1.0.0\"%s}".formatted(id, more).getBytes(StandardCharsets.UTF_8));
		}
	}

	private static void openMenu(ClientGameTestContext context) {
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitForScreen(MenuScreen.class);
		context.getInput().typeChars("shaders");
		context.waitTick();
	}

	private static void clickTile(ClientGameTestContext context) {
		MenuTest.click(context, "Shaders", InputConstants.MOUSE_BUTTON_LEFT);
	}

	/** Gives Iris a shader pack that draws the world as usual and paints the finished picture red. */
	private static void choosePack(ClientGameTestContext context) {
		String corners = """
				#version 330 compatibility
				out vec2 at;
				out vec4 tint;
				void main() {
					gl_Position = ftransform();
					at = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
					tint = gl_Color;
				}
				""";
		String pixels = """
				#version 330 compatibility
				uniform sampler2D %s;
				in vec2 at;
				in vec4 tint;
				layout(location = 0) out vec4 color;
				void main() {
					%s
				}
				""";
		context.runOnClient(mc -> {
			try {
				Path shaders = Files.createDirectories(FabricLoader.getInstance().getGameDir().resolve("shaderpacks/red/shaders"));
				Files.writeString(shaders.resolve("gbuffers_textured.vsh"), corners);
				Files.writeString(shaders.resolve("gbuffers_textured.fsh"), pixels.formatted("gtexture", "color = texture(gtexture, at) * tint; if (color.a < 0.1) discard;"));
				Files.writeString(shaders.resolve("final.vsh"), corners);
				Files.writeString(shaders.resolve("final.fsh"), pixels.formatted("colortex0", "color = vec4(texture(colortex0, at).r, 0.0, 0.0, 1.0);"));
				Object config = Class.forName("net.irisshaders.iris.Iris").getMethod("getIrisConfig").invoke(null);
				config.getClass().getMethod("setShaderPackName", String.class).invoke(config, "red");
			} catch (IOException | ReflectiveOperationException e) {
				throw new AssertionError("Iris did not take the test's shader pack", e);
			}
		});
	}

	/** Whether VulkanMod's settings show a page of this mod. */
	private static boolean pageOf(String mod) {
		try {
			Object screen = Game.screen();
			Field pages = screen.getClass().getDeclaredField("optionPages");
			Field current = screen.getClass().getDeclaredField("currentListIdx");
			pages.setAccessible(true);
			current.setAccessible(true);
			Object page = ((List<?>) pages.get(screen)).get(current.getInt(screen));
			Object registry = Class.forName("net.vulkanmod.config.gui.ModSettingsRegistry").getField("INSTANCE").get(null);
			for (Object entry : (Iterable<?>) registry.getClass().getMethod("getModEntries").invoke(registry)) {
				if (((List<?>) entry.getClass().getMethod("getPages").invoke(entry)).contains(page)) return ((Component) entry.getClass().getField("modName").get(entry)).getString().equals(mod);
			}
			return false;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static BufferedImage shot(ClientGameTestContext context, TestSingleplayerContext world, String name) {
		// Switching shaders builds all of the terrain again.
		context.waitTicks(20);
		Chunks.waitFor(world);
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Average difference per color channel, from 0 to 255. Leaves out the edges, where the HUD and the chat are. */
	private static double difference(BufferedImage a, BufferedImage b) {
		int w = a.getWidth();
		int h = a.getHeight();
		long sum = 0;
		int count = 0;
		for (int y = h * 15 / 100; y < h * 75 / 100; y++) {
			for (int x = w * 30 / 100; x < w * 70 / 100; x++) {
				int p = a.getRGB(x, y);
				int q = b.getRGB(x, y);
				for (int shift = 0; shift <= 16; shift += 8) sum += Math.abs((p >> shift & 255) - (q >> shift & 255));
				count += 3;
			}
		}
		return (double) sum / count;
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
