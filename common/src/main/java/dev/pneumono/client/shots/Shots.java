package dev.pneumono.client.shots;

import dev.pneumono.client.PneumonoClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** The player's screenshots, the newest first, and which of them are favorites. The names of those are in a file, one on each line. Render thread only. */
public final class Shots {
	private static final Path FAVORITES = FabricLoader.getInstance().getConfigDir().resolve("pneumono-favorite-screenshots.txt");
	private static final Comparator<Shot> NEWEST = Comparator.comparingLong(Shot::time).reversed().thenComparing(Shot::name, Comparator.reverseOrder());

	private static List<Shot> all = List.of();
	private static Set<String> favorites;
	private static boolean looking;
	private static boolean found;
	/** Goes up with every change. */
	private static int version;

	private Shots() {}

	public static Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve(Screenshot.SCREENSHOT_DIR);
	}

	public static List<Shot> all() {
		return all;
	}

	/** Whether the folder was read at least once. */
	public static boolean found() {
		return found;
	}

	public static int version() {
		return version;
	}

	/** Reads the folder in the background, because it can have thousands of files. */
	public static void look() {
		if (looking) return;
		looking = true;
		Path folder = folder();
		Util.ioPool().execute(() -> {
			List<Shot> shots = new ArrayList<>();
			try {
				// Windows gives the times together with the names, so no file has to be opened.
				if (Files.isDirectory(folder)) Files.walkFileTree(folder, Set.of(), 1, new SimpleFileVisitor<>() {
					@Override
					public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
						if (attributes.isRegularFile() && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) shots.add(new Shot(file, attributes.lastModifiedTime().toMillis()));
						return FileVisitResult.CONTINUE;
					}

					@Override
					public FileVisitResult visitFileFailed(Path file, IOException e) {
						return FileVisitResult.CONTINUE;
					}
				});
			} catch (IOException e) {
				PneumonoClient.LOGGER.warn("Could not read {}", folder, e);
			}
			shots.sort(NEWEST);
			Minecraft.getInstance().execute(() -> {
				looking = false;
				found = true;
				// Pressing the key while the folder was being read adds one that may not be in the list.
				for (Shot shot : all) if (shots.stream().noneMatch(s -> s.file().equals(shot.file())) && Files.exists(shot.file())) shots.add(shot);
				shots.sort(NEWEST);
				if (shots.equals(all)) return;
				all = List.copyOf(shots);
				version++;
			});
		});
	}

	/** A new one was just saved. */
	public static Shot taken(Path file) {
		long time;
		try {
			time = Files.getLastModifiedTime(file).toMillis();
		} catch (IOException e) {
			time = System.currentTimeMillis();
		}
		Shot shot = new Shot(folder().resolve(file.getFileName()), time);
		List<Shot> shots = new ArrayList<>(all);
		shots.removeIf(s -> s.file().equals(shot.file()));
		shots.add(shot);
		shots.sort(NEWEST);
		all = List.copyOf(shots);
		version++;
		return shot;
	}

	/** Deletes the file for good. Returns whether it is gone. */
	public static boolean delete(Shot shot) {
		try {
			Files.delete(shot.file());
		} catch (NoSuchFileException e) {
			// The player did it outside of the game.
		} catch (IOException e) {
			PneumonoClient.LOGGER.warn("Could not delete {}", shot.file(), e);
			return false;
		}
		all = all.stream().filter(s -> !s.equals(shot)).toList();
		version++;
		if (favorite(shot)) toggleFavorite(shot);
		return true;
	}

	private static Set<String> favorites() {
		if (favorites != null) return favorites;
		favorites = new TreeSet<>();
		try {
			if (Files.exists(FAVORITES)) Files.readAllLines(FAVORITES).stream().filter(name -> !name.isBlank()).forEach(favorites::add);
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not read {}", FAVORITES, e);
		}
		return favorites;
	}

	public static boolean favorite(Shot shot) {
		return favorites().contains(shot.name());
	}

	/** Returns whether it could be saved. */
	public static boolean toggleFavorite(Shot shot) {
		if (!favorites().remove(shot.name())) favorites().add(shot.name());
		version++;
		try {
			Files.createDirectories(FAVORITES.getParent());
			Files.write(FAVORITES, favorites());
			return true;
		} catch (IOException e) {
			PneumonoClient.LOGGER.error("Could not save {}", FAVORITES, e);
			return false;
		}
	}
}
