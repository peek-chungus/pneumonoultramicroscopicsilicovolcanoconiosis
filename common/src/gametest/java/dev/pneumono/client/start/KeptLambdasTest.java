package dev.pneumono.client.start;

import dev.pneumono.client.PneumonoClient;
import dev.pneumono.test.WorldLoadTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The classes for lambdas have to do exactly what Java's own do. And in the second start, everything that the ones of the game call has to be there. */
public final class KeptLambdasTest implements FabricClientGameTest {
	private static final String SAMPLES = LambdaSamples.class.getName();
	/** Lambdas in the samples that Java has to do itself: three that need a wider number, one that can be saved and one with a second method. */
	private static final int LEFT = 5;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.special()) return;
		try {
			sameAsJava();
			notInTime();
			if ("again".equals(WorldLoadTest.START)) everythingIsThere();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void sameAsJava() throws ReflectiveOperationException {
		List<String> java = LambdaSamples.run();
		// Java names its classes for lambdas after the ones that use them.
		check(KeptLambdas.hosts(List.of("net/minecraft/Some$One$$Lambda/0x00007f0001", "net/minecraft/Some", "org/other/Mod$$Lambda/0x00007f0002")).equals(Set.of("net.minecraft.Some$One")), "the classes with lambdas are not found");
		Set<String> nest = new TreeSet<>();
		for (Class<?> type : LambdaSamples.class.getNestMembers()) nest.add(type.getName());
		KeptLambdas lambdas = new KeptLambdas(KeptLambdasTest::read);
		Map<String, byte[]> made = lambdas.make(nest, Long.MAX_VALUE);
		check(same(made, new KeptLambdas(KeptLambdasTest::read).make(nest, Long.MAX_VALUE)), "making the classes twice gives different ones");
		ClassLoader own = new ClassLoader(KeptLambdasTest.class.getClassLoader()) {
			@Override
			protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
				synchronized (getClassLoadingLock(name)) {
					if (!name.startsWith(SAMPLES)) return super.loadClass(name, resolve);
					Class<?> known = findLoadedClass(name);
					byte[] bytes = known != null ? null : made.containsKey(name) ? made.get(name) : read(name);
					return known != null ? known : defineClass(name, bytes, 0, bytes.length);
				}
			}
		};
		Object ours = own.loadClass(SAMPLES).getMethod("run").invoke(null);
		for (int i = 0; i < java.size(); i++) check(i < ((List<?>) ours).size() && java.get(i).equals(((List<?>) ours).get(i)), "a lambda does something else than Java's. Java: " + java + ", ours: " + ours);
		check(java.equals(ours), "more lambdas ran than with Java: " + ours);

		int left = 0, alone = 0, groups = 0;
		for (String name : made.keySet()) {
			if (!name.contains("$$P")) continue;
			groups++;
			check(own.loadClass(name).getNestHost() == own.loadClass(SAMPLES), name + " can't use the private parts of the classes that it is for");
		}
		for (String name : nest) for (String lambda : lambdas(made.containsKey(name) ? made.get(name) : read(name))) if (lambda.startsWith("?")) left++; else alone++;
		PneumonoClient.LOGGER.info("Kept lambdas: {} classes for the samples, {} lambdas left to Java and {} that are the only ones of their kind", groups, left, alone);
		check(groups >= 15 && left == LEFT, "the samples got " + groups + " classes, and Java has to do " + left + " lambdas");
	}

	private static boolean same(Map<String, byte[]> one, Map<String, byte[]> other) {
		return one.keySet().equals(other.keySet()) && one.keySet().stream().allMatch(name -> Arrays.equals(one.get(name), other.get(name)));
	}

	/** The lambdas that Java still has to make for this class. The ones that we can't make begin with a question mark. */
	private static List<String> lambdas(byte[] bytes) {
		KeptLambdas lambdas = new KeptLambdas(KeptLambdasTest::read);
		ClassNode node = node(bytes);
		List<String> found = new ArrayList<>();
		for (MethodNode method : node.methods) {
			for (AbstractInsnNode instruction : method.instructions) {
				if (instruction instanceof InvokeDynamicInsnNode call && call.bsm.getOwner().endsWith("/LambdaMetafactory")) found.add((lambdas.lambda(node, method, call) == null ? "?" : "") + call.name + call.desc);
			}
		}
		return found;
	}

	/** On a slow computer some lambdas are left to Java. What is there by then has to be whole. */
	private static void notInTime() {
		KeptLambdas lambdas = new KeptLambdas(KeptLambdasTest::read);
		check(lambdas.make(Set.of(SAMPLES), System.nanoTime() - 1).isEmpty() && lambdas.usedBy.isEmpty(), "classes were made after the deadline");
	}

	/** Loads all of the game's new classes and looks for everything that they call, in the way in which Java does. */
	private static void everythingIsThere() throws ReflectiveOperationException {
		KeptClasses kept = KeptClasses.installed;
		Map<String, List<String>> all = KeptClasses.lambdas();
		Set<String> problems = new TreeSet<>();
		Set<String> groups = new TreeSet<>();
		int calls = 0;
		ClassLoader loader = KeptLambdasTest.class.getClassLoader();
		for (Map.Entry<String, List<String>> user : all.entrySet()) {
			for (String name : user.getValue()) {
				Class<?> type = Class.forName(name, true, loader);
				if (!type.isNestmateOf(Class.forName(user.getKey(), false, loader))) problems.add(name + " can't use the private parts of " + user.getKey());
				if (!groups.add(name)) continue;
				MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
				ByteBuffer bytes = kept.set.get(name).position(4).slice();
				byte[] copy = new byte[bytes.remaining()];
				bytes.get(copy);
				for (MethodNode method : node(copy).methods) {
					for (AbstractInsnNode instruction : method.instructions) {
						if (!(instruction instanceof MethodInsnNode call) || call.name.equals("<init>") && call.owner.equals("java/lang/Record")) continue;
						calls++;
						try {
							find(lookup, call, loader);
						} catch (ReflectiveOperationException | LinkageError e) {
							problems.add(name + " can't call " + call.owner + "." + call.name + call.desc + ": " + e);
						}
					}
				}
			}
		}
		PneumonoClient.LOGGER.info("Kept lambdas: {} classes of the game have them, in {} new classes with {} calls", all.size(), groups.size(), calls);
		check(problems.isEmpty(), "kept lambdas don't fit the game: " + problems);
		check(all.size() > 1000 && groups.size() > 1000, "only " + groups.size() + " classes for the lambdas of " + all.size());
	}

	private static void find(MethodHandles.Lookup lookup, MethodInsnNode call, ClassLoader loader) throws ReflectiveOperationException {
		Class<?> owner = Class.forName(Type.getObjectType(call.owner).getClassName(), false, loader);
		MethodType type = MethodType.fromMethodDescriptorString(call.desc, loader);
		if (owner.isInterface() != call.itf) throw new NoSuchMethodException(owner + (call.itf ? " is no interface" : " is an interface"));
		if (call.name.equals("<init>")) lookup.findConstructor(owner, type);
		else if (call.getOpcode() == Opcodes.INVOKESTATIC) lookup.findStatic(owner, call.name, type);
		else lookup.findVirtual(owner, call.name, type);
	}

	private static ClassNode node(byte[] bytes) {
		ClassNode node = new ClassNode();
		new ClassReader(bytes).accept(node, 0);
		return node;
	}

	private static byte[] read(String name) {
		try (InputStream in = KeptLambdasTest.class.getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
			return in == null ? null : in.readAllBytes();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void check(boolean ok, String problem) {
		if (!ok) throw new AssertionError(problem);
	}
}
