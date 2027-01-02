package dev.pneumono.client.platform;

import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** The system's own window for picking a picture. */
public final class FilePicker {
	/** SDL reads these until the window is closed, so they stay for good. */
	private static SDL_DialogFileFilter.Buffer filter;
	private static SDL_DialogFileCallback callback;
	private static Consumer<List<Path>> waiting;

	private FilePicker() {}

	/** Gives the picked file to this, later and on the render thread. Nothing if the player closes the window again. */
	public static void png(String title, Consumer<List<Path>> picked) {
		if (waiting != null) return;
		waiting = picked;
		if (filter == null) {
			ByteBuffer name = MemoryUtil.memUTF8("PNG"), pattern = MemoryUtil.memUTF8("png");
			filter = SDL_DialogFileFilter.calloc(1);
			filter.get(0).name(name).pattern(pattern);
			// Can come from another thread. It is a list of texts that ends with nothing, or nothing at all after an error.
			callback = SDL_DialogFileCallback.create((data, files, which) -> {
				long first = files == 0 ? 0 : MemoryUtil.memGetAddress(files);
				List<Path> paths = first == 0 ? List.of() : List.of(Path.of(MemoryUtil.memUTF8(first)));
				Minecraft.getInstance().execute(() -> {
					Consumer<List<Path>> then = waiting;
					waiting = null;
					if (!paths.isEmpty()) then.accept(paths);
				});
			});
		}
		SDLDialog.SDL_ShowOpenFileDialog(callback, 0, Minecraft.getInstance().getWindow().handle(), filter, (CharSequence) null, false);
	}
}
