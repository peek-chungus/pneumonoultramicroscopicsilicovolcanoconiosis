package dev.pneumono.client.platform;

import net.minecraft.client.Minecraft;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** The system's own window for picking a picture. */
public final class FilePicker {
	private static volatile boolean open;

	private FilePicker() {}

	/** Gives the picked file to this, later and on the render thread. Nothing if the player closes the window again. */
	public static void png(String title, Consumer<List<Path>> picked) {
		if (open) return;
		open = true;
		// It waits for the player, and the game has to go on.
		Thread.ofPlatform().daemon().priority(Thread.MIN_PRIORITY).name("pneumono file picker").start(() -> {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				PointerBuffer filter = stack.pointers(stack.UTF8("*.png"));
				String file = TinyFileDialogs.tinyfd_openFileDialog(title, (CharSequence) null, filter, "PNG", false);
				if (file != null) Minecraft.getInstance().execute(() -> picked.accept(List.of(Path.of(file))));
			} finally {
				open = false;
			}
		});
	}
}
