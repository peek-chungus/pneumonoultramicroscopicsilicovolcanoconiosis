package dev.pneumono.client.tune;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.gui.MenuScreen;
import dev.pneumono.client.gui.TuneScreen;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.platform.Pc;
import dev.pneumono.core.tune.Hardware;
import dev.pneumono.core.tune.SettingStore;
import dev.pneumono.core.tune.TuneHistory;
import dev.pneumono.core.tune.TuneHistory.Change;
import dev.pneumono.core.tune.TuneHistory.Layer;
import dev.pneumono.core.tune.Tuner;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Suggests video settings for this PC and offers a low-end mode. Nothing changes until the player presses a button, and
 * everything it reads about the PC stays in memory on this PC.
 */
public final class AutoTune {
	/** One setting as shown to the player. */
	public record Line(String name, String before, String after) {}

	/** Tests and benchmarks turn the first launch question off with -Dpneumono.askToTune=false. */
	private static final boolean ASK = !PneumonoClient.BASELINE && !"false".equals(System.getProperty("pneumono.askToTune"));

	private static GameSettings settings;
	private static final TuneHistory HISTORY = new TuneHistory(FabricLoader.getInstance().getConfigDir().resolve("pneumono-tune.json"), new SettingStore() {
		@Override public String get(String id) {
			return settings().get(id);
		}

		@Override public boolean accepts(String id, String value) {
			return settings().accepts(id, value);
		}

		@Override public void set(String id, String value) {
			settings().set(id, value);
		}
	});

	private AutoTune() {}

	/** Created on first use, because the mod starts before the game has its settings. */
	private static GameSettings settings() {
		if (settings == null) settings = new GameSettings();
		return settings;
	}

	public static void load() {
		try {
			HISTORY.load();
		} catch (IOException e) {
			PneumonoClient.LOGGER.warn("Could not read everything auto-tune changed, so some of it cannot be undone", e);
		}
	}

	public static void tick() {
		if (ASK) askOnce();
	}

	/** Shows two things once, the first time the title screen is up: what suits this PC, and after that the settings that most players change. */
	public static void askOnce() {
		if (HISTORY.asked() || !(Game.screen() instanceof TitleScreen title) || Game.loading()) return;
		HISTORY.setAsked();
		saveHistory();
		Game.setScreen(new TuneScreen(MenuScreen.welcome(title)));
	}

	public static Hardware readHardware() {
		int ram = 0;
		try {
			if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) ram = mb(os.getTotalMemorySize());
		} catch (LinkageError e) {
			PneumonoClient.LOGGER.info("This Java cannot tell how much memory the PC has");
		}
		return new Hardware(Pc.gpuName(), Pc.gpuType(), Pc.graphicsApi(), Runtime.getRuntime().availableProcessors(), ram,
				mb(Runtime.getRuntime().maxMemory()), Pc.screenPixels());
	}

	private static int mb(long bytes) {
		return (int) Math.min(Integer.MAX_VALUE, bytes >> 20);
	}

	public static boolean tuned() {
		return HISTORY.active(Layer.AUTO);
	}

	public static boolean lowEnd() {
		return HISTORY.active(Layer.LOW_END);
	}

	public static void tune(Tuner.Level level) {
		// First, so that the player's own settings are compared and not the ones from last time.
		HISTORY.undo(Layer.AUTO);
		HISTORY.apply(Layer.AUTO, Tuner.settings(level, settings()));
		save();
	}

	public static void undoAll() {
		HISTORY.undo(Layer.AUTO);
		save();
	}

	public static void setLowEnd(boolean on) {
		if (on) HISTORY.apply(Layer.LOW_END, Tuner.lowEnd(settings()));
		else HISTORY.undo(Layer.LOW_END);
		save();
	}

	/** What pressing the button would change. */
	public static List<Line> planned(Tuner.Level level) {
		List<Line> lines = new ArrayList<>();
		Tuner.settings(level, settings()).forEach((id, value) -> {
			String now = settings().get(id);
			if (now != null && !now.equals(value)) lines.add(line(id, "now ", now, value));
		});
		return lines;
	}

	/** What is different now because of auto-tune and low-end mode. */
	public static List<Line> changed() {
		List<Line> lines = new ArrayList<>();
		for (Map.Entry<String, Change> e : HISTORY.changes().entrySet()) {
			// Minecraft's preset turns to Custom by itself. Nobody picked that, so it is not listed.
			if (!e.getKey().equals(SettingStore.PRESET)) lines.add(line(e.getKey(), "was ", e.getValue().before(), e.getValue().after()));
		}
		return lines;
	}

	private static Line line(String id, String word, String before, String after) {
		return new Line(settings().name(id), word + settings().show(id, before), settings().show(id, after));
	}

	private static void save() {
		saveHistory();
		Minecraft.getInstance().options.save();
	}

	private static void saveHistory() {
		try {
			HISTORY.save();
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save what auto-tune changed", e);
		}
	}
}
