package dev.pneumono.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.pneumono.client.mixin.SkinTextureDownloaderAccessor;
import dev.pneumono.client.platform.SkinPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.object.skull.SkullModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every player and every player head has a picture of its own. The game draws each of them in a step of its own, from the farthest to the
 * nearest, so a wall of heads as servers build them takes hundreds of steps. This also puts the pictures next to each other into a big one,
 * and then all of them are drawn in one step. Render thread only, except {@link #remember} and {@link #look}.
 */
public final class Skins {
	/** A way of drawing that knows whose picture it uses. */
	public interface Holder {
		Skin pneumono$skin();
	}

	/** The picture of a player or a head. */
	public static final class Skin {
		/** Where the game keeps it on the disk, and where it comes from. */
		private Path file;
		private String address;
		/** In how many of the first rows every pixel is either there or not. Then it doesn't matter who is drawn first. */
		private int solid;
		/** What the picture of the game looks like, in one number, and the same for our copy. */
		private int content, copied;
		private SkinPage.Place place;
		/** The last tick in which it was drawn, and in how many it was drawn without a place. */
		private int drawn, without;
	}

	/** Pictures have this many pixels in both directions, and the head only uses the first rows. */
	public static final int SIDE = 64, HEAD = 16;
	/** The game's shader throws away everything below a tenth. */
	private static final int SHOWS = 26;
	/** Things that are drawn only once, like the icons in a menu, don't need a place. */
	private static final int OFTEN = 5;
	/** How many get a place, and after how many ticks without being drawn it can be given to somebody else. The graphics card works a little behind. Only the test changes these. */
	public static int most = 4 * SkinPage.PLACES, rest = 200;
	/** How many were drawn from a big picture so far. Only the test reads it. */
	public static int together;

	/** For everything that is not drawn with the picture of a player. */
	private static final Skin NOBODY = new Skin();
	private static final Map<Identifier, Skin> SKINS = new ConcurrentHashMap<>();
	private static final List<SkinPage> PAGES = new ArrayList<>();
	/** Who has which place. */
	private static final List<Skin> PLACED = new ArrayList<>();

	private Skins() {}

	/** Packs with their own shaders may look at the size of a picture to find out whether it is a player, and shader mods at its name. */
	private static boolean on() {
		return Modules.FAST_DRAWING.on() && !BackFaces.SHADERS && !PackShaders.replaced();
	}

	/** The game is about to download a picture, or has already done that some day. */
	public static void remember(Identifier name, Path file, String address) {
		if (!name.getPath().startsWith("skins/")) return;
		Skin skin = SKINS.computeIfAbsent(name, n -> new Skin());
		skin.file = file;
		skin.address = address;
	}

	/** This is what the game gives to the graphics card. Comes from a background thread. */
	public static void look(Identifier name, NativeImage image) {
		if (!name.getPath().startsWith("skins/")) return;
		Skin skin = SKINS.computeIfAbsent(name, n -> new Skin());
		int solid = solid(image);
		skin.content = solid > 0 ? content(image) : 0;
		// Another mod can give the game a new picture under the same name. The copy still shows the old one.
		skin.solid = skin.place == null || skin.copied == skin.content ? solid : 0;
	}

	/** Whose picture this way of drawing uses. */
	public static Skin of(RenderType type, Identifier picture) {
		// The same picture can also be drawn in other ways, and those have to stay as they are.
		if (picture == null || !picture.getPath().startsWith("skins/") || type != RenderTypes.entityTranslucent(picture)) return NOBODY;
		return SKINS.computeIfAbsent(picture, n -> new Skin());
	}

	/** Where in a big picture this player or head is, or null if the game has to draw it with its own. */
	public static SkinPage.Place place(RenderType type, Model<?> model, int color) {
		Skin skin = ((Holder) (Object) type).pneumono$skin();
		if (skin.solid < HEAD || color >>> 24 != 255 || !on() || !RenderSystem.isOnRenderThread()) return null;
		if (!(skin.solid == SIDE && model instanceof PlayerModel || model instanceof SkullModel)) return null;
		boolean again = skin.drawn == TickCache.tick;
		skin.drawn = TickCache.tick;
		if (skin.place != null) together++;
		else if (!again && ++skin.without == OFTEN && skin.file != null) load(skin);
		return skin.place;
	}

	/** The game forgets the picture as soon as the graphics card has it, but it is still on the disk. */
	private static void load(Skin skin) {
		Util.nonCriticalIoPool().execute(() -> {
			NativeImage image = read(skin);
			int solid = image == null ? 0 : solid(image), content = solid > 0 ? content(image) : 0;
			Minecraft.getInstance().execute(() -> {
				// Another mod may have changed the picture after the game had read it.
				if (solid > 0 && solid == skin.solid && content == skin.content) add(skin, image);
				else skin.solid = 0;
				if (image != null) image.close();
			});
		});
	}

	private static NativeImage read(Skin skin) {
		try (InputStream in = Files.newInputStream(skin.file)) {
			return SkinTextureDownloaderAccessor.pneumono$finish(NativeImage.read(in), skin.address);
		} catch (IOException | RuntimeException e) {
			PneumonoClient.LOGGER.debug("The game has to draw {} itself", skin.file, e);
			return null;
		}
	}

	private static int solid(NativeImage image) {
		if (image.format() != NativeImage.Format.RGBA || image.getWidth() != SIDE || image.getHeight() != SIDE) return 0;
		for (int i = 0; i < SIDE * SIDE; i++) {
			int alpha = pixel(image, i) >>> 24;
			if (alpha >= SHOWS && alpha < 255) return i / SIDE;
		}
		return SIDE;
	}

	private static int content(NativeImage image) {
		int content = 0;
		for (int i = 0; i < SIDE * SIDE; i++) content = content * 31 + pixel(image, i);
		return content;
	}

	private static int pixel(NativeImage image, int i) {
		return MemoryUtil.memGetInt(image.getPointer() + i * 4L);
	}

	private static void add(Skin skin, NativeImage image) {
		SkinPage.Place place = free(skin);
		skin.without = place == null ? -rest : 0;
		if (place == null) return;
		place.write(image);
		skin.copied = skin.content;
		skin.place = place;
	}

	/** A place for one more. If all are taken, whoever was not drawn for the longest time has to leave, and is drawn by the game again. */
	private static SkinPage.Place free(Skin skin) {
		int next = PLACED.size();
		if (next < most) {
			if (next % SkinPage.PLACES == 0) PAGES.add(new SkinPage(PAGES.size()));
			PLACED.add(skin);
			return PAGES.getLast().place(next % SkinPage.PLACES);
		}
		int oldest = 0;
		for (int i = 1; i < next; i++) if (PLACED.get(i).drawn - PLACED.get(oldest).drawn < 0) oldest = i;
		Skin old = PLACED.get(oldest);
		if (TickCache.tick - old.drawn < rest) return null;
		SkinPage.Place place = old.place;
		old.place = null;
		PLACED.set(oldest, skin);
		return place;
	}

	/** The game ends and gives its own pictures back. */
	public static void close() {
		for (Skin skin : PLACED) {
			skin.solid = 0;
			skin.place = null;
		}
		PLACED.clear();
		PAGES.forEach(SkinPage::close);
		PAGES.clear();
	}

	/** How many have a place. Only the test asks. */
	public static int placed() {
		return PLACED.size();
	}
}
