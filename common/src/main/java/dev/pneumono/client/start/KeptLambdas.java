package dev.pneumono.client.start;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Java writes a small class for every lambda when the game first gets to it. A start needs 11000 of them, which takes an eighth of the
 * time. This writes them down for the next start as ordinary classes, with some lambdas in each, for {@link KeptClasses}. They do exactly
 * the same as Java's: they are for the same interface, and call the same method with the same conversions.
 */
final class KeptLambdas implements Opcodes {
	/** Fewer lambdas than this in a class aren't worth it, because the class has to be loaded too. */
	private static final int FEW = 2;
	/** Java can translate longer methods too, but it no longer puts them into the code that calls them. */
	private static final int MAX_BYTES = 300;
	private static final Type OBJECT = Type.getObjectType("java/lang/Object");
	private static final String FACTORY = "java/lang/invoke/LambdaMetafactory";
	/** What makes a lambda with values from around it. No method that is written in Java can have this name. */
	private static final String MAKER = "new";
	/** Behind the name of the outermost class and before a number. */
	private static final String NAME = "$$P";

	/** One lambda in the code of a class. "method" is the one that whoever gets the lambda will call, and "exact" has its types here. */
	record Lambda(MethodNode where, InvokeDynamicInsnNode call, Handle code, Type method, Type exact, Type[] captured) {}

	/**
	 * The lambdas of one nest of classes that can share a class are for the same interface and keep the same kinds of values from around
	 * them. So an object of the shared class has only one more number in it than one of Java's.
	 */
	private record Kind(String type, String name, String descriptor, List<Type> captured) {
		static Kind of(Lambda lambda) {
			return new Kind(Type.getReturnType(lambda.call.desc).getInternalName(), lambda.call.name, lambda.method.getDescriptor(), Stream.of(lambda.captured).map(KeptLambdas::plain).toList());
		}

		/** What it takes to make one: the values from around it, and the number that says which of the lambdas it is. */
		String factory(String result) {
			return "(" + captured.stream().map(Type::getDescriptor).collect(Collectors.joining()) + "I)" + result;
		}
	}

	private final Function<String, byte[]> read;
	/** Whether everyone may call a method of a class in another package, by the name of both. */
	private final Map<String, Boolean> open = new ConcurrentHashMap<>();
	/** For every class that uses some of the new ones, their names. */
	final Map<String, List<String>> usedBy = new ConcurrentSkipListMap<>();

	/** "read" gives a class as it will be in the next start, or null if that isn't known. All names have dots. */
	KeptLambdas(Function<String, byte[]> read) {
		this.read = read;
	}

	/** The classes of the game whose lambdas Java has made, from the names of all classes in memory. */
	static Set<String> hosts(Collection<String> loaded) {
		Set<String> hosts = new TreeSet<>();
		for (String name : loaded) {
			int at = name.indexOf("$$Lambda/");
			if (at > 0 && (name.startsWith("net/minecraft/") || name.startsWith("com/mojang/"))) hosts.add(name.substring(0, at).replace('/', '.'));
		}
		return hosts;
	}

	/** Returns all new classes, and the ones that use them instead of Java's. What isn't done by the deadline is left to Java. */
	Map<String, byte[]> make(Set<String> hosts, long deadline) {
		Map<String, Set<String>> nests = new TreeMap<>();
		for (String host : hosts) nests.computeIfAbsent(outermost(host), nest -> new TreeSet<>()).add(host);
		Map<String, byte[]> made = new ConcurrentHashMap<>();
		nests.entrySet().parallelStream().forEach(nest -> {
			if (System.nanoTime() < deadline) nest(nest.getKey().replace('.', '/'), nest.getValue(), made);
		});
		return made;
	}

	static String outermost(String name) {
		int nested = name.indexOf('$', 1);
		return nested < 0 ? name : name.substring(0, nested);
	}

