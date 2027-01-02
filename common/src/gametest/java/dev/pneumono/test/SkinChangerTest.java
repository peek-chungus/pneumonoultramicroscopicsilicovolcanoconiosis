package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.sun.net.httpserver.HttpServer;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.ClientTitleScreen;
import dev.pneumono.client.gui.Scenery;
import dev.pneumono.client.gui.SkinScreen;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.skin.OwnSkin;
import dev.pneumono.core.skin.SkinNet;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

/** The character on the title screen, the collection of skins, and changing into one, with a stand-in for Mojang. */
public final class SkinChangerTest implements FabricClientGameTest {
	private static final String[] SLIM = {"alex", "makena", "noor", "zuri"}, WIDE = {"steve", "ari", "efe", "kai", "sunny"};
	private static final Path FOLDER = FabricLoader.getInstance().getGameDir().resolve("skins");

	private final List<String> sent = Collections.synchronizedList(new ArrayList<>());
	private volatile int answer = 200;
	private ClientGameTestContext context;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		boolean look = Modules.LOOK.on(), on = Modules.SKINS.on(), capes = Modules.CAPES.on();
		HttpServer mojang = server();
		try {
			context.runOnClient(mc -> {
				Modules.LOOK.enabled.set(true);
				Modules.SKINS.enabled.set(true);
				Modules.CAPES.enabled.set(false);
				OwnSkin.address = URI.create("http://127.0.0.1:" + mojang.getAddress().getPort() + "/skins");
			});
			titleScreen();
			collection();
			change();
			problems();
			inWorld();
			off();
		} finally {
			mojang.stop(0);
			context.runOnClient(mc -> {
				OwnSkin.address = SkinNet.MOJANG;
				OwnSkin.forget();
				Modules.LOOK.enabled.set(look);
				Modules.SKINS.enabled.set(on);
				Modules.CAPES.enabled.set(capes);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			context.getInput().resizeWindow(854, 480);
			context.setScreen(TitleScreen::new);
			clean();
		}
	}

	private HttpServer server() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			server.createContext("/skins", exchange -> {
				byte[] body = exchange.getRequestBody().readAllBytes();
				String text = new String(body, java.nio.charset.StandardCharsets.ISO_8859_1);
				sent.add((text.contains("\r\n\r\nslim\r\n") ? "slim" : text.contains("\r\n\r\nclassic\r\n") ? "wide" : "?") + " " + exchange.getRequestHeaders().getFirst("Authorization"));
				exchange.sendResponseHeaders(answer, -1);
				exchange.close();
			});
			server.start();
			return server;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void clean() {
		try (Stream<Path> files = Files.exists(FOLDER) ? Files.list(FOLDER) : Stream.empty()) {
			for (Path file : files.toList()) Files.delete(file);
			Files.deleteIfExists(FOLDER);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** In wide windows the character is there and leads to the collection. In the others there is a small button. */
	private void titleScreen() {
		for (int[] size : new int[][] {{1920, 1080}, {2560, 1440}, {1280, 720}, {854, 480}, {640, 480}, {3440, 1440}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			title("skins-title-" + size[0] + "x" + size[1]);
			String problem = context.computeOnClient(mc -> {
				AbstractWidget button = button("Change skin");
				if (button.getRight() > Game.screen().width || button.getBottom() > Game.screen().height) return "the button is off the screen";
				return null;
			});
			check(problem == null, problem + " at " + size[0] + "x" + size[1]);
		}
		context.getInput().resizeWindow(1920, 1080);
		title(null);
		// Above the button is the character itself.
		double[] at = context.computeOnClient(mc -> {
			AbstractWidget b = button("Change skin");
			int scale = mc.getWindow().getGuiScale();
			return new double[] {(b.getX() + b.getWidth() / 2.0) * scale, (b.getY() - 2.5 * b.getHeight()) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(15);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		check(context.computeOnClient(mc -> Game.screen() instanceof SkinScreen), "a click on the character does nothing");
		context.waitFor(mc -> OwnSkin.found());
		context.waitTicks(10);
		context.takeScreenshot("skins-empty");
	}

	private void title(String picture) {
		context.getInput().setCursorPos(300, 300);
		context.setScreen(TitleScreen::new);
		context.waitForScreen(ClientTitleScreen.class);
		context.waitFor(mc -> Scenery.SHARED.ready() && ((ClientTitleScreen) Game.screen()).logoReady());
		context.waitTicks(12);
		if (picture != null) context.takeScreenshot(picture);
	}

	/** Files that the player drops on the window, and what the collection does with them. */
	private void collection() {
		List<Path> files = new ArrayList<>();
		try {
			Path folder = Files.createTempDirectory("skins");
			for (String name : SLIM) files.add(copy("slim", name, folder));
			for (String name : WIDE) files.add(copy("wide", name, folder));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		context.runOnClient(mc -> Game.screen().onFilesDrop(files));
		context.waitFor(mc -> OwnSkin.all().size() == files.size());
		check(context.computeOnClient(mc -> OwnSkin.all().stream().filter(s -> s.slim()).count()) == SLIM.length, "the arms were not recognized");
		context.waitTicks(20);
		context.takeScreenshot("skins-collection");
		context.runOnClient(mc -> OwnSkin.note(OwnSkin.all().getLast(), true, true, s -> {}, s -> {}));
		context.waitFor(mc -> OwnSkin.all().getFirst().favorite());
		for (int[] size : new int[][] {{854, 480}, {2560, 1440}, {640, 480}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.waitTicks(20);
			context.takeScreenshot("skins-collection-" + size[0] + "x" + size[1]);
		}
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(5);
	}

	private Path copy(String arms, String name, Path folder) throws IOException {
		Path file = folder.resolve(name + ".png");
		context.runOnClient(mc -> {
			try (InputStream in = mc.getResourceManager().open(Identifier.withDefaultNamespace("textures/entity/player/" + arms + "/" + name + ".png"))) {
				Files.write(file, in.readAllBytes());
			}
		});
		return file;
	}

	private void change() {
		pick("alex");
		press("Wear this skin");
		context.waitFor(mc -> !OwnSkin.changing());
		String token = context.computeOnClient(mc -> mc.getUser().getAccessToken());
		check(sent.size() == 1 && sent.getFirst().startsWith("slim "), "Mojang got " + sent.stream().map(got -> got.substring(0, got.indexOf(' '))).toList() + " instead of one slim skin");
		check(sent.getFirst().equals("slim Bearer " + token), "the sign-in was wrong");
		check(context.computeOnClient(mc -> OwnSkin.wears(skin("alex")) && own(OwnSkin.now())), "the player does not wear the new skin");
		context.waitTicks(20);
		context.takeScreenshot("skins-changed");
		title("skins-title-changed");
	}

	/** Nothing changes if Mojang says no. */
	private void problems() {
		answer = 429;
		context.setScreen(() -> new SkinScreen(new TitleScreen()));
		context.waitTicks(10);
		pick("kai");
		press("Wear this skin");
		context.waitFor(mc -> !OwnSkin.changing());
		check(context.computeOnClient(mc -> OwnSkin.wears(skin("alex"))), "a skin that Mojang did not take is worn");
		context.waitTicks(5);
		context.takeScreenshot("skins-too-often");
		answer = 200;
		context.runOnClient(mc -> ((EditBox) Game.screen().children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow()).setValue("not a name!"));
		press("Add");
		context.waitTicks(20);
		context.takeScreenshot("skins-wrong-name");
		check(context.computeOnClient(mc -> OwnSkin.all().size()) == SLIM.length + WIDE.length, "something was added");
		context.runOnClient(mc -> OwnSkin.delete(skin("zuri"), s -> {}));
		context.waitFor(mc -> OwnSkin.all().size() == SLIM.length + WIDE.length - 1);
		check(!Files.exists(FOLDER.resolve("zuri.png")), "the file is still there");
		// A file that somebody took away since the collection was read.
		var gone = context.computeOnClient(mc -> skin("makena"));
		try {
			Files.delete(gone.file());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		context.runOnClient(mc -> OwnSkin.wear(gone, said -> {}));
		context.waitFor(mc -> !OwnSkin.changing());
		context.waitFor(mc -> OwnSkin.all().size() == SLIM.length + WIDE.length - 2);
	}

	/** The player sees the new skin at once in the world that they are in, although the server still has the old one. */
	private void inWorld() {
		context.runOnClient(mc -> OwnSkin.forget());
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			check(!own(context.computeOnClient(mc -> mc.player.getSkin())), "the player came with the new skin");
			context.setScreen(() -> new SkinScreen(null));
			context.waitFor(mc -> OwnSkin.found());
			context.waitTicks(5);
			pick("sunny");
			press("Wear this skin");
			context.waitFor(mc -> !OwnSkin.changing());
			check(own(context.computeOnClient(mc -> mc.player.getSkin())), "the player still sees the old skin in the world");
			context.runOnClient(mc -> Modules.SKINS.enabled.set(false));
			check(!own(context.computeOnClient(mc -> mc.player.getSkin())), "the new skin is there although the feature is off");
			context.runOnClient(mc -> Modules.SKINS.enabled.set(true));
			context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			context.waitTicks(5);
			context.takeScreenshot("skins-inventory");
			context.setScreen(() -> null);
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(20);
			context.takeScreenshot("skins-world");
		}
	}

	private void off() {
		context.runOnClient(mc -> Modules.SKINS.enabled.set(false));
		title("skins-off");
		check(context.computeOnClient(mc -> Game.screen().children().stream().noneMatch(c -> c instanceof AbstractWidget w && w.getMessage().getString().equals("Change skin"))), "the button is there although the feature is off");
	}

	private static boolean own(PlayerSkin skin) {
		return skin.body().texturePath().getNamespace().equals("pneumono");
	}

	private static dev.pneumono.core.skin.SkinShelf.Skin skin(String name) {
		return OwnSkin.all().stream().filter(s -> s.name().equals(name)).findFirst().orElseThrow();
	}

	/** Goes to the skin with the arrow keys. */
	private void pick(String name) {
		context.runOnClient(mc -> Game.screen().setFocused(null));
		int to = context.computeOnClient(mc -> OwnSkin.all().indexOf(skin(name))), many = context.computeOnClient(mc -> OwnSkin.all().size());
		for (int i = 0; i < many; i++) context.getInput().pressKey(InputConstants.KEY_LEFT);
		for (int i = 0; i < to; i++) context.getInput().pressKey(InputConstants.KEY_RIGHT);
		context.waitTicks(3);
	}

	private void press(String name) {
		double[] at = context.computeOnClient(mc -> {
			AbstractWidget b = button(name);
			double scale = (Game.screen() instanceof ClientScreen screen ? screen.scale() : 1) * mc.getWindow().getGuiScale();
			return new double[] {(b.getX() + b.getWidth() / 2.0) * scale, (b.getY() + b.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
	}

	private static AbstractWidget button(String name) {
		return Game.screen().children().stream().filter(c -> c instanceof AbstractWidget w && w.getMessage().getString().equals(name)).map(AbstractWidget.class::cast).findFirst().orElseThrow(() -> new AssertionError("there is no button " + name));
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
