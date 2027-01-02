package dev.pneumono.client.shots;

import com.mojang.blaze3d.platform.NativeImage;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.system.windows.Kernel32;
import org.lwjgl.system.windows.User32;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.locks.LockSupport;

/**
 * Puts a picture on the clipboard of Windows. The game can only do that with text, and Java's own way does not work while a game runs.
 * It goes there twice: as the file itself, which browsers and Discord take, and as plain dots for every other program.
 */
final class WindowsClipboard {
	private static final int PLAIN_DOTS = 8, MOVABLE = 2, HEADER = 40;
	private static final int TRIES = 20;

	/** Memory that Windows owns as soon as it is on the clipboard. */
	private long file;
	private long dots;

	private WindowsClipboard() {}

	/** Takes a while, so not on the render thread. */
	static WindowsClipboard prepare(byte[] png, NativeImage image) throws IOException {
		WindowsClipboard result = new WindowsClipboard();
		try {
			result.file = memory(png.length, to -> to.put(png));
			int width = image.getWidth(), height = image.getHeight(), line = (width * 3 + 3) / 4 * 4;
			result.dots = memory(HEADER + (long) line * height, to -> {
				to.putInt(HEADER).putInt(width).putInt(height).putShort((short) 1).putShort((short) 24).putInt(0).putInt(line * height).putInt(0).putInt(0).putInt(0).putInt(0);
				IntBuffer from = MemoryUtil.memIntBuffer(image.getPointer(), width * height);
				int[] row = new int[width];
				byte[] bytes = new byte[line];
				// The lowest row comes first, and blue is the first color.
				for (int y = height - 1; y >= 0; y--) {
					from.get(y * width, row);
					for (int x = 0; x < width; x++) {
						bytes[x * 3] = (byte) (row[x] >> 16);
						bytes[x * 3 + 1] = (byte) (row[x] >> 8);
						bytes[x * 3 + 2] = (byte) row[x];
					}
					to.put(bytes);
				}
			});
			return result;
		} catch (IOException | RuntimeException e) {
			result.free();
			throw e;
		}
	}

	private interface Writer {
		void write(ByteBuffer to);
	}

	private static long memory(long size, Writer writer) throws IOException {
		if (size > Integer.MAX_VALUE) throw new IOException("too large for the clipboard");
		long handle = JNI.callPP(MOVABLE, size, kernel("GlobalAlloc"));
		long address = handle == 0 ? 0 : JNI.callPP(handle, kernel("GlobalLock"));
		if (address == 0) {
			if (handle != 0) JNI.callPP(handle, kernel("GlobalFree"));
			throw new IOException("Windows has no memory for the clipboard");
		}
		try {
			writer.write(MemoryUtil.memByteBuffer(address, (int) size));
		} finally {
			JNI.callPI(handle, kernel("GlobalUnlock"));
		}
		return handle;
	}

	/** On the render thread, because the window of the game belongs to that. Returns whether it is there now. */
	boolean put() {
		try {
			long window = JNI.callP(user("GetActiveWindow"));
			boolean open = false;
			// Another program can be busy with it for a moment.
			for (int i = 0; i < TRIES && !open; i++) {
				open = JNI.callPI(window, user("OpenClipboard")) != 0;
				if (!open) LockSupport.parkNanos(2_000_000);
			}
			if (!open) return false;
			try {
				if (JNI.callI(user("EmptyClipboard")) == 0) return false;
				int png;
				try (MemoryStack stack = MemoryStack.stackPush()) {
					png = JNI.callPI(MemoryUtil.memAddress(stack.UTF16("PNG")), user("RegisterClipboardFormatW"));
				}
				if (png != 0 && JNI.callPP(png, file, user("SetClipboardData")) != 0) file = 0;
				if (JNI.callPP(PLAIN_DOTS, dots, user("SetClipboardData")) != 0) dots = 0;
				return dots == 0;
			} finally {
				JNI.callI(user("CloseClipboard"));
			}
		} finally {
			free();
		}
	}

	/** What Windows did not take. */
	private void free() {
		if (file != 0) JNI.callPP(file, kernel("GlobalFree"));
		if (dots != 0) JNI.callPP(dots, kernel("GlobalFree"));
		file = dots = 0;
	}

	private static long user(String name) {
		return find(User32.getLibrary(), name);
	}

	private static long kernel(String name) {
		return find(Kernel32.getLibrary(), name);
	}

	private static long find(SharedLibrary library, String name) {
		long address = library.getFunctionAddress(name);
		if (address == 0) throw new IllegalStateException("Windows has no " + name);
		return address;
	}
}