	/** All classes of a nest may use each other's private parts, and so may the new ones, because the outermost class lists them. */
	private void nest(String outer, Set<String> hosts, Map<String, byte[]> made) {
		Map<String, ClassNode> nodes = new LinkedHashMap<>();
		for (String name : hosts) {
			ClassNode node = parse(name);
			if (node != null && nest(node).equals(outer) && (node.version & 0xffff) >= V11) nodes.put(node.name, node);
		}
		ClassNode host = nodes.containsKey(outer) ? nodes.get(outer) : parse(outer.replace('/', '.'));
		if (host == null || !nest(host).equals(outer) || (host.version & 0xffff) < V11) return;
		Map<Kind, List<Lambda>> kinds = new LinkedHashMap<>();
		Map<Lambda, String> hostOf = new HashMap<>();
		for (ClassNode node : nodes.values()) {
			for (MethodNode method : node.methods) {
				for (AbstractInsnNode instruction : method.instructions) {
					Lambda lambda = lambda(node, method, instruction);
					if (lambda == null) continue;
					hostOf.put(lambda, node.name);
					kinds.computeIfAbsent(Kind.of(lambda), kind -> new ArrayList<>()).add(lambda);
				}
			}
		}
		List<String> members = new ArrayList<>();
		Map<String, Set<String>> uses = new HashMap<>();
		uses.put(outer, new LinkedHashSet<>());
		kinds.forEach((kind, lambdas) -> {
			for (int from = 0; from < lambdas.size(); ) {
				int to = from, bytes = 0;
				while (to < lambdas.size() && (bytes += bytes(lambdas.get(to))) <= MAX_BYTES) to++;
				List<Lambda> some = lambdas.subList(from, Math.max(to, from + 1));
				from += some.size();
				if (some.size() < FEW) continue;
				String name = outer + NAME + members.size();
				members.add(name);
				made.put(name.replace('/', '.'), write(name, outer, kind, some));
				for (int i = 0; i < some.size(); i++) {
					use(some.get(i), kind, name, i);
					uses.computeIfAbsent(hostOf.get(some.get(i)), user -> new LinkedHashSet<>()).add(name.replace('/', '.'));
				}
			}
		});
		if (members.isEmpty()) return;
		if (host.nestMembers == null) host.nestMembers = new ArrayList<>();
		host.nestMembers.addAll(members);
		uses.forEach((name, groups) -> {
			ClassWriter writer = new ClassWriter(0);
			(name.equals(outer) ? host : nodes.get(name)).accept(writer);
			made.put(name.replace('/', '.'), writer.toByteArray());
			if (!groups.isEmpty()) usedBy.put(name.replace('/', '.'), List.copyOf(groups));
		});
	}

	private static String nest(ClassNode node) {
		return node.nestHostClass == null ? node.name : node.nestHostClass;
	}

	private ClassNode parse(String name) {
		byte[] bytes = read.apply(name);
		if (bytes == null) return null;
		ClassNode node = new ClassNode();
		new ClassReader(bytes).accept(node, 0);
		return node;
	}

	/** What the instruction makes, or null if it is no lambda or one that is better left to Java. */
	Lambda lambda(ClassNode node, MethodNode where, AbstractInsnNode instruction) {
		if (!(instruction instanceof InvokeDynamicInsnNode call) || !call.bsm.getOwner().equals(FACTORY) || !call.bsm.getName().equals("metafactory")) return null;
		Lambda lambda = new Lambda(where, call, (Handle) call.bsmArgs[1], (Type) call.bsmArgs[0], (Type) call.bsmArgs[2], Type.getArgumentTypes(call.desc));
		Handle code = lambda.code;
		if (code.getOwner().startsWith("[")) return null;
		// Older compilers call private methods like this. For another method it means the one of a parent, which only its child can call.
		if (code.getTag() == H_INVOKESPECIAL && node.methods.stream().noneMatch(method -> code.getOwner().equals(node.name) && method.name.equals(code.getName())
				&& method.desc.equals(code.getDesc()) && (method.access & ACC_PRIVATE) != 0)) return null;
		String nest = nest(node);
		if (!inNest(code.getOwner(), nest) && !samePackage(code.getOwner(), nest) && !open.computeIfAbsent(code.getOwner() + " " + code.getName() + code.getDesc(), method -> open(code.getOwner(), code))) return null;
		// Does the whole conversion once, to see if this can do it.
		return new Writer(null).body(lambda, "") ? lambda : null;
	}

	private static boolean inNest(String name, String nest) {
		return name.equals(nest) || name.startsWith(nest + "$");
	}

	private static boolean samePackage(String one, String other) {
		return one.substring(0, one.lastIndexOf('/') + 1).equals(other.substring(0, other.lastIndexOf('/') + 1));
	}

