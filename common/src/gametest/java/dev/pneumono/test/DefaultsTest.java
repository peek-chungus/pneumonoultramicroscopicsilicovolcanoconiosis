package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.Presets;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Setup;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.Arrays;
import java.util.List;

/** What a new player sees: every setting at its default, on a 1440p monitor and in the launcher's small window. */
public final class DefaultsTest implements FabricClientGameTest {
	private static final int[][] SIZES = {{2560, 1440}, {1920, 1080}, {854, 480}};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		presetsNameRealThings();
		List<Boolean> before = Modules.ALL.stream().map(Module::on).toList();
		for (Module m : Modules.ALL) {
			m.enabled.reset();
			for (Setting<?> s : m.settings()) if (!(m instanceof HudItem)) s.reset();
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			Chunks.waitFor(world);
			for (String command : List.of("scoreboard objectives add kills dummy \"Skyblock\"", "scoreboard objectives setdisplay sidebar kills",
					"scoreboard players set Coins kills 10", "scoreboard players set Level kills 9", "scoreboard players set Players kills 8",
					"scoreboard players set Kills kills 7", "scoreboard players set Deaths kills 6", "scoreboard players set Time kills 5",
					"effect give @a speed 600 1", "effect give @a strength 600", "item replace entity @a armor.head with diamond_helmet",
					"item replace entity @a armor.chest with diamond_chestplate", "item replace entity @a armor.legs with diamond_leggings",
					"item replace entity @a armor.feet with diamond_boots", "item replace entity @a weapon.mainhand with diamond_sword",
					"say hello", "say this is what chat looks like", "say gg")) world.getServer().runCommand(command);
			// Long enough for the advancement pop-up to leave.
			context.waitTicks(140);
			for (int[] size : SIZES) {
				String at = "-" + size[0] + "x" + size[1];
				context.getInput().resizeWindow(size[0], size[1]);
				context.runOnClient(mc -> mc.options.guiScale().set(3));
				context.waitTicks(10);
				context.takeScreenshot("defaults-1-hud" + at);
				Setup mine = Presets.now();
				Modules.HUD.forEach(m -> m.enabled.set(true));
				context.waitTicks(10);
				context.takeScreenshot("defaults-2-every-box" + at);
				check(shownApart(context), "HUD boxes overlap on screen at" + at);
				check(context.computeOnClient(mc -> edges(item("tps"))[1] - edges(item("fps"))[3]) <= 3, "there is an empty row for the ping, which only servers have, at" + at);
				for (String id : List.of("clock", "cps", "keystrokes")) {
					int[] box = context.computeOnClient(mc -> edges(item(id)));
					double unit = context.computeOnClient(mc -> (double) Game.uiScale()), width = context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth() / unit), height = context.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight() / unit);
					check(box[0] > width / 2 && box[3] < height * 0.67, id + " is not in the upper right, but at " + Arrays.toString(box) + at);
					check(box[1] * unit >= 25 || (width - box[2]) * unit >= 50, id + " is over the two potions, at " + Arrays.toString(box) + at);
				}
				check(context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth() / (double) Game.uiScale() - edges(item("keystrokes"))[2]) <= 5 || size[0] < 1000, "the keys are not right below the potions" + at);
				for (String id : List.of("coordinates", "keystrokes", "items")) item(id).enabled.set(false);
				subtitles(context, at);
				Modules.HUD.forEach(m -> m.enabled.set(true));
				context.setScreen(() -> new HudEditorScreen(null));
				context.takeScreenshot("defaults-3-editor" + at);
				dragFps(context, size);
				check(shownApart(context), "HUD boxes overlap in the editor at" + at);
				for (Presets.Preset preset : Presets.all()) {
					context.runOnClient(mc -> {
						Modules.HUD.forEach(m -> m.position.reset());
						preset.setup().apply(Modules.ALL);
					});
					context.waitTicks(3);
					check(shownApart(context), preset.name() + " boxes overlap at" + at);
					check(context.computeOnClient(mc -> Presets.inUse(preset.setup())), preset.name() + " is not in use after it was used");
				}
				context.runOnClient(mc -> mine.apply(Modules.ALL));
				context.setScreen(() -> new MenuScreen(null));
				context.takeScreenshot("defaults-4-menu" + at);
				context.setScreen(() -> MenuScreen.presets(null));
				context.takeScreenshot("defaults-5-presets" + at);
				context.setScreen(() -> null);
			}
		}
		context.getInput().resizeWindow(854, 480);
		context.runOnClient(mc -> mc.options.guiScale().set(0));
		for (int i = 0; i < before.size(); i++) Modules.ALL.get(i).enabled.set(before.get(i));
	}

	/** A feature or setting that got another name would silently drop out of the presets. */
	private static void presetsNameRealThings() {
		for (Presets.Preset preset : Presets.all()) {
			if (!preset.own()) preset.setup().features().forEach((id, values) -> {
				Module feature = Modules.ALL.stream().filter(m -> m.id.equals(id)).findFirst().orElse(null);
				check(feature != null, preset.name() + " is about " + id + ", which does not exist");
				for (String name : values.keySet()) check(name.equals("enabled") || feature.settings().stream().anyMatch(s -> s.id.equals(name)), preset.name() + " sets " + name + " of " + id + ", which does not exist");
			});
		}
	}

	/** Whether no box covers another one where the game drew them last. */
	static boolean shownApart(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			List<HudLayout.Box> boxes = Modules.HUD.stream().map(HudRenderer.OWN::box).filter(HudLayout.Box::shown).toList();
			return boxes.stream().allMatch(a -> boxes.stream().allMatch(b -> a == b || a.x() >= b.x() + b.width() || b.x() >= a.x() + a.width()
					|| a.y() >= b.y() + b.height() || b.y() >= a.y() + a.height()));
		});
	}

	/** The game writes its subtitles where the armor starts out. */
	private static void subtitles(ClientGameTestContext context, String at) {
		context.runOnClient(mc -> mc.options.showSubtitles().set(true));
		context.waitTicks(3);
		context.takeScreenshot("defaults-2-subtitles" + at);
		boolean apart = shownApart(context);
		List<String> covering = context.computeOnClient(mc -> {
			float unit = Game.uiScale();
			int left = mc.getWindow().getGuiScaledWidth() - 120, bottom = mc.getWindow().getGuiScaledHeight() - 30;
			return Modules.HUD.stream().filter(m -> HudRenderer.OWN.box(m).shown()).filter(m -> {
				int[] box = edges(m);
				return box[2] * unit > left && box[3] * unit > bottom - 50 && box[1] * unit < bottom;
			}).map(m -> m.id).toList();
		});
		context.runOnClient(mc -> mc.options.showSubtitles().set(false));
		check(covering.isEmpty(), covering + " cover the game's subtitles at" + at);
		check(apart, "HUD boxes overlap when subtitles are on at" + at);
	}

	private static HudItem item(String id) {
		return Modules.HUD.stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow();
	}

	private static int[] edges(HudItem item) {
		HudLayout.Box box = HudRenderer.OWN.box(item);
		return new int[] {box.x(), box.y(), box.x() + box.width(), box.y() + box.height()};
	}

	/** Drags the FPS box with a real mouse to a place with no other box around. It must land where the mouse let go. */
	private static void dragFps(ClientGameTestContext context, int[] size) {
		HudItem fps = Modules.HUD.getFirst();
		double left = size[0] * 0.4, top = size[1] * 0.25;
		double unit = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale() * Game.uiScale());
		context.getInput().setCursorPos(10 * unit, 10 * unit);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		context.getInput().setCursorPos(left, top);
		context.waitTick();
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		context.takeScreenshot("defaults-3-dragged-" + size[0] + "x" + size[1]);
		double x = context.computeOnClient(mc -> HudRenderer.OWN.box(fps).x()) * unit;
		double y = context.computeOnClient(mc -> HudRenderer.OWN.box(fps).y()) * unit;
		check(Math.abs(x - (left - 6 * unit)) <= 5 * unit && Math.abs(y - (top - 6 * unit)) <= 5 * unit, "the box landed at " + x + ", " + y);
		fps.position.reset();
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
