package dev.pneumono.client.shots;

import com.mojang.blaze3d.platform.NativeImage;
import dev.pneumono.client.PneumonoClient;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.nio.file.Files;
import java.util.function.Consumer;

/** Copies a screenshot, so that it can be pasted into a chat program. */
public final class ShotCopy {
	/** Elsewhere the clipboard only gets the place of the file. */
	private static final boolean WINDOWS = Util.getPlatform() == Util.OS.WINDOWS;
	private static boolean busy;

	private ShotCopy() {}

	/** @param say gets what happened, in a word or two */
	public static void copy(Shot shot, Consumer<String> say) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!WINDOWS) {
			minecraft.keyboardHandler.setClipboard(shot.file().toAbsolutePath().toString());
			say.accept("Copied where the file is");
			return;
		}
		if (busy) return;
		busy = true;
		Util.ioPool().execute(() -> {
			WindowsClipboard ready = null;
			try (NativeImage image = ShotPictures.open(shot.file())) {
				ready = WindowsClipboard.prepare(Files.readAllBytes(shot.file()), image);
			} catch (Exception | LinkageError | OutOfMemoryError e) {
				PneumonoClient.LOGGER.warn("Could not copy {}", shot.file(), e);
			}
			WindowsClipboard copy = ready;
			minecraft.execute(() -> {
				busy = false;
				say.accept(copy != null && copy.put() ? "Copied" : "Could not copy it");
			});
		});
	}
}
