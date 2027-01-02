package dev.pneumono.client.start;

import dev.pneumono.core.ArchiveMaker;
import dev.pneumono.core.ClassArchive;
import dev.pneumono.core.Fingerprint;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.ClassReader;

import javax.management.JMException;
import javax.management.ObjectName;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * When the game closes, this writes down for {@link ArchiveMaker} which classes the game used, in the way in which the next
 * start will define them: with the changes that {@link KeptClasses} has. Nothing happens unless the Java options name an archive.
 */
final class ArchiveRequest {
	/** Java refuses an archive that was made without the same ones of these. */
	private static final Pattern NEEDED = Pattern.compile("--.*|-XX:[+-](Use|Unlock|ZGen|Compact|Bytecode|EnableJVMCI).*|-XX:ObjectAlignmentInBytes=.*|-Xmx.*|-Xverify.*");
	/** Making an archive, Java takes half a minute to read through 4 MB of signatures, which is what the game's own jar has. */
	private static final int MAX_SIGNATURES = 500_000;
	/**
	 * Making an archive, Java 21 opens each jar on the class path again for each class, and Windows takes a minute for 80 jars. With Prism
	 * the 600 classes that need this are in the last ones, so they are left out, which costs a tenth of a second in each start.
	 */
	private static final int MAX_JARS = Runtime.version().feature() < 25 ? 20 : Integer.MAX_VALUE;
	/** An archive has up to 200 MB, and the old one is still there while a new one is made. With less space than this there is none. */
	private static final long MIN_SPACE = 1L << 30;

	private final KeptClasses kept;
	private final long deadline;
	/** The number of each class in the list. Negative for one that can't be in the archive. */
	private final Map<String, Integer> numbers = new HashMap<>();
	private final StringBuilder list = new StringBuilder();
	private ZipOutputStream jar;

	private ArchiveRequest(KeptClasses kept, long deadline) {
		this.kept = kept;
		this.deadline = deadline;
	}

	/** The game ended well, and its window is gone. */
	static void send(KeptClasses kept, int classes, long deadline) throws IOException, JMException {
		List<String> options = ManagementFactory.getRuntimeMXBean().getInputArguments();
		ClassArchive archive = new ClassArchive(ClassArchive.FOLDER);
		if (!archive.isIn(options) || !Files.isSameFile(FabricLoader.getInstance().getGameDir(), Path.of(""))) return;
		new ArchiveRequest(kept, deadline).send(archive, options, classes);
	}

	private void send(ClassArchive archive, List<String> options, int classes) throws IOException, JMException {
		List<String> needed = new ArrayList<>(options.stream().filter(NEEDED.asMatchPredicate()).toList());
		Fingerprint reason = new Fingerprint().add(kept.fingerprint).add(kept.set.size()).add(System.getProperty("java.class.path"));
		needed.forEach(reason::add);
		String text = Long.toHexString(reason.value());
		if (!archive.wanted(text, ClassArchive.used(), classes) || Files.getFileStore(ClassArchive.FOLDER).getUsableSpace() < MIN_SPACE) return;
		try {
			String jars = write(archive);
			if (!jars.isEmpty()) needed.addAll(List.of("-cp", jars));
			ArchiveMaker.start(archive, text, classes, needed);
		} catch (IOException | JMException | RuntimeException e) {
			archive.giveUp(text, classes);
			throw e;
		}
	}

