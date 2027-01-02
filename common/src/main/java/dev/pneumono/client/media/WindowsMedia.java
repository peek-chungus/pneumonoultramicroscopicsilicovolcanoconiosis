package dev.pneumono.client.media;

import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.windows.WindowsLibrary;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.locks.LockSupport;

/**
 * Asks Windows what is playing, the same way as the box that Windows itself shows next to the volume. Spotify, browsers and most
 * players tell Windows, so no account and no other program is needed, and nothing leaves the PC.
 * It is the part of Windows called GlobalSystemMediaTransportControlsSessionManager, which Java has no words for. So this calls its
 * functions by their place in the tables that Windows hands out. Those places are fixed for good.
 */
public final class WindowsMedia implements MediaSource {
	private static final String MANAGER = "Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager";
	private static final long[] MANAGER_MAKER = {0x2050c4ee11a057deL, 0xaed7c97c70338245L}, ASYNC_INFO = {0x0000003600000000L, 0xc000000000000046L};
	/** Every object of Windows has these. */
	private static final int QUERY_INTERFACE = 0, RELEASE = 2;
	/** The first function of its own comes after the six that all of them have. */
	private static final int REQUEST_MANAGER = 6, CURRENT_SESSION = 6;
	private static final int PROPERTIES = 7, TIMELINE = 8, PLAYBACK = 9, NEXT = 16, PREVIOUS = 17, TOGGLE = 20;
	private static final int TITLE = 6, ALBUM_ARTIST = 8, ARTIST = 9, PLAYBACK_STATUS = 7, START = 6, END = 7, POSITION = 10, UPDATED = 11;
	private static final int ASYNC_STATUS = 7, RESULTS = 8;
	private static final int WAITING = 0, DONE = 1, PLAYING = 4, CLOSED = 0;
	private static final int MANY_THREADS = 1;
	private static final long PATIENCE = 2_000_000_000L;
	/** Windows counts in steps of 100 nanoseconds, and dates from the year 1601. */
	private static final long PER_MILLI = 10_000, YEAR_1970 = 11_644_473_600_000L;
	private static final long DAY = 86_400_000;

	private final WindowsLibrary library = new WindowsLibrary("combase.dll");
	private final long getText = library.getFunctionAddress("WindowsGetStringRawBuffer"), freeText = library.getFunctionAddress("WindowsDeleteString");
	private long manager;
	private Song last;

	/** Belongs to the thread that made it. */
	public WindowsMedia() throws IOException {
		if (getText == 0 || freeText == 0) throw new IOException("This Windows is too old");
		// That it was done before is fine too, and so is another way of doing it.
		JNI.callI(MANY_THREADS, library.getFunctionAddress("RoInitialize"));
	}

	@Override
	public Song read() throws IOException {
		long session = session();
		if (session == 0) return last = null;
		try {
			int status = status(session);
			if (status == CLOSED) return last = null;
			String title, artist;
			long properties = await(get(session, PROPERTIES));
			try {
				title = text(properties, TITLE);
				artist = text(properties, ARTIST);
				if (artist.isBlank()) artist = text(properties, ALBUM_ARTIST);
			} finally {
				release(properties);
			}
			if (title.isBlank() && artist.isBlank()) return last = null;
			return last = song(title, artist, status == PLAYING, session);
		} finally {
			release(session);
		}
	}

	private Song song(String title, String artist, boolean playing, long session) throws IOException {
		long timeline = get(session, TIMELINE), now = System.currentTimeMillis();
		if (timeline == 0) return new Song(title, artist, playing, 0, 0, now);
		try {
			long start = number(timeline, START) / PER_MILLI, length = number(timeline, END) / PER_MILLI - start, position = number(timeline, POSITION) / PER_MILLI - start;
			long at = number(timeline, UPDATED) / PER_MILLI - YEAR_1970;
			// Some programs never say when that was.
			if (at > now || at < now - DAY) at = last != null && last.playing() == playing && last.position() == position && last.title().equals(title) ? last.at() : now;
			return new Song(title, artist, playing, position, length, at);
		} finally {
			release(timeline);
		}
	}

	private int status(long session) throws IOException {
		long playback = get(session, PLAYBACK);
		if (playback == 0) return CLOSED;
		try {
			return (int) number(playback, PLAYBACK_STATUS);
		} finally {
			release(playback);
		}
	}

