package dev.pneumono.client.waypoint;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Waypoints;
import dev.pneumono.core.WholeFile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** One file for each world, in its own folder, so that it goes where the world goes. Servers have theirs in the config folder. */
final class WaypointFiles {
	private static final String NAME = "pneumono-waypoints.json";
	private static final int LONGEST = 100;

	/** Waiting for the disk would stop the picture. One thread, so that the last change is also the last one written. */
	private final ExecutorService writer = Executors.newSingleThreadExecutor(run -> {
		Thread thread = new Thread(run, "waypoint files");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});
	private Path file;
	private Waypoints points;
	private int saved;
	private volatile boolean failed;
	private boolean told;

	static Path of(Minecraft mc) {
		if (mc.getSingleplayerServer() != null) return mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).resolve(NAME);
		ServerData server = mc.getCurrentServer();
		String name = server == null ? String.valueOf(mc.getConnection().getConnection().getRemoteAddress()) : server.isRealm() ? "realm " + server.name : server.ip;
		// The mark at the end keeps two names apart that look the same once their signs are gone.
		String clean = name.toLowerCase(Locale.ROOT), plain = clean.replaceAll("[^a-z0-9.-]", "_");
		if (plain.length() > LONGEST) plain = plain.substring(0, LONGEST);
		return FabricLoader.getInstance().getConfigDir().resolve("pneumono-waypoints").resolve("server_" + plain + (plain.equals(clean) ? "" : "_" + Integer.toHexString(clean.hashCode())) + ".json");
	}

	/** The waypoints in this file, or null for no file. */
	Waypoints open(Path next) {
		// Another dimension of the same world. What was deleted can still come back there.
		if (next != null && next.equals(file)) return points;
		file = next;
		saved = 0;
		return points = next == null ? null : read(next);
	}

	private Waypoints read(Path next) {
		try {
			// What was just changed there may still be on its way to the disk.
			writer.submit(() -> {}).get(5, TimeUnit.SECONDS);
		} catch (Exception e) {
			PneumonoClient.LOGGER.warn("Waypoints are still being saved", e);
		}
		if (!Files.exists(next)) return new Waypoints();
		try {
			return Waypoints.load(Files.readString(next));
		} catch (IOException | RuntimeException e) {
			PneumonoClient.LOGGER.error("Could not read {}, a copy of it stays next to it", next, e);
			try {
				Files.copy(next, next.resolveSibling(next.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException again) {
				PneumonoClient.LOGGER.error("Could not copy it", again);
			}
			return new Waypoints();
		}
	}

	/** Writes what has changed since the last time. */
	void save() {
		if (failed && !told) {
			told = true;
			Game.showNote("Waypoints not saved", "They will be gone after you leave. The disk may be full or read-only.");
		}
		if (points == null || file == null || points.changes() == saved || points.marking()) return;
		saved = points.changes();
		String text = points.save();
		Path to = file;
		writer.execute(() -> {
			try {
				WholeFile.save(to, text);
				failed = false;
			} catch (IOException e) {
				PneumonoClient.LOGGER.error("Could not save {}", to, e);
				failed = true;
			}
		});
	}

	void finish() {
		writer.shutdown();
		try {
			if (!writer.awaitTermination(5, TimeUnit.SECONDS)) PneumonoClient.LOGGER.warn("The waypoints were not saved in time");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