	/** Returns the class path that Java needs to make the archive. */
	private String write(ClassArchive archive) throws IOException, JMException {
		Map<String, List<String>> loaded = loaded();
		for (String loader : List.of("<bootstrap>", "platform")) {
			for (String name : loaded.getOrDefault(loader, List.of())) if (!numbers.containsKey(name)) line(name, "");
		}
		String jars = fromJars(new LinkedHashSet<>(loaded.getOrDefault("app", List.of())));
		try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(archive.newClasses), 1 << 20))) {
			jar = out;
			out.setMethod(ZipOutputStream.STORED);
			for (String name : loaded.getOrDefault("knot", List.of())) add(name, archive);
			for (String name : kept.madeUp()) add(name.replace('.', '/'), archive);
		}
		Files.writeString(archive.newList, list);
		return jars;
	}

	/**
	 * Lists the classes that Java itself took from the class path of the game. Returns the jars up to the last one with such a class: Java
	 * wants the same jars there as when the archive was made, and allows more after them.
	 */
	private String fromJars(Set<String> names) throws IOException {
		names.removeAll(numbers.keySet());
		String[] jars = System.getProperty("java.class.path").split(File.pathSeparator);
		int needed = 0;
		for (int i = 0; i < Math.min(jars.length, MAX_JARS) && !names.isEmpty() && Files.isRegularFile(Path.of(jars[i])); i++) {
			try (ZipFile jar = new ZipFile(jars[i])) {
				ZipEntry manifest = jar.getEntry("META-INF/MANIFEST.MF");
				if (manifest != null && manifest.getSize() > MAX_SIGNATURES) break;
				for (Iterator<String> left = names.iterator(); left.hasNext(); ) {
					String name = left.next();
					if (jar.getEntry(name + ".class") == null) continue;
					line(name, "");
					left.remove();
					needed = i + 1;
				}
			}
		}
		return String.join(File.pathSeparator, List.of(jars).subList(0, needed));
	}

	private int line(String name, String rest) {
		int number = numbers.size();
		numbers.put(name, number);
		list.append(name).append(" id: ").append(number).append(rest).append('\n');
		return number;
	}

	/** Java wants to know the parents of each class, and they have to come first. */
	private int add(String name, ClassArchive archive) throws IOException {
		Integer known = numbers.get(name);
		if (known != null) return known;
		if (System.nanoTime() > deadline) throw new IOException("No time left");
		byte[] bytes = kept.nextTime(name.replace('/', '.'));
		if (bytes == null) return leaveOut(name);
		ClassReader reader = new ClassReader(bytes);
		int parent = add(reader.getSuperName(), archive);
		StringBuilder rest = new StringBuilder(" super: ").append(parent);
		String[] interfaces = reader.getInterfaces();
		for (int i = 0; i < interfaces.length; i++) {
			int number = add(interfaces[i], archive);
			rest.append(i == 0 ? " interfaces: " : " ").append(number);
			parent = Math.min(parent, number);
		}
		if (parent < 0) return leaveOut(name);
		ZipEntry entry = new ZipEntry(name + ".class");
		entry.setSize(bytes.length);
		CRC32 check = new CRC32();
		check.update(bytes);
		entry.setCrc(check.getValue());
		jar.putNextEntry(entry);
		jar.write(bytes);
		return line(name, rest.append(" source: ").append(archive.newClasses).toString());
	}

	private int leaveOut(String name) {
		numbers.put(name, -1);
		return -1;
	}

	/** The classes with a name of their own, which arrays and lambdas don't have. */
	private static Map<String, List<String>> loaded() throws JMException {
		Map<String, List<String>> loaded = inMemory();
		loaded.values().forEach(names -> names.removeIf(name -> name.contains("/0x")));
		return loaded;
	}

	/** The classes in memory, by the name of the loader they came from. Java only has them as a text, a tree of loaders. */
	static Map<String, List<String>> inMemory() throws JMException {
		String tree = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"), "vmClassloaders",
				new Object[] {new String[] {"show-classes=true"}}, new String[] {String[].class.getName()});
		Map<String, List<String>> loaded = new HashMap<>();
		List<String> names = new ArrayList<>();
		for (String line : (Iterable<String>) tree.lines()::iterator) {
			int loader = line.indexOf("+-- ");
			if (loader >= 0) {
				names = loaded.computeIfAbsent(line.substring(loader + 4).split("[\"@,]+")[line.charAt(loader + 4) == '"' ? 1 : 0].strip(), name -> new ArrayList<>());
				continue;
			}
			String name = line.substring(line.lastIndexOf(' ') + 1);
			// Leaves out arrays and "(119 classes)". Lambdas have a slash and a number behind the name.
			if (!name.isEmpty() && "[|".indexOf(name.charAt(0)) < 0 && !name.endsWith(")") && !name.contains("$Proxy")) names.add(name.replace('.', '/'));
		}
		return loaded;
	}
}
