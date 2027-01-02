package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.GlassPass;
import dev.pneumono.core.GlassLook;
import dev.pneumono.core.Theme;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * The glass that the client's menus are made of. The graphics card blurs and darkens what is behind the whole menu, and bends it
 * at the edges of the panel. It works only in frames that show such a menu, and if it can't, menus are plain and hardly see-through.
 */
public final class GlassPane {
	private static final GlassPass PASS = new GlassPass();
	/** For a new menu right after another one, everything stays as it is. A frame on a very slow PC takes long too. */
	private static final Motion SOFT = new Motion();
	private static final long APART = 1_000_000_000L;
	/** VulkanMod keeps the picture with its top first, the game with its bottom first. */
	private static final boolean TOP_FIRST = FabricLoader.getInstance().isModLoaded("vulkanmod");
	private static boolean broken;
	private static long last;
	/** What the next frame on the graphics card needs, or null if no menu of ours is in it. */
	private static float[] next;
	private static float soft;
	private static long frames;

	private GlassPane() {}

	static boolean usable() {
		return !broken && !PneumonoClient.BASELINE;
	}

	/** Everything that was drawn until now will be behind the glass. */
	static void begin(Draw draw) {
		long now = System.nanoTime();
		if (now - last > APART) SOFT.restart();
		last = now;
		soft = SOFT.go(true);
		next = values(0, 0, 0, 0, 0, 0);
		draw.glass();
	}

	/** One of the game's own menus comes instead. */
	public static void leave() {
		next = null;
	}

	/** Makes this the panel. Returns false if it has to be drawn without glass. */
	static boolean panel(Draw draw, float x, float y, float width, float height, float corner) {
		if (next == null) return false;
		float dots = draw.dots();
		int left = Math.round(draw.left() + x * dots), top = Math.round(draw.top() + y * dots);
		next = values(left, top, Math.round(width * dots), Math.round(height * dots), Math.round(corner * dots), dots);
		return true;
	}

	private static float[] values(float left, float top, float width, float height, float corner, float dots) {
		GlassLook look = Modules.GLASS.look();
		Theme theme = Theme.current();
		float visible = Paint.screenFade();
		return new float[] {
				left, top, width, height,
				corner, GlassLook.EDGE * dots, GlassLook.EDGE * dots * (float) look.bend(), dots,
				(theme.panel >> 16 & 255) / 255F, (theme.panel >> 8 & 255) / 255F, (theme.panel & 255) / 255F, (float) look.darkness(),
				(float) look.shine(), (float) look.shadow() * GlassLook.DARKEST, (float) look.dim() * soft, visible,
				GlassLook.SHADOW * dots, GlassLook.FALL * dots, GlassLook.VEIL, theme.light() ? 0 : 1,
				(float) look.sigma(Minecraft.getInstance().getWindow().getHeight()) * soft, GlassLook.CALM, TOP_FIRST ? 1 : 0, 0};
	}

	/** Called where the game would blur what was drawn so far. Returns whether that is done. */
	public static boolean render() {
		float[] values = next;
		next = null;
		if (values == null) return false;
		try {
			PASS.draw(values);
			frames++;
			return true;
		} catch (RuntimeException e) {
			broken = true;
			PneumonoClient.LOGGER.error("The glass of the menus does not work with this graphics setup, so they get plain panels", e);
			return false;
		}
	}

	/** Frames with glass so far. For tests. */
	public static long frames() {
		return frames;
	}
}