	/** Whether the method is public. A child in another package may also use a protected one, but the new class is no child. */
	private boolean open(String owner, Handle code) {
		if (owner.startsWith("java/")) {
			try {
				Class<?> type = Class.forName(owner.replace('/', '.'), false, null);
				for (var method : code.getTag() == H_NEWINVOKESPECIAL ? type.getConstructors() : type.getMethods()) {
					if (code.getTag() == H_NEWINVOKESPECIAL ? Type.getConstructorDescriptor((java.lang.reflect.Constructor<?>) method).equals(code.getDesc())
							: method.getName().equals(code.getName()) && Type.getMethodDescriptor((java.lang.reflect.Method) method).equals(code.getDesc())) return true;
				}
			} catch (ClassNotFoundException e) {
				// Then it isn't one of Java's.
			}
			return false;
		}
		byte[] bytes = read.apply(owner.replace('/', '.'));
		if (bytes == null) return false;
		ClassNode node = new ClassNode();
		new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		for (MethodNode method : node.methods) if (method.name.equals(code.getName()) && method.desc.equals(code.getDesc())) return (method.access & ACC_PUBLIC) != 0;
		if (node.superName != null && open(node.superName, code)) return true;
		for (String parent : node.interfaces) if (open(parent, code)) return true;
		return false;
	}

	/** About as much as the lambda adds to the method that all in its class share. */
	private static int bytes(Lambda lambda) {
		int bytes = 4 + 4 + 5;
		for (Type captured : lambda.captured) bytes += captured.getSort() >= Type.ARRAY ? 7 : 4;
		for (Type argument : lambda.method.getArgumentTypes()) bytes += argument.getSort() >= Type.ARRAY ? 5 : 2;
		return bytes;
	}

	/** Puts the use of the new class in the place where Java would have made one. */
	private static void use(Lambda lambda, Kind kind, String group, int number) {
		InsnList code = new InsnList();
		if (lambda.captured.length == 0) {
			code.add(new FieldInsnNode(GETSTATIC, group, "P" + number, "L" + kind.type + ";"));
		} else {
			code.add(new IntInsnNode(BIPUSH, number));
			code.add(new MethodInsnNode(INVOKESTATIC, group, MAKER, kind.factory("L" + kind.type + ";"), false));
			lambda.where.maxStack++;
		}
		lambda.where.instructions.insert(lambda.call, code);
		lambda.where.instructions.remove(lambda.call);
	}

	/** Java's stack knows only these. */
	private static Type plain(Type type) {
		return switch (type.getSort()) {
			case Type.BOOLEAN, Type.BYTE, Type.CHAR, Type.SHORT, Type.INT -> Type.INT_TYPE;
			case Type.LONG, Type.FLOAT, Type.DOUBLE -> type;
			default -> OBJECT;
		};
	}

	/** The class for some lambdas. As a record, Java's translator may rely on its fields to stay the same, as it does for its own lambdas. */
	private static byte[] write(String name, String nest, Kind kind, List<Lambda> lambdas) {
		ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		out.visit(V21, ACC_FINAL | ACC_SUPER | ACC_SYNTHETIC, name, null, "java/lang/Record", new String[] {kind.type});
		out.visitNestHost(nest);
		out.visitRecordComponent("number", "I", null).visitEnd();
		out.visitField(ACC_PRIVATE | ACC_FINAL, "number", "I", null, null).visitEnd();
		for (int i = 0; i < kind.captured.size(); i++) out.visitField(ACC_PRIVATE | ACC_FINAL, "value" + i, kind.captured.get(i).getDescriptor(), null, null).visitEnd();
		MethodVisitor make = out.visitMethod(ACC_PRIVATE, "<init>", kind.factory("V"), null, null);
		make.visitCode();
		make.visitVarInsn(ALOAD, 0);
		make.visitMethodInsn(INVOKESPECIAL, "java/lang/Record", "<init>", "()V", false);
		int slot = 1;
		for (int i = 0; i < kind.captured.size(); i++) {
			Type type = kind.captured.get(i);
			make.visitVarInsn(ALOAD, 0);
			make.visitVarInsn(type.getOpcode(ILOAD), slot);
			make.visitFieldInsn(PUTFIELD, name, "value" + i, type.getDescriptor());
			slot += type.getSize();
		}
		make.visitVarInsn(ALOAD, 0);
		make.visitVarInsn(ILOAD, slot);
		make.visitFieldInsn(PUTFIELD, name, "number", "I");
		make.visitInsn(RETURN);
		make.visitMaxs(0, 0);
		make.visitEnd();
		if (kind.captured.isEmpty()) constants(out, name, kind, lambdas.size());
		else maker(out, name, kind);
		MethodVisitor code = out.visitMethod(ACC_PUBLIC, kind.name, kind.descriptor, null, null);
		code.visitCode();
		Label[] labels = new Label[lambdas.size()];
		for (int i = 0; i < labels.length; i++) labels[i] = new Label();
		code.visitVarInsn(ALOAD, 0);
		code.visitFieldInsn(GETFIELD, name, "number", "I");
		code.visitTableSwitchInsn(0, labels.length - 1, labels[labels.length - 1], labels);
		for (int i = 0; i < labels.length; i++) {
			code.visitLabel(labels[i]);
			code.visitFrame(F_SAME, 0, null, 0, null);
			new Writer(code).body(lambdas.get(i), name);
		}
		code.visitMaxs(0, 0);
		code.visitEnd();
		likeOtherObjects(out);
		out.visitEnd();
		return out.toByteArray();
	}

