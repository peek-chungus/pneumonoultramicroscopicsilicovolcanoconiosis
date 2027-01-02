package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.platform.Game;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** What the pretend mod in {@code othermod} makes of the game's numbers. Zero leaves a number as it is. */
public final class OtherMod implements ClientModInitializer {
	public static volatile float fade;
	public static volatile int chatLines;
	public static volatile long closeDelay;
	/** The delay that the last loading screen really got. */
	public static volatile long usedDelay;
	public static volatile boolean smallButton;
	public static volatile boolean ownTitle;
	public static volatile boolean logo;
	public static volatile int logos;
	/** The options that we have defaults of our own for, as they were before any test. */
	public static volatile String startedWith;
	/** The screens that the pretend mod could draw something of its own on. The title screen has a second one inside, for news about Realms. */
	public static final Set<Screen> DRAWN_OVER = ConcurrentHashMap.newKeySet();
	/** Named like the keys of Zoomify, OK Zoomer and Logical Zoom. Theirs are on C, this one is on no key until a test needs it. */
	public static final KeyMapping ZOOM_KEY = new KeyMapping("key.othermod.zoom", InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC);

	@Override
	public void onInitializeClient() {
		Game.registerKey(ZOOM_KEY);
		ClientLifecycleEvents.CLIENT_STARTED.register(OtherMod::started);
	}

	/**
	 * Before each test, the test framework sets all options again to what the game started with. In its small window it cuts GUI scale 3 down to 2,
	 * and then 2 stays in the big windows too. So the tests get Auto, which is the biggest in every window, and DefaultsTest looks at 3.
	 */
	@SuppressWarnings("unchecked")
	private static void started(Minecraft minecraft) {
		Options options = minecraft.options;
		startedWith = "GUI scale " + options.guiScale().get() + ", FPS limit " + options.framerateLimit().get() + ", VSync " + options.enableVsync().get();
		try {
			Field defaults = Class.forName("net.fabricmc.fabric.impl.client.gametest.context.ClientGameTestContextImpl").getDeclaredField("DEFAULT_GAME_OPTIONS");
			defaults.setAccessible(true);
			((Map<String, Object>) defaults.get(null)).put("guiScale", 0);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** The game's title screen under another name. */
	public static final class Title extends TitleScreen {
		public static int shown;

		public Title() {
			shown++;
		}
	}
}
