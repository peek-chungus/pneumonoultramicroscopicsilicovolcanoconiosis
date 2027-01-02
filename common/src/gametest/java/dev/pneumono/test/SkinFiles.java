package dev.pneumono.test;

import com.google.common.hash.Hashing;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Random;

/** Pictures of players and heads that all look different. They go where the game keeps the ones that it has downloaded, so it doesn't need the internet. */
final class SkinFiles {
	enum Kind {
		NORMAL,
		/** You can see through a part of the hat. */
		VISOR,
		/** You can see through a part of the jacket. */
		VEIL,
		/** Half as high, as they were before 2014. The game makes the rest itself. */
		OLD
	}

	private SkinFiles() {}

	static Kind kind(int i) {
		return switch (i % 8) {
			case 5 -> Kind.VISOR;
			case 6 -> Kind.VEIL;
			case 7 -> Kind.OLD;
			default -> Kind.NORMAL;
		};
	}

	/** The owner of a head, or who a mannequin looks like, as text for a command. */
	static String profile(int i) {
		String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash(i) + "\"" + (i % 2 == 0 ? ",\"metadata\":{\"model\":\"slim\"}" : "") + "}}}";
		String value = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
		return "{id:[I;7,8,9," + i + "],properties:[{name:\"textures\",value:\"" + value + "\"}]}";
	}

	private static String hash(int i) {
		return Hashing.sha256().hashString("pneumono skin " + i, StandardCharsets.UTF_8).toString();
	}

	/** What the game calls it. */
	static Identifier name(int i) {
		return Identifier.withDefaultNamespace("skins/" + Hashing.sha1().hashUnencodedChars(hash(i)));
	}

	/** As the game reads it. */
	static NativeImage image(int i) {
		try {
			ByteArrayOutputStream file = new ByteArrayOutputStream();
			ImageIO.write(picture(i), "png", file);
			return NativeImage.read(new ByteArrayInputStream(file.toByteArray()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static void write(Minecraft minecraft, int from, int to) {
		for (int i = from; i < to; i++) write(minecraft, i, picture(i));
	}

	/** Now somebody else's picture is there. */
	static void mixUp(Minecraft minecraft, int i) {
		write(minecraft, i, picture(i + 8));
	}

	private static void write(Minecraft minecraft, int i, BufferedImage picture) {
		try {
			Path folder = (Path) field(field(minecraft.getSkinManager(), "skinTextures"), "root");
			String name = Hashing.sha1().hashUnencodedChars(hash(i)).toString();
			Path file = folder.resolve(name.substring(0, 2)).resolve(name);
			Files.createDirectories(file.getParent());
			ImageIO.write(picture, "png", file.toFile());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Object field(Object owner, String name) throws ReflectiveOperationException {
		Field field = owner.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field.get(owner);
	}

	private static BufferedImage picture(int i) {
		Kind kind = kind(i);
		Random random = new Random(i);
		int[] colors = new int[256];
		for (int c = 0; c < colors.length; c++) colors[c] = random.nextInt(0x1000000);
		BufferedImage picture = new BufferedImage(64, kind == Kind.OLD ? 32 : 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < picture.getHeight(); y++) {
			for (int x = 0; x < 64; x++) {
				boolean hat = x >= 32 && y < 16, jacket = y >= 32 && y < 48;
				int alpha = 255;
				if ((hat || jacket) && random.nextInt(3) > 0) alpha = random.nextBoolean() ? 0 : 10; // The game doesn't show less than a tenth.
				if (kind == Kind.VISOR && hat && y > 10 || kind == Kind.VEIL && jacket) alpha = 128;
				// Every side of a box has colors of its own, so a mix-up shows.
				picture.setRGB(x, y, alpha << 24 | colors[y / 4 * 16 + x / 4]);
			}
		}
		return picture;
	}
}
