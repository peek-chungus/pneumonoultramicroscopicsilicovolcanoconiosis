package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Frames;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.hud.CoordinatesHud;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.hud.TextHud;
import dev.pneumono.client.hud.TextHuds;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.util.Util;

import javax.imageio.ImageIO;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Compares what the client tells the player with what the game really has. */
public final class TruthTest implements FabricClientGameTest {
	private final List<String> problems = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		for (Module m : Modules.ALL) m.enabled.set(false);
		try {
			promises(context);
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				for (String command : List.of("time set noon", "gamemode creative @a", "fill -5 99 -5 5 106 5 stone", "fill -2 100 -2 2 104 2 air", "tp @a 0.5 100 0.5 0 60")) {
					world.getServer().runCommand(command);
				}
				context.waitTicks(40);
				Chunks.waitFor(world);
				mouseButtons(context);
				spectating(context, world);
				interrupted(context);
			}
			hud("ping").enabled.set(true);
			try (TestDedicatedServerContext server = context.worldBuilder().createServer(RobotTest.onFreePort()); var connection = server.connect()) {
				newPing(context);
				Chunks.waitFor(connection);
				firstPing(context, server);
				measuredPing(context, server);
			}
		} finally {
			bind(context, "key.mouse.left", "key.mouse.right");
			context.runOnClient(mc -> Focus.set(mc, true));
			for (Module m : Modules.ALL) {
				m.enabled.reset();
				m.settings().forEach(Setting::reset);
			}
		}
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}

	/** The menu promises nothing that this version, or the graphics mod next to the client, already does or can't do. */
	private void promises(ClientGameTestContext context) {
		boolean old = PneumonoClient.MINECRAFT.contains("1.21.11");
		String smooth = context.computeOnClient(mc -> describe(Modules.SMOOTH_MOTION));
		check(smooth.contains("FPS limit") == old, "the client spaces the frames under an FPS limit on 1.21.11 only, but the menu says: " + smooth);
		boolean shorter = old && !FabricLoader.getInstance().isModLoaded("vulkanmod");
		String delay = context.computeOnClient(mc -> describe(Modules.LOW_LATENCY));
		check(delay.contains("frames waiting") == shorter, (shorter ? "fewer" : "as many") + " finished frames wait with this on, but the menu says: " + delay);
	}

	/** What the menu says about a feature right now. */
	static String describe(Module module) {
		try {
			var method = MenuScreen.class.getDeclaredMethod("describe", Module.class);
			method.setAccessible(true);
			return (String) method.invoke(null, module);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Someone who plays with the left hand may attack with the right mouse button. */
	private void mouseButtons(ClientGameTestContext context) {
		hud("keystrokes").enabled.set(true);
		context.waitTicks(25);
		BufferedImage normal = mouseBoxes(context, "truth-buttons");
		BufferedImage still = mouseBoxes(context, "truth-buttons-still");
		bind(context, "key.mouse.right", "key.mouse.left");
		context.waitTicks(3);
		BufferedImage swapped = mouseBoxes(context, "truth-buttons-swapped");
		bind(context, "key.keyboard.g", "key.mouse.left");
		context.waitTicks(3);
		BufferedImage keyboard = mouseBoxes(context, "truth-buttons-keyboard");
		bind(context, "key.mouse.left", "key.mouse.right");
		hud("keystrokes").enabled.set(false);
		check(same(normal, still), "the mouse boxes change by themselves, so this proves nothing");
		check(!same(normal, swapped), "the mouse boxes still say LMB and RMB after swapping the buttons");
		check(!same(normal, keyboard) && !same(swapped, keyboard), "the first mouse box does not say that attack is on G");
	}

	private static BufferedImage mouseBoxes(ClientGameTestContext context, String name) {
		BufferedImage image = screenshot(context, name);
		Rectangle at = context.computeOnClient(mc -> {
			double pixel = Game.uiScale() * mc.getWindow().getGuiScale();
			HudLayout.Box box = HudRenderer.OWN.box(hud("keystrokes"));
			return new Rectangle((int) (box.x() * pixel), (int) ((box.y() + 42) * pixel), (int) (62 * pixel), (int) (20 * pixel));
		});
		return image.getSubimage(at.x, at.y, at.width, at.height);
	}

	/** Whether both show the same text. The wall behind it is dark, but not always equally dark. */
	private static boolean same(BufferedImage a, BufferedImage b) {
		for (int x = 0; x < a.getWidth(); x++) {
			for (int y = 0; y < a.getHeight(); y++) if ((a.getRGB(x, y) & 0xFF) > 128 != (b.getRGB(x, y) & 0xFF) > 128) return false;
		}
		return true;
	}

	private static void bind(ClientGameTestContext context, String attack, String use) {
		context.runOnClient(mc -> {
			mc.options.keyAttack.setKey(InputConstants.getKey(attack));
			mc.options.keyUse.setKey(InputConstants.getKey(use));
			KeyMapping.resetMapping();
		});
	}

	private static ServerPlayer player(MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	/** While spectating a mob or player you are where it is. The body you left behind does not matter. */
	private void spectating(ClientGameTestContext context, TestSingleplayerContext world) {
		hud("coordinates").enabled.set(true);
		for (String command : List.of("gamemode spectator @a", "summon pig 1.5 100 1.5 {NoAI:1b,NoGravity:1b,Rotation:[0f,0f]}", "spectate @e[type=pig,limit=1] @p")) world.getServer().runCommand(command);
		context.waitTicks(20);
		world.getServer().runCommand("tp @e[type=pig] 20.5 110 -30.5 90 0");
		context.waitTicks(40);
		String real = context.computeOnClient(mc -> mc.getCameraEntity().blockPosition().toShortString());
		List<String> said = lines(context, "coordinates");
		check(real.equals("20, 110, -31") && said.equals(List.of("XYZ: 20 110 -31", "Facing west")), "looking west from " + real + ", but the HUD says " + said);
		Setting.Bool facing = ((CoordinatesHud) hud("coordinates")).facing;
		facing.set(false);
		said = lines(context, "coordinates");
		check(said.equals(List.of("XYZ: 20 110 -31")), "without the direction, the HUD says " + said);
		facing.reset();
		for (String command : List.of("gamemode creative @a", "kill @e[type=pig]", "tp @a 0.5 100 0.5 0 60")) world.getServer().runCommand(command);
		context.waitTicks(20);
		hud("coordinates").enabled.set(false);
	}

	/** A loading screen is not the game stuttering, and neither is what happens while the player looks at another window. */
	private void interrupted(ClientGameTestContext context) {
		int limit = context.computeOnClient(mc -> mc.options.framerateLimit().get());
		// With more frames, one slow one would not be all of the slowest 1%.
		context.runOnClient(mc -> mc.options.framerateLimit().set(30));
		hud("fps").enabled.set(true);
		context.setScreen(() -> new LevelLoadingScreen(new LevelLoadTracker(0), LevelLoadingScreen.Reason.OTHER));
		freeze(context);
		context.setScreen(() -> null);
		context.waitTicks(40);
		check(Frames.LOW.get() > 1.05, "after a loading screen the HUD says " + lines(context, "fps"));
		context.runOnClient(mc -> Focus.set(mc, false));
		freeze(context);
		context.runOnClient(mc -> Focus.set(mc, true));
		// The game pauses itself when it is left alone.
		context.setScreen(() -> null);
		context.waitTicks(40);
		check(Frames.LOW.get() > 1.05, "after a while in another window the HUD says " + lines(context, "fps"));
		hud("fps").enabled.set(false);
		context.runOnClient(mc -> mc.options.framerateLimit().set(limit));
	}

	/** One frame of a second, which makes the slowest frame 1 FPS if it counts. */
	private static void freeze(ClientGameTestContext context) {
		context.waitTicks(3);
		context.runOnClient(mc -> {
			try {
				Thread.sleep(1000);
			} catch (InterruptedException e) {
				throw new AssertionError(e);
			}
		});
		context.waitTicks(3);
	}

	/** The server measures the delay after 15 seconds at the earliest. Until then it says 0. */
	private void newPing(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Channel channel = (Channel) field(Connection.class, mc.getConnection().getConnection(), "channel");
			channel.pipeline().addFirst("pneumono-test-delay", new ChannelInboundHandlerAdapter() {
				@Override
				public void channelRead(ChannelHandlerContext netty, Object message) {
					netty.executor().schedule(() -> netty.fireChannelRead(message), 150, TimeUnit.MILLISECONDS);
				}
			});
		});
		context.waitTicks(5);
		String said = lines(context, "ping").toString();
		check(said.equals("[? ms]"), "the delay is 150 ms and the server has not measured it yet, but the HUD says " + said);
	}

	/** Its first number is a quarter of the real delay, because the server starts at 0 and moves a quarter of the way each time. */
	private void firstPing(ClientGameTestContext context, TestDedicatedServerContext server) {
		// As if 15 seconds were over.
		server.runOnServer(s -> set(ServerCommonPacketListenerImpl.class, player(s).connection, "keepAliveTime", Util.getMillis() - 16_000));
		context.waitTicks(40);
		int told = server.computeOnServer(s -> player(s).connection.latency());
		String said = ping(context, server, told);
		int shown = Integer.parseInt(said.replaceAll("\\D", ""));
		check(told >= 37 && told < 100, "the delay is a bit more than 150 ms, so the server should say about 40 at first, not " + told);
		check(Math.abs(shown - 4 * told) <= 4, "the server has measured " + 4 * told + " ms, but the HUD says " + said);
	}

	private void measuredPing(ClientGameTestContext context, TestDedicatedServerContext server) {
		for (int ping : new int[] {120, -1}) {
			TextHuds.PING.connect();
			String said = ping(context, server, ping);
			check(said.equals(ping > 0 ? "[120 ms]" : "[? ms]"), "the server says " + ping + ", but the HUD says " + said);
		}
		// On a server in the same house the delay really is 0.
		TextHuds.PING.join(System.nanoTime() - 61_000_000_000L);
		String said = ping(context, server, 0);
		check(said.equals("[0 ms]"), "after a minute the server still says 0, but the HUD says " + said);
	}

	/** What the server does twice a minute, with a number of our own. Returns what the HUD makes of it. */
	private static String ping(ClientGameTestContext context, TestDedicatedServerContext server, int ping) {
		server.runOnServer(s -> {
			set(ServerCommonPacketListenerImpl.class, player(s).connection, "latency", ping);
			s.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY), s.getPlayerList().getPlayers()));
		});
		context.waitTicks(15);
		return lines(context, "ping").toString();
	}

	private static HudItem hud(String id) {
		return Modules.HUD.stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow();
	}

	/** What a box of text says, after giving it time to change. */
	@SuppressWarnings("unchecked")
	static List<String> lines(ClientGameTestContext context, String id) {
		context.waitTicks(4);
		return context.computeOnClient(mc -> List.copyOf((List<String>) field(TextHud.class, hud(id), "lines")));
	}

	private static BufferedImage screenshot(ClientGameTestContext context, String name) {
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Object field(Class<?> owner, Object object, String name) {
		try {
			var field = owner.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(object);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void set(Class<?> owner, Object object, String name, Object value) {
		try {
			var field = owner.getDeclaredField(name);
			field.setAccessible(true);
			field.set(object, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void check(boolean ok, String problem) {
		if (!ok) problems.add(problem);
	}
}
