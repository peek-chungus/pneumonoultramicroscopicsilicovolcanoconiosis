package dev.pneumono.client.hud;

import dev.pneumono.core.HudLayout;
import dev.pneumono.core.LastingArea;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;

/** The icons of the player's potions in the upper right corner: one row for good ones, and one below for bad ones. */
public final class PotionIcons {
	private static final int ICON = 25;
	private static final LastingArea AREA = new LastingArea();

	private PotionIcons() {}

	/** How much of the corner they take, in units of the game's GUI, or 0 without any. */
	public static int high() {
		return count(false) > 0 ? 2 * ICON + 1 : count(true) > 0 ? ICON : 0;
	}

	private static int count(boolean good) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.player.getActiveEffects().isEmpty()) return 0;
		int count = 0;
		for (MobEffectInstance effect : minecraft.player.getActiveEffects()) if (effect.showIcon() && effect.getEffect().value().isBeneficial() == good) count++;
		return count;
	}

	/**
	 * Tells the layout of the HUD where they are. An inventory hides them for as long as it is open, and the boxes stay where they
	 * are then. They also wait a few seconds after the last potion, because the next one often comes right away.
	 */
	static void keepFree(HudLayout layout, float gameUnit) {
		int high = high(), right = Minecraft.getInstance().getWindow().getGuiScaledWidth();
		long now = System.nanoTime();
		if (high > 0) AREA.add(right - ICON * Math.max(count(true), count(false)), 0, right, high, now);
		if (AREA.shown(now)) layout.keepFree(HudLayout.POTIONS, gameUnit, (int) AREA.left(), 0, (int) AREA.right(), (int) AREA.bottom());
		else layout.keepFree(HudLayout.POTIONS, gameUnit, 0, 0, 0, 0);
	}
}
