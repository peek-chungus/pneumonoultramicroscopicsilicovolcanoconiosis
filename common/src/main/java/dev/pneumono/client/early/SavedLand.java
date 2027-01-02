package dev.pneumono.client.early;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;

/**
 * The game writes every chunk again that it has just read, for three reasons. Reading fills the chunk in with the same methods that
 * change a chunk. While its light is handed to the light engine, it is marked as wrong and then as right again. And once the light is
 * there, the light engine says that the light of the chunk and of all its neighbors has changed.
 * Here a finished chunk that came out of its file exactly as it went in counts as saved, until something really changes.
 *
 * <p>Light changes on a thread of its own, and the game hears about it later. If the chunk is just leaving by then, the game can't find it
 * any more and forgets to mark it. It rarely matters there, because the chunk still counts as changed from being read. Here it would lose
 * the light, so the light thread itself notes down which chunks it changes, and that counts when they are saved.
 */
public final class SavedLand {
	/** Tells a chunk from an up-to-date file. Only ever in memory: put into what was read from the file, which is thrown away once the chunk is there. */
	public static final String CURRENT = "pneumono_current";

	private SavedLand() {}

	/** What keeps the chunks of a server. */
	public interface Chunks {
		/** Like the game's own method for changed light, but for light that is only new here and in the chunk's file already. */
		void pneumono$lightArrived(LightLayer kind, SectionPos part);

		/** The light of this chunk is about to change. Comes from the light thread, before anybody can see the new light. */
		void pneumono$lightChanges(int x, int z);
	}

	/** One chunk of a server. */
	public interface Chunk {
		/** The players have to hear about new light, but the chunk does not have to be saved for it. */
		boolean pneumono$lightArrived(LightLayer kind, int height);
	}

	/** What writes the chunks of a server. */
	public interface Files {
		/** This chunk has to be written the next time it is its turn, whatever it says itself. For any thread. */
		void pneumono$hasToBeSaved(int x, int z);
	}
}
