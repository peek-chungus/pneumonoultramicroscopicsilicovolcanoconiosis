package dev.pneumono.client.start;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.test.WorldLoadTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The list of what is in which jar has to give every class that Fabric Loader would find without it. */
public final class JarsAheadTest implements FabricClientGameTest {
	private static final String MANIFEST = "META-INF/MANIFEST.MF";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.special()) return;
		try {
			Path folder = Files.createTempDirectory("pneumono jars #1 [a] 100% + b");
			ownJars(folder);
			try (Stream<Path> files = Files.walk(folder)) {
				for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
			}
			sameAsInGame();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void ownJars(Path folder) throws IOException {
		Path one = folder.resolve("one.jar"), two = folder.resolve("two.jar"), names = folder.resolve("names others.jar"), last = folder.resolve("last.jar"), missing = folder.resolve("missing.jar"), wrapped = folder.resolve("wrapped.jar"), classes = folder.resolve("classes");
		jar(one, Map.of("a/A.class", "first A", "a/B.class", "B", "picture.png", "no class"));
		jar(two, Map.of("a/A.class", "second A", "a/C.class", "C", MANIFEST, "Manifest-Version: 1.0\nMulti-Release: true\n\n", "META-INF/versions/9/a/C.class", "C for new Javas", "META-INF/versions/99/a/C.class", "C for the future"));
		jar(names, Map.of("a/D.class", "D", MANIFEST, "Manifest-Version: 1.0\nclass-path: last.jar\n\nName: a/D.class\nClass-Path: no.jar\n\n"));
		jar(last, Map.of("a/E.class", "E"));
		jar(missing, Map.of("a/G.class", "G", MANIFEST, "Manifest-Version: 1.0\nClass-Path: gone.jar sub/gone%20too.jar\n\n"));
		// A long line goes on in the next one.
		jar(wrapped, Map.of("a/H.class", "H", MANIFEST, "Manifest-Version: 1.0\nClass-Path: gone.jar la\n st.jar\nCreated-By: us\n\n"));
		Files.createDirectories(classes.resolve("a"));
		Files.writeString(classes.resolve("a/F.class"), "F");
		Files.writeString(classes.resolve("a/A.class"), "third A");

		JarList list = new JarList();
		check(text(list, "a/A.class") == null, "an empty list has a class");
		check(list.add(url(one)) && list.add(url(two)) && list.add(url(classes)), "the list ends too early");
		check("first A".equals(text(list, "a/A.class")), "the first jar with a class has to win, but it was " + text(list, "a/A.class"));
		check("B".equals(text(list, "a/B.class")) && "F".equals(text(list, "a/F.class")), "a class is missing");
		check("C for new Javas".equals(text(list, "a/C.class")), "the wrong one for this Java: " + text(list, "a/C.class"));
		check(list.read("picture.png") == null && list.read("a/D.class") == null, "the list has more than classes");
		check(!list.add(url(names)) && "D".equals(text(list, "a/D.class")), "Java looks in the jars that this one names before it goes on, and the list doesn't know that");
		check(list.add(url(missing)) && "G".equals(text(list, "a/G.class")), "Java skips jars that aren't there, so the list can go on");
		check(!list.add(url(wrapped)), "the end of a long line is missing");
		check(!list.add(java.net.URI.create("jar:" + url(one) + "!/").toURL()), "only files can be in the list");

		// The same, with something wrong in the middle of a class that isn't compressed, so that only the checksum tells.
		byte[] bytes = Files.readAllBytes(last);
		int at = new String(bytes, StandardCharsets.ISO_8859_1).indexOf("a/E.classE");
		check(at > 0, "the jar for this test is not as expected");
		bytes[at + 9] = 'X';
		Files.write(last, bytes);
		JarList damaged = new JarList();
		check(damaged.add(url(last)) && damaged.files().contains("a/E.class") && damaged.read("a/E.class") == null, "a damaged class is used");
		try {
			damaged.add(url(folder.resolve("gone.jar")));
			throw new AssertionError("a jar that isn't there is in the list");
		} catch (IOException e) {
			// As it should be.
		}
		for (JarList done : List.of(list, damaged)) done.close();
	}

	private static String text(JarList list, String file) {
		byte[] bytes = list.read(file);
		return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
	}

	private static URL url(Path file) throws IOException {
		return file.toUri().toURL();
	}

	/** Not compressed, as some mods have their classes. */
	private static void jar(Path file, Map<String, String> files) throws IOException {
		try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
			zip.setMethod(ZipOutputStream.STORED);
			// Java only looks at the manifest if it is one of the first files.
			for (String name : files.keySet().stream().sorted(java.util.Comparator.comparing((String name) -> !name.equals(MANIFEST)).thenComparing(name -> name)).toList()) {
				byte[] bytes = files.get(name).getBytes(StandardCharsets.UTF_8);
				ZipEntry entry = new ZipEntry(name);
				entry.setSize(bytes.length);
				CRC32 check = new CRC32();
				check.update(bytes);
				entry.setCrc(check.getValue());
				zip.putNextEntry(entry);
				zip.write(bytes);
			}
		}
	}

	/** With the jars of this game. Every seventh class is enough to find a jar in the wrong place. */
	private static void sameAsInGame() throws IOException {
		int read = JarsAhead.read();
		check(read > 5000, "only " + read + " classes were read straight from their jars");
		URLClassLoader loader = (URLClassLoader) JarsAheadTest.class.getClassLoader().getParent();
		JarList list = new JarList();
		int jars = 0, same = 0, number = 0;
		for (URL url : loader.getURLs()) {
			jars++;
			if (!list.add(url)) break;
		}
		for (String file : list.files()) {
			if (number++ % 7 != 0) continue;
			try (InputStream in = loader.getResourceAsStream(file)) {
				check(in != null && Arrays.equals(in.readAllBytes(), list.read(file)), file + " is another one than Java finds");
			}
			same++;
		}
		list.close();
		PneumonoClient.LOGGER.info("Jars ahead: read {} classes in this start. {} of {} classes in {} of {} jars compared", read, same, list.files().size(), jars, loader.getURLs().length);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
