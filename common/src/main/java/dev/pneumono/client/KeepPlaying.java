package dev.pneumono.client;

import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;

/**
 * When the game loads its resources again in a world, because of another resource pack or F3 + T, the world goes on behind the loading
 * screen. The game only covers it, keeps clicks away and pauses singleplayer. This shows the loading screen see-through and leaves out the
 * rest. How long it stays, and with that when a server hears that its pack is loaded, is up to the game as before.
 */
public final class KeepPlaying extends Module {
	/** Remove Reloading Screen does the same in its own way. */
	private static final boolean OTHER_MOD = FabricLoader.getInstance().isModLoaded("rrls");
	private static final float FADE_IN_MS = 200;
	private static final float FADE_OUT_MS = 200;

	public final Setting.Num cover = add(new Setting.Num("cover", "How much it covers (%)", 15, 0, 90, 5));
	private boolean landIsNew;

	KeepPlaying() {
		super("keep_playing", "Play while loading", "Shows the loading screen see-through when resource packs load in a world, and lets you play on behind it", Category.GAMEPLAY, true);
	}

	/** Without a world there is nothing to see, so there the loading screen stays as it is. */
	public boolean seeThrough(Overlay overlay) {
		if (overlay == null || overlay.getClass() != LoadingOverlay.class || OTHER_MOD || !on()) return false;
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && minecraft.player != null;
	}

	/** For code that lets nothing through while there is a loading screen: null if this one is see-through. */
	public Overlay blocking(Overlay overlay) {
		return seeThrough(overlay) ? null : overlay;
	}

	/** How much of the loading screen is there, from 0 to 1. A time is -1 for something that has not started. */
	public static float fade(long now, long fadeInStart, long fadeOutStart) {
		float in = fadeInStart == -1 ? 1 : Math.clamp((now - fadeInStart) / FADE_IN_MS, 0, 1);
		return fadeOutStart == -1 ? in : Math.min(in, Math.clamp(1 - (now - fadeOutStart) / FADE_OUT_MS, 0, 1));
	}

	/** How bright the logo is. It has thin lines, so it needs more than the color behind it to be seen. */
	public static float logo(float cover) {
		return Math.min(1, cover * 2);
	}

	/** The next time that the game wants to draw all land from scratch, that has already happened. */
	public void landIsNew(boolean already) {
		landIsNew = already;
	}

	/** Whether to leave that out, which is right only once. */
	public boolean skipsNewLand() {
		boolean skip = landIsNew;
		landIsNew = false;
		return skip;
	}
}
