package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.OwnKeys;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.mixin.JoinMultiplayerScreenAccess;
import dev.pneumono.client.platform.Game;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;

/**
 * The key for the client settings also works on the title screen and in the menus for worlds, servers and options. There it has to
 * be tapped alone: Shift is held for capital letters in the search box, and for moving servers up and down in the list.
 */
public final class MenuTap {
	private static final long LONGEST = 700_000_000L;
	private static Screen tapped, pressedOn;
	private static long since;

	private MenuTap() {}

	/** Before the game does something with a key. */
	public static void before() {
		pressedOn = Game.screen();
	}

	/** For each press and release of a key, after the game was done with it. */
	public static void key(int action, KeyEvent event) {
		if (action != InputConstants.PRESS && action != InputConstants.RELEASE) return;
		boolean ours = PneumonoClient.MENU_KEY.matches(event);
		Screen screen = Game.screen(), before = tapped;
		tapped = null;
		if (action == InputConstants.PRESS) {
			// The press can also be the one that closed the client settings.
			if (!ours || screen != pressedOn || !fits(screen) || OwnKeys.takenBy(PneumonoClient.MENU_KEY) != null) return;
			tapped = screen;
			since = System.nanoTime();
		} else if (ours && before != null && before == screen && System.nanoTime() - since < LONGEST) {
			Game.setScreen(new MenuScreen(comingBack(screen)));
		}
	}

	/** The key can be a letter too, and then it belongs to the text box. */
	public static void typed() {
		if (tapped == null) return;
		GuiEventListener focused = tapped;
		while (focused instanceof ContainerEventHandler container && container.getFocused() != null) focused = container.getFocused();
		if (focused instanceof EditBox) tapped = null;
	}

	/** Not where the key would be picked for something, nor where the player types something that would be lost. */
	private static boolean fits(Screen screen) {
		return screen instanceof TitleScreen || screen instanceof SelectWorldScreen || screen instanceof CreateWorldScreen || screen instanceof JoinMultiplayerScreen || screen instanceof OptionsScreen
				|| screen instanceof OptionsSubScreen && !(screen instanceof KeyBindsScreen) || screen instanceof PauseScreen pause && pause.showsPauseMenu();
	}

	/** The list of servers stops asking them when it is left. So one that still waits for an answer has to be opened anew. */
	private static Screen comingBack(Screen screen) {
		if (!(screen instanceof JoinMultiplayerScreen multiplayer)) return screen;
		ServerList servers = multiplayer.getServers();
		for (int i = 0; i < servers.size(); i++) {
			ServerData.State state = servers.get(i).state();
			if (state == ServerData.State.INITIAL || state == ServerData.State.PINGING) return new JoinMultiplayerScreen(((JoinMultiplayerScreenAccess) screen).pneumono$lastScreen());
		}
		return screen;
	}
}
