package dev.pneumono.client.media;

/**
 * What another program on this PC plays. Times are in milliseconds.
 * @param length 0 if the program doesn't say
 * @param at when it was at this position, by {@link System#currentTimeMillis}
 */
public record Song(String title, String artist, boolean playing, long position, long length, long at) {
	/** How much of it is over, from 0 to 1. */
	public float done(long now) {
		if (length <= 0) return 0;
		return Math.clamp((position + (playing ? now - at : 0)) / (float) length, 0, 1);
	}
}
