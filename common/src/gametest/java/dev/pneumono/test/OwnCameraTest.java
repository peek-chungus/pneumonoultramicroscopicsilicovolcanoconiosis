package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.OwnKeys;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.camera.OwnCamera;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Freelook and Freecam move what is on the screen, and nothing that a server gets to know. */
public final class OwnCameraTest implements FabricClientGameTest {
	private static final List<Packet<?>> SENT = new CopyOnWriteArrayList<>();
	private static volatile boolean recording;
	/** Features with a key of their own, next to Freelook. */
	private static final List<Module> SHARING = List.of(Modules.FREECAM, Modules.AUTO_CLICKER, Modules.ANTI_DROP, Modules.SCREENSHOTS, Modules.ZOOM);

	private ClientGameTestContext context;

	public static void sent(Packet<?> packet) {
		if (recording) SENT.add(packet);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		List<Boolean> before = Modules.ALL.stream().map(m -> m.enabled.get()).toList();
		for (Module m : Modules.ALL) m.enabled.reset();
		reset();
		try {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				Chunks.waitFor(world);
				for (String command : List.of("gamemode creative @a", "time set noon", "fill -12 99 -12 12 99 12 stone", "fill -12 100 -12 12 110 12 air", "fill -3 100 6 3 103 6 gold_block",
						"tp @a 0.5 100 0.5 0 0", "item replace entity @a hotbar.0 with dirt 5")) world.getServer().runCommand(command);
				context.waitTicks(20);
				Chunks.waitFor(world);
				offByDefault();
				menu();
				freelook();
				sharedKey();
				freecam(world);
				inBlocks(world);
				comesBack(world);
			}
			try (TestDedicatedServerContext server = context.worldBuilder().createServer(RobotTest.onFreePort()); var connection = server.connect()) {
				Chunks.waitFor(connection);
				onServer(server);
			}
		} finally {
			recording = false;
			SENT.clear();
			for (var key : List.of(PneumonoClient.FREELOOK_KEY)) context.getInput().releaseKey(key);
			ownKeys(null);
			reset();
			for (int i = 0; i < before.size(); i++) Modules.ALL.get(i).enabled.set(before.get(i));
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
	}

	private static void reset() {
		for (Module m : List.of(Modules.FREELOOK, Modules.FREECAM)) {
			m.enabled.reset();
			m.settings().forEach(Setting::reset);
		}
	}

	private record View(float yaw, float pitch, Vec3 place, CameraType type) {}

	/** What is on the screen. */
	private View view() {
		context.waitTick();
		return context.computeOnClient(mc -> {
			Camera camera = camera(mc.gameRenderer);
			return new View(camera.yRot(), camera.xRot(), camera.position(), mc.options.getCameraType());
		});
	}

