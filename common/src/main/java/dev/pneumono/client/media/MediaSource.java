package dev.pneumono.client.media;

import java.io.IOException;

/** Where the client hears what is playing. Everything here takes a while, and is only called from one thread. */
public interface MediaSource extends AutoCloseable {
	enum Press { PREVIOUS, PLAY_OR_PAUSE, NEXT }

	/** What plays right now, or null if nothing does. */
	Song read() throws IOException;

	void press(Press button) throws IOException;

	@Override
	void close();
}
