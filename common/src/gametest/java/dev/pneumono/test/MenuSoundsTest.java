package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.MenuSounds;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.Musics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Clicks through menus and listens to what plays: the client's click and music, and the game's own again while the feature is off. */
public final class MenuSoundsTest implements FabricClientGameTest {
	private static final String GAMES_CLICK = "minecraft:ui.button.click", MUSIC = "pneumono:menu_music";
	/** The game waits up to half a minute before its own music. */
	private static final int PATIENCE = 800;

	private final List<String> sounds = new ArrayList<>();
	private ClientGameTestContext context;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested()) return;
		this.context = context;
		SoundEventListener listener = Listening.to(sounds::add);
		context.runOnClient(mc -> {
			Modules.LOOK.enabled.set(true);
			Modules.MENU_SOUNDS.enabled.set(true);
			Modules.MENU_SOUNDS.settings().forEach(Setting::reset);
			mc.getMusicManager().stopPlaying();
			mc.getSoundManager().addListener(listener);
		});
		try {
			context.setScreen(TitleScreen::new);
			music();
			context.takeScreenshot("menu-sounds-on");
			for (MenuSounds.Click click : MenuSounds.Click.values()) {
				context.runOnClient(mc -> Modules.MENU_SOUNDS.click.set(click));
				clicks("pneumono:click_" + click.name().toLowerCase(Locale.ROOT));
			}
			note();
			context.takeScreenshot("menu-sounds-music-off");
			inTheWorld();
			off();
		} finally {
			context.runOnClient(mc -> {
				mc.getSoundManager().removeListener(listener);
				Modules.MENU_SOUNDS.settings().forEach(Setting::reset);
				Modules.MENU_SOUNDS.enabled.reset();
			});
		}
		context.setScreen(TitleScreen::new);
	}

	/** Goes to the options and back. */
	private void clicks(String sound) {
		sounds.clear();
		// With the mouse, because the test library presses buttons without their sound. The title screen ignores clicks right after it opens.
		double[] at = context.computeOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			for (GuiEventListener child : Game.screen().children()) {
				if (child instanceof AbstractWidget w && w.getMessage().equals(Component.translatable("menu.options"))) return new double[] {(w.getX() + w.getWidth() / 2.0) * scale, (w.getY() + w.getHeight() / 2.0) * scale};
			}
			throw new AssertionError("no button for the options");
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(20);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitForScreen(OptionsScreen.class);
		check(sounds.contains(sound) && !sounds.contains(sound.equals(GAMES_CLICK) ? "pneumono:click_creamy" : GAMES_CLICK), "a click sounds like " + sounds + " and not like " + sound);
		context.setScreen(TitleScreen::new);
		context.waitTicks(2);
	}

	/** Off is quiet at once and stays so, and on plays at once. */
	private void note() {
		context.clickScreenButton("Menu music");
		check(!Modules.MENU_SOUNDS.music.get(), "the music note does not switch the music off");
		sounds.clear();
		context.waitTicks(PATIENCE);
		check(silent() && sounds.isEmpty(), "music plays although it is off: " + sounds);
		context.clickScreenButton("Menu music");
		check(sounds.contains(MUSIC) && !silent(), "the music note does not start the music: " + sounds);
		context.clickScreenButton("Menu music");
		check(silent(), "the music goes on after it was switched off");
	}

	/** The music of the menus is not for playing. */
	private void inTheWorld() {
		context.runOnClient(mc -> Modules.MENU_SOUNDS.music.set(true));
		music();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(5);
			check(silent(), "the music of the menus goes on in the world");
			sounds.clear();
			context.waitTicks(100);
			check(!sounds.contains(MUSIC), "the music of the menus starts in the world");
		}
		context.setScreen(TitleScreen::new);
		music();
	}

	private void off() {
		// The same title screen comes back from the client settings, where the tile is.
		context.setScreen(TitleScreen::new);
		context.waitTicks(2);
		Screen title = context.computeOnClient(mc -> Game.screen());
		context.setScreen(() -> new MenuScreen(title));
		context.runOnClient(mc -> Modules.MENU_SOUNDS.enabled.set(false));
		context.setScreen(() -> title);
		context.waitTicks(2);
		check(noNote(), "the music note is still there when the title screen comes back");
		check(silent(), "the client's music goes on without the feature");
		check(context.computeOnClient(mc -> mc.getSituationalMusic() == Musics.MENU), "the game does not get its own music back");
		clicks(GAMES_CLICK);
	}

	private boolean noNote() {
		return context.computeOnClient(mc -> Game.screen().children().stream().noneMatch(c -> c instanceof AbstractWidget w && w.getMessage().getString().equals("Menu music")));
	}

	/** It may have begun already, while a world was closing. */
	private void music() {
		context.waitFor(Modules.MENU_SOUNDS::playing, PATIENCE);
	}

	private boolean silent() {
		return context.computeOnClient(mc -> !Modules.MENU_SOUNDS.playing(mc));
	}

	private static void check(boolean right, String problem) {
		if (!right) throw new AssertionError(problem);
	}
}
