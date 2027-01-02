package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.pneumono.core.FrameStats;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Spins the camera at a fixed speed without an FPS limit or VSync, and saves the result. The player's options stay as they are,
 * so nothing has to be brought back, not even after a crash. Singleplayer only.
 */
public final class Benchmark {
	/** The game's own number for this. */
	public static final int NO_LIMIT = 260;
	private static final long WARM_UP = 5_000_000_000L;
	private static final long LENGTH = 30_000_000_000L;
	private static final FrameStats STATS = new FrameStats(200_000);
	private static boolean running;
	private static long start;
	private static float startYaw;
	private static float yaw;

	private Benchmark() {}

	public static boolean running() {
		return running;
	}

	/** Returns why it cannot start, or null when it did. */
	public static String start(Minecraft minecraft) {
		if (running) return "A benchmark is already running";
		if (minecraft.player == null || !minecraft.hasSingleplayerServer()) return "The benchmark only runs in singleplayer";
		STATS.clear();
		startYaw = yaw = minecraft.player.getYRot();
		start = System.nanoTime();
		running = true;
		Game.vsyncChanged();
		PneumonoClient.LOGGER.info("Benchmark running for {} seconds", (WARM_UP + LENGTH) / 1_000_000_000L);
		return null;
	}

	static void onFrame(long now, long frame) {
		if (!running) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || Game.screen() != null) return;
		long elapsed = now - start;
		yaw = startYaw + (float) (elapsed / 1e9 * 36);
		if (elapsed > WARM_UP) STATS.record(frame);
	}

	/** Where the camera looks instead of where the player looks. The player never turns, so nothing has to be turned back. */
	public static float yaw(float normal) {
		return running ? yaw : normal;
	}

	public static float pitch(float normal) {
		return running ? 10 : normal;
	}

	static void tick(Minecraft minecraft) {
		if (!running) return;
		boolean interrupted = minecraft.player == null || Game.screen() != null;
		long left = WARM_UP + LENGTH - (System.nanoTime() - start);
		if (!interrupted && left > 0) {
			Game.showStatus("Benchmark: " + (left / 1_000_000_000L + 1) + " s left. Press Esc to stop it");
			return;
		}
		stop();
		Game.showStatus("");
		if (interrupted) {
			say("Benchmark stopped early, so nothing was saved");
			return;
		}
		FrameStats.Summary result = STATS.summarize();
		say(String.format(Locale.ROOT, "Benchmark: %.0f FPS average, %.0f FPS 1%% low, slowest frame %.1f ms",
				result.averageFps(), result.onePercentLow(), result.worstFrameMs()));
		try {
			Path file = save(minecraft, result);
			say("Saved to " + file);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save benchmark", e);
			say("Could not save the benchmark: " + e.getMessage());
		}
	}

	/** Whether VSync is on right now. Ask this and not the option. */
	public static boolean vsync() {
		return !running && Minecraft.getInstance().options.enableVsync().get();
	}

	static void stop() {
		if (!running) return;
		running = false;
		Game.vsyncChanged();
	}

	private static Path save(Minecraft minecraft, FrameStats.Summary result) throws IOException {
		JsonObject json = new JsonObject();
		json.addProperty("mode", PneumonoClient.BASELINE ? "baseline" : "client");
		json.addProperty("averageFps", result.averageFps());
		json.addProperty("onePercentLowFps", result.onePercentLow());
		json.addProperty("slowestFrameMs", result.worstFrameMs());
		json.addProperty("frames", result.frames());
		json.addProperty("renderDistance", minecraft.options.getEffectiveRenderDistance());
		json.addProperty("width", minecraft.getWindow().getWidth());
		json.addProperty("height", minecraft.getWindow().getHeight());
		json.addProperty("sodium", FabricLoader.getInstance().isModLoaded("sodium"));
		json.addProperty("shaders", Modules.SHADERS.running());
		json.addProperty("lastWorldLoadSeconds", WorldLoadTimer.lastSeconds());
		json.addProperty("os", System.getProperty("os.name"));
		json.addProperty("java", System.getProperty("java.version"));
		Path dir = Files.createDirectories(FabricLoader.getInstance().getGameDir().resolve("pneumono-benchmarks"));
		Path file = dir.resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".json");
		Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json));
		return file;
	}

	private static void say(String text) {
		PneumonoClient.LOGGER.info(text);
		Game.showMessage(text);
	}
}