	private static void maker(ClassWriter out, String name, Kind kind) {
		MethodVisitor code = out.visitMethod(ACC_STATIC, MAKER, kind.factory("L" + kind.type + ";"), null, null);
		code.visitCode();
		code.visitTypeInsn(NEW, name);
		code.visitInsn(DUP);
		int slot = 0;
		for (Type type : Type.getArgumentTypes(kind.factory("V"))) {
			code.visitVarInsn(type.getOpcode(ILOAD), slot);
			slot += type.getSize();
		}
		code.visitMethodInsn(INVOKESPECIAL, name, "<init>", kind.factory("V"), false);
		code.visitInsn(ARETURN);
		code.visitMaxs(0, 0);
		code.visitEnd();
	}

	/** A lambda that takes nothing from around it is made only once, also by Java. */
	private static void constants(ClassWriter out, String name, Kind kind, int count) {
		MethodVisitor code = out.visitMethod(ACC_STATIC, "<clinit>", "()V", null, null);
		code.visitCode();
		for (int i = 0; i < count; i++) {
			out.visitField(ACC_STATIC | ACC_FINAL, "P" + i, "L" + kind.type + ";", null, null).visitEnd();
			code.visitTypeInsn(NEW, name);
			code.visitInsn(DUP);
			code.visitIntInsn(BIPUSH, i);
			code.visitMethodInsn(INVOKESPECIAL, name, "<init>", "(I)V", false);
			code.visitFieldInsn(PUTSTATIC, name, "P" + i, "L" + kind.type + ";");
		}
		code.visitInsn(RETURN);
		code.visitMaxs(0, 0);
		code.visitEnd();
	}

	/** Records that hold the same are equal, but every lambda is only equal to itself. */
	private static void likeOtherObjects(ClassWriter out) {
		MethodVisitor equals = out.visitMethod(ACC_PUBLIC | ACC_FINAL, "equals", "(Ljava/lang/Object;)Z", null, null);
		equals.visitCode();
		Label other = new Label();
		equals.visitVarInsn(ALOAD, 0);
		equals.visitVarInsn(ALOAD, 1);
		equals.visitJumpInsn(IF_ACMPNE, other);
		equals.visitInsn(ICONST_1);
		equals.visitInsn(IRETURN);
		equals.visitLabel(other);
		equals.visitFrame(F_SAME, 0, null, 0, null);
		equals.visitInsn(ICONST_0);
		equals.visitInsn(IRETURN);
		equals.visitMaxs(0, 0);
		equals.visitEnd();
		MethodVisitor hash = out.visitMethod(ACC_PUBLIC | ACC_FINAL, "hashCode", "()I", null, null);
		hash.visitCode();
		hash.visitVarInsn(ALOAD, 0);
		hash.visitMethodInsn(INVOKESTATIC, "java/lang/System", "identityHashCode", "(Ljava/lang/Object;)I", false);
		hash.visitInsn(IRETURN);
		hash.visitMaxs(0, 0);
		hash.visitEnd();
		MethodVisitor text = out.visitMethod(ACC_PUBLIC | ACC_FINAL, "toString", "()Ljava/lang/String;", null, null);
		text.visitCode();
		text.visitVarInsn(ALOAD, 0);
		text.visitMethodInsn(INVOKESTATIC, "java/util/Objects", "toIdentityString", "(Ljava/lang/Object;)Ljava/lang/String;", false);
		text.visitInsn(ARETURN);
		text.visitMaxs(0, 0);
		text.visitEnd();
	}

