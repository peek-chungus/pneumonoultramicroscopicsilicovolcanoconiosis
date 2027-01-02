package dev.pneumono.test;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.AutoClicker;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Setting;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** The auto clicker at a small farm on a server: what it sends, when it clicks, and all that stops it. */
public final class AutoClickerTest implements FabricClientGameTest {
	private static final AutoClicker CLICKER = Modules.AUTO_CLICKER;
	/** What the client sends all the time, whether somebody clicks or not. */
	private static final List<String> ALWAYS = List.of("MovePlayer", "ClientTickEnd", "KeepAlive", "PlayerInput", "ChunkBatch", "Pong", "AcceptTeleport", "PlayerLoaded");

	private final List<String> problems = new ArrayList<>();
	/** The names of the packets that went to the server. */
	private final List<String> sent = Collections.synchronizedList(new ArrayList<>());
	private ClientGameTestContext context;
	private TestDedicatedServerContext server;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		boolean pauses = context.computeOnClient(mc -> mc.options.pauseOnLostFocus);
		reset();
		context.getInput().resizeWindow(1920, 1080);
		check(!CLICKER.enabled.defaultValue, "it is on for new players");
		try {
			try (TestDedicatedServerContext server = context.worldBuilder().createServer(RobotTest.onFreePort()); var connection = server.connect()) {
				this.server = server;
				Chunks.waitFor(connection);
				farm();
				record();
				offMeansOff();
				keyOfSomethingElse();
				warnsOnce();
				sameAsARealClick();
				rhythm();
				whenItWaits();
				whenItStops();
				tabbedOut();
				run("gamemode survival @a");
				start();
			}
			context.waitTicks(5);
			check(!CLICKER.running(), "it still runs after leaving the server");
			singleplayer();
			menu();
		} finally {
			reset();
			context.runOnClient(mc -> {
				mc.options.pauseOnLostFocus = pauses;
				Focus.set(mc, true);
				PneumonoClient.AUTO_CLICK_KEY.setKey(PneumonoClient.AUTO_CLICK_KEY.getDefaultKey());
				KeyMapping.resetMapping();
			});
			context.getInput().resizeWindow(854, 480);
		}
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	private static void reset() {
		CLICKER.enabled.reset();
		CLICKER.settings().forEach(Setting::reset);
	}

	/** The player looks to the south, and what gets clicked is two blocks away. */
	private void farm() {
		run("gamerule minecraft:spawn_mobs false", "fill -3 149 -3 3 149 7 stone", "gamemode survival @a", "tp @a 0.5 150 0.5 0 0", "item replace entity @a weapon.mainhand with diamond_sword");
		cow();
	}

	private void cow() {
		run("kill @e[type=cow]", "setblock 0 151 2 air", "summon cow 0.5 150.6 2.5 {NoAI:1b,NoGravity:1b,PersistenceRequired:1b,attributes:[{id:\"minecraft:max_health\",base:1000},{id:\"minecraft:knockback_resistance\",base:1}],Health:1000f}");
		context.waitTicks(10);
	}

	private void block(String block) {
		run("kill @e[type=cow]", "setblock 0 151 2 " + block);
		// A dead cow is still in the way until it has fallen over.
		context.waitTicks(30);
	}

	private void offMeansOff() {
		key();
		context.waitTicks(20);
		check(!CLICKER.running() && taken().isEmpty(), "K does something while the feature is off");
		CLICKER.enabled.set(true);
		context.waitTicks(20);
		check(!CLICKER.running() && taken().isEmpty(), "it clicks before the key was pressed");
	}

	/** The game gives a press to everything on the same key. What the player put there goes first. */
	private void keyOfSomethingElse() {
		KeyMapping other = context.computeOnClient(mc -> mc.options.keySwapOffhand);
		bind(other, PneumonoClient.AUTO_CLICK_KEY.getDefaultKey());
		key();
		context.waitTicks(3);
		check(!CLICKER.running(), "K starts it although the player has put something else on K");
		context.takeScreenshot("auto-clicker-1-key-taken");
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		MenuTest.pressTile(context, "Auto clicker settings");
		context.takeScreenshot("auto-clicker-1-key-taken-menu");
		context.setScreen(() -> null);
		bind(other, other.getDefaultKey());
		// It also swapped the hands.
		run("item replace entity @a weapon.offhand with air", "item replace entity @a weapon.mainhand with diamond_sword");
		taken();
	}

