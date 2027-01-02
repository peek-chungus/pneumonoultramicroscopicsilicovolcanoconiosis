package dev.pneumono.client;

import dev.pneumono.client.camera.OwnCamera;
import dev.pneumono.client.early.EarlyWorld;
import dev.pneumono.client.media.Media;
import dev.pneumono.client.media.MediaSource.Press;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.client.platform.Game;
import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.gui.ClientTitleScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.Scenery;
import dev.pneumono.client.gui.ScreenshotPopup;
import dev.pneumono.client.gui.ScreenshotScreen;
import dev.pneumono.client.shots.ShotPictures;
import dev.pneumono.client.skin.SkinPictures;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.hud.TextHuds;
import dev.pneumono.client.slop.Kills;
import dev.pneumono.client.start.FullSpeed;
import dev.pneumono.client.start.JarsAhead;
import dev.pneumono.client.start.KeptClasses;
import dev.pneumono.client.start.SupportedFaces;
import dev.pneumono.client.tune.AutoTune;
import dev.pneumono.core.Config;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

public final class PneumonoClient implements ClientModInitializer {
	public static final String NAME = "Magma Client";
	public static final String MINECRAFT = "Minecraft " + version("minecraft");
	public static final Logger LOGGER = LoggerFactory.getLogger("pneumono");
	/** With -Dpneumono.baseline=true every feature is off and only the timers run, to measure the game without the client. */
	public static final boolean BASELINE = Boolean.getBoolean("pneumono.baseline");

	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pneumono", "main"));
	public static final KeyMapping MENU_KEY = new KeyMapping("key.pneumono.menu", InputConstants.KEY_RSHIFT, CATEGORY);
	/** Has no key until the player picks one. */
	public static final KeyMapping ZOOM_KEY = new KeyMapping("key.pneumono.zoom", InputConstants.UNKNOWN.getValue(), CATEGORY);
	/** These two do nothing before the player switches their feature on. */
	public static final KeyMapping FREELOOK_KEY = new KeyMapping("key.pneumono.freelook", InputConstants.KEY_LALT, CATEGORY);
	public static final KeyMapping FREECAM_KEY = new KeyMapping("key.pneumono.freecam", InputConstants.KEY_F6, CATEGORY);

	/** Starts and stops the auto clicker. Minecraft does not use K. */
	public static final KeyMapping AUTO_CLICK_KEY = new KeyMapping("key.pneumono.auto_clicker", InputConstants.KEY_K, CATEGORY);
	/** While it is held, anti-drop lets items go. Z is close to Q, and Minecraft does not use it. */
	public static final KeyMapping ANTI_DROP_KEY = new KeyMapping("key.pneumono.anti_drop", InputConstants.KEY_Z, CATEGORY);

	/** Opens the menu with all screenshots. Minecraft does not use F9. */
	public static final KeyMapping SCREENSHOTS_KEY = new KeyMapping("key.pneumono.screenshots", InputConstants.KEY_F9, CATEGORY);
	/** Most keyboards have keys for these of their own, so they start without one. */
	public static final KeyMapping PLAY_KEY = new KeyMapping("key.pneumono.media_play", InputConstants.UNKNOWN.getValue(), CATEGORY);
	public static final KeyMapping NEXT_SONG_KEY = new KeyMapping("key.pneumono.media_next", InputConstants.UNKNOWN.getValue(), CATEGORY);
	public static final KeyMapping PREVIOUS_SONG_KEY = new KeyMapping("key.pneumono.media_previous", InputConstants.UNKNOWN.getValue(), CATEGORY);

	private static final int SAVE_TICKS = 20;
	private static int ticks;
	private static boolean cannotSave;
	private static final Config CONFIG = new Config(FabricLoader.getInstance().getConfigDir().resolve("pneumono.json"));

