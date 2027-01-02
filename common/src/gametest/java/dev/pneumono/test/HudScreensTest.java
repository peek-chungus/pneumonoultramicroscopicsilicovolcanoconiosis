package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.Presets;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.PresetScreen;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudPreset;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** The HUD screens right after the game starts. Must run first: opening a world hides the crash this looks for. */
public final class HudScreensTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		HudPreset before = HudPreset.of(Modules.HUD);
		context.runOnClient(mc -> HudPreset.defaults(Modules.HUD, "fps", "items", "keystrokes").apply(Modules.HUD));
		context.setScreen(() -> MenuScreen.presets(null));
		context.waitTicks(3);
		context.takeScreenshot("hud-presets-before-any-world");
		context.setScreen(() -> new HudEditorScreen(null));
		context.waitTicks(3);
		context.takeScreenshot("hud-editor-before-any-world");

		// A box on top of the Done button must not stop it from working.
		HudItem fps = Modules.HUD.getFirst();
		context.runOnClient(mc -> {
			int w = Game.screen().width;
			int h = Game.screen().height;
			fps.position.moveTo(w / 2 + 20, h / 2 + 16, w, h, fps.fullWidth(), fps.fullHeight(), 0, 0);
		});
		context.waitTicks(3);
		context.takeScreenshot("hud-editor-box-on-button");
		double[] at = context.computeOnClient(mc -> {
			double unit = mc.getWindow().getGuiScale() * Game.uiScale();
			return new double[] {(Game.screen().width / 2.0 + 30) * unit, (Game.screen().height / 2.0 + 24) * unit};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
		if (context.computeOnClient(mc -> Game.screen() instanceof HudEditorScreen)) throw new AssertionError("the box blocked the Done button");

		// Undo must still know the player's own layout after leaving the screen, and a pasted code must still be there.
		HudPreset mine = HudPreset.of(Modules.HUD);
		HudPreset friend = HudPreset.defaults(Modules.HUD, "clock", "cps");
		context.runOnClient(mc -> mc.keyboardHandler.setClipboard(friend.code()));
		context.setScreen(() -> MenuScreen.presets(null));
		context.clickScreenButton("Paste a code");
		context.waitTicks(3);
		context.takeScreenshot("hud-presets-pasted");
		context.clickScreenButton("Use this");
		if (!HudPreset.of(Modules.HUD).equals(friend)) throw new AssertionError("the pasted HUD was not used");
		context.setScreen(() -> null);
		context.setScreen(() -> MenuScreen.presets(null));
		context.waitTicks(3);
		context.takeScreenshot("hud-presets-after-reopening");
		context.clickScreenButton("Undo");
		if (!HudPreset.of(Modules.HUD).equals(mine)) throw new AssertionError("undo did not bring back the player's own HUD");
		typingAfterSave(context);
		typingSurvivesResize(context);
		context.setScreen(() -> null);
		presetFromBeforeABox(context);
		context.runOnClient(mc -> before.apply(Modules.HUD));
	}

	/** It shows the boxes it does not know as they are now, and it counts as used once it is. */
	private static void presetFromBeforeABox(ClientGameTestContext context) {
		context.runOnClient(mc -> HudPreset.defaults(Modules.HUD, "clock", "items").apply(Modules.HUD));
		Path file = FabricLoader.getInstance().getConfigDir().resolve("pneumono-presets.json");
		try {
			byte[] saved = Files.exists(file) ? Files.readAllBytes(file) : null;
			HudPreset old = new HudPreset(HudPreset.defaults(Modules.HUD, "fps").boxes().stream().filter(b -> !b.id().equals("items")).toList());
			Files.writeString(file, "{\"Old one\": \"" + old.code() + "\"}");
			context.setScreen(() -> MenuScreen.presets(null));
			context.waitTicks(3);
			context.takeScreenshot("hud-presets-old-one");
			card(context, "Old one");
			context.waitTick();
			if (!context.computeOnClient(mc -> Presets.inUse(Presets.saved("Old one")))) throw new AssertionError("a preset from before a box existed never counts as used");
			if (!Modules.ITEMS.enabled.get() || !Modules.HUD.getFirst().on()) throw new AssertionError("the old preset changed a box it does not know, or not the one it does");
			context.setScreen(() -> null);
			if (saved == null) Files.delete(file);
			else Files.write(file, saved);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Clicks the card of a preset. In a small window it has to be scrolled to. */
	private static void card(ClientGameTestContext context, String name) {
		for (int i = 0; i < 5; i++) {
			double[] at = context.computeOnClient(mc -> {
				double unit = mc.getWindow().getGuiScale() * Game.uiScale();
				var card = Game.screen().children().stream().filter(c -> c.getClass().getSimpleName().equals("KeyStop") && KeyboardTest.says(c).startsWith(name + ", ")).findFirst().orElseThrow().getRectangle();
				double y = card.top() + card.height() / 2.0;
				return new double[] {(card.left() + card.width() / 2.0) * unit, y * unit, card.bottom() < Game.screen().height - 40 ? 1 : 0};
			});
			if (at[2] == 1) {
				context.getInput().setCursorPos(at[0], at[1]);
				context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
				return;
			}
			context.getInput().setCursorPos(at[0], 200);
			context.getInput().scroll(-1);
			context.waitTick();
		}
		throw new AssertionError("no card " + name);
	}

	/** A click on Save without a name asks for one. What the player types then has to arrive, and Enter saves it. */
	private static void typingAfterSave(ClientGameTestContext context) {
		context.setScreen(() -> new PresetScreen(null, "", Presets.now(), false));
		double[] save = context.computeOnClient(mc -> {
			double unit = mc.getWindow().getGuiScale() * Game.uiScale();
			Button button = Game.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals("Save")).map(Button.class::cast).findFirst().orElseThrow();
			return new double[] {(button.getX() + 5) * unit, (button.getY() + 5) * unit};
		});
		context.getInput().setCursorPos(save[0], save[1]);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		context.takeScreenshot("hud-presets-no-name");
		context.getInput().typeChars("mine");
		context.waitTick();
		String typed = context.computeOnClient(mc -> name().getValue());
		if (!typed.equals("mine")) throw new AssertionError("after a click on Save, typing \"mine\" gave \"" + typed + "\"");
		says(context, null);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		says(context, "Saved mine");
		// Something else under the same name asks first.
		context.setScreen(() -> new PresetScreen(null, "Clean", Presets.all().get(3).setup(), false));
		context.runOnClient(mc -> Game.screen().setFocused(name()));
		context.getInput().typeChars("mine");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		says(context, "Press Save again to replace it");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		says(context, "Saved mine");
		context.setScreen(() -> new PresetScreen(MenuScreen.presets(null), "mine", Presets.saved("mine"), true));
		context.clickScreenButton("Delete");
		says(context, "Press Delete again to delete it");
		context.clickScreenButton("Delete");
		context.waitForScreen(MenuScreen.class);
		if (context.computeOnClient(mc -> Presets.saved("mine") != null)) throw new AssertionError("Delete did not delete the preset");
		context.setScreen(() -> new PresetScreen(null, "", Presets.now(), false));
	}

	/** The message in the corner, or null for none. */
	private static void says(ClientGameTestContext context, String expected) {
		context.waitTick();
		List<String> known = List.of("Type a name first", "Saved mine", "Press Save again to replace it", "Press Delete again to delete it");
		String shown = context.computeOnClient(mc -> Drawn.onScreen().stream().map(Drawn.Text::text).filter(known::contains).findFirst().orElse(null));
		if (!Objects.equals(shown, expected)) throw new AssertionError("the presets say " + shown + " instead of " + expected);
	}

	private static void typingSurvivesResize(ClientGameTestContext context) {
		context.runOnClient(mc -> Game.screen().setFocused(name()));
		context.getInput().typeChars("my !");
		context.runOnClient(mc -> name().moveCursorTo(3, false));
		context.getInput().resizeWindow(1000, 700);
		context.waitTick();
		context.getInput().typeChars("hud");
		context.waitTick();
		String typed = context.computeOnClient(mc -> name().getValue());
		context.getInput().resizeWindow(854, 480);
		context.waitTick();
		if (!typed.equals("my hud!")) throw new AssertionError("typing \"hud\" into \"my !\" after a new window size gave \"" + typed + "\"");
	}

	private static EditBox name() {
		return Game.screen().children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
	}
}
