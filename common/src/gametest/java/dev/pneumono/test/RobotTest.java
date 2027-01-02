package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.Presets;
import dev.pneumono.client.ReloadStep;
import dev.pneumono.client.ZoomState;
import dev.pneumono.client.gui.ClientTitleScreen;
import dev.pneumono.client.gui.FogEditorScreen;
import dev.pneumono.client.gui.HudEditorScreen;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.PresetScreen;
import dev.pneumono.client.gui.TuneScreen;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.tune.AutoTune;
import dev.pneumono.core.Config;
import dev.pneumono.core.HudModule;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * A player that does random things, to find bugs that nobody thought of looking for. Runs only when asked for:
 * ./gradlew :mc26:runClientGameTest -Probot=1,2,3 -ProbotSteps=200
 *
 * <p>What a step does depends only on the seed and the number of the step. So a failure happens again with the same seed,
 * and -ProbotSteps=180-200 shows whether the last steps are enough for it. With -ProbotControl every feature stays off, which
 * shows whether the game or another mod does it by itself.
 */
public final class RobotTest implements FabricClientGameTest {
	private static final String SEEDS = System.getProperty("pneumono.robot");
	private static final String[] STEPS = System.getProperty("pneumono.robotSteps", "200").split("-");
	private static final int LAST = Integer.parseInt(STEPS[STEPS.length - 1]);
	private static final int FIRST = STEPS.length > 1 ? Integer.parseInt(STEPS[0]) : 1;
	static final boolean CONTROL = Boolean.getBoolean("pneumono.robotControl");
	/** After this many steps the robot puts everything back and checks that nothing is left over. */
	private static final int ROUND = 40;
	/** Games from this number on stay out of worlds and use only the client's own screens, which is much faster. */
	private static final int SCREENS_ONLY = 1000;
	/** Games from this number on make worlds with random settings, one for every twenty steps. */
	private static final int WORLDS = 2000, WORLD_STEPS = 20;
	/** Games from this number on change many blocks while flying around, and check how the world is drawn after every twenty steps. */
	private static final int BUILDS = 3000;
	private static final List<Supplier<Screen>> OWN_SCREENS = List.of(() -> new MenuScreen(null), () -> new HudEditorScreen(null), () -> MenuScreen.presets(null), () -> MenuScreen.waypoints(null),
			() -> new PresetScreen(null, "", Presets.now(), false), () -> new PresetScreen(null, "PvP", Presets.all().getFirst().setup(), false),
			() -> new FogEditorScreen(null), () -> new TuneScreen(null));
	/** The last steps before a world closes, without putting anything back. */
	private static final int WILD = 10;

	private static final int[][] SIZES = {{854, 480}, {640, 480}, {320, 240}, {1280, 720}, {1920, 1080}, {2560, 1440}, {1000, 300}, {400, 900}};
	private static final int[] KEYS = {InputConstants.KEY_TAB, InputConstants.KEY_RETURN, InputConstants.KEY_SPACE, InputConstants.KEY_ESCAPE,
			InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_BACKSPACE,
			InputConstants.KEY_DELETE, InputConstants.KEY_HOME, InputConstants.KEY_END, InputConstants.KEY_RSHIFT, InputConstants.KEY_C, InputConstants.KEY_F1,
			InputConstants.KEY_F3, InputConstants.KEY_F5, InputConstants.KEY_E, InputConstants.KEY_1, InputConstants.KEY_9, InputConstants.KEY_Q, InputConstants.KEY_F};
	/** Their numbers differ between Minecraft versions. */
	private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT, RIGHT = InputConstants.MOUSE_BUTTON_RIGHT, MIDDLE = InputConstants.MOUSE_BUTTON_MIDDLE;
	/** What these keys type. */
	private static final Map<Integer, Character> TYPED = Map.of(InputConstants.KEY_SPACE, ' ', InputConstants.KEY_C, 'c', InputConstants.KEY_E, 'e',
			InputConstants.KEY_1, '1', InputConstants.KEY_9, '9', InputConstants.KEY_Q, 'q', InputConstants.KEY_F, 'f', InputConstants.KEY_T, 't');
	/** Pressed together with F3. */
	private static final int[] DEBUG_KEYS = {InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_D, InputConstants.KEY_H, InputConstants.KEY_I};
	private static final int[] MOVES = {InputConstants.KEY_W, InputConstants.KEY_A, InputConstants.KEY_S, InputConstants.KEY_D,
			InputConstants.KEY_SPACE, InputConstants.KEY_LSHIFT, InputConstants.KEY_LCONTROL, InputConstants.KEY_C};
	private static final String[] TEXTS = {"a", "zoom", "fog color", "  ", "123456789012345678901234567890", "\u00e4\u00f6\u00df", "\u6f22\u5b57", "\ud83d\ude00", "x\u0301", "%s {0} \\"};
	/** The only buttons on the game's own screens that the robot may press. The others quit, or open a web page. */
	private static final Set<String> SAFE = Set.of("menu.returnToGame", "menu.options", "menu.singleplayer", "options.video", "options.controls", "options.sounds",
			"options.chat", "options.accessibility", "options.skinCustomisation", "gui.done", "gui.back", "gui.cancel", "gui.stats", "gui.advancements");
	private static final String[] COMMANDS = {
			"time set day", "time set midnight", "weather thunder", "weather clear",
			"gamemode survival @a", "gamemode creative @a", "gamemode creative @a", "gamemode spectator @a", "gamemode adventure @a",
			"effect give @a blindness 5", "effect give @a darkness 10", "effect give @a night_vision 10", "effect give @a nausea 10", "effect give @a speed 30 5",
			"effect give @a slowness 10 3", "effect give @a levitation 3", "effect give @a invisibility 10", "effect give @a poison infinite", "effect clear @a",
			"give @a diamond_sword", "give @a spyglass", "give @a bow", "give @a shield", "give @a golden_apple 5", "give @a bundle", "enchant @a mending", "clear @a",
			"item replace entity @a armor.head with carved_pumpkin", "item replace entity @a armor.chest with elytra", "item replace entity @a armor.legs with netherite_leggings",
			"item replace entity @a weapon.offhand with filled_map", "item replace entity @a armor.feet with leather_boots",
			"execute at @a run setblock ~ ~1 ~ water", "execute at @a run setblock ~ ~1 ~ lava", "execute at @a run setblock ~ ~1 ~ powder_snow", "execute at @a run setblock ~ ~ ~ nether_portal",
			"execute at @a run setblock ~ ~ ~ chest", "execute at @a run fill ~-3 ~-1 ~-3 ~3 ~-1 ~3 glass", "execute at @a run fill ~-3 ~ ~-3 ~3 ~4 ~3 air",
			"execute at @a run summon tnt ~3 ~ ~3", "execute at @a run summon lightning_bolt", "execute at @a run summon zombie ~2 ~ ~", "execute at @a run summon armor_stand ~ ~ ~2",
			"execute at @a run particle flame ~ ~1 ~ 1 1 1 0 500", "execute at @a run particle explosion_emitter ~ ~1 ~2 0 0 0 0 5",
			"bossbar add pneumono:robot \"Boss\"", "bossbar set pneumono:robot players @a", "bossbar remove pneumono:robot", "title @a title \"Hello\"", "title @a actionbar \"Hello\"",
			"scoreboard objectives add robot dummy", "scoreboard objectives setdisplay sidebar robot", "scoreboard objectives setdisplay list robot", "scoreboard players random line1 robot 0 99",
			"scoreboard players set @a robot 5", "scoreboard objectives remove robot", "team add robot", "team join robot @a", "team modify robot color red", "team remove robot",
			"execute at @a run summon firework_rocket ~ ~1 ~2 {LifeTime:0,FireworksItem:{id:firework_rocket,count:1,components:{fireworks:{explosions:[{shape:large_ball,has_twinkle:1b,has_trail:1b,colors:[I;16711680],fade_colors:[I;255]}]}}}}",
			"worldborder set 30", "worldborder set 59999968", "dialog show @a {type:\"minecraft:notice\",title:\"Hello\"}", "dialog clear @a", "execute as @p run spectate @e[type=!player,limit=1,sort=nearest] @s",
			"execute as @a at @s run ride @s mount @e[type=!player,sort=nearest,limit=1]",
			"xp add @a 500", "damage @a 5", "kill @a", "execute in the_nether run tp @a 0 70 0", "execute in the_end run tp @a 100 60 0", "execute in overworld run tp @a 0 120 0",
			"execute at @a run summon horse ~1 ~ ~ {Tame:1b}", "execute at @a run summon oak_boat ~1 ~ ~", "execute as @a at @s run ride @s mount @e[type=horse,sort=nearest,limit=1]",
			"execute as @a at @s run ride @s mount @e[type=oak_boat,sort=nearest,limit=1]", "ride @p dismount",
			"execute as @a at @s run tp @s ~ ~60 ~", "execute as @a at @s run tp @s ~400 150 ~", "tick rate 10", "tick rate 60", "tick rate 20", "tick freeze", "tick unfreeze"};

