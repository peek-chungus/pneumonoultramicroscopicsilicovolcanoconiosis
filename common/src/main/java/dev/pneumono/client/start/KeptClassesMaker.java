package dev.pneumono.client.start;

import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.TraceClassVisitor;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.throwables.MixinError;
import org.spongepowered.asm.mixin.transformer.ClassInfo;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Has Mixin change all classes that it would change, whether this start of the game used them or not, for {@link KeptClasses}. */
final class KeptClassesMaker {
	/** Mixin gives such names to the copies that it makes of a mixin's nested classes. */
	private static final Pattern COPY = Pattern.compile("\\$[0-9a-f]{32}$");
	/** Mixin makes classes with these names and a running number, for mixins that change several arguments of a call at once. */
	static final String ARGS = "org.spongepowered.asm.synthetic.args.Args$";
	/**
	 * Plugins with code that only edits the class it is given, so that keeping the result is enough. Each has the checksum of the
	 * version that was read to know that: FerriteCore 8.2.0, which gives a field in StateHolder another type.
	 */
	private static final Map<String, Integer> HARMLESS_PLUGINS = Map.of("malte0811.ferritecore.mixin.config.FerriteMixinConfig", 0xad266a71);

	/** The checksum of the class before, and the class after, or null if nothing changed. */
	private record Made(int check, byte[] result) {}

	private final FabricLauncher launcher = FabricLauncherBase.getLauncher();
	private final IMixinTransformer mixin;
	private final Map<String, List<IMixinInfo>> targets;
	private final Set<String> accessors;
	private final Map<String, Made> made = new HashMap<>();
	/** Classes that Mixin has to do itself in every start. */
	private final Set<String> bad = new HashSet<>();
	/** The classes that Mixin made up for a class, and the ones in the nest of an outermost class. */
	private final Map<String, Set<String>> madeUp = new HashMap<>(), nests = new HashMap<>();
	private final Set<String> refs = new TreeSet<>();
	private final Map<String, Boolean> exists = new HashMap<>(), plugins = new HashMap<>();

	KeptClassesMaker(IMixinTransformer mixin, Map<String, List<IMixinInfo>> targets) {
		this.mixin = mixin;
		this.targets = targets;
		accessors = accessors(mixin);
	}