	/** Writes what a lambda does. Without an output it only finds out whether it can. */
	record Writer(MethodVisitor out) {
		boolean body(Lambda lambda, String group) {
			Handle code = lambda.code;
			Type[] captured = lambda.captured;
			boolean makes = code.getTag() == H_NEWINVOKESPECIAL, fixed = code.getTag() == H_INVOKESTATIC;
			Type owner = Type.getObjectType(code.getOwner());
			List<Type> wants = new ArrayList<>();
			if (!makes && !fixed) wants.add(owner);
			wants.addAll(List.of(Type.getArgumentTypes(code.getDesc())));
			Type[] gets = lambda.method.getArgumentTypes(), exact = lambda.exact.getArgumentTypes();
			if (wants.size() != captured.length + gets.length || gets.length != exact.length) return false;
			if (makes && out != null) {
				out.visitTypeInsn(NEW, code.getOwner());
				out.visitInsn(DUP);
			}
			for (int i = 0; i < captured.length; i++) {
				if (out == null) continue;
				out.visitVarInsn(ALOAD, 0);
				out.visitFieldInsn(GETFIELD, group, "value" + i, plain(captured[i]).getDescriptor());
				if (captured[i].getSort() >= Type.ARRAY) cast(OBJECT, captured[i]);
			}
			int slot = 1;
			for (int i = 0; i < gets.length; i++) {
				if (out != null) out.visitVarInsn(gets[i].getOpcode(ILOAD), slot);
				slot += gets[i].getSize();
				if (!convert(gets[i], wants.get(captured.length + i), exact[i])) return false;
			}
			int opcode = makes ? INVOKESPECIAL : fixed ? INVOKESTATIC : code.isInterface() ? INVOKEINTERFACE : INVOKEVIRTUAL;
			if (out != null) out.visitMethodInsn(opcode, code.getOwner(), code.getName(), code.getDesc(), code.isInterface());
			Type result = lambda.method.getReturnType();
			if (result.getSort() != Type.VOID && !convert(makes ? owner : Type.getReturnType(code.getDesc()), result, result)) return false;
			if (out != null) out.visitInsn(result.getOpcode(IRETURN));
			return true;
		}

		private void cast(Type from, Type to) {
			if (out != null && !to.equals(from) && !to.equals(OBJECT)) out.visitTypeInsn(CHECKCAST, to.getInternalName());
		}

		/** As Java does it. "exact" is what the type is in the place where the lambda was written, for example Integer instead of Object. */
		private boolean convert(Type from, Type to, Type exact) {
			boolean fromObject = from.getSort() >= Type.ARRAY, toObject = to.getSort() >= Type.ARRAY;
			if (from.getSort() == Type.VOID || to.getSort() == Type.VOID) return false;
			if (!fromObject && !toObject) return from.equals(to);
			if (fromObject && toObject) {
				if (exact.getSort() < Type.ARRAY) return false;
				cast(from, exact);
				cast(exact, to);
				return true;
			}
			Type box = box(fromObject ? to : from);
			if (fromObject) {
				if (!exact.equals(box)) return false;
				cast(from, box);
				if (out != null) out.visitMethodInsn(INVOKEVIRTUAL, box.getInternalName(), to.getClassName() + "Value", "()" + to.getDescriptor(), false);
				return true;
			}
			if (!to.equals(box) && !to.equals(OBJECT)) return false;
			if (out != null) out.visitMethodInsn(INVOKESTATIC, box.getInternalName(), "valueOf", "(" + from.getDescriptor() + ")" + box.getDescriptor(), false);
			return true;
		}

		private static Type box(Type type) {
			return Type.getObjectType("java/lang/" + switch (type.getSort()) {
				case Type.BOOLEAN -> "Boolean";
				case Type.BYTE -> "Byte";
				case Type.CHAR -> "Character";
				case Type.SHORT -> "Short";
				case Type.INT -> "Integer";
				case Type.LONG -> "Long";
				case Type.FLOAT -> "Float";
				default -> "Double";
			});
		}
	}
}