	/** These need more than a name. */
	private static final String[] PARTICLES = {"dust{color:[1.0,0.0,0.0],scale:2.0}", "dust_color_transition{from_color:[1.0,0.0,0.0],to_color:[0.0,0.0,1.0],scale:2.0}", "block{block_state:\"stone\"}",
			"block_marker{block_state:\"barrier\"}", "falling_dust{block_state:\"sand\"}", "dust_pillar{block_state:\"stone\"}", "block_crumble{block_state:\"creaking_heart\"}", "item{item:\"diamond\"}",
			"entity_effect{color:[1.0,0.5,0.0,1.0]}", "tinted_leaves{color:[1.0,0.5,0.0,1.0]}", "shriek{delay:5}", "sculk_charge{roll:1.0}"};

	private static final Path COPY = FabricLoader.getInstance().getGameDir().resolve("robot-settings.json");

	private static final String[] LANGUAGES = {"en_us", "de_de", "ja_jp", "ar_sa"};
	private static final String[] MENU_KEYS = {"key.keyboard.right.shift", "key.keyboard.m", "key.keyboard.insert", "key.mouse.5"};
	private static final String[] ZOOM_KEYS = {"key.keyboard.c", "key.keyboard.v", "key.keyboard.left.alt", "key.mouse.4"};
	/** How many kinds of things {@link #playing} can do. */
	private static final int DEEDS = 21;

	static boolean requested() {
		return SEEDS != null;
	}

