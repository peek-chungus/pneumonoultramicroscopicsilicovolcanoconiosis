package dev.pneumono.client.start;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.util.HashSet;
import java.util.Set;

/** The little that has to be known about the insides of class files. Names have slashes, as they do there. */
final class ClassFile {
	private static final int CLASS = 7;

	private ClassFile() {}

	/** The classes that a class can load while its code runs. */
	static Set<String> uses(byte[] bytes) {
		ClassReader reader = new ClassReader(bytes);
		char[] buffer = new char[reader.getMaxStringLength()];
		Set<String> names = new HashSet<>();
		for (int i = 1; i < reader.getItemCount(); i++) {
			int at = reader.getItem(i);
			if (at == 0 || reader.readByte(at - 1) != CLASS) continue;
			Type type = Type.getObjectType(reader.readUTF8(at, buffer));
			if (type.getSort() == Type.ARRAY) type = type.getElementType();
			if (type.getSort() == Type.OBJECT) names.add(type.getInternalName());
		}
		return names;
	}

	/** The outermost class if this is a nested one, otherwise null. */
	static String nestHost(byte[] bytes) {
		String[] found = new String[1];
		new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public void visitNestHost(String host) {
				found[0] = host;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		return found[0];
	}

	/** The names of the methods that a class has of its own. */
	static Set<String> methods(byte[] bytes) {
		Set<String> names = new HashSet<>();
		new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String type, String signature, String[] exceptions) {
				names.add(name);
				return null;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		return names;
	}

	static byte[] addNestMembers(byte[] bytes, Set<String> members) {
		Set<String> missing = new HashSet<>(members);
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new ClassWriter(reader, 0);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public void visitNestMember(String member) {
				missing.remove(member);
				super.visitNestMember(member);
			}

			@Override
			public void visitEnd() {
				missing.forEach(super::visitNestMember);
				super.visitEnd();
			}
		}, 0);
		return missing.isEmpty() ? bytes : writer.toByteArray();
	}
}
