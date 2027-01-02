package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.cosmetics.Wings;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.hud.CustomTextHud;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.media.Media;
import dev.pneumono.client.media.MediaSource;
import dev.pneumono.client.media.Song;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.ChatScreen;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;

/** The player's own text, the media player with a stand-in for Windows, wings and the pet. */
public final class SlopTest implements FabricClientGameTest {
	private static final class Player implements MediaSource {
		private final List<Press> pressed = Collections.synchronizedList(new ArrayList<>());
		private volatile Song song = new Song("A song with a name that is much too long for the box", "Someone", true, 60_000, 200_000, System.currentTimeMillis());
		private volatile boolean closed;

		@Override
		public Song read() {
			return song;
		}

		@Override
		public void press(Press button) {
			pressed.add(button);
			if (button == Press.PLAY_OR_PAUSE) song = new Song(song.title(), song.artist(), !song.playing(), 60_000, 200_000, System.currentTimeMillis());
			if (button == Press.NEXT) song = new Song("The next one", "Someone else", true, 1_000, 200_000, System.currentTimeMillis());
		}

		@Override
		public void close() {
			closed = true;
		}
	}

	private static final CustomTextHud TEXT = (CustomTextHud) Modules.HUD.stream().filter(m -> m instanceof CustomTextHud).findFirst().orElseThrow();
	private static final List<Module> OURS = List.of(TEXT, Modules.MEDIA_PLAYER, Modules.WINGS, Modules.PET, Modules.EMOTE_WHEEL);

	private ClientGameTestContext context;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		reset();
		Callable<MediaSource> before = Media.source;
		context.getInput().resizeWindow(1920, 1080);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			for (String command : List.of("time set 2000", "gamerule spawn_mobs false", "gamerule send_command_feedback false", "kill @e[type=!player]", "gamemode creative @a")) world.getServer().runCommand(command);
			context.runOnClient(mc -> {
				mc.player.setYRot(200);
				mc.player.setXRot(8);
			});
			context.waitTicks(30);
			text();
			media();
			context.runOnClient(mc -> Media.source = before);
			wearing();
			emotes();
		} finally {
			context.runOnClient(mc -> {
				Media.source = before;
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			reset();
			context.getInput().resizeWindow(854, 480);
		}
	}

	private static void reset() {
		for (Module m : OURS) {
			m.enabled.reset();
			m.settings().forEach(Setting::reset);
		}
	}

	private void text() {
		TEXT.enabled.set(true);
		TEXT.text.set("gg go next");
		context.waitTicks(5);
		check(TEXT.lines().equals(List.of("gg go next")) && box(TEXT).shown(), "the text says " + TEXT.lines());
		TEXT.color.set(CustomTextHud.Color.ORANGE);
		TEXT.scale.set(2.0);
		context.waitTicks(3);
		context.takeScreenshot("slop-text");
		TEXT.text.set("  ");
		context.waitTicks(5);
		check(TEXT.width() == 0, "an empty text still has a box");
		TEXT.text.set("gg go next");
	}

	private void media() {
		Player player = new Player();
		context.runOnClient(mc -> Media.source = () -> player);
		Modules.MEDIA_PLAYER.enabled.set(true);
		context.waitFor(mc -> Media.song() != null);
		context.waitTicks(3);
		context.takeScreenshot("slop-media");
		// Outside of the chat there is no mouse, and a click is an attack.
		context.getInput().pressKey(InputConstants.KEY_T);
		context.waitFor(mc -> Game.screen() instanceof ChatScreen);
		click(20, 31);
		context.waitFor(mc -> !Media.song().playing());
		context.waitTicks(2);
		context.takeScreenshot("slop-media-paused");
		click(42, 31);
		context.waitFor(mc -> Media.song().title().equals("The next one"));
		click(12, 31);
		context.waitTicks(10);
		click(60, 10);
		context.waitTicks(10);
		check(player.pressed.equals(List.of(MediaSource.Press.PLAY_OR_PAUSE, MediaSource.Press.NEXT, MediaSource.Press.PREVIOUS)), "the clicks did " + player.pressed);
		check(context.computeOnClient(mc -> Game.screen() instanceof ChatScreen), "a click on the media player closed the chat");
		context.setScreen(() -> null);
		player.song = null;
		context.waitFor(mc -> Media.song() == null);
		context.waitTicks(2);
		check(Modules.MEDIA_PLAYER.width() > 0, "nothing says that nothing plays");
		Modules.MEDIA_PLAYER.hide.set(true);
		context.waitTicks(2);
		check(Modules.MEDIA_PLAYER.width() == 0, "the box does not hide while nothing plays");
		Modules.MEDIA_PLAYER.enabled.set(false);
		context.waitFor(mc -> player.closed);
	}

	/** At this place in the box, in its own units. */
	private void click(int x, int y) {
		HudLayout.Box box = box(Modules.MEDIA_PLAYER);
		double unit = context.computeOnClient(mc -> (double) Game.uiScale() * mc.getWindow().getGuiScale());
		context.getInput().setCursorPos((box.x() + x * box.scale()) * unit, (box.y() + y * box.scale()) * unit);
		context.waitTicks(1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(1);
	}

	private void wearing() {
		TEXT.enabled.set(false);
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(10);
		BufferedImage without = shot("slop-nothing-worn");
		Modules.WINGS.enabled.set(true);
		for (Wings.Design design : Wings.Design.values()) {
			Modules.WINGS.design.set(design);
			context.waitTicks(12);
			straight();
			int changed = different(without, shot("slop-wings-" + design.name().toLowerCase()));
			check(changed > 8000, "the " + design + " wings change only " + changed + " dots");
		}
		context.runOnClient(mc -> mc.player.setYRot(mc.player.getYRot() + 50));
		context.waitTicks(12);
		context.takeScreenshot("slop-wings-turned");
		Modules.WINGS.enabled.set(false);
		Modules.PET.enabled.set(true);
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(12);
		BufferedImage pet = shot("slop-pet");
		Modules.PET.enabled.set(false);
		context.waitTicks(3);
		int changed = different(pet, shot("slop-no-pet"));
		check(changed > 1000, "the pet changes only " + changed + " dots");
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
	}

	/** The body follows the head slowly, and not all of the way. */
	private void straight() {
		context.runOnClient(mc -> mc.player.yBodyRot = mc.player.yBodyRotO = mc.player.getYRot());
	}

	private void emotes() {
		context.setScreen(() -> new MenuScreen(null));
		context.waitTicks(2);
		context.clickScreenButton("Slop");
		context.waitTicks(10);
		context.clickScreenButton(Modules.EMOTE_WHEEL.name);
		context.waitTicks(10);
		check(!Modules.EMOTE_WHEEL.on(), "the emote wheel can be switched on, but there is none");
		context.takeScreenshot("slop-menu");
		context.setScreen(() -> null);
	}

	private static HudLayout.Box box(HudItem item) {
		return HudRenderer.OWN.box(item);
	}

	private BufferedImage shot(String name) {
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Around the middle, where the player is. */
	private static int different(BufferedImage a, BufferedImage b) {
		int count = 0;
		for (int y = a.getHeight() / 5; y < a.getHeight() * 4 / 5; y++) {
			for (int x = a.getWidth() / 4; x < a.getWidth() * 3 / 4; x++) {
				int p = a.getRGB(x, y), q = b.getRGB(x, y);
				if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 40) count++;
			}
		}
		return count;
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