	private final LogWatch log = new LogWatch();
	/** Lets go of the keys that are held right now. */
	private final List<Runnable> held = new ArrayList<>();
	/** Every game leaves out some of the things the robot can do while playing, so that the others happen more often. */
	private final BitSet never = new BitSet();
	/** The player's attributes that were changed. */
	private final Set<String> attributes = new HashSet<>();
	private ClientGameTestContext context;
	private TestInput input;
	/** The running world, or null on the title screen. */
	private TestServerContext server;
	private Runnable waitForChunks;
	private long seed;
	private int step;
	private Random random;
	private String lastAction = "";
	/** The settings of a fresh start, and those from before each big change. */
	private Map<String, Object> defaults;
	private final List<Map<String, Object>> beforeBigChanges = new ArrayList<>();
	/** What the robot chose in the game's options. */
	private int fpsLimit;
	private boolean vsync;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!requested()) return;
		ZoomKey.onC(context);
		this.context = context;
		input = context.getInput();
		log.start();
		List<String> failures = new ArrayList<>();
		for (String part : SEEDS.split(",")) {
			seed = Long.parseLong(part.strip());
			log.clear();
			try {
				play();
				PneumonoClient.LOGGER.info("ROBOT PASSED seed {}", seed);
			} catch (AssertionError | RuntimeException e) {
				failures.add("seed " + seed + " step " + step + " (" + lastAction + "): " + e.getMessage());
				PneumonoClient.LOGGER.info("ROBOT FAILED seed {} step {} ({})", seed, step, lastAction, e);
				context.takeScreenshot("robot-" + seed + "-failed-at-" + step);
				if (context.computeOnClient(mc -> mc.level != null)) throw e;
			}
		}
		log.stop();
		if (!failures.isEmpty()) throw new AssertionError("The robot found " + failures.size() + " problems:\n" + String.join("\n", failures));
	}

	private void play() {
		reset();
		Random taste = new Random(seed);
		for (int i = 0; i < DEEDS; i++) never.set(i, taste.nextInt(4) == 0);
		step = FIRST - 1;
		if (seed >= BUILDS) {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				RobotBuilds.prepare(context, world);
				while (step < LAST) {
					step += WORLD_STEPS;
					RobotBuilds.play(context, world, seed, step / WORLD_STEPS, this::say);
					check();
				}
			} finally {
				RobotBuilds.end();
			}
			return;
		}
		if (seed >= WORLDS) {
			while (step < LAST) {
				step += WORLD_STEPS;
				new RobotWorlds(context, new Random(seed * 1_000_003 + step / WORLD_STEPS), this::say).make();
				check();
			}
			return;
		}
		if (seed >= SCREENS_ONLY) {
			while (step < LAST) {
				Random choice = new Random(-seed * 1_000_003 - ++step);
				if (context.computeOnClient(mc -> Game.screen() instanceof TitleScreen) && choice.nextInt(4) > 0) context.setScreen(OWN_SCREENS.get(choice.nextInt(OWN_SCREENS.size())));
				act(step);
			}
			releaseEverything();
			closeScreens();
			return;
		}
		if (seed % 4 == 0) {
			titleScreen(1);
			try (TestDedicatedServerContext dedicated = context.worldBuilder().createServer(onFreePort())) {
				var first = dedicated.connect();
				inWorld(dedicated, () -> Chunks.waitFor(first), (FIRST + LAST) / 2);
				dedicated.runCommand("kick @a Bye");
				context.waitForScreen(DisconnectedScreen.class);
				context.clickScreenButton("gui.toMenu");
				titleScreen(2);
				try (var second = dedicated.connect()) {
					inWorld(dedicated, () -> Chunks.waitFor(second), LAST);
				}
			}
		} else {
			titleScreen(1);
			TestWorldBuilder builder = context.worldBuilder();
			if (seed % 2 == 0) {
				builder.setUseConsistentSettings(false).adjustSettings(s -> {
					s.setSeed(Long.toString(seed));
					// Fast world loading works in the background while this screen is open.
					LockSupport.parkNanos(seed % 5 * 300_000_000L);
				});
			}
			TestWorldSave save;
			try (TestSingleplayerContext world = builder.create()) {
				save = world.getWorldSave();
				inWorld(world.getServer(), () -> Chunks.waitFor(world), (FIRST + LAST) / 2);
			}
			titleScreen(2);
			try (TestSingleplayerContext world = save.open()) {
				inWorld(world.getServer(), () -> Chunks.waitFor(world), LAST);
			}
		}
		titleScreen(3);
	}

	/** So that two games can be tested on one computer. */
	static Properties onFreePort() {
		Properties properties = new Properties();
		try (ServerSocket socket = new ServerSocket(0)) {
			properties.setProperty("server-port", Integer.toString(socket.getLocalPort()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return properties;
	}

	private void inWorld(TestServerContext server, Runnable waitForChunks, int until) {
		this.server = server;
		this.waitForChunks = () -> {
			// Minecraft loads next to nothing of a world while its player is dead, and they still are if they died right before it was closed.
			context.waitTicks(5);
			if (context.computeOnClient(mc -> Game.screen() instanceof DeathScreen)) respawn();
			try {
				waitForChunks.run();
			} catch (AssertionError e) {
				throw new AssertionError("the world is not drawn after a minute: " + missingChunks(), e);
			}
		};
		try {
			this.waitForChunks.run();
			// The last world may have closed while zooming.
			context.waitFor(mc -> Math.abs(ZoomState.turnScale() - 1) < 0.01, 200);
			context.runOnClient(mc -> PneumonoClient.save());
			savedSettings();
			BufferedImage before = picture("robot-" + seed + "-before", false), beforeOn = picture("robot-" + seed + "-before-on", true);
			context.runOnClient(mc -> loadSettings());
			while (step < until - WILD) {
				for (int i = 0; i < ROUND && step < until - WILD; i++) act(++step);
				lastAction = "checks after the round";
				calmDown();
				savedSettings();
				same(before, picture("robot-" + seed + "-after-" + step, false), "with every feature off");
				controlsWork();
				same(beforeOn, picture("robot-" + seed + "-after-" + step + "-on", true), "with some features on");
				context.runOnClient(mc -> loadSettings());
				command("execute in minecraft:overworld run tp @a " + random.nextInt(200) + " 130 " + random.nextInt(200));
			}
			// The world closes in the middle of whatever these do.
			while (step < until) act(++step);
		} catch (AssertionError | RuntimeException e) {
			// Before the world closes.
			context.takeScreenshot("robot-" + seed + "-failed-at-" + step + "-world");
			throw e;
		} finally {
			this.server = null;
		}
	}

	private String missingChunks() {
		int sends = server.computeOnServer(s -> s.getPlayerList().getViewDistance());
		return context.computeOnClient(mc -> {
			int distance = mc.options.getEffectiveRenderDistance();
			int x = SectionPos.blockToSectionCoord(mc.player.getX()), z = SectionPos.blockToSectionCoord(mc.player.getZ());
			List<String> missing = new ArrayList<>();
			for (int dx = -distance; dx <= distance; dx++) {
				for (int dz = -distance; dz <= distance; dz++) {
					if (mc.level.getChunkSource().getChunk(x + dx, z + dz, ChunkStatus.FULL, false) == null) missing.add(dx + " " + dz);
				}
			}
			return missing.size() + " chunks missing " + missing + " of render distance " + distance + ", the server sends " + sends;
		});
	}

	private void act(int step) {
		act(new Random(seed * 1_000_003 + step));
	}

	private void titleScreen(int visit) {
		lastAction = "title screen";
		releaseEverything();
		if (visit > 1) {
			benchmarkStopped();
			check(!context.computeOnClient(mc -> mc.mouseHandler.isMouseGrabbed()), "the mouse is still caught by the game");
		}
		// The first visit is longer: before the first world, much of the game is not loaded yet.
		for (int i = 1; i <= (visit == 1 ? 30 : 8); i++) act(new Random(seed * 1_000_003 - visit * 100L - i));
		releaseEverything();
		closeScreens();
	}

	private void act(Random random) {
		this.random = random;
		Screen screen = context.computeOnClient(mc -> Game.loading() ? null : Game.screen());
		if (random.nextInt(8) == 0) anywhere();
		else if (screen == null) playing();
		else if (screen instanceof TitleScreen) titleScreen(screen);
		else if (screen instanceof PresetScreen) {
			// The undo of the menu goes back to this.
			beforeBigChanges.add(context.computeOnClient(mc -> settings()));
			clientScreen(screen);
		}
		else if (screen instanceof ClientScreen) changesOneThing(() -> clientScreen(screen));
		else gameScreen(screen);
		context.waitTicks(random.nextInt(4) == 0 ? random.nextInt(20) : 1);
		if (CONTROL) context.runOnClient(mc -> Modules.ALL.forEach(m -> m.enabled.set(false)));
		check();
	}

	/** One click or key press changes one feature at most, except for the buttons that change all of them. */
	private void changesOneThing(Runnable action) {
		Map<String, Object> before = context.computeOnClient(mc -> settings());
		action.run();
		Map<String, Object> after = context.computeOnClient(mc -> settings());
		List<String> changed = after.keySet().stream().filter(key -> !after.get(key).equals(before.get(key))).toList();
		if (!changed.isEmpty()) PneumonoClient.LOGGER.info("ROBOT {} {} changed {}", seed, step, changed);
		int most = lastAction.startsWith("type") ? 0 : 1;
		if (changed.stream().map(key -> key.split("\\.")[0]).distinct().count() <= most) return;
		// The menu's undo takes a big change back. What was changed since then stays.
		boolean undone = beforeBigChanges.stream().anyMatch(old -> changed.stream().allMatch(key -> after.get(key).equals(old.get(key))));
		beforeBigChanges.add(before);
		boolean allOff = changed.stream().allMatch(key -> after.get(key).equals(false) && !key.contains("."));
		boolean preset = context.computeOnClient(mc -> Presets.all().stream().anyMatch(p -> Presets.inUse(p.setup())));
		check(undone || allOff || preset || after.equals(defaults), "changed more than it should: " + changed);
	}

	private void say(String what) {
		lastAction = what;
		PneumonoClient.LOGGER.info("ROBOT {} {} {}", seed, step, what);
	}

	// What the robot can do

	/** Things that can happen no matter which screen is open. */
	private void anywhere() {
		switch (random.nextInt(server == null ? 6 : 9)) {
			case 0, 1 -> {
				int[] size = seed >= SCREENS_ONLY ? new int[] {random.nextInt(320, 2561), random.nextInt(240, 1441)} : SIZES[random.nextInt(SIZES.length)];
				say("window " + size[0] + "x" + size[1]);
				String typing = context.computeOnClient(mc -> typing());
				input.resizeWindow(size[0], size[1]);
				context.waitTick();
				String now = context.computeOnClient(mc -> typing());
				check(typing == null || typing.equals(now), "typing \"" + typing + "\" stopped with the new window size, now \"" + now + "\"");
				// Drawing a big world is slow without a graphics card.
				if (size[0] > 1500 && server != null) {
					context.waitTicks(3);
					check();
					input.resizeWindow(854, 480);
				}
			}
			case 2 -> {
				if (random.nextInt(6) == 0) language();
				else if (random.nextInt(4) == 0) rebind();
				else gameOption();
			}
			case 3, 4 -> feature();
			case 5 -> {
				boolean focus = random.nextBoolean();
				say("window focus " + focus);
				context.runOnClient(mc -> Focus.set(mc, focus));
			}
			case 6 -> command(COMMANDS[random.nextInt(COMMANDS.length)]);
			case 7 -> anyThing();
			default -> {
				if (random.nextInt(4) > 0) return;
				say("reload resources");
				context.runOnClient(Minecraft::reloadResourcePacks);
				context.waitFor(mc -> !Game.loading(), 2000);
			}
		}
	}

	private void language() {
		String language = LANGUAGES[random.nextInt(LANGUAGES.length)];
		say("language " + language);
		setLanguage(language);
	}

	private void setLanguage(String language) {
		context.runOnClient(mc -> {
			mc.options.languageCode = language;
			mc.getLanguageManager().setSelected(language);
			mc.reloadResourcePacks();
		});
		context.waitFor(mc -> !Game.loading(), 2000);
	}

	private void rebind() {
		boolean menu = random.nextBoolean();
		String key = (menu ? MENU_KEYS : ZOOM_KEYS)[random.nextInt(4)];
		say((menu ? "menu" : "zoom") + " key " + key);
		letGo();
		bind(menu ? PneumonoClient.MENU_KEY : PneumonoClient.ZOOM_KEY, InputConstants.getKey(key));
	}

	private void bind(KeyMapping mapping, InputConstants.Key key) {
		context.runOnClient(mc -> {
			mapping.setKey(key);
			KeyMapping.resetMapping();
		});
	}

	private void gameOption() {
		int which = random.nextInt(14);
		double part = random.nextDouble();
		if (context.computeOnClient(mc -> Benchmark.running())) return;
		say("game option " + which + " to " + part);
		context.runOnClient(mc -> {
			switch (which) {
				case 0, 1, 2 -> mc.options.guiScale().set((int) (part * 7));
				case 3 -> mc.options.fov().set(30 + (int) (part * 81));
				case 4 -> mc.options.renderDistance().set(2 + (int) (part * 5));
				case 5 -> mc.options.bobView().set(part < 0.5);
				case 6 -> mc.options.framerateLimit().set(fpsLimit = 30 + 10 * (int) (part * 24));
				case 7 -> mc.options.enableVsync().set(vsync = part < 0.5);
				case 8 -> mc.options.gamma().set(part);
				case 9 -> mc.options.toggleCrouch().set(part < 0.5);
				case 10 -> mc.options.toggleSprint().set(part < 0.5);
				case 11 -> mc.options.forceUnicodeFont().set(part < 0.5);
				case 12 -> mc.options.highContrast().set(part < 0.3);
				default -> mc.options.fovEffectScale().set(part);
			}
			// Like the game's own settings screens. This also tells the server.
			mc.options.save();
		});
		context.waitFor(mc -> !Game.loading(), 2000);
	}

	private void feature() {
		Module m = Modules.ALL.get(random.nextInt(Modules.ALL.size()));
		if (m.settings().isEmpty() || random.nextBoolean()) {
			boolean on = !m.on();
			say(m.name + (on ? " on" : " off"));
			context.runOnClient(mc -> m.enabled.set(on));
			return;
		}
		Setting<?> s = m.settings().get(random.nextInt(m.settings().size()));
		double part = random.nextInt(4) == 0 ? random.nextInt(2) : random.nextDouble();
		say(m.name + ": " + s.name + " to " + part);
		context.runOnClient(mc -> change(s, part));
	}

	private static void change(Setting<?> setting, double part) {
		switch (setting) {
			case Setting.Bool b -> b.set(part < 0.5);
			case Setting.Text t -> t.set(part < 0.3 ? "" : part < 0.6 ? "Robot" : "A much longer name than usual");
			case Setting.Num n -> n.setFraction(part);
			case Setting.Choice<?> c -> c.cycle(1 + (int) (part * 5));
		}
	}

	private void playing() {
		int deed = random.nextInt(DEEDS);
		while (never.get(deed)) deed = (deed + 1) % DEEDS;
		switch (deed) {
			case 0, 1, 2 -> {
				int key = MOVES[random.nextInt(MOVES.length)];
				int ticks = 1 + random.nextInt(20);
				say("hold key " + key + " for " + ticks);
				input.holdKeyFor(key, ticks);
			}
			case 3, 4 -> {
				int key = MOVES[random.nextInt(MOVES.length)];
				say("hold key " + key);
				input.holdKey(key);
				held.add(() -> input.releaseKey(key));
				if (random.nextInt(3) > 0) return;
				InputConstants.Key zoom = InputConstants.getKey(PneumonoClient.ZOOM_KEY.saveString());
				say("hold the zoom key " + zoom.getName());
				input.holdKey(zoom);
				held.add(() -> input.releaseKey(zoom));
			}
			case 5, 6 -> {
				say("let go of all keys");
				letGo();
			}
			case 7, 8, 9 -> {
				double x = random.nextGaussian() * 300, y = random.nextGaussian() * 150;
				say("look " + x + ", " + y);
				input.moveCursor(x, y);
			}
			case 10 -> {
				int button = new int[] {LEFT, RIGHT, MIDDLE}[random.nextInt(3)], ticks = 1 + random.nextInt(20);
				say("hold mouse button " + button + " for " + ticks);
				input.holdMouseFor(button, ticks);
			}
			case 11 -> {
				double amount = random.nextInt(9) - 4;
				say("scroll " + amount);
				input.scroll(amount);
			}
			case 12, 13 -> {
				say("press the menu key");
				input.pressKey(PneumonoClient.MENU_KEY);
			}
			case 14, 15 -> {
				int key = random.nextInt(4) == 0 ? InputConstants.KEY_T : KEYS[random.nextInt(KEYS.length)];
				say("press key " + key);
				press(key);
			}
			case 16 -> feature();
			case 17 -> {
				if (random.nextInt(4) == 0) {
					say("start the benchmark");
					context.runOnClient(Benchmark::start);
					return;
				}
				int key = DEBUG_KEYS[random.nextInt(DEBUG_KEYS.length)];
				say("press F3 and key " + key);
				input.holdKey(InputConstants.KEY_F3);
				press(key);
				input.releaseKey(InputConstants.KEY_F3);
			}
			case 18, 19 -> command(COMMANDS[random.nextInt(COMMANDS.length)]);
			default -> anyThing();
		}
	}

	/** Any block, item, creature, particle, effect or attribute of the game. */
	private void anyThing() {
		int amount = random.nextInt(4);
		switch (random.nextInt(8)) {
			case 0 -> command("execute at @a run summon " + any(BuiltInRegistries.ENTITY_TYPE) + " ~2 ~ ~2");
			case 1 -> command("execute at @a run particle " + any(BuiltInRegistries.PARTICLE_TYPE) + " ~ ~1 ~1 1 1 1 0 50");
			case 2 -> command("execute at @a run particle " + PARTICLES[random.nextInt(PARTICLES.length)] + " ~ ~1 ~1 1 1 1 0 50");
			case 3 -> command("effect give @a " + any(BuiltInRegistries.MOB_EFFECT) + " 5 " + amount * amount);
			case 4 -> command("execute at @a run setblock ~ ~" + amount + " ~" + random.nextInt(3) + " " + any(BuiltInRegistries.BLOCK));
			case 5 -> {
				String attribute = any(BuiltInRegistries.ATTRIBUTE);
				attributes.add(attribute);
				command("attribute @p " + attribute + " base set " + new String[] {"0", "0.1", "3", "1000"}[amount]);
			}
			default -> {
				command("item replace entity @a weapon.mainhand with " + any(BuiltInRegistries.ITEM));
				int ticks = 1 + random.nextInt(40);
				say("use it for " + ticks);
				input.holdMouseFor(RIGHT, ticks);
			}
		}
	}

	private String any(Registry<?> registry) {
		List<String> all = registry.keySet().stream().map(Object::toString).sorted().toList();
		return all.get(random.nextInt(all.size()));
	}

	private void titleScreen(Screen screen) {
		if (random.nextInt(3) > 0) {
			clickSomething(screen, true);
			return;
		}
		// The theme picker in the corner is not made of buttons.
		double x = random.nextDouble() * 0.5, y = random.nextInt(14);
		double[] at = context.computeOnClient(mc -> new double[] {x * mc.getWindow().getWidth(), mc.getWindow().getHeight() - y * mc.getWindow().getGuiScale() - 1});
		say("click " + (int) at[0] + ", " + (int) at[1] + " on " + screen.getClass().getSimpleName());
		input.setCursorPos(at[0], at[1]);
		context.waitTick();
		input.pressMouse(LEFT);
	}

	private void clientScreen(Screen screen) {
		switch (random.nextInt(12)) {
			case 0, 1, 2, 3 -> clickSomething(screen, false);
			case 4, 5 -> {
				double[] at = somewhere();
				int button = random.nextInt(3) < 2 ? LEFT : RIGHT;
				say("click " + (int) at[0] + ", " + (int) at[1] + " with the " + (button == LEFT ? "left" : "right") + " button");
				input.setCursorPos(at[0], at[1]);
				input.pressMouse(button);
			}
			case 6, 7 -> {
				double[] from = somewhere(), to = somewhere();
				say("drag from " + (int) from[0] + ", " + (int) from[1] + " to " + (int) to[0] + ", " + (int) to[1]);
				input.setCursorPos(from[0], from[1]);
				input.holdMouse(LEFT);
				context.waitTick();
				input.setCursorPos((from[0] + to[0]) / 2, (from[1] + to[1]) / 2);
				context.waitTick();
				input.setCursorPos(to[0], to[1]);
				context.waitTick();
				input.releaseMouse(LEFT);
			}
			case 8 -> {
				double[] at = somewhere();
				double amount = random.nextInt(9) - 4;
				say("scroll " + amount + " at " + (int) at[0] + ", " + (int) at[1]);
				input.setCursorPos(at[0], at[1]);
				input.scroll(amount);
			}
			case 9 -> type();
			default -> {
				int key = KEYS[random.nextInt(KEYS.length)];
				say("press key " + key);
				press(key);
			}
		}
	}

	private void gameScreen(Screen screen) {
		if (screen instanceof DeathScreen) {
			respawn();
		} else if (random.nextInt(3) == 0) {
			say("press Escape on " + screen.getClass().getSimpleName());
			input.pressKey(InputConstants.KEY_ESCAPE);
		} else if (screen instanceof ChatScreen) {
			type();
			if (random.nextBoolean()) input.pressKey(InputConstants.KEY_RETURN);
		} else if (screen instanceof AbstractContainerScreen<?>) {
			double[] at = somewhere();
			say("click " + (int) at[0] + ", " + (int) at[1] + " on " + screen.getClass().getSimpleName());
			input.setCursorPos(at[0], at[1]);
			input.pressMouse(random.nextInt(2) == 0 ? LEFT : RIGHT);
		} else {
			clickSomething(screen, true);
		}
	}

	private void respawn() {
		say("respawn");
		context.waitFor(mc -> !(Game.screen() instanceof DeathScreen) || Game.screen().children().stream().anyMatch(c -> c instanceof Button b && b.active));
		context.tryClickScreenButton("deathScreen.respawn");
		context.waitFor(mc -> !(Game.screen() instanceof DeathScreen));
	}

	private void type() {
		String text = TEXTS[random.nextInt(TEXTS.length)];
		say("type " + text);
		text.codePoints().forEach(input::typeChar);
	}

	private double[] somewhere() {
		double x = random.nextDouble(), y = random.nextDouble();
		return context.computeOnClient(mc -> new double[] {x * mc.getWindow().getWidth(), y * mc.getWindow().getHeight()});
	}

	/** Clicks a random button or box. */
	private void clickSomething(Screen screen, boolean onlySafe) {
		int which = random.nextInt(1 << 20), button = random.nextInt(5) < 4 ? LEFT : RIGHT;
		double fx = random.nextDouble(), fy = random.nextDouble();
		Object[] target = context.computeOnClient(mc -> {
			List<AbstractWidget> widgets = widgets(screen).stream().filter(w -> !onlySafe || safe(screen, w)).toList();
			if (widgets.isEmpty()) return null;
			AbstractWidget w = widgets.get(which % widgets.size());
			double unit = mc.getWindow().getGuiScale() * (screen instanceof ClientScreen ours ? ours.scale() : 1);
			return new Object[] {w.getMessage().getString(), (w.getX() + fx * w.getWidth()) * unit, (w.getY() + fy * w.getHeight()) * unit};
		});
		if (target == null) {
			say("press Escape on " + screen.getClass().getSimpleName());
			input.pressKey(InputConstants.KEY_ESCAPE);
			return;
		}
		say("click \"" + target[0] + "\" on " + screen.getClass().getSimpleName() + " with the " + (button == LEFT ? "left" : "right") + " button");
		input.setCursorPos((double) target[1], (double) target[2]);
		context.waitTick();
		input.pressMouse(button);
	}

	/** What is in the client's text box that is being typed in, or null. */
	private static String typing() {
		return Game.screen() instanceof ClientScreen screen && screen.getFocused() instanceof EditBox box ? box.getValue() : null;
	}

	private static List<AbstractWidget> widgets(Screen screen) {
		return screen.children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).filter(Game::visible).toList();
	}

	private static boolean safe(Screen screen, AbstractWidget w) {
		if (w.getMessage().getString().equals("Client settings")) return true;
		if (screen instanceof CreateWorldScreen && w instanceof CycleButton<?>) return true;
		if (!(w.getMessage().getContents() instanceof TranslatableContents t)) return false;
		return SAFE.contains(t.getKey()) || screen instanceof SelectWorldScreen && t.getKey().equals("selectWorld.create");
	}

	private void command(String command) {
		say("/" + command);
		server.runCommand(command);
	}

	/** Like a real keyboard, where a letter key also types its letter. */
	private void press(int key) {
		input.holdKey(key);
		if (TYPED.containsKey(key)) input.typeChar(TYPED.get(key));
		context.waitTick();
		input.releaseKey(key);
	}

	private void letGo() {
		held.forEach(Runnable::run);
		held.clear();
	}

	// What has to be true

	private void check() {
		String problem = log.first();
		check(problem == null, "in the log: " + problem);
		if (context.computeOnClient(mc -> layoutProblem()) == null) return;
		// The last picture may be from before something changed.
		context.waitTicks(2);
		String layout = context.computeOnClient(mc -> layoutProblem());
		check(layout == null, layout);
	}

	/** What is wrong with the texts and buttons in the last picture, or null. */
	static String layoutProblem() {
		Window window = Minecraft.getInstance().getWindow();
		int width = window.getGuiScaledWidth(), height = window.getGuiScaledHeight();
		Screen screen = Game.screen();
		String where = " at " + width + "x" + height + ", " + (screen == null ? "HUD" : screen.getClass().getSimpleName());
		if (screen instanceof ClientScreen || screen instanceof ClientTitleScreen) {
			String problem = screen instanceof ClientScreen ? layoutProblem(screen) : null;
			return problem != null ? problem : textProblem(screen, Drawn.onScreen(), width, height, where);
		}
		// While F1 hides the HUD, the last one that was drawn can be from another window size.
		if (screen != null || Minecraft.getInstance().level == null || Game.debugScreen() || Overlay.hidden(Minecraft.getInstance())) return null;
		for (Drawn.Text t : Drawn.onHud()) if (!t.inside(0, 0, width, height)) return "\"" + t.text() + "\" runs off the screen" + where;
		return null;
	}

	/** Text stays on the screen, apart from other text, and fully on or fully off a button. */
	private static String textProblem(Screen screen, List<Drawn.Text> texts, int width, int height, String where) {
		double scale = screen instanceof ClientScreen ours ? ours.scale() : 1;
		List<AbstractWidget> widgets = widgets(screen);
		for (int i = 0; i < texts.size(); i++) {
			Drawn.Text t = texts.get(i);
			if (!t.inside(0, 0, width, height)) return "\"" + t.text() + "\" runs off the screen" + where;
			// Boxes can be dragged over each other, and over the buttons.
			if (screen instanceof HudEditorScreen) continue;
			if (t.covered()) return "\"" + t.text() + "\" is partly covered" + where;
			for (Drawn.Text o : texts.subList(0, i)) if (t.overlaps(o)) return "\"" + t.text() + "\" is over \"" + o.text() + "\"" + where;
			for (AbstractWidget w : widgets) {
				double left = w.getX() * scale, top = w.getY() * scale, right = w.getRight() * scale, bottom = w.getBottom() * scale;
				if (t.overlaps(left, top, right, bottom) && !t.inside(left, top, right, bottom)) return "\"" + t.text() + "\" is half on \"" + w.getMessage().getString() + "\"" + where;
			}
		}
		return null;
	}

	private static String layoutProblem(Screen screen) {
		String where = " on " + screen.getClass().getSimpleName() + " at " + screen.width + "x" + screen.height;
		List<AbstractWidget> widgets = widgets(screen);
		for (AbstractWidget w : widgets) {
			if (w.getX() < 0 || w.getY() < 0 || w.getRight() > screen.width || w.getBottom() > screen.height) return "\"" + w.getMessage().getString() + "\" is off the screen" + where;
		}
		for (AbstractWidget a : widgets) {
			for (AbstractWidget b : widgets) {
				if (a == b || b.getMessage().getString().equals(a.getMessage().getString() + " settings") || a.getMessage().getString().equals(b.getMessage().getString() + " settings")) continue;
				if (a.getX() < b.getRight() && b.getX() < a.getRight() && a.getY() < b.getBottom() && b.getY() < a.getBottom()) {
					return "\"" + a.getMessage().getString() + "\" and \"" + b.getMessage().getString() + "\" overlap" + where;
				}
			}
		}
		return null;
	}

	private void releaseEverything() {
		letGo();
		context.runOnClient(mc -> Focus.set(mc, true));
	}

	/** Escape has to lead out of every screen. */
	private void closeScreens() {
		context.waitFor(mc -> !Game.loading(), 2000);
		for (int i = 0; i < 12; i++) {
			Screen screen = context.computeOnClient(mc -> Game.screen());
			if (server == null ? screen instanceof TitleScreen : screen == null) return;
			if (screen instanceof DeathScreen) respawn();
			else input.pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(2);
		}
		throw new AssertionError("Escape does not close " + context.computeOnClient(mc -> Game.screen()));
	}

	/** Lets go of everything, and checks that the game notices. */
	private void calmDown() {
		releaseEverything();
		// Whoever dies in lava just now gets another screen in the way.
		command("gamemode creative @a");
		context.waitTicks(2);
		closeScreens();
		context.waitFor(mc -> Math.abs(ZoomState.turnScale() - 1) < 0.01, 200);
		context.runOnClient(mc -> {
			// Sneaking and sprinting may be set to stay on.
			KeyMapping.resetToggleKeys();
			for (KeyMapping key : mc.options.keyMappings) check(!key.isDown(), key.getName() + " is still held");
			check(mc.mouseHandler.isMouseGrabbed(), "the mouse is not caught by the game");
		});
		input.pressKey(PneumonoClient.MENU_KEY);
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() instanceof MenuScreen), "the menu key does not open the menu");
		// A letter goes to the search instead. Escape always closes the menu.
		boolean letter = context.computeOnClient(mc -> PneumonoClient.MENU_KEY.getTranslatedKeyMessage().getString().length() == 1);
		if (letter) input.pressKey(InputConstants.KEY_ESCAPE);
		else input.pressKey(PneumonoClient.MENU_KEY);
		context.waitTick();
		check(context.computeOnClient(mc -> Game.screen() == null), (letter ? "Escape" : "the menu key") + " does not close the menu");
		check();
		// Opening the menu also ended it.
		benchmarkStopped();
	}

	private void benchmarkStopped() {
		context.runOnClient(mc -> {
			check(!Benchmark.running(), "the benchmark did not stop");
			check(mc.options.framerateLimit().get() == fpsLimit, "the FPS limit is " + mc.options.framerateLimit().get() + " instead of " + fpsLimit);
			check(mc.options.enableVsync().get() == vsync, "VSync is not what it was");
		});
	}

	/** Turns every feature off, or the same ones on every time, puts the game's own options back, and takes a picture of a small room. */
	private BufferedImage picture(String name, boolean on) {
		context.runOnClient(mc -> {
			resetFeatures();
			Random choice = new Random(seed);
			for (Module m : Modules.ALL) {
				m.enabled.set(on && !CONTROL && choice.nextBoolean());
				if (on && m.category != Module.Category.HUD) for (Setting<?> s : m.settings()) if (choice.nextBoolean()) change(s, choice.nextDouble());
			}
		});
		resetGame();
		for (String attribute : attributes) server.runCommand("attribute @p " + attribute + " base reset");
		attributes.clear();
		for (String command : new String[] {"tick unfreeze", "tick rate 20", "gamemode survival @a", "gamemode creative @a", "effect clear @a", "clear @a", "weather clear", "time set noon",
				"scoreboard objectives remove robot", "team remove robot", "bossbar remove pneumono:robot", "title @a clear",
				"worldborder set 59999968", "dialog clear @a", "ride @p dismount"}) server.runCommand(command);
		// The player may just have died from a fall.
		context.waitTicks(3);
		closeScreens();
		// More than once, because a portal may still have the player, and animals in the room push.
		for (int i = 0; i < 3; i++) {
			server.runCommand("execute in minecraft:overworld run tp @a 8.5 250 5.5 0 0");
			context.waitTicks(10);
			server.runCommand("kill @e[type=!player]");
		}
		server.runCommand("execute in minecraft:overworld run tp @a 8.5 250 5.5 0 0");
		// Powder snow slows the player for a while, and that changes the view.
		server.runOnServer(s -> s.getPlayerList().getPlayers().forEach(p -> p.setTicksFrozen(0)));
		context.waitFor(mc -> mc.level != null && mc.level.dimension() == Level.OVERWORLD && Math.abs(mc.player.getX() - 8.5) < 0.1, 400);
		for (int i = 0; i < 400 && !server.computeOnServer(s -> s.overworld().isLoaded(new BlockPos(8, 250, 8))); i++) context.waitTick();
		waitForChunks.run();
		for (String command : new String[] {"kill @e[type=!player]", "fill 4 249 4 12 254 12 white_concrete hollow", "fill 4 254 4 12 254 12 glass",
				"setblock 8 251 8 bookshelf", "tp @a 8.5 250 5.5 0 0"}) server.runCommand("execute in minecraft:overworld run " + command);
		context.runOnClient(mc -> {
			mc.options.chatVisibility().set(ChatVisiblity.HIDDEN);
			// Its strength follows the light very slowly.
			mc.options.vignette().set(false);
		});
		context.waitTicks(30);
		// Now for what the animals dropped.
		server.runCommand("kill @e[type=!player]");
		context.waitTicks(20);
		context.runOnClient(mc -> {
			mc.particleEngine.clearParticles();
			Overlay.clearPopups(mc);
		});
		waitForChunks.run();
		// Rain and thunder fade away slowly, and dim the light until then.
		context.waitFor(mc -> mc.level.getRainLevel(1) == 0 && mc.level.getThunderLevel(1) == 0, 400);
		closeScreens();
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void same(BufferedImage before, BufferedImage after, String when) {
		int changed = differences(before, after);
		if (changed >= 60) throw new AssertionError(when + ", the picture is not the same as before: " + changed + " pixels, and the blocks in it are " + (context.computeOnClient(mc -> roomIsWhole(mc.level)) ? "right" : "wrong"));
	}

	/** Tells a world that is drawn wrong from one that has changed. */
	private static boolean roomIsWhole(Level level) {
		for (BlockPos pos : BlockPos.betweenClosed(4, 249, 4, 12, 254, 12)) {
			boolean empty = pos.getX() % 8 != 4 && pos.getZ() % 8 != 4 && pos.getY() != 249 && !pos.equals(new BlockPos(8, 251, 8));
			BlockState block = level.getBlockState(pos);
			if (pos.getY() == 254 ? !block.is(Blocks.GLASS) : block.isAir() != empty) return false;
		}
		return true;
	}

	/** Counts clearly different pixels in the middle, which leaves out chat, popups, the hotbar and the hand. */
	private static int differences(BufferedImage a, BufferedImage b) {
		int count = 0;
		int w = a.getWidth(), h = a.getHeight();
		for (int y = h * 15 / 100; y < h * 75 / 100; y++) {
			for (int x = w * 30 / 100; x < w * 65 / 100; x++) {
				int p = a.getRGB(x, y), q = b.getRGB(x, y);
				for (int shift = 0; shift < 24; shift += 8) {
					if (Math.abs((p >> shift & 255) - (q >> shift & 255)) > 16) {
						count++;
						break;
					}
				}
			}
		}
		return count;
	}

	/** Walking, looking and zooming still work, in the room of the picture. */
	private void controlsWork() {
		double z = context.computeOnClient(mc -> mc.player.getZ());
		input.holdKeyFor(InputConstants.KEY_W, 5);
		check(context.computeOnClient(mc -> mc.player.getZ()) > z + 0.2, "the player cannot walk");
		float yaw = context.computeOnClient(mc -> mc.player.getYRot());
		// The game ignores the first movement after a screen closes.
		input.moveCursor(1, 0);
		context.waitTick();
		input.moveCursor(200, 0);
		context.waitTicks(2);
		check(context.computeOnClient(mc -> mc.player.getYRot()) > yaw + 5, "the mouse does not turn the player");
		context.runOnClient(mc -> {
			Modules.ZOOM.settings().forEach(Setting::reset);
			Modules.ZOOM.enabled.set(true);
		});
		input.holdKey(PneumonoClient.ZOOM_KEY);
		context.waitFor(mc -> ZoomState.turnScale() < 0.3, 200);
		input.releaseKey(PneumonoClient.ZOOM_KEY);
		context.waitFor(mc -> Math.abs(ZoomState.turnScale() - 1) < 0.01, 200);
	}

	/** Closing the menu saved everything, so the next start reads the same settings. Keeps a copy of the file. */
	private void savedSettings() {
		context.runOnClient(mc -> {
			Path file = FabricLoader.getInstance().getConfigDir().resolve("pneumono.json");
			try {
				Files.copy(file, COPY, StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			Map<String, Object> before = settings();
			loadSettings();
			check(before.equals(settings()), "settings changed by saving and loading: " + before + " became " + settings());
		});
	}

	private static void loadSettings() {
		resetFeatures();
		List<String> problems = new Config(COPY).load(Modules.ALL);
		check(problems.isEmpty(), "saved settings cannot be read: " + problems);
	}

	private static Map<String, Object> settings() {
		Map<String, Object> all = new HashMap<>();
		for (Module m : Modules.ALL) {
			all.put(m.id, m.on());
			for (Setting<?> s : m.settings()) all.put(m.id + "." + s.id, s.get());
			if (m instanceof HudModule hud) all.put(m.id + ".position", hud.position.h() + " " + hud.position.v() + " " + hud.position.dx() + " " + hud.position.dy());
		}
		return all;
	}

	private void reset() {
		context.runOnClient(mc -> resetFeatures());
		defaults = context.computeOnClient(mc -> settings());
		resetGame();
	}

	private static void resetFeatures() {
		for (Module m : Modules.ALL) {
			m.enabled.reset();
			m.settings().forEach(Setting::reset);
			if (m instanceof HudModule hud) hud.position.reset();
		}
	}

	private void resetGame() {
		context.runOnClient(mc -> {
			if (AutoTune.tuned() || AutoTune.lowEnd()) AutoTune.undoAll();
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		bind(PneumonoClient.MENU_KEY, PneumonoClient.MENU_KEY.getDefaultKey());
		if (context.computeOnClient(mc -> !mc.getLanguageManager().getSelected().equals("en_us"))) setLanguage("en_us");
		context.restoreDefaultGameOptions();
		ZoomKey.onC(context);
		// The server only sends as many chunks as the game last asked for.
		context.runOnClient(mc -> mc.options.broadcastOptions());
		input.resizeWindow(854, 480);
		// In this order, because F3 does not count as open while F1 hides it.
		if (context.computeOnClient(Overlay::hidden)) input.pressKey(InputConstants.KEY_F1);
		context.waitTick();
		if (context.computeOnClient(mc -> Game.debugScreen())) input.pressKey(InputConstants.KEY_F3);
		context.waitTick();
		context.waitFor(mc -> !Game.loading(), 2000);
		context.runOnClient(mc -> {
			fpsLimit = mc.options.framerateLimit().get();
			vsync = mc.options.enableVsync().get();
		});
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}

	/** Remembers errors in the log, and also warnings if they are about the client. */
	private static final class LogWatch extends AbstractAppender {
		/** The game writes these without the client too: no internet, no sound card and no mouse pointer on a test machine. */
		private static final Pattern NORMAL = Pattern.compile("(?i)realms|yggdrasil|user properties|profile properties|SoundSystem|GL ERROR|@ Render$|X11: Standard cursor|telemetry|authlib|AccountProfileKeyPairManager|BlockAttachedEntity|resource-pack vulkanmod");
		private final Queue<String> problems = new ConcurrentLinkedQueue<>();

		private LogWatch() {
			super("robot", null, null, false, Property.EMPTY_ARRAY);
		}

		@Override
		public void start() {
			super.start();
			((Logger) LogManager.getRootLogger()).addAppender(this);
		}

		/** It stays ready for use. Another thread may be about to log something, and that would fail with an exception. */
		@Override
		public void stop() {
			((Logger) LogManager.getRootLogger()).removeAppender(this);
		}

		@Override
		public void append(LogEvent event) {
			if (!event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN)) return;
			String text = event.getLevel() + " " + event.getLoggerName() + ": " + event.getMessage().getFormattedMessage();
			boolean ours = text.contains("pneumono");
			if (event.getThrown() != null) {
				text += " " + event.getThrown();
				for (StackTraceElement e : event.getThrown().getStackTrace()) {
					// Everything that is loaded goes through this one, so it says nothing
					if (!e.getClassName().equals(ReloadStep.class.getName())) ours |= e.getClassName().contains("pneumono") || e.getMethodName().contains("pneumono");
				}
			}
			if (!ours && !event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.ERROR)) return;
			if (ours || !NORMAL.matcher(text).find()) problems.add(text);
		}

		private String first() {
			return problems.peek();
		}

		private void clear() {
			problems.clear();
		}
	}
}
