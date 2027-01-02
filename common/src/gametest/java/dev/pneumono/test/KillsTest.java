package dev.pneumono.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.KillBanner;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.slop.Kills;
import dev.pneumono.core.ClassArchive;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Kills other players for real, lets others do it, and looks at what the player sees and hears, and at what gets counted. */
public final class KillsTest implements FabricClientGameTest {
	private static final Path FILE = ClassArchive.FOLDER.resolve("stats.json");

	private final List<String> sounds = new ArrayList<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private long time;
	private int players;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		SoundEventListener listener = Listening.to(sound -> {
			if (sound.contains("pneumono:kill")) sounds.add(sound.substring(sound.length() - 1));
		});
		context.runOnClient(mc -> {
			mc.getSoundManager().addListener(listener);
			KillBanner.clock = () -> time;
			Modules.KILL_EFFECTS.settings().forEach(Setting::reset);
			Modules.KILL_EFFECTS.enabled.set(true);
			Kills.save();
			delete();
		});
		context.getInput().resizeWindow(1920, 1080);
		try (TestSingleplayerContext made = context.worldBuilder().create()) {
			world = made;
			Chunks.waitFor(world);
			for (String command : List.of("time set 1000", "gamerule spawn_mobs false", "kill @e[type=!player]", "gamemode survival @a", "effect give @a strength infinite 200 true", "effect give @a resistance infinite 3 true", "difficulty normal"))
				world.getServer().runCommand(command);
			context.runOnClient(mc -> {
				mc.player.setYRot(0);
				mc.player.setXRot(8);
			});
			context.waitTicks(30);
			kills();
			ofOthers();
			inChat();
			dying();
			off();
			menu();
		} finally {
			context.runOnClient(mc -> {
				mc.getSoundManager().removeListener(listener);
				KillBanner.clock = System::nanoTime;
				Modules.KILL_EFFECTS.settings().forEach(Setting::reset);
				Modules.KILL_EFFECTS.enabled.reset();
			});
			context.getInput().resizeWindow(854, 480);
		}
		saved();
	}

	private SecondPlayer another() {
		return new SecondPlayer(context, world, "Target" + ++players, 2.5);
	}

	private void hit(SecondPlayer who) {
		context.runOnClient(mc -> mc.gameMode.attack(mc.player, mc.level.getEntity(who.player.getId())));
		context.waitTicks(4);
	}

	private void heard(String what, String expected) {
		List<String> now = context.computeOnClient(mc -> {
			List<String> copy = List.copyOf(sounds);
			sounds.clear();
			return copy;
		});
		if (!String.join("", now).equals(expected)) throw new AssertionError(what + ": heard " + now + ", not " + expected);
	}

	private void picture(double after, String name) {
		context.runOnClient(mc -> time += (long) (after * 1e9));
		context.waitTick();
		context.takeScreenshot("kill-effects-" + name);
	}

	private void over() {
		context.runOnClient(mc -> time += 10_000_000_000L);
		context.waitTicks(2);
		if (!context.computeOnClient(mc -> KillBanner.gone())) throw new AssertionError("the emblem stays");
	}

	private void kills() {
		for (int i = 1; i <= 6; i++) {
			SecondPlayer target = another();
			hit(target);
			heard("kill " + i, String.valueOf(i == 6 ? 1 : i));
			if (i == 1 || i == 3) picture(0.15, i + "");
			if (i == 5) {
				picture(0.2, "5-before");
				picture(0.24, "5-burst");
				picture(0.6, "5-ace");
			}
			target.leave();
			over();
		}
	}

	/** Somebody else's kill, and someone who only leaves. */
	private void ofOthers() {
		SecondPlayer target = another();
		world.getServer().runCommand("effect clear Player0 strength");
		context.waitTicks(5);
		hit(target);
		SecondPlayer other = new SecondPlayer(context, world, "Other", 4);
		context.waitTicks(20);
		world.getServer().runOnServer(server -> target.player.hurtServer(target.player.level(), target.player.damageSources().playerAttack(other.player), 1000));
		context.waitTicks(4);
		if (!world.getServer().computeOnServer(server -> target.player.isDeadOrDying())) throw new AssertionError("the other player did not kill anyone, so this proves nothing");
		heard("a kill of somebody else", "");
		target.leave();
		SecondPlayer leaves = another();
		hit(leaves);
		leaves.leave();
		heard("someone who left", "");
		other.leave();
	}

	/** Servers that only pretend that somebody dies. */
	private void inChat() {
		SecondPlayer target = another();
		say("Target" + players + " was slain by Player0");
		heard("a line about someone who was never hit", "");
		hit(target);
		say("<Target" + players + "> Target" + players + " was slain by Player0");
		heard("a player who writes that", "");
		say("[VIP] Target" + players + " was killed by [MVP] Player0. FINAL KILL!");
		heard("a kill that is only in chat", "2");
		say("[VIP] Target" + players + " was killed by [MVP] Player0. FINAL KILL!");
		heard("the same line again", "");
		target.leave();
	}

	private void say(String text) {
		world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst().sendSystemMessage(Component.literal(text)));
		context.waitTicks(4);
	}

	private void dying() {
		world.getServer().runCommand("gamerule immediate_respawn true");
		LocalPlayer before = context.computeOnClient(mc -> mc.player);
		world.getServer().runCommand("kill Player0");
		context.waitFor(mc -> mc.player != null && mc.player != before && mc.player.isAlive() && mc.player.tickCount > 10, 400);
		for (String command : List.of("effect give @a strength infinite 200 true", "effect give @a resistance infinite 3 true")) world.getServer().runCommand(command);
		context.runOnClient(mc -> mc.player.setYRot(0));
		context.waitTicks(70);
		SecondPlayer target = another();
		hit(target);
		heard("the first kill after dying", "1");
		target.leave();
	}

	private void off() {
		context.runOnClient(mc -> Modules.KILL_EFFECTS.enabled.set(false));
		over();
		SecondPlayer target = another();
		hit(target);
		heard("a kill while it is off", "");
		if (!context.computeOnClient(mc -> KillBanner.gone())) throw new AssertionError("there is an emblem although the feature is off");
		target.leave();
	}

	private void menu() {
		context.getInput().pressKey(PneumonoClient.MENU_KEY);
		context.waitForScreen(MenuScreen.class);
		context.clickScreenButton("Slop");
		picture(0, "tab");
		context.clickScreenButton("Kill effects settings");
		for (int i = 0; i < 5; i++) context.clickScreenButton("Try it");
		heard("five times Try it", "12345");
		picture(1, "settings");
		context.setScreen(() -> null);
		over();
	}

	/** Written when the player left the world. */
	private void saved() {
		context.waitFor(mc -> Files.exists(FILE), 200);
		JsonObject days = context.computeOnClient(mc -> {
			try {
				return JsonParser.parseString(Files.readString(FILE)).getAsJsonObject().getAsJsonObject("days");
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
		JsonObject day = days.getAsJsonObject(LocalDate.now().toString());
		PneumonoClient.LOGGER.info("Kills test: {}", day);
		if (day == null) return; // The test ran over midnight.
		for (String expected : List.of("kills 9", "deaths 1", "aces 1", "streak 7")) {
			String[] parts = expected.split(" ");
			if (!day.has(parts[0]) || day.get(parts[0]).getAsInt() != Integer.parseInt(parts[1])) throw new AssertionError("expected " + expected + " in " + day);
		}
		if (!day.has("seconds")) throw new AssertionError("no time was counted: " + day);
	}

	private static void delete() {
		try {
			Files.deleteIfExists(FILE);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
