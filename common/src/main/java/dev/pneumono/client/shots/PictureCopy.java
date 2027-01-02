package dev.pneumono.client.shots;

/** A copy of the game's picture that the graphics card makes in memory the processor can read. Everything here is for the render thread. */
public interface PictureCopy {
	int width();

	int height();

	/** Whether the graphics card has finished it. */
	boolean done();

	/** Waits for the graphics card, for when the game closes. False if that is not possible. */
	boolean finish();

	/** Where it is in memory, four bytes per pixel. Only once it is done, and any thread may read it until {@link #close}. */
	long open();

	/** Whether the first row is the top one. */
	boolean fromTop();

	/** Blue, green, red instead of red, green, blue. */
	boolean blueFirst();

	void close();
}
