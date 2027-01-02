package dev.pneumono.client.early;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.platform.GameData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.function.Supplier;

/**
 * Makes the next new world while the player is still in the menus. The game's own server runs in the background, finds the
 * spawn point and generates the chunks around it, with nobody in the world and time standing still. Pressing Create then
 * puts the player in that world, so it is the same world the game would have made after the press. If the settings no longer
 * match, or anything went wrong, it is thrown away and the game makes the world the normal way.
 *
 * <p>This starts on the list of worlds, with the settings that the Create World screen shows when it opens. The game data for
 * that screen, or for the saved world that the player opens instead, is loaded there too: see {@link PreparedData}.
 *
 * <p>Everything here runs on the render thread.
 */
public final class EarlyWorld {
	/** How long the settings have to stay the same before a world is made with them, so typing a seed does not make ten. */
	private static final long SETTLE_NANOS = 300_000_000L;

	/** Everything that can change which chunks are generated. The world's name, the game mode and cheats can not. */
	record Settings(GameData.Source source, List<Object> generation, List<Object> rules) {}

	/** Whether the next world has been prepared since the list of worlds opened. */
	private static boolean prepared;
	/** Whether the player picked one of their worlds in that list. */
	private static boolean picked;
	/** The seed and so on of the world that was started on the list of worlds. */
	private static WorldOptions offered;
	/** What the next Create World screen or saved world needs. */
	private static PreparedData next;
	/** The Create World screen that is open, if any. */
	private static WorldCreationUiState screen;
	/** What the screen's data packs and dimensions were when the source was written down. */
	private static WorldDataConfiguration sourcePacks;
	private static WorldDimensions sourceDimensions;
	private static GameData.Source source;
	private static Settings wanted;
	private static long wantedSince;
	/** Whether the world being made knows the current settings. */
	private static boolean told;
	/** The world being made for that screen, or for the next one. */
	private static EarlyWorldThread making;
	/** The world the player pressed Create for, until the game starts it. */
	private static EarlyServer chosen;
	/** The last one that was started. Every thread waits for the one before it, so there are never two servers. */
	private static EarlyWorldThread last;
	/** Something went wrong before, so leave it to the game until it is started again. */
	private static boolean broken;

	private EarlyWorld() {}

	private static boolean on() {
		return !broken && Modules.FAST_WORLD_LOAD.on() && Modules.FAST_WORLD_LOAD.warmUp.get() && !Minecraft.getInstance().isDemo();
	}

