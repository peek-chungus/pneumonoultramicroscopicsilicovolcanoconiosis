package dev.pneumono.client.start;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.core.ClassArchive;
import dev.pneumono.test.WorldLoadTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import javax.management.JMException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Has Mixin change all classes, as it does when the game closes, and checks that they fit together. With -PstartTest=again, the
 * game is started in the folder of the last test. Then it has to use the classes that were kept, and they have to be the same.
 */
public final class KeptClassesTest implements FabricClientGameTest {
	/** Names that Mixin makes up in every start, with a number of the start or a running number. */
	private static final Pattern MADE_UP = Pattern.compile("\\$md\\$[0-9a-f]{6}\\$[0-9a-f]+$|^(md|fd)[0-9a-f]{6}\\$.*\\$[0-9a-f]+$|^[a-zA-Z]+\\$[a-z]{3}[0-9a-f]{3}\\$");
	private static final Pattern NUMBERS = Pattern.compile("\\$md\\$[0-9a-f]{6}\\$[0-9a-f]+$|^(md|fd)[0-9a-f]{6}(?=\\$)|(?<=\\$)[0-9a-f]+$|(?<=\\$)[a-z]{3}[0-9a-f]{3}(?=\\$)"
			+ "|^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$|(?<=/args/Args\\$)[0-9]+");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.special()) return;
		KeptClasses kept = KeptClasses.installed;
		check(kept != null && kept.fingerprint != null, "this start can't keep any classes");
		jarAddedLate(kept);
		pluginWithInheritedCode(kept);
		boolean again = "again".equals(WorldLoadTest.START);
		if (!again) tooSlowForAnArchive(kept);
		Map<String, byte[]> made = new KeptClassesMaker(kept.mixin, kept.targets).make(again ? KeptClasses.lambdas().keySet() : hosts(), System.nanoTime() + 120_000_000_000L);
		String note = new String(made.remove(KeptClasses.NOTE), StandardCharsets.UTF_8), lambdas = new String(made.remove(KeptClasses.LAMBDAS), StandardCharsets.UTF_8);
		Set<String> refs = Set.of(new String(made.remove(KeptClasses.REFS), StandardCharsets.UTF_8).split("\n"));
		PneumonoClient.LOGGER.info("Kept classes: {}", note);
		check(note.endsWith(": []"), "some classes can't be kept: " + note);
		fitTogether(made, refs);
		if (!again) return;

		check(kept.used, "the second start did not use the classes that the first one kept");
		List<String> different = new ArrayList<>();
		made.forEach((name, bytes) -> {
			// Mixin counts these in the order in which it needs them, so the same number can be another one.
			if (name.startsWith(KeptClassesMaker.ARGS)) return;
			String difference = kept.set.has(name) ? difference(remaining(kept.set.get(name)), bytes) : "not kept";
			if (difference != null) different.add(name + ": " + difference);
		});
		check(kept.set.size() == made.size() + 3 && different.isEmpty(), "kept " + (kept.set.size() - 3) + " classes, now it would be " + made.size() + ". " + different);
		check(remaining(kept.set.get(KeptClasses.LAMBDAS)).length > 0 && Arrays.equals(remaining(kept.set.get(KeptClasses.LAMBDAS)), lambdas.getBytes(StandardCharsets.UTF_8)), "the lambdas are not in the same classes any more");
	}

	private static Set<String> hosts() {
		try {
			long start = System.nanoTime();
			Set<String> hosts = KeptLambdas.hosts(ArchiveRequest.inMemory().get("knot"));
			PneumonoClient.LOGGER.info("Kept classes: found {} classes with lambdas in {} ms", hosts.size(), (System.nanoTime() - start) / 1_000_000);
			check(hosts.size() > 1000, "only " + hosts.size() + " classes with lambdas");
			return hosts;
		} catch (JMException e) {
			throw new AssertionError(e);
		}
	}

	/** Some mods bring their code in a jar that they only add while the game starts, and renew it there. Classes with the old code in them are no good then. */
	private static void jarAddedLate(KeptClasses kept) {
		try {
			Set<Path> others = KeptClasses.jars();
			Path jar = Files.createTempFile("pneumono-late", ".jar");
			jar.toFile().deleteOnExit();
			FabricLauncherBase.getLauncher().addToClassPath(jar);
			long[] starts = new long[3];
			for (int i = 0; i < 3; i++) {
				KeptClasses start = new KeptClasses(kept.mixin, others);
				try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
					zip.putNextEntry(new ZipEntry("code.txt"));
					zip.write(i < 2 ? 1 : 2);
				}
				starts[i] = start.fingerprint();
			}
			check(starts[0] == starts[1], "two starts with the same jars count as different ones");
			check(starts[1] != starts[2], "new code in a jar that a mod adds while the game starts is not noticed");
		} catch (IOException | ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** A game that closes has some seconds to write down its classes for Java's archive. If that is never enough, it must not try again after every game. */
	private static void tooSlowForAnArchive(KeptClasses kept) {
		int tries = 0;
		try {
			// The updater makes this folder before a real game starts.
			Files.createDirectories(ClassArchive.FOLDER);
			for (; tries < 5; tries++) {
				try {
					ArchiveRequest.send(kept, 10_000, System.nanoTime());
					break;
				} catch (IOException e) {
					check(e.getMessage().equals("No time left"), e.toString());
				}
			}
			// The end of this game asks for a real one.
			for (String file : List.of("classes.failed", "classes.txt")) Files.deleteIfExists(ClassArchive.FOLDER.resolve(file));
		} catch (IOException | JMException e) {
			throw new AssertionError(e);
		}
		check(tries == 2, "a computer that is too slow to ask for a class archive tried it after " + tries + " games");
	}

	/** A plugin can change classes as its settings file says. Classes that it changed must not be kept, wherever it has the code from. */
	private static void pluginWithInheritedCode(KeptClasses kept) {
		KeptClassesMaker maker = new KeptClassesMaker(kept.mixin, kept.targets);
		check(!maker.hasCode(new PluginWithoutCode()), "a plugin that only has empty methods counts as one that changes classes");
		check(maker.hasCode(new PluginWithInheritedCode()), "the code that a plugin has from an interface is not noticed");
	}

	private static class PluginWithoutCode implements IMixinConfigPlugin {
		@Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
	}

	private interface CodeForPlugins extends IMixinConfigPlugin {
		@Override default void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
			node.methods.clear();
		}
	}

	private static final class PluginWithInheritedCode implements CodeForPlugins {}

	private static byte[] remaining(ByteBuffer from) {
		byte[] bytes = new byte[from.remaining()];
		from.get(bytes);
		return bytes;
	}

	/** Every name that Mixin made up in one class and that another one uses has to be there, and so does every class that it made. */
	private static void fitTogether(Map<String, byte[]> made, Set<String> refs) {
		Map<String, ClassNode> classes = new HashMap<>();
		made.forEach((name, bytes) -> {
			if (bytes.length == 4) return;
			ClassNode node = new ClassNode();
			new ClassReader(Arrays.copyOfRange(bytes, 4, bytes.length)).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			classes.put(node.name, node);
		});
		Set<String> problems = new TreeSet<>();
		Set<String> known = new HashSet<>();
		int[] names = new int[1];
		for (ClassNode node : classes.values()) {
			for (MethodNode method : node.methods) {
				for (AbstractInsnNode instruction : method.instructions) {
					List<Handle> used = new ArrayList<>();
					if (instruction instanceof MethodInsnNode call) used.add(new Handle(6, call.owner, call.name, call.desc, false));
					if (instruction instanceof FieldInsnNode field) used.add(new Handle(1, field.owner, field.name, field.desc, false));
					if (instruction instanceof InvokeDynamicInsnNode lambda) for (Object argument : lambda.bsmArgs) if (argument instanceof Handle handle) used.add(handle);
					for (Handle use : used) {
						boolean arguments = use.getOwner().replace('/', '.').startsWith(KeptClassesMaker.ARGS) && use.getName().matches("of|\\$[0-9]+");
						if (!arguments && !MADE_UP.matcher(use.getName()).find()) continue;
						names[0]++;
						if (!has(classes, use)) problems.add(node.name + " uses " + use);
					}
				}
			}
			for (String used : ClassFile.uses(Arrays.copyOfRange(made.get(node.name.replace('/', '.')), 4, made.get(node.name.replace('/', '.')).length))) {
				if (known.contains(used) || classes.containsKey(used) || refs.contains(used.replace('/', '.'))) continue;
				if (KeptClassesTest.class.getClassLoader().getResource(used + ".class") != null) known.add(used);
				else if (used.matches(".*\\$[0-9a-f]{32}|org/spongepowered/asm/synthetic/.*") || used.startsWith("com/llamalad7/")) problems.add(node.name + " uses " + used + ", which isn't there");
			}
			if (node.nestHostClass != null && classes.containsKey(node.nestHostClass) && !classes.get(node.nestHostClass).nestMembers.contains(node.name)) problems.add(node.nestHostClass + " does not list " + node.name);
			if (node.name.matches(".*\\$[0-9a-f]{32}") && !classes.containsKey(node.nestHostClass)) problems.add("the class around " + node.name + " is not kept");
		}
		PneumonoClient.LOGGER.info("Kept classes: {} uses of names that Mixin made up", names[0]);
		check(names[0] > 100, "hardly any made-up names, so this test looks for the wrong ones: " + names[0]);
		check(problems.isEmpty(), "kept classes don't fit together: " + problems);
	}

	private static boolean has(Map<String, ClassNode> classes, Handle use) {
		for (ClassNode node = classes.get(use.getOwner()); node != null; node = classes.get(node.superName)) {
			if (node.methods.stream().anyMatch(method -> method.name.equals(use.getName()) && method.desc.equals(use.getDesc()))) return true;
			if (node.fields.stream().anyMatch(field -> field.name.equals(use.getName()) && field.desc.equals(use.getDesc()))) return true;
		}
		return false;
	}

	/** Null if two class files, each behind the checksum of the class it was made from, are the same apart from the made-up numbers in names. */
	private static String difference(byte[] one, byte[] two) {
		if (Arrays.equals(one, two)) return null;
		if (!Arrays.equals(one, 0, 4, two, 0, 4)) return "made from another class";
		if (one.length == 4 || two.length == 4) return "only one of them changed";
		one = Arrays.copyOfRange(one, 4, one.length);
		two = Arrays.copyOfRange(two, 4, two.length);
		ClassReader a = new ClassReader(one), b = new ClassReader(two);
		if (a.getItemCount() != b.getItemCount()) return a.getItemCount() + " and " + b.getItemCount() + " constants";
		for (int i = 1; i < a.getItemCount(); i++) {
			int at = a.getItem(i), other = b.getItem(i);
			if (at == 0 && other == 0) continue;
			int kind = a.readByte(at - 1), size = switch (kind) {
				case 1 -> 0;
				case 7, 8, 16, 19, 20 -> 2;
				case 15 -> 3;
				case 5, 6 -> 8;
				default -> 4;
			};
			if (kind != b.readByte(other - 1) || !Arrays.equals(one, at, at + size, two, other, other + size)) return "constant " + i;
			if (kind == 1 && !NUMBERS.matcher(text(a, one, at)).replaceAll("#").equals(NUMBERS.matcher(text(b, two, other)).replaceAll("#"))) return text(a, one, at) + " and " + text(b, two, other);
		}
		return Arrays.equals(one, a.header, one.length, two, b.header, two.length) ? null : "code";
	}

	private static String text(ClassReader reader, byte[] bytes, int at) {
		return new String(bytes, at + 2, reader.readUnsignedShort(at), StandardCharsets.ISO_8859_1);
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
