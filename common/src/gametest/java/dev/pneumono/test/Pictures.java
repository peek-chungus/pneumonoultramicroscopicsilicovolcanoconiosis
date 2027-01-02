package dev.pneumono.test;

import dev.pneumono.client.BackFaces;
import dev.pneumono.client.PneumonoClient;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

final class Pictures {
	private Pictures() {}

	/** Without popups and chat, because a line from an earlier test may fade away between two pictures. */
	static BufferedImage take(ClientGameTestContext context, String name) {
		context.runOnClient(Overlay::clearPopups);
		try {
			return ImageIO.read(context.takeScreenshot(name).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** What was drawn last, without letting the game go on. It arrives a few frames later. */
	static CompletableFuture<BufferedImage> drawn(Minecraft minecraft) {
		CompletableFuture<BufferedImage> drawn = new CompletableFuture<>();
		Frames.picture(minecraft, image -> {
			try (image) {
				BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
				copy.setRGB(0, 0, image.getWidth(), image.getHeight(), image.getPixels(), 0, image.getWidth());
				drawn.complete(copy);
			} catch (Throwable e) {
				drawn.completeExceptionally(e);
			}
		});
		return drawn;
	}

	/** Puts a picture next to the screenshots of the other tests. */
	static void save(BufferedImage picture, String name) {
		try {
			Path folder = FabricLoader.getInstance().getGameDir().resolve("screenshots");
			Files.createDirectories(folder);
			ImageIO.write(picture, "png", folder.resolve(name + ".png").toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The average brightness, from 0 to 255, of a part of a screenshot. The edges are fractions of its width and height. */
	static double brightness(Path screenshot, double left, double top, double right, double bottom) {
		try {
			BufferedImage image = ImageIO.read(screenshot.toFile());
			long sum = 0, count = 0;
			for (int y = (int) (top * image.getHeight()); y < bottom * image.getHeight(); y++) {
				for (int x = (int) (left * image.getWidth()); x < right * image.getWidth(); x++) {
					int p = image.getRGB(x, y);
					sum += (p >> 16 & 255) + (p >> 8 & 255) + (p & 255);
					count += 3;
				}
			}
			return (double) sum / count;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * Whether two pictures look the same. Where things are drawn without their far sides, single pixels may be different: at the very edge
	 * of a box, the far side is as near as the front. The normal game shows one of them by chance, and lets both shine if the thing is
	 * enchanted. Never two next to each other. On 26.4.1, Fabric draws blocks that are not part of the ground in a group of its own, and with
	 * the feature the game does it. That changes the order, and then the block in a minecart can show at the edge of the cart in front of it.
	 */
	static boolean match(BufferedImage a, BufferedImage b) {
		int different = differences(a, b);
		if (different == 0 || BackFaces.SHADERS || different > 10) return different == 0;
		for (int y = 1; y < a.getHeight(); y++) {
			for (int x = 1; x < a.getWidth(); x++) {
				int count = 0;
				for (int i = 0; i < 4; i++) if (!same(a.getRGB(x - i % 2, y - i / 2), b.getRGB(x - i % 2, y - i / 2))) count++;
				if (count > 1) return false;
			}
		}
		return true;
	}

	/** Counts pixels that are clearly different. The brightness of the sky drifts by an invisible amount. */
	static int differences(BufferedImage a, BufferedImage b) {
		int count = 0, left = a.getWidth(), top = a.getHeight(), right = 0, bottom = 0;
		for (int y = 0; y < a.getHeight(); y++) {
			for (int x = 0; x < a.getWidth(); x++) {
				if (same(a.getRGB(x, y), b.getRGB(x, y))) continue;
				count++;
				left = Math.min(left, x);
				top = Math.min(top, y);
				right = Math.max(right, x);
				bottom = Math.max(bottom, y);
			}
		}
		// Helps where only the log can be read, not the pictures.
		if (count > 0) PneumonoClient.LOGGER.info("{} pixels are different, from {},{} to {},{}", count, left, top, right, bottom);
		return count;
	}

	static boolean same(int p, int q) {
		for (int shift = 0; shift < 24; shift += 8) {
			if (Math.abs((p >> shift & 255) - (q >> shift & 255)) > 16) return false;
		}
		return true;
	}
}