	private static Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize().resolve("pneumono").resolve("early-world");
	}

	private static Settings settings(WorldCreationUiState ui) {
		WorldCreationContext context = ui.getSettings();
		// Typing a name or a seed changes neither of these, and writing down the dimensions takes a moment.
		if (sourcePacks != context.dataConfiguration() || sourceDimensions != context.selectedDimensions()) {
			sourcePacks = context.dataConfiguration();
			sourceDimensions = context.selectedDimensions();
			source = GameData.Source.of(context);
		}
		GameRules rules = ui.getGameRules();
		return new Settings(source,
				List.of(context.options().seed(), context.options().generateStructures(), context.options().generateBonusChest(), ui.getDifficulty(), ui.isHardcore()),
				rules.availableRules().sorted(Comparator.comparing(GameRule::id)).<Object>map(rules::get).toList());
	}

	/** Deletes what a crash may have left behind. */
	public static void cleanUp() {
		Path folder = folder();
		Thread.ofPlatform().daemon().name("pneumono clean-up").start(() -> EarlyFolder.cleanUp(folder));
	}

	/** The list of worlds is open, so the player is about to open one or make a new one. */
	private static void prepare() {
		if (prepared || !on()) return;
		prepared = true;
		picked = false;
		if (next == null) next = PreparedData.load(EarlyWorld::loaded);
	}

	/** If the player is still looking at the list, a new world gets the first data that is there, and whatever they open gets the second. */
	private static void loaded(PreparedData data) {
		if (data != next) return;
		// The whole game now uses the data that was loaded last, but the world that is being made needs its own.
		if (making != null) making.makeCurrent();
		if (!prepared || picked || screen != null || making != null) return;
		WorldCreationUiState ui = data.newWorld();
		Settings settings = settings(ui);
		start(settings.source, data);
		making.settled(EarlyWorldThread.Plan.of(ui, settings));
		offered = ui.getSettings().options();
		next = PreparedData.load(EarlyWorld::loaded);
	}

	/** Without data, it loads its own. */
	private static void start(GameData.Source source, PreparedData data) {
		making = last = new EarlyWorldThread(folder(), source, data, last);
		making.start();
	}

	/** Whether the Create World screen can open without loading anything. */
	public static boolean screenIsReady() {
		return next != null && next.ready();
	}

	/** The game is loading the data for the Create World screen or for a saved world. This uses what is already there, if it fits. */
	public static <D, R> CompletableFuture<R> load(WorldLoader.InitConfig config, WorldLoader.WorldDataSupplier<D> details, WorldLoader.ResultFactory<D, R> result,
			Supplier<CompletableFuture<R>> load) {
		PreparedData data = next;
		next = null;
		// "Optimize World" loads a world too, and then comes back to the list. What is opened next needs data of its own.
		prepared = false;
		return PreparedData.finish(data, config, details, result, Minecraft.getInstance(), load);
	}

	/** The player picked one of their worlds in the list. They will most likely open it, and it would have to wait until the new one has stopped. */
	public static void picked() {
		picked = true;
		if (screen == null) dropWorld();
	}

	/** The player opens one of their worlds instead of making a new one. */
	public static void openingSaved() {
		prepared = false;
		dropWorld();
	}

	private static void dropWorld() {
		if (making != null) making.throwAway();
		making = null;
	}

	private static void dropPreparedData() {
		if (next != null) next.throwAway();
		next = null;
	}

	/** The Create World screen opened. It also does so again after every resize. */
	public static void opened(WorldCreationUiState ui) {
		if (screen == ui || !on()) return;
		if (screen != null) closed();
		// Not every way to this screen needs it.
		dropPreparedData();
		screen = ui;
		if (making != null) making.wanted();
		// The seed is random until the player types one, so it can be that of the world that is already there.
		if (making != null && offered != null && ui.getSeed().isEmpty()) ui.setSettings(ui.getSettings().withOptions(options -> options.withSeed(OptionalLong.of(offered.seed()))));
		offered = null;
		change(settings(ui));
		wantedSince -= SETTLE_NANOS;
		ui.addListener(state -> {
			if (screen == state) change(settings(state));
		});
		tick();
	}

	private static void change(Settings settings) {
		if (settings.equals(wanted)) return;
		wanted = settings;
		wantedSince = System.nanoTime();
		told = false;
		if (making != null) making.settled(null);
	}

	/** The player left the Create World screen or the list of worlds without making a new one. */
	public static void closed() {
		prepared = false;
		dropPreparedData();
		forgetScreen();
		dropWorld();
		if (chosen != null) chosen.throwAway();
		chosen = null;
	}

	/** The player closes the game. Next it ends its other threads. A server that needs them to stop would then wait forever, and the game would never end. */
	public static void gameStops() {
		closed();
		if (last != null) stopLast();
	}

	/** The player pressed Create, but the game did not need a world for this computer. */
	public static void madeElsewhere() {
		if (making != null) closed();
	}

	private static void forgetScreen() {
		screen = null;
		wanted = null;
		sourcePacks = null;
		sourceDimensions = null;
		source = null;
	}

	public static void tick() {
		if (Minecraft.getInstance().level != null || Game.screen() instanceof TitleScreen) {
			// Not before the title screen, so that the game does not start any later because of this
			if (Minecraft.getInstance().level == null && !Game.loading() && on()) Practice.start();
			closed();
			return;
		}
		if (making != null && making.failed()) {
			broken = true;
			closed();
			return;
		}
		if (screen == null) {
			// Something pressed Create without starting the world.
			if (chosen != null) closed();
			if (Game.screen() instanceof SelectWorldScreen) prepare();
			return;
		}
		if (making != null && !making.fits(wanted)) {
			making.throwAway();
			// Another seed needs the same data, so that can be loaded while the player is still typing it.
			if (making.uses(wanted.source)) start(wanted.source, null);
			else making = null;
		}
		if (making != null && told || System.nanoTime() - wantedSince < SETTLE_NANOS) return;
		if (making == null) {
			if (!possible(screen.getSettings())) return;
			start(wanted.source, null);
		}
		making.settled(EarlyWorldThread.Plan.of(screen, wanted));
		told = true;
	}

	private static boolean possible(WorldCreationContext context) {
		// The player's own data packs only move into the world's folder when it is made, and debug worlds are quick anyway.
		return context.dataConfiguration().dataPacks().getEnabled().stream().noneMatch(pack -> pack.startsWith("file/"))
				&& !context.selectedDimensions().isDebug();
	}

	/** The player pressed Create, and the game is about to make the world's folder. */
	public static void pressedCreate(WorldCreationUiState ui) {
		if (making != null && possible(ui.getSettings())) chosen = making.choose(EarlyWorldThread.Plan.of(ui, settings(ui)));
		if (making != null && making.failed()) broken = true;
		making = null;
		forgetScreen();
		if (chosen != null || last == null) return;
		stopLast();
		GameData.makeCurrent(ui.getSettings().dataPackResources());
	}

	/** The game is about to start a server. There must not be another one, unless it is the one it will use. */
	public static void startingServer() {
		if (chosen != null) return;
		closed();
		if (last != null) stopLast();
	}

	private static void stopLast() {
		long start = System.nanoTime();
		last.throwAway();
		Minecraft.getInstance().managedBlock(last::ended);
		last = null;
		PneumonoClient.LOGGER.info("Early world: not the one that is needed, stopped it in {} ms", (System.nanoTime() - start) / 1_000_000);
	}

	/** Whether this is the thread of a world that nobody wants anymore. Unlike the rest here, any thread can ask. */
	public static boolean discarding() {
		return Thread.currentThread() instanceof EarlyWorldThread thread && thread.unwanted();
	}

	/** For work that the thread of a world gives to other threads. Once the world is closed, or was made early and nobody wants it anymore, they don't have to do it. */
	public static <T> Supplier<T> whileWanted(Supplier<T> work, T otherwise) {
		Thread world = Thread.currentThread();
		// The game stops these when they have nothing to do, and that says nothing about the world
		if (world instanceof ForkJoinWorkerThread) return work;
		return () -> !world.isAlive() || world instanceof EarlyWorldThread early && early.unwanted() ? otherwise : work.get();
	}

	/** The server of the world that was made early, if the player pressed Create for it. It moves into the given folder. */
	public static IntegratedServer takeOver(LevelStorageSource.LevelStorageAccess folder, WorldStem world, LevelLoadListener listener) {
		if (chosen == null) return null;
		EarlyServer server = chosen;
		chosen = null;
		last = null;
		world.close();
		server.takeOver(folder, GameData.worldData(world), listener);
		return server;
	}
}