	private void bind(KeyMapping mapping, InputConstants.Key key) {
		context.runOnClient(mc -> {
			mapping.setKey(key);
			KeyMapping.resetMapping();
		});
	}

	/** Nobody knows the rules of a test server. */
	private void warnsOnce() {
		int before = said("Many servers do not allow auto clickers");
		start();
		context.waitTicks(3);
		context.takeScreenshot("auto-clicker-1-warning");
		stop();
		start();
		stop();
		check(said("Many servers do not allow auto clickers") - before == 1, "the warning came " + (said("Many servers do not allow auto clickers") - before) + " times for two starts");
	}

	/** Compares the packets of a click with the player's own button to those of the auto clicker. */
	private void sameAsARealClick() {
		// Only one click.
		CLICKER.pause.set(10.0);
		same("a cow", AutoClicker.Click.LEFT, o -> o.keyAttack, true);
		same("a cow", AutoClicker.Click.RIGHT, o -> o.keyUse, false);
		block("stone");
		same("stone", AutoClicker.Click.LEFT, o -> o.keyAttack, true);
		block("lever[face=wall,facing=north]");
		same("a lever", AutoClicker.Click.RIGHT, o -> o.keyUse, true);
		block("air");
		same("the sky", AutoClicker.Click.LEFT, o -> o.keyAttack, true);
		reset();
		CLICKER.enabled.set(true);
		cow();
	}

	private void same(String what, AutoClicker.Click click, Function<Options, KeyMapping> button, boolean some) {
		CLICKER.click.set(click);
		// A hit only counts as a full one after a while.
		context.waitTicks(30);
		taken();
		context.getInput().pressKey(button);
		context.waitTicks(12);
		List<String> real = taken();
		context.waitTicks(30);
		start();
		context.waitTicks(12);
		stop();
		List<String> ours = taken();
		check(real.equals(ours), "a " + click + " click on " + what + " sends " + real + ", but the auto clicker " + ours);
		if (some) check(!real.isEmpty(), "a " + click + " click on " + what + " sends nothing, so this tests nothing");
		PneumonoClient.LOGGER.info("Auto clicker: {} on {} sends {}", click, what, ours);
	}

	private void rhythm() {
		CLICKER.pause.set(0.5);
		clicks("every 0.5 s", 100, 10, 10);
		CLICKER.pause.set(0.05);
		clicks("every tick", 40, 39, 41);
		CLICKER.fullStrength.set(true);
		// A sword needs 12.5 ticks.
		clicks("as soon as a hit has full strength", 130, 9, 11);
		CLICKER.fullStrength.set(false);
		CLICKER.pause.set(0.5);
		CLICKER.spread.set(0.4);
		List<Integer> pauses = pauses(400);
		check(pauses.stream().allMatch(p -> p >= 2 && p <= 18), "with 0.5 s and 0.4 s more or less, it clicks after " + pauses + " ticks");
		check(pauses.stream().distinct().count() >= 5, "the random pauses are nearly all the same: " + pauses);
		CLICKER.spread.reset();
	}

	private void clicks(String how, int ticks, int least, int most) {
		int found = hits(ticks);
		check(found >= least && found <= most, "it should click " + how + ", but clicked " + found + " times in " + ticks + " ticks");
	}

	/** How often it hits the cow. */
	private int hits(int ticks) {
		start();
		taken();
		context.waitTicks(ticks);
		int hits = swings(taken());
		// The one right after the start.
		stop();
		return hits;
	}