	@Override
	public void onInitializeClient() {
		SupportedFaces.stop(); // every mod has added its blocks by now
		if (BASELINE) {
			Modules.ALL.forEach(m -> m.enabled.set(false));
			LOGGER.info("Baseline mode: every client feature is off");
		} else {
			CONFIG.load(Modules.ALL).forEach(problem -> LOGGER.warn("Config: {}", problem));
		}
		if (!BASELINE) Modules.ANTI_DROP.load();
		AutoTune.load();
		Game.registerKey(MENU_KEY);
		Game.registerKey(ZOOM_KEY);
		Game.registerKey(FREELOOK_KEY);
		Game.registerKey(FREECAM_KEY);
		Game.registerKey(AUTO_CLICK_KEY);
		Game.registerKey(ANTI_DROP_KEY);
		Game.registerKey(SCREENSHOTS_KEY);
		Game.registerKey(PLAY_KEY);
		Game.registerKey(NEXT_SONG_KEY);
		Game.registerKey(PREVIOUS_SONG_KEY);
		Game.registerHud(Identifier.fromNamespaceAndPath("pneumono", "hud"), HudRenderer::draw);
		EarlyWorld.cleanUp();
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> EarlyWorld.gameStops());
		Game.wrapSidebar(Modules.SIDEBAR_AND_CHAT::drawSidebar);
		Game.wrapChat(Modules.SIDEBAR_AND_CHAT::drawChat);
		ClientLoginConnectionEvents.INIT.register((connection, minecraft) -> {
			TextHuds.PING.connect();
			TextHuds.TPS.restart();
		});
		ClientPlayConnectionEvents.JOIN.register((connection, sender, minecraft) -> TextHuds.PING.join(System.nanoTime()));
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) Kills.line(message);
		});
		if (!BASELINE) ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> ClientTitleScreen.addSettingsButton(screen));
		if (!BASELINE) ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> ScreenMouseEvents.allowMouseClick(screen).register((on, event) -> !ScreenshotPopup.clicked(event) && !(event.button() == InputConstants.MOUSE_BUTTON_LEFT && Modules.MEDIA_PLAYER.clicked(event.x(), event.y()))));
		ScreenEvents.BEFORE_INIT.register((minecraft, screen, width, height) -> {
			if (screen instanceof CreativeModeInventoryScreen) Modules.FEWER_FREEZES.creativeInventoryOpens(minecraft.player);
		});
		CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
			if (client) Modules.FEWER_FREEZES.tagsLoaded();
		});
		ClientTickEvents.START_CLIENT_TICK.register(OwnCamera::tick);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			TickCache.newTick();
			FullSpeed.tick(Game.loading() || Game.screen() instanceof LevelLoadingScreen);
			JarsAhead.tick(minecraft.level != null);
			Benchmark.tick(minecraft);
			EarlyWorld.tick();
			Modules.FEWER_FREEZES.tick(minecraft);
			Modules.SPRINT_TOGGLE.tick(minecraft);
			Modules.AUTO_CLICKER.tick(minecraft);
			Modules.ANTI_DROP.tick(minecraft);
			Modules.NAME_CHANGER.tick(minecraft);
			Kills.tick(minecraft);
			Media.tick();
			PackMods.tick(minecraft);
			AutoTune.tick();
			Modules.SHADERS.tick();
			UpdateCheck.tick();
			SecondCopy.tick();
			saveOpenMenu();
			if (minecraft.level != null && Game.screen() == null) Scenery.SHARED.release();
			ShotPictures.tick();
			SkinPictures.tick();
			while (PLAY_KEY.consumeClick()) Media.press(Press.PLAY_OR_PAUSE);
			while (NEXT_SONG_KEY.consumeClick()) Media.press(Press.NEXT);
			while (PREVIOUS_SONG_KEY.consumeClick()) Media.press(Press.PREVIOUS);
			while (SCREENSHOTS_KEY.consumeClick()) {
				if (Modules.SCREENSHOTS.on() && Game.screen() == null && OwnKeys.takenBy(SCREENSHOTS_KEY) == null) Game.setScreen(new ScreenshotScreen(null));
			}
			while (MENU_KEY.consumeClick()) {
				if (Game.screen() == null && OwnKeys.takenBy(MENU_KEY) == null) Game.setScreen(new MenuScreen(null));
			}
		});
		ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> {
			Modules.SHADERS.gameStarted();
			if (Modules.LOOK.on()) Scenery.SHARED.prepare();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> {
			Benchmark.stop();
			Modules.SHADERS.gameStops();
			save();
			Kills.save();
			KeptClasses.stopping();
		});
	}

	private static String version(String mod) {
		return FabricLoader.getInstance().getModContainer(mod).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	public static void save() {
		save(() -> {
			CONFIG.save(Modules.ALL);
			return true;
		});
	}

	/** If the game crashes, what the player has changed in a menu that is still open would be lost. */
	private static void saveOpenMenu() {
		if (++ticks % SAVE_TICKS == 0 && Game.screen() instanceof ClientScreen) save(() -> CONFIG.saveSettled(Modules.ALL));
	}

	private interface Save {
		/** Returns whether everything is saved now. */
		boolean run() throws IOException;
	}

	/** The player hears about a problem once, until it has worked again. */
	private static void save(Save how) {
		if (BASELINE) return;
		try {
			if (how.run()) cannotSave = false;
		} catch (IOException e) {
			if (cannotSave) return;
			cannotSave = true;
			LOGGER.error("Could not save config", e);
			Game.showNote("Settings not saved", "They will be gone after you quit. The game can't write to its config folder. It may be read-only, or the disk may be full.");
		}
	}
}