	private static Camera camera(GameRenderer renderer) {
		try {
			Field field = GameRenderer.class.getDeclaredField("mainCamera");
			field.setAccessible(true);
			return (Camera) field.get(renderer);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** The player's own eyes, which the server knows about. */
	private View player() {
		return context.computeOnClient(mc -> new View(mc.player.getYRot(), mc.player.getXRot(), mc.player.getEyePosition(), null));
	}

	private void turn(double x, double y) {
		// The game ignores the first movement after a screen.
		context.getInput().moveCursor(1, 0);
		context.waitTick();
		context.getInput().moveCursor(x, y);
		context.waitTick();
	}

	private void press(InputConstants.Key key) {
		context.getInput().pressKey(key);
		context.waitTicks(2);
	}

	private void toggleFreecam() {
		context.getInput().pressKey(PneumonoClient.FREECAM_KEY);
		context.waitTicks(2);
	}

	private static boolean near(Vec3 a, Vec3 b) {
		return a.distanceTo(b) < 0.02;
	}

	private void same(View player, String when) {
		View now = player();
		check(near(player.place, now.place), when + " the player went from " + player.place + " to " + now.place);
		check(player.yaw == now.yaw && player.pitch == now.pitch, when + " the player turned from " + player.yaw + "/" + player.pitch + " to " + now.yaw + "/" + now.pitch);
	}

	private void isNormal(String when) {
		View view = view(), player = player();
		check(view.type == CameraType.FIRST_PERSON, when + " F5 is on " + view.type);
		check(near(view.place, player.place) && view.yaw == player.yaw && view.pitch == player.pitch, when + " the player is at " + player + " and the camera at " + view);
	}

	private void offByDefault() {
		check(!Modules.FREELOOK.enabled.get() && !Modules.FREECAM.enabled.get(), "Freelook or Freecam starts out switched on");
		context.getInput().holdKey(PneumonoClient.FREELOOK_KEY);
		toggleFreecam();
		float yaw = player().yaw;
		turn(100, 0);
		check(player().yaw != yaw, "with both off, the mouse does not turn the player");
		isNormal("with both off and their keys pressed,");
		context.getInput().releaseKey(PneumonoClient.FREELOOK_KEY);
	}

	private void menu() {
		context.setScreen(() -> new MenuScreen(null));
		context.waitTick();
		context.clickScreenButton("Game");
		context.takeScreenshot("camera-0-menu");
		Modules.FREELOOK.enabled.set(true);
		Modules.FREECAM.enabled.set(true);
		for (String name : List.of("Freelook", "Freecam")) {
			context.setScreen(() -> new MenuScreen(null));
			context.waitTicks(10);
			context.getInput().typeChars(name);
			context.waitTicks(10);
			context.takeScreenshot("camera-0-menu-" + name);
			context.clickScreenButton(name + " settings");
			context.waitTicks(10);
			context.takeScreenshot("camera-0-settings-" + name);
			context.setScreen(() -> null);
		}
		reset();
		context.waitTicks(3);
	}

	/** The key of a feature that is off is in nobody's way, but it stays in the settings. */
	private void sharedKey() {
		InputConstants.Key alt = PneumonoClient.FREELOOK_KEY.getDefaultKey();
		ownKeys(alt);
		for (Module m : SHARING) m.enabled.set(false);
		Modules.FREELOOK.enabled.set(true);
		looks(true, "while features that are off have the same key");
		for (Module m : SHARING) check(Game.boundKey(OwnKeys.of(m)).equals(alt), "the key of " + m.name + " is gone, because it is off");
		Modules.ANTI_DROP.enabled.set(true);
		looks(false, "while anti-drop is on and the player gave it the key");
		Modules.ANTI_DROP.enabled.set(false);
		looks(true, "after switching anti-drop off again");
		Modules.FREELOOK.enabled.set(false);
		looks(false, "while it is off");
		ownKeys(null);
		reset();
	}

	private void looks(boolean expected, String when) {
		context.getInput().holdKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(3);
		check((view().type == CameraType.THIRD_PERSON_BACK) == expected, "Freelook " + (expected ? "does not work " : "works ") + when);
		check(context.computeOnClient(mc -> Game.screen() == null) && !OwnCamera.flying() && !Modules.AUTO_CLICKER.running(), "another feature used its key " + when);
		context.getInput().releaseKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(3);
		isNormal("after Freelook " + when);
	}

	/** Puts these features on this key, or each on the one it starts out on. */
	private void ownKeys(InputConstants.Key key) {
		context.runOnClient(mc -> {
			for (Module m : SHARING) OwnKeys.of(m).setKey(key == null ? OwnKeys.of(m).getDefaultKey() : key);
			KeyMapping.resetMapping();
		});
	}

	private void freelook() {
		Modules.FREELOOK.enabled.set(true);
		context.runOnClient(mc -> {
			mc.player.setYRot(0);
			mc.player.setXRot(0);
		});
		View player = player();
		context.getInput().holdKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(2);
		turn(900, 150);
		View view = view();
		check(Math.abs(view.yaw - player.yaw) > 60 && view.pitch > 5, "Freelook turned the camera from " + player + " to " + view);
		check(view.place.distanceTo(player.place) > 2, "with Freelook the camera is at " + view.place + ", in the head of the player");
		same(player, "while looking around,");
		press(InputConstants.getKey("key.keyboard.f5"));
		check(view().type == CameraType.THIRD_PERSON_BACK, "F5 took the camera away from Freelook");
		context.takeScreenshot("camera-1-freelook");
		context.getInput().releaseKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(2);
		isNormal("after Freelook");
		same(player, "after Freelook");

		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		View front = view();
		context.getInput().holdKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(2);
		check(near(front.place, view().place), "Freelook jumps from " + front + " to " + view());
		context.getInput().releaseKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(2);
		check(view().type == CameraType.THIRD_PERSON_FRONT, "Freelook did not go back to the view from the front");
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

		Modules.FREELOOK.toggle.set(true);
		context.getInput().pressKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(5);
		check(view().type == CameraType.THIRD_PERSON_BACK, "one press does not keep Freelook on");
		context.getInput().pressKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(2);
		isNormal("after a second press");
		context.getInput().pressKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(2);
		Modules.FREELOOK.enabled.set(false);
		context.waitTicks(2);
		isNormal("after switching Freelook off while it was in use");
		reset();
	}

	private void freecam(TestSingleplayerContext world) {
		Modules.FREECAM.enabled.set(true);
		context.runOnClient(mc -> {
			mc.player.setYRot(0);
			mc.player.setXRot(60);
		});
		context.waitTicks(3);
		View player = player();
		toggleFreecam();
		check(near(view().place, player.place), "Freecam starts at " + view().place + " and not at " + player.place);
		context.getInput().holdKeyFor(o -> o.keyDown, 12);
		context.getInput().holdKeyFor(o -> o.keyJump, 6);
		context.waitTicks(10);
		turn(-150, -100);
		View view = view();
		check(view.place.z < player.place.z - 4 && view.place.y > player.place.y + 1.5, "Freecam flew from " + player.place + " to " + view.place);
		context.takeScreenshot("camera-2-freecam");
		same(player, "while the camera flew,");

		// In creative mode, one click would break the floor or the wall.
		context.getInput().pressMouse(0);
		context.getInput().pressMouse(1);
		context.getInput().pressKey(o -> o.keyDrop);
		press(InputConstants.getKey("key.keyboard.f5"));
		context.getInput().holdMouseFor(0, 5);
		context.waitTicks(5);
		check(world.getServer().computeOnServer(s -> s.overworld().getBlockState(net.minecraft.core.BlockPos.containing(0, 99, 1)).isSolidRender()), "a click in Freecam broke the floor");
		check(context.computeOnClient(mc -> mc.player.getInventory().getItem(0).getCount()) == 5, "a click or Q in Freecam used the dirt");
		check(view().type == CameraType.THIRD_PERSON_BACK, "F5 took the camera away from Freecam");
		int slot = context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
		context.getInput().scroll(3);
		context.waitTicks(2);
		check(slot == context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()), "the wheel changed the slot in Freecam");
		String status = context.computeOnClient(Overlay::status);
		check(status.equals("Speed: 18 blocks per second"), "after three turns of the wheel the screen says " + status);

		context.getInput().holdKey(o -> o.keyUp);
		context.waitTicks(5);
		context.getInput().releaseKey(o -> o.keyUp);
		toggleFreecam();
		context.waitTicks(3);
		isNormal("after Freecam");
		same(player, "after Freecam");

		context.runOnClient(mc -> mc.options.toggleCrouch().set(true));
		context.getInput().pressKey(o -> o.keyShift);
		context.waitTicks(10);
		check(context.computeOnClient(mc -> mc.player.isShiftKeyDown()), "the player does not sneak, so this tests nothing");
		toggleFreecam();
		context.waitTicks(10);
		check(context.computeOnClient(mc -> mc.player.isShiftKeyDown()), "the player stood up when Freecam started");
		check(near(view().place, player().place), "Freecam sinks because sneaking is switched on: " + view().place);
		toggleFreecam();
		context.waitTicks(5);
		check(context.computeOnClient(mc -> mc.player.isShiftKeyDown()), "the player stood up when Freecam ended");
		context.getInput().pressKey(o -> o.keyShift);
		context.runOnClient(mc -> mc.options.toggleCrouch().set(false));
		context.waitTicks(10);
	}

	private void inBlocks(TestSingleplayerContext world) {
		// Glowstone under so much stone that the game's own search for what can be seen doesn't get there.
		for (String command : List.of("fill -16 80 -16 31 99 7 stone", "fill -16 80 8 31 99 31 stone", "fill -16 75 -16 31 75 31 glowstone")) world.getServer().runCommand(command);
		context.runOnClient(mc -> mc.player.setXRot(90));
		context.waitTicks(10);
		Chunks.waitFor(world);
		toggleFreecam();
		context.getInput().holdKey(o -> o.keyShift);
		for (int i = 0; i < 40 && view().place.y > 99.9; i++) context.waitTick();
		context.getInput().releaseKey(o -> o.keyShift);
		context.waitTicks(10);
		double height = view().place.y;
		check(height > 95 && height < 99.95, "Freecam should be in the floor of the player's own world and is at " + height);
		context.waitTicks(20);
		int glowstone = glowstone(Pictures.take(context, "camera-3-in-the-floor"));
		check(glowstone > 50, "from inside of the floor only " + glowstone + "% of the picture show the glowstone under it");
		toggleFreecam();
		context.runOnClient(mc -> mc.player.setXRot(60));
		Modules.FREECAM.blocks.set(false);
		toggleFreecam();
		context.getInput().holdKeyFor(o -> o.keyShift, 20);
		context.waitTicks(10);
		check(Math.abs(view().place.y - 100.15) < 0.02, "Freecam should stop on the floor and is at " + view().place);
		context.getInput().holdKeyFor(o -> o.keyUp, 40);
		context.waitTicks(10);
		check(Math.abs(view().place.z - 5.85) < 0.02, "Freecam should stop at the wall and is at " + view().place);
		context.takeScreenshot("camera-3-at-the-wall");
		toggleFreecam();
		Modules.FREECAM.blocks.reset();
	}

	private static int glowstone(BufferedImage picture) {
		int count = 0;
		for (int y = 0; y < picture.getHeight(); y++) {
			for (int x = 0; x < picture.getWidth(); x++) {
				int color = picture.getRGB(x, y);
				if ((color >> 16 & 255) > 60 && (color >> 16 & 255) > 1.3 * (color & 255)) count++;
			}
		}
		return 100 * count / (picture.getWidth() * picture.getHeight());
	}

	private void comesBack(TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode survival @a");
		context.waitTicks(5);
		toggleFreecam();
		check(view().type == CameraType.THIRD_PERSON_BACK, "Freecam did not start");
		world.getServer().runCommand("damage @a[limit=1] 1");
		context.waitTicks(5);
		check(view().type == CameraType.FIRST_PERSON, "Freecam goes on while the player gets hurt");
		context.waitTicks(20);
		Modules.FREECAM.hurt.set(false);
		toggleFreecam();
		world.getServer().runCommand("damage @a[limit=1] 1");
		context.waitTicks(5);
		check(view().type == CameraType.THIRD_PERSON_BACK, "Freecam ended although that is switched off");
		world.getServer().runCommand("kill @a");
		context.waitTicks(5);
		check(context.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.FIRST_PERSON, "Freecam goes on after death");
		context.runOnClient(mc -> mc.player.respawn());
		context.waitTicks(20);
		context.setScreen(() -> null);
		context.waitTicks(5);
		Modules.FREECAM.hurt.reset();
		// Left on while the world closes.
		toggleFreecam();
	}

	private void onServer(TestDedicatedServerContext server) {
		context.waitTicks(40);
		check(context.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.FIRST_PERSON, "Freecam goes on in the next world");
		Modules.FREELOOK.enabled.set(true);
		View player = player();
		SENT.clear();
		recording = true;
		context.getInput().holdKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(2);
		for (int i = 0; i < 10; i++) turn(60, 10);
		context.getInput().releaseKey(PneumonoClient.FREELOOK_KEY);
		context.waitTicks(3);
		toggleFreecam();
		context.getInput().holdKey(o -> o.keyUp);
		context.getInput().holdKey(o -> o.keySprint);
		context.getInput().holdKey(o -> o.keyJump);
		for (int i = 0; i < 10; i++) turn(-60, 10);
		context.getInput().releaseKey(o -> o.keyJump);
		context.getInput().holdKeyFor(o -> o.keyShift, 5);
		context.getInput().pressMouse(0);
		context.getInput().pressMouse(1);
		context.getInput().pressKey(o -> o.keyDrop);
		context.getInput().pressKey(o -> o.keySwapOffhand);
		context.waitTicks(10);
		check(view().place.distanceTo(player.place) > 3, "Freecam did not fly on a server");
		context.takeScreenshot("camera-4-server");
		context.getInput().releaseKey(o -> o.keyUp);
		context.getInput().releaseKey(o -> o.keySprint);
		context.waitTicks(3);
		toggleFreecam();
		context.waitTicks(5);
		recording = false;
		same(player, "on a server");
		int ticks = 0;
		for (Packet<?> packet : SENT) {
			switch (packet) {
				case ServerboundClientTickEndPacket end -> ticks++;
				// The game repeats the place once a second.
				case ServerboundMovePlayerPacket move -> check(!move.hasRotation() && near(new Vec3(move.getX(0), move.getY(0), move.getZ(0)), move.hasPosition() ? player.place.subtract(0, context.computeOnClient(mc -> mc.player.getEyeHeight()), 0) : Vec3.ZERO),
						"the server heard that the player moved: " + move.getX(0) + " " + move.getY(0) + " " + move.getZ(0) + " " + move.getYRot(0));
				case ServerboundPlayerInputPacket keys -> check(keys.input().equals(Input.EMPTY), "the server heard of keys: " + keys.input());
				default -> {
					String name = packet.getClass().getSimpleName();
					check(name.contains("KeepAlive") || name.contains("Pong") || name.contains("ChunkBatch"), "the server got " + name);
				}
			}
		}
		check(ticks > 50, "only " + ticks + " ticks were recorded");
		check(told("do not allow Freelook") == 1 && told("do not allow Freecam") == 1, "the player was not told once that servers may not allow both");
		toggleFreecam();
		toggleFreecam();
		check(told("do not allow Freecam") == 1, "the player was told again");
	}

	private int told(String text) {
		return context.computeOnClient(mc -> (int) chat().stream().filter(line -> line.toString().contains(text)).count());
	}

	private static List<?> chat() {
		try {
			Field field = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages");
			field.setAccessible(true);
			return (List<?>) field.get(Game.chat());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