	private List<Integer> pauses(int ticks) {
		List<Integer> pauses = new ArrayList<>();
		start();
		taken();
		int last = -1;
		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			if (swings(taken()) == 0) continue;
			if (last >= 0) pauses.add(i - last);
			last = i;
		}
		stop();
		return pauses;
	}

	/** Every click with the attack button swings the arm, and nothing else does here. */
	private static int swings(List<String> packets) {
		return (int) packets.stream().filter(p -> p.contains("Swing") || p.contains("Punch")).count();
	}

	private void whenItWaits() {
		CLICKER.pause.set(0.1);
		start();
		context.setScreen(() -> Game.screen() == null ? chat() : null);
		context.waitTicks(3);
		taken();
		context.waitTicks(20);
		check(taken().isEmpty(), "it clicks while a menu is open");
		check(CLICKER.running(), "opening a menu stops it for good");
		context.setScreen(() -> null);
		context.waitTicks(10);
		check(swings(taken()) >= 4, "it does not go on after the menu is closed");

		Entity somebody = context.computeOnClient(mc -> {
			RemotePlayer player = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "Somebody"));
			player.setId(987_654);
			player.snapTo(0.5, 150, 1.8, 180, 0);
			mc.level.addEntity(player);
			return player;
		});
		context.waitTicks(3);
		taken();
		context.waitTicks(20);
		check(swings(taken()) == 0, "it hits a player who walks in front of it");
		context.runOnClient(mc -> mc.level.removeEntity(somebody.getId(), Entity.RemovalReason.DISCARDED));
		context.waitTicks(10);
		check(swings(taken()) >= 4, "it does not go on after the player is gone");

		run("gamemode spectator @a");
		context.waitTicks(5);
		taken();
		context.waitTicks(20);
		check(taken().isEmpty(), "it clicks for a spectator");
		run("gamemode survival @a", "tp @a 0.5 150 0.5 0 0");
		context.waitTicks(5);
		stop();
		CLICKER.pause.reset();
	}

	private static net.minecraft.client.gui.screens.Screen chat() {
		return new ChatScreen("", false);
	}

	private void whenItStops() {
		start();
		context.getInput().pressKey(PneumonoClient.AUTO_CLICK_KEY);
		context.waitTicks(2);
		check(!CLICKER.running(), "K does not stop it");

		CLICKER.hold.set(true);
		context.getInput().holdKey(PneumonoClient.AUTO_CLICK_KEY);
		context.waitTicks(5);
		check(CLICKER.running(), "it does not run while the key is held");
		context.getInput().releaseKey(PneumonoClient.AUTO_CLICK_KEY);
		context.waitTicks(3);
		check(!CLICKER.running(), "it goes on after the key was let go");
		CLICKER.hold.reset();

		start();
		run("item replace entity @a weapon.mainhand with diamond_sword[damage=1555]");
		stopsBecause("your tool is nearly broken", true);
		CLICKER.saveTool.set(false);
		start();
		context.waitTicks(10);
		check(CLICKER.running(), "it saves the tool although that is off");
		run("item replace entity @a weapon.mainhand with diamond_sword");
		CLICKER.saveTool.reset();

		run("damage @p 1");
		stopsBecause("you got hurt", false);
		CLICKER.stopHurt.set(true);
		context.waitTicks(20);
		run("damage @p 1");
		stopsBecause("you got hurt", true);
		CLICKER.stopHurt.reset();

		CLICKER.minutes.set(5.0);
		start();
		started(-290);
		stopsBecause("5 minutes are over", false);
		started(-301);
		stopsBecause("5 minutes are over", true);
		CLICKER.minutes.reset();
		stopsWhileHeld();

		start();
		run("execute in the_nether run tp @a 0 200 0");
		stopsBecause("you are in another world", true);
		run("execute in overworld run tp @a 0.5 150 0.5 0 0");
		context.waitTicks(20);
		context.waitFor(mc -> Game.screen() == null, 400);
		cow();

		start();
		run("kill @a");
		stopsBecause("you died", true);
		context.waitTicks(10);
		context.runOnClient(mc -> mc.player.respawn());
		context.waitTicks(20);
		context.waitFor(mc -> mc.player != null && mc.player.isAlive() && Game.screen() == null, 400);
		run("tp @a 0.5 150 0.5 0 0");
		context.waitTicks(20);
	}

	/** The key is still down then, which must not start it again. */
	private void stopsWhileHeld() {
		CLICKER.hold.set(true);
		CLICKER.stopHurt.set(true);
		context.waitTicks(20);
		for (String why : new String[] {"you got hurt", "your tool is nearly broken"}) {
			boolean hurt = why.equals("you got hurt");
			int before = said("Auto clicker stopped: " + why);
			context.getInput().holdKey(PneumonoClient.AUTO_CLICK_KEY);
			context.waitTicks(3);
			check(CLICKER.running(), "it does not run while the key is held");
			run(hurt ? "damage @p 1" : "item replace entity @a weapon.mainhand with diamond_sword[damage=1555]");
			context.waitTicks(30);
			int times = said("Auto clicker stopped: " + why) - before;
			check(!CLICKER.running() && times == 1, "with the key held, \"" + why + "\" stopped it " + times + " times, and it runs: " + CLICKER.running());
			context.getInput().releaseKey(PneumonoClient.AUTO_CLICK_KEY);
			context.waitTicks(3);
		}
		run("item replace entity @a weapon.mainhand with diamond_sword");
		context.getInput().holdKey(PneumonoClient.AUTO_CLICK_KEY);
		context.waitTicks(3);
		check(CLICKER.running(), "it does not start again with a new press");
		context.getInput().releaseKey(PneumonoClient.AUTO_CLICK_KEY);
		context.waitTicks(3);
		CLICKER.hold.reset();
		CLICKER.stopHurt.reset();
	}

	private void stopsBecause(String why, boolean stops) {
		int before = said("Auto clicker stopped: " + why);
		context.waitTicks(20);
		boolean stopped = said("Auto clicker stopped: " + why) > before || !CLICKER.running() && said("Auto clicker stopped: " + why) > 0;
		check(stopped == stops && CLICKER.running() != stops, "\"" + why + "\" should " + (stops ? "" : "not ") + "stop it. It runs: " + CLICKER.running() + ", and said so: " + stopped);
	}

	private void started(int secondsAgo) {
		context.runOnClient(mc -> {
			try {
				field(AutoClicker.class, "started").setLong(CLICKER, System.nanoTime() + secondsAgo * 1_000_000_000L);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	/** Farms run while people do something else. */
	private void tabbedOut() {
		context.runOnClient(mc -> mc.options.pauseOnLostFocus = true);
		CLICKER.pause.set(0.25);
		for (boolean keep : new boolean[] {true, false}) {
			CLICKER.tabbedOut.set(keep);
			start();
			context.runOnClient(mc -> Focus.set(mc, false));
			sleep(700);
			context.waitTicks(20);
			taken();
			context.waitTicks(40);
			int hits = swings(taken());
			boolean paused = context.computeOnClient(mc -> Game.screen() instanceof PauseScreen);
			check(keep ? hits >= 7 && !paused : hits == 0 && paused, "in another window, with \"keep going\" " + keep + ", it clicked " + hits + " times in 40 ticks, and the pause menu was open: " + paused);
			context.runOnClient(mc -> Focus.set(mc, true));
			context.setScreen(() -> null);
			context.waitTicks(3);
			stop();
		}
		// Without the auto clicker, the game pauses as always.
		CLICKER.tabbedOut.reset();
		context.runOnClient(mc -> Focus.set(mc, false));
		sleep(700);
		context.waitTicks(10);
		check(context.computeOnClient(mc -> Game.screen() instanceof PauseScreen), "the game does not pause any more in another window while the auto clicker is stopped");
		context.runOnClient(mc -> {
			Focus.set(mc, true);
			mc.options.pauseOnLostFocus = false;
		});
		context.setScreen(() -> null);
		CLICKER.pause.reset();
		context.waitTicks(3);
	}

	private void singleplayer() {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			reset();
			CLICKER.enabled.set(true);
			int before = said("Many servers do not allow");
			start();
			context.waitTicks(5);
			check(said("Many servers do not allow") == before, "it warns about servers in singleplayer");
			context.takeScreenshot("auto-clicker-3-singleplayer");
			// "All off" and the tile switch it off while it runs.
			CLICKER.enabled.set(false);
			context.waitTicks(2);
			CLICKER.enabled.set(true);
			context.waitTicks(2);
			check(!CLICKER.running(), "it goes on by itself after it was switched off and on");
		}
	}

	private void menu() {
		for (int[] size : new int[][] {{854, 480}, {1920, 1080}}) {
			context.getInput().resizeWindow(size[0], size[1]);
			context.setScreen(() -> new MenuScreen(null));
			context.clickScreenButton("Game");
			MenuTest.settle(context);
			context.takeScreenshot("auto-clicker-4-tiles-" + size[0]);
			MenuTest.pressTile(context, "Auto clicker settings");
			MenuTest.settle(context);
			context.takeScreenshot("auto-clicker-4-settings-" + size[0]);
			if (size[0] == 854) context.setScreen(() -> null);
		}
		context.clickScreenButton("Key: K");
		context.waitTick();
		context.takeScreenshot("auto-clicker-4-picking");
		context.getInput().pressKey(InputConstants.KEY_RSHIFT);
		context.waitTick();
		check(Game.boundKey(PneumonoClient.AUTO_CLICK_KEY).getValue() == InputConstants.KEY_K && context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "the key of the menu can be picked");
		context.getInput().pressKey(InputConstants.KEY_J);
		MenuTest.settle(context);
		check(Game.boundKey(PneumonoClient.AUTO_CLICK_KEY).getValue() == InputConstants.KEY_J, "picking J did nothing");
		context.clickScreenButton("Key: J");
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		MenuTest.settle(context);
		check(PneumonoClient.AUTO_CLICK_KEY.isUnbound() && context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "Escape does not take the key away");
		context.takeScreenshot("auto-clicker-4-no-key");
		withoutMenuKey();
		context.clickScreenButton("Key: none");
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		check(PneumonoClient.AUTO_CLICK_KEY.isUnbound(), "the left mouse button became its key");
		context.setScreen(() -> null);
	}

	/** The menu also opens from the title screen, so its key can be gone. Then "no key" must not count as the key of the menu. */
	private void withoutMenuKey() {
		context.runOnClient(mc -> {
			PneumonoClient.MENU_KEY.setKey(InputConstants.UNKNOWN);
			PneumonoClient.AUTO_CLICK_KEY.setKey(PneumonoClient.AUTO_CLICK_KEY.getDefaultKey());
			KeyMapping.resetMapping();
		});
		context.setScreen(() -> null);
		context.setScreen(() -> new MenuScreen(null));
		context.clickScreenButton("Game");
		MenuTest.pressTile(context, "Auto clicker settings");
		MenuTest.settle(context);
		context.clickScreenButton("Key: K");
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		MenuTest.settle(context);
		check(PneumonoClient.AUTO_CLICK_KEY.isUnbound(), "Escape does not take the key away while the menu has none");
		context.runOnClient(mc -> {
			PneumonoClient.MENU_KEY.setKey(PneumonoClient.MENU_KEY.getDefaultKey());
			KeyMapping.resetMapping();
		});
	}

	private void key() {
		context.getInput().pressKey(PneumonoClient.AUTO_CLICK_KEY);
		context.waitTick();
	}

	private void start() {
		check(!CLICKER.running(), "it runs already");
		key();
		check(CLICKER.running(), "K does not start it");
	}

	private void stop() {
		key();
		context.waitTick();
		check(!CLICKER.running(), "K does not stop it");
	}

	private void run(String... commands) {
		for (String command : commands) server.runCommand(command);
		context.waitTicks(3);
	}

	private void record() {
		context.runOnClient(mc -> {
			Channel channel;
			try {
				channel = (Channel) field(Connection.class, "channel").get(mc.getConnection().getConnection());
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
			channel.pipeline().addLast("pneumono-test-record", new ChannelOutboundHandlerAdapter() {
				@Override
				public void write(ChannelHandlerContext netty, Object message, ChannelPromise promise) throws Exception {
					String name = message.getClass().getName();
					if (message instanceof Packet<?> && ALWAYS.stream().noneMatch(name::contains)) sent.add(name.substring(name.lastIndexOf('.') + 1));
					super.write(netty, message, promise);
				}
			});
		});
		context.waitTicks(5);
		sent.clear();
	}

	/** What went out since the last time. */
	private List<String> taken() {
		// Another thread sends it.
		sleep(30);
		synchronized (sent) {
			List<String> taken = List.copyOf(sent);
			sent.clear();
			return taken;
		}
	}

	private int said(String text) {
		return context.computeOnClient(mc -> {
			try {
				return (int) ((List<?>) field(ChatComponent.class, "allMessages").get(Game.chat())).stream().filter(m -> m.toString().contains(text)).count();
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private static Field field(Class<?> in, String name) throws NoSuchFieldException {
		Field field = in.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			throw new AssertionError(e);
		}
	}

	private void check(boolean ok, String problem) {
		if (!ok) problems.add(problem);
	}
}