	@Override
	public void press(Press button) throws IOException {
		long session = session();
		if (session == 0) return;
		try {
			// Windows says yes or no some time later. Whether it worked shows when it is read again.
			release(get(session, switch (button) {
				case PREVIOUS -> PREVIOUS;
				case PLAY_OR_PAUSE -> TOGGLE;
				case NEXT -> NEXT;
			}));
		} finally {
			release(session);
		}
	}

	/** The one that Windows takes for the most important, or 0. */
	private long session() throws IOException {
		if (manager == 0) manager = manager();
		try {
			return get(manager, CURRENT_SESSION);
		} catch (IOException e) {
			// A new one may work, such as after that part of Windows was started again.
			release(manager);
			manager = 0;
			throw e;
		}
	}

	private long manager() throws IOException {
		long maker;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long out = stack.ncalloc(8, 1, 8);
			check(JNI.callPPI(MemoryUtil.memAddress(stack.UTF16(MANAGER)), MANAGER.length(), out, library.getFunctionAddress("WindowsCreateString")));
			long name = MemoryUtil.memGetAddress(out);
			MemoryUtil.memPutAddress(out, 0);
			try {
				check(JNI.callPPPI(name, id(stack, MANAGER_MAKER), out, library.getFunctionAddress("RoGetActivationFactory")));
			} finally {
				JNI.callPI(name, freeText);
			}
			maker = MemoryUtil.memGetAddress(out);
		}
		try {
			long made = await(get(maker, REQUEST_MANAGER));
			if (made == 0) throw new IOException("Windows does not say what is playing");
			return made;
		} finally {
			release(maker);
		}
	}

	/** Waits for something that Windows does on the side, and returns what came out. */
	private static long await(long operation) throws IOException {
		if (operation == 0) throw new IOException("Windows did not start it");
		try {
			long info;
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long out = stack.ncalloc(8, 1, 8);
				check(JNI.callPPPI(operation, id(stack, ASYNC_INFO), out, function(operation, QUERY_INTERFACE)));
				info = MemoryUtil.memGetAddress(out);
			}
			try {
				long start = System.nanoTime();
				int status;
				while ((status = (int) number(info, ASYNC_STATUS)) == WAITING) {
					if (System.nanoTime() - start > PATIENCE) throw new IOException("Windows did not answer");
					LockSupport.parkNanos(1_000_000);
				}
				if (status != DONE) throw new IOException("Windows gave up");
			} finally {
				release(info);
			}
			return get(operation, RESULTS);
		} finally {
			release(operation);
		}
	}

	/** Calls a function that only gives something back, which is then ours to release. */
	private static long get(long object, int function) throws IOException {
		return number(object, function);
	}

	/** The same for a number. One with 32 bits leaves the other half at 0. */
	private static long number(long object, int function) throws IOException {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long out = stack.ncalloc(8, 1, 8);
			check(JNI.callPPI(object, out, function(object, function)));
			return MemoryUtil.memGetLong(out);
		}
	}

	private String text(long object, int function) throws IOException {
		long text = get(object, function);
		// An empty text is none at all.
		if (text == 0) return "";
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long length = stack.ncalloc(4, 1, 4), from = JNI.callPPP(text, length, getText);
			return MemoryUtil.memUTF16(from, MemoryUtil.memGetInt(length));
		} finally {
			JNI.callPI(text, freeText);
		}
	}

	private static long function(long object, int place) {
		return MemoryUtil.memGetAddress(MemoryUtil.memGetAddress(object) + 8L * place);
	}

	private static void release(long object) {
		if (object != 0) JNI.callPI(object, function(object, RELEASE));
	}

	/** How Windows writes down an id: the first half as numbers, the second byte by byte. */
	private static long id(MemoryStack stack, long[] id) {
		ByteBuffer out = stack.malloc(8, 16);
		out.putInt((int) (id[0] >>> 32)).putShort((short) (id[0] >>> 16)).putShort((short) id[0]);
		for (int i = 7; i >= 0; i--) out.put((byte) (id[1] >>> 8 * i));
		return MemoryUtil.memAddress(out.flip());
	}

	private static void check(int result) throws IOException {
		if (result < 0) throw new IOException("Windows said 0x" + Integer.toHexString(result));
	}

	@Override
	public void close() {
		release(manager);
		manager = 0;
	}
}