	/** The interfaces that give mods access to private parts of the game. Mixin changes some of them too. */
	@SuppressWarnings("unchecked")
	private static Set<String> accessors(IMixinTransformer mixin) {
		try {
			for (Object part : (List<?>) KeptClasses.get(KeptClasses.get(mixin, "processor"), "coprocessors")) {
				if (part.getClass().getSimpleName().equals("MixinCoprocessorAccessor")) return ((Map<String, ?>) KeptClasses.get(part, "accessorMixins")).keySet();
			}
			throw new NoSuchFieldException("accessorMixins");
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * For each class, the checksum that it has to have before, and then the class as it is after, unless that is the same. The lambdas of
	 * the hosts get classes too, as far as there is time.
	 */
	Map<String, byte[]> make(Set<String> hosts, long deadline) {
		long start = System.nanoTime();
		Deque<String> todo = new ArrayDeque<>(targets.keySet());
		todo.addAll(accessors);
		for (String name; (name = todo.poll()) != null; ) {
			if (System.nanoTime() > deadline) throw new IllegalStateException("Out of time after " + made.size() + " classes");
			change(name);
			// A copy uses names that Mixin made up for the class it belongs to, so it comes right after it.
			for (String extra : madeUp.getOrDefault(name, Set.of())) if (!made.containsKey(extra)) todo.addFirst(extra);
		}
		nests.forEach(this::completeNest);
		if (!bad.isEmpty()) leaveOut();
		int changed = made.size();
		Map<String, List<String>> lambdas = lambdas(hosts, deadline);
		Map<String, byte[]> all = new HashMap<>();
		made.forEach((name, done) -> all.put(name, done.result == null ? ByteBuffer.allocate(4).putInt(done.check).array()
				: ByteBuffer.allocate(4 + done.result.length).putInt(done.check).put(done.result).array()));
		all.put(KeptClasses.REFS, String.join("\n", refs).getBytes(StandardCharsets.UTF_8));
		all.put(KeptClasses.LAMBDAS, new TreeSet<>(hosts).stream().map(host -> Stream.concat(Stream.of(host), lambdas.getOrDefault(host, List.of()).stream()).collect(Collectors.joining(" ")))
				.collect(Collectors.joining("\n")).getBytes(StandardCharsets.UTF_8));
		all.put(KeptClasses.NOTE, ("using " + changed + " classes that Mixin changed at the end of an earlier game and " + lambdas.values().stream().flatMap(List::stream).distinct().count()
				+ " for lambdas, made in " + (System.nanoTime() - start) / 1_000_000 + " ms. Mixin has to do these itself: " + new TreeSet<>(bad)).getBytes(StandardCharsets.UTF_8));
		return all;
	}

	/** Returns which classes have the lambdas of which other ones. */
	private Map<String, List<String>> lambdas(Set<String> hosts, long deadline) {
		// Mixin can still change a class around another one that it has to do itself.
		Set<String> leftNests = new HashSet<>();
		for (String name : targets.keySet()) if (!made.containsKey(name)) leftNests.add(KeptLambdas.outermost(name));
		for (String name : bad) leftNests.add(KeptLambdas.outermost(name));
		Set<String> kept = new HashSet<>(hosts);
		kept.removeIf(host -> leftNests.contains(KeptLambdas.outermost(host)));
		KeptLambdas lambdas = new KeptLambdas(name -> {
			Made done = made.get(name);
			return done != null && done.result != null ? done.result : done == null && (targets.containsKey(name) || bad.contains(name)) ? null : read(name);
		});
		Map<String, byte[]> classes = lambdas.make(kept, deadline);
		Set<String> added = new HashSet<>();
		lambdas.usedBy.values().forEach(added::addAll);
		classes.forEach((name, bytes) -> made.put(name, new Made(added.contains(name) ? 0 : KeptClasses.check(read(name)), bytes)));
		return lambdas.usedBy;
	}

	private void change(String name) {
		boolean extra = madeUp(name) && !targets.containsKey(name) && !accessors.contains(name);
		byte[] before = extra ? null : read(name);
		if (before == null && !extra) return;
		List<IMixinInfo> mixins = targets.getOrDefault(name, List.of());
		byte[] after = null;
		if (mixins.stream().noneMatch(info -> hasCode(info.getConfig().getPlugin()))) {
			try {
				after = mixin.transformClassBytes(name, name, before);
			} catch (RuntimeException | LinkageError | MixinError e) {
				EarlyStart.LOGGER.debug("Quick start can't keep {}", name, e);
			}
		}
		// If its mixins changed nothing, they failed. Then the log has to say so in every start.
		if (after == null || after == before && !mixins.isEmpty()) {
			bad.add(name);
			return;
		}
		made.put(name, new Made(KeptClasses.check(before), after == before ? null : after));
		if (after == before) return;
		if (extra && !name.startsWith(ARGS)) nests.computeIfAbsent(dots(ClassFile.nestHost(after)), host -> new HashSet<>()).add(name);
		Set<String> uses = ClassFile.uses(after);
		if (before != null) uses.removeAll(ClassFile.uses(before));
		for (String used : uses) {
			String dots = dots(used);
			if (KeptClasses.refType(dots) != null) refs.add(dots);
			else if (exists.computeIfAbsent(used, file -> getClass().getClassLoader().getResource(file + ".class") != null)) continue;
			else if (madeUp(dots)) madeUp.computeIfAbsent(name, n -> new HashSet<>()).add(dots);
			else bad.add(name);
		}
	}

	private static boolean madeUp(String name) {
		return name.startsWith(ARGS) || COPY.matcher(name).find();
	}

	private byte[] read(String name) {
		try {
			return launcher.getClassByteArray(name, true);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String dots(String name) {
		return name.replace('/', '.');
	}

	/** Classes of one nest can only use each other's private parts if the outermost one lists them all. Mixin adds the copies if it changes that one last. */
	private void completeNest(String host, Set<String> members) {
		byte[] before = read(host);
		if (before == null || bad.contains(host)) {
			bad.add(host);
			return;
		}
		Made old = made.get(host);
		Set<String> names = new HashSet<>();
		for (String member : members) names.add(member.replace('.', '/'));
		made.put(host, new Made(KeptClasses.check(before), ClassFile.addNestMembers(old == null || old.result == null ? before : old.result, names)));
	}

	/** Classes can use names that Mixin made up for each other, so a class that is left out takes along all that it could share names with. */
	private void leaveOut() {
		// Mixin counts these from one again in every start, so either it makes all of them or none.
		for (String name : made.keySet()) if (name.startsWith(ARGS)) bad.add(name);
		Map<String, Set<String>> targetsOf = new HashMap<>();
		targets.forEach((target, mixins) -> mixins.forEach(info -> targetsOf.computeIfAbsent(info.getClassName(), name -> new HashSet<>()).add(target)));
		List<Set<String>> together = new ArrayList<>();
		targets.forEach((target, mixins) -> {
			Set<String> group = new HashSet<>(madeUp.getOrDefault(target, Set.of()));
			group.add(target);
			for (ClassInfo parent = ClassInfo.forName(target); parent != null; parent = parent.getSuperClass()) if (targets.containsKey(parent.getClassName())) group.add(parent.getClassName());
			for (IMixinInfo info : mixins) {
				if (accessors.contains(info.getClassName())) group.add(info.getClassName());
				for (ClassInfo parent = ClassInfo.forName(info.getClassName()).getSuperClass(); parent != null; parent = parent.getSuperClass()) group.addAll(targetsOf.getOrDefault(parent.getClassName(), Set.of()));
			}
			together.add(group);
		});
		nests.forEach((host, members) -> {
			Set<String> group = new HashSet<>(members);
			group.add(host);
			together.add(group);
		});
		boolean more = true;
		while (more) {
			more = false;
			for (Set<String> group : together) if (!Collections.disjoint(group, bad)) more |= bad.addAll(group);
		}
		made.keySet().removeAll(bad);
	}

	/** Whether a plugin does something of its own when Mixin changes a class. It would not get to do that for a kept class. */
	boolean hasCode(IMixinConfigPlugin plugin) {
		return plugin != null && plugins.computeIfAbsent(plugin.getClass().getName(), type -> hasCode(type, "preApply") || hasCode(type, "postApply"));
	}

	private boolean hasCode(String type, String method) {
		byte[] bytes = read(type);
		if (bytes == null) return true;
		ClassNode node = new ClassNode();
		new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		for (MethodNode candidate : node.methods) {
			if (!candidate.name.equals(method)) continue;
			boolean code = false;
			for (AbstractInsnNode instruction : candidate.instructions) code |= instruction.getOpcode() >= 0 && instruction.getOpcode() != Opcodes.RETURN;
			return code && !Integer.valueOf(checksum(node)).equals(HARMLESS_PLUGINS.get(type));
		}
		return Stream.concat(Stream.of(node.superName), node.interfaces.stream()).anyMatch(parent -> !parent.startsWith("java/") && hasCode(dots(parent), method));
	}

	/** Of what the class says and does, however the file is laid out. */
	private static int checksum(ClassNode node) {
		StringWriter text = new StringWriter();
		node.accept(new TraceClassVisitor(new PrintWriter(text)));
		return KeptClasses.check(text.toString().getBytes(StandardCharsets.UTF_8));
	}
}
