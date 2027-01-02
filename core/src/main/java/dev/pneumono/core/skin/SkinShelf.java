package dev.pneumono.core.skin;

import dev.pneumono.core.WholeFile;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The player's skins, as ordinary pictures in a folder. They can also put some there by hand. A small list next to them has
 * what a picture can't say: whether the arms are slim, and whether it is a favorite.
 */
public final class SkinShelf {
	public record Skin(Path file, String name, SkinImage image, boolean slim, boolean favorite, long time) {
		/** Whether both look the same on a player. */
		public boolean same(SkinImage other, boolean otherSlim) {
			return slim == otherSlim && image.looksLike(other);
		}
	}

	private record Note(boolean slim, boolean favorite) {}

	private static final String LIST = "skins.txt", END = ".png";
	private static final int LONGEST_NAME = 32, MOST = 1000;
	private static final Comparator<Skin> ORDER = Comparator.comparing(Skin::favorite).thenComparingLong(Skin::time).reversed().thenComparing(Skin::name);

	private final Path folder;
	/** By the name of the file. */
	private final Map<String, Note> notes = new TreeMap<>();
	private final Map<String, Skin> skins = new HashMap<>();

	public SkinShelf(Path folder) {
		this.folder = folder;
	}

	/** Reads the folder. Pictures that are no skins are left alone. */
	public synchronized void look() throws IOException {
		notes.clear();
		skins.clear();
		if (!Files.isDirectory(folder)) return;
		try {
			for (String line : Files.readAllLines(folder.resolve(LIST))) {
				String[] parts = line.split("\\|");
				if (parts.length == 3) notes.put(parts[0], new Note(parts[1].equals("slim"), parts[2].equals("favorite")));
			}
		} catch (NoSuchFileException e) {
			// None yet.
		}
		try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
			for (Path file : files) {
				String name = file.getFileName().toString();
				if (skins.size() >= MOST || !name.toLowerCase(Locale.ROOT).endsWith(END) || !Files.isRegularFile(file) || Files.size(file) > SkinImage.MOST_BYTES) continue;
				try {
					SkinImage image = SkinImage.read(Files.readAllBytes(file));
					Note note = notes.getOrDefault(name, new Note(image.slim(), false));
					skins.put(name, skin(file, image, note));
				} catch (IOException e) {
					// Some other picture, or one that just went away.
				}
			}
		}
	}

	private static Skin skin(Path file, SkinImage image, Note note) throws IOException {
		String name = file.getFileName().toString();
		return new Skin(file, name.substring(0, name.length() - END.length()), image, note.slim, note.favorite, Files.getLastModifiedTime(file).toMillis());
	}

	/** Favorites first, and the newest before the others. */
	public synchronized List<Skin> all() {
		List<Skin> all = new ArrayList<>(skins.values());
		all.sort(ORDER);
		return List.copyOf(all);
	}

	/** Keeps a skin, unless one that looks the same is there already. */
	public synchronized Skin add(String name, SkinImage image, boolean slim) throws IOException {
		for (Skin skin : skins.values()) if (skin.same(image, slim)) return skin;
		Files.createDirectories(folder);
		String plain = plain(name);
		Path file = folder.resolve(plain + END);
		for (int i = 2; Files.exists(file); i++) file = folder.resolve(plain + " " + i + END);
		Files.write(file, image.png());
		Note note = new Note(slim, false);
		notes.put(file.getFileName().toString(), note);
		Skin skin = skin(file, image, note);
		skins.put(file.getFileName().toString(), skin);
		save();
		return skin;
	}

	/** Changes the arms or the favorite. Returns the skin as it is now. */
	public synchronized Skin note(Skin skin, boolean slim, boolean favorite) throws IOException {
		String file = skin.file.getFileName().toString();
		Skin now = new Skin(skin.file, skin.name, skin.image, slim, favorite, skin.time);
		skins.put(file, now);
		notes.put(file, new Note(slim, favorite));
		save();
		return now;
	}

	/** Deletes the picture for good. */
	public synchronized void delete(Skin skin) throws IOException {
		Files.deleteIfExists(skin.file);
		String file = skin.file.getFileName().toString();
		skins.remove(file);
		notes.remove(file);
		save();
	}

	private void save() throws IOException {
		StringBuilder text = new StringBuilder();
		// Not those whose picture is gone.
		notes.keySet().retainAll(skins.keySet());
		notes.forEach((file, note) -> text.append(file).append('|').append(note.slim ? "slim" : "wide").append('|').append(note.favorite ? "favorite" : "").append(note.favorite ? "" : "-").append('\n'));
		WholeFile.save(folder.resolve(LIST), text.toString());
	}

	/** A name that every system takes for a file. */
	static String plain(String name) {
		String plain = name.replaceAll("[^A-Za-z0-9 _-]", "").strip();
		if (plain.length() > LONGEST_NAME) plain = plain.substring(0, LONGEST_NAME).strip();
		if (plain.isEmpty()) return "Skin";
		// Windows keeps these names for devices.
		return plain.matches("(?i)con|prn|aux|nul|com\\d|lpt\\d") ? plain + "_" : plain;
	}
}
