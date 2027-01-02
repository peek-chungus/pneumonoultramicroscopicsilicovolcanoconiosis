package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.IntPredicate;

/** The name changer, the TPS of a server, the hidden edges of a block, and the picture of the fire in the menu. */
public final class NameAndTpsTest implements FabricClientGameTest {
	private static final String SHOWN = "NoobMaster";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		// Another test may have switched everything on, and the next ones want that back.
		List<Boolean> before = Modules.ALL.stream().map(m -> m.enabled.get()).toList();
		context.runOnClient(mc -> reset());
		String real = context.computeOnClient(mc -> mc.getUser().getName());
		Module tps = Modules.HUD.stream().filter(m -> m.id.equals("tps")).findFirst().orElseThrow();
		check(!tps.on(), "the TPS are shown to new players");
		tps.enabled.set(true);
		check(!Modules.NAME_CHANGER.on(), "the name changer is on for new players");
		context.getInput().resizeWindow(1280, 720);
		try {
			fire(context);
			typeName(context);
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				for (String command : List.of("time set noon", "gamemode creative @a", "fill -6 199 -6 6 199 6 stone", "setblock 0 200 3 stone", "tp @a 2.5 200 0.5 33.7 17.3")) {
					world.getServer().runCommand(command);
				}
				context.waitTicks(40);
				edges(context);
				names(context, world, real);
				ownWorld(context);
			}
			try (TestDedicatedServerContext server = context.worldBuilder().createServer(RobotTest.onFreePort()); var connection = server.connect()) {
				String first = TruthTest.lines(context, "tps").toString();
				Chunks.waitFor(connection);
				check(first.equals("[? TPS]"), "right after joining nobody can know the TPS, but the HUD says " + first);
				server(context, server);
			}
		} finally {
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(mc -> {
				reset();
				for (int i = 0; i < before.size(); i++) Modules.ALL.get(i).enabled.set(before.get(i));
			});
		}
	}

	private static void reset() {
		for (Module m : Modules.ALL) {
			m.enabled.reset();
			m.settings().forEach(Setting::reset);
		}
	}

	/** The picture shows the flames of the game, lower with a higher setting. */
	private static void fire(ClientGameTestContext context) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		MenuTest.pressTile(context, "Clear view settings");
		MenuTest.settle(context);
		int before = Integer.MAX_VALUE;
		for (double drop : new double[] {0.05, 0.25, 0.5}) {
			Modules.CLEAR_VIEW.drop.set(drop);
			int burning = 0;
			// The flames flicker, up to half as high as the picture.
			for (int i = 0; i < 6; i++) {
				context.waitTicks(5);
				burning += count(shot(context, "low-fire-" + drop + "-" + i), c -> red(c) > 160 && green(c) > 50 && green(c) < 130 && blue(c) < 12);
			}
			check(burning < before, "the fire in the menu is not lower at " + drop + ": " + burning + " dots, and " + before + " before");
			before = burning;
		}
		Modules.CLEAR_VIEW.drop.reset();
		context.setScreen(() -> null);
	}

	/** With a real keyboard, where the key for big letters also closes the menu. */
	private static void typeName(ClientGameTestContext context) {
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		MenuTest.pressTile(context, "Name changer settings");
		MenuTest.settle(context);
		EditBox box = context.computeOnClient(mc -> (EditBox) Game.screen().children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow());
		context.runOnClient(mc -> {
			Game.screen().setFocused(box);
			box.setValue("");
		});
		context.getInput().holdShift();
		context.getInput().typeChars("N");
		context.getInput().releaseShift();
		context.getInput().typeChars(SHOWN.substring(1));
		context.waitTicks(3);
		shot(context, "name-changer-settings");
		check(context.computeOnClient(mc -> Game.screen()) instanceof MenuScreen, "Shift closed the menu while typing a name");
		check(Modules.NAME_CHANGER.name.get().equals(SHOWN), "typing the name gave " + Modules.NAME_CHANGER.name.get());
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.setScreen(() -> null);
	}

	private static void edges(ClientGameTestContext context) {
		Modules.BLOCK_OUTLINE.enabled.set(true);
		Modules.BLOCK_OUTLINE.green.set(0.0);
		Modules.BLOCK_OUTLINE.blue.set(0.0);
		Modules.BLOCK_OUTLINE.alpha.set(255.0);
		int[] dots = new int[2];
		for (int i = 0; i < 2; i++) {
			Modules.BLOCK_OUTLINE.hidden.set(i == 1);
			context.waitTicks(5);
			dots[i] = count(shot(context, "outline-hidden-edges-" + (i == 1)), c -> red(c) > 120 && green(c) < 60 && blue(c) < 60);
		}
		check(dots[0] > 100 && dots[1] > dots[0] * 1.15, "the hidden edges do not show: " + dots[0] + " red dots without them, " + dots[1] + " with");
		Modules.BLOCK_OUTLINE.enabled.set(false);
	}

	private static void names(ClientGameTestContext context, TestSingleplayerContext world, String real) {
		for (String command : List.of("setblock 1 200 3 stone", "setblock 1 201 3 oak_sign[rotation=8]{front_text:{messages:[\"I am\",\"" + real + "\",\"\",\"\"]}}",
				"summon text_display -0.7 201.6 3 {text:\"Shop of " + real + "\",billboard:\"center\"}", "scoreboard objectives add kills dummy", "scoreboard objectives setdisplay sidebar kills",
				"scoreboard objectives setdisplay list kills", "scoreboard players set @a kills 3", "tellraw @a {\"text\":\"[Admin] hi " + real + ", how are you " + real.toLowerCase() + "?\",\"color\":\"gold\"}",
				"tp @a 0.5 200 0.5 0 0")) world.getServer().runCommand(command);
		Component line = Component.literal("<" + real + "> hi").append(Component.literal(" " + real.substring(0, 3)).append(real.substring(3)));
		for (boolean on : new boolean[] {true, false}) {
			context.runOnClient(mc -> Modules.NAME_CHANGER.enabled.set(on));
			context.waitTicks(5);
			String want = on ? SHOWN : real;
			String drawn = context.computeOnClient(mc -> {
				StringBuilder letters = new StringBuilder();
				Language.getInstance().getVisualOrder(line).accept((at, style, letter) -> {
					letters.appendCodePoint(letter);
					return true;
				});
				return letters.toString();
			});
			check(drawn.equals("<" + want + "> hi " + want), "with the name changer " + (on ? "on" : "off") + " the chat shows " + drawn);
			check(context.computeOnClient(mc -> mc.font.width(line) == mc.font.width("<" + want + "> hi " + want)), "the text is measured with another name than it is drawn with");
			context.setScreen(() -> new ChatScreen("", false));
			context.getInput().typeChars("I am " + real);
			context.waitTicks(3);
			shot(context, "names-chat-" + on);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			context.getInput().holdKey(o -> o.keyPlayerList);
			context.waitTicks(5);
			shot(context, "names-list-" + on);
			context.getInput().releaseKey(o -> o.keyPlayerList);
		}
		check(line.getString().contains(real) && context.computeOnClient(mc -> mc.player.getName().getString()).equals(real), "the name itself has changed, not only how it is drawn");
		List<String> said = context.computeOnClient(mc -> List.copyOf(Game.chat().getRecentChat()));
		check(said.contains("I am " + real), "the chat message was sent as " + said);
	}

	private static void ownWorld(ClientGameTestContext context) {
		context.waitTicks(25);
		String said = TruthTest.lines(context, "tps").toString();
		check(said.matches("\\[\\d+\\.\\d TPS]"), "in an own world the HUD says " + said);
	}

	/** At its usual speed and at half of it. What the server really does is counted next to it. */
	private static void server(ClientGameTestContext context, TestDedicatedServerContext server) {
		for (int rate : new int[] {20, 10}) {
			server.runCommand("tick rate " + rate);
			context.waitTicks(60);
			long start = System.nanoTime();
			int ticks = server.computeOnServer(MinecraftServer::getTickCount);
			context.waitTicks(240 * rate / 20);
			double real = (server.computeOnServer(MinecraftServer::getTickCount) - ticks) * 1e9 / (System.nanoTime() - start);
			String said = TruthTest.lines(context, "tps").toString();
			context.takeScreenshot("tps-server-" + rate);
			check(said.matches("\\[\\d+\\.\\d TPS]"), "after a while on a server the HUD says " + said);
			double shown = Double.parseDouble(said.replaceAll("[^\\d.]", ""));
			check(Math.abs(shown - Math.min(rate, real)) < rate * 0.15, "the server runs at " + real + " of " + rate + " TPS, but the HUD says " + said);
		}
	}

	private static BufferedImage shot(ClientGameTestContext context, String name) {
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static int count(BufferedImage image, IntPredicate color) {
		int count = 0;
		for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) if (color.test(image.getRGB(x, y))) count++;
		return count;
	}

	private static int red(int color) {
		return color >> 16 & 255;
	}

	private static int green(int color) {
		return color >> 8 & 255;
	}

	private static int blue(int color) {
		return color & 255;
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
