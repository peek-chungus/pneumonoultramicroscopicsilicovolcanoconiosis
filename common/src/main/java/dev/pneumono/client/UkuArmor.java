package dev.pneumono.client;

import com.mojang.blaze3d.platform.Window;
import dev.pneumono.core.HudLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import ru.berdinskiybear.armorhud.ArmorHudMod;
import ru.berdinskiybear.armorhud.config.ArmorHudConfig;
import ru.berdinskiybear.armorhud.config.ArmorHudConfig.Anchor;
import ru.berdinskiybear.armorhud.config.UkulibIntegration;

/** Everything that needs the classes of uku's Armor HUD. Only {@link ArmorDisplay} uses it, and only when that mod is there. */
final class UkuArmor {
	/** Four slots in a row, as the hotbar draws them. */
	private static final int LONG = 82, SLOT = 22;
	/** From the middle of the screen to the armor, and how much farther it goes to make room for the slot of the off hand. */
	private static final int BESIDE_HOTBAR = 98, OFF_HAND = 29;
	/** Numbers for the durability are above or below lying slots, or beside standing ones. */
	private static final int NUMBER_HEIGHT = 9, NUMBER_WIDTH = 26;

	private UkuArmor() {}

	static Screen settings(Screen parent) {
		return new UkulibIntegration().supplyConfigScreen().apply(parent);
	}

	/** Always the room for all four pieces, so that nothing jumps when the player takes one off. */
	static void keepFree(HudLayout layout, float gameUnit, boolean on) {
		ArmorHudConfig config = ArmorHudMod.getManager().getConfig();
		if (!on || !config.isEnabled()) {
			layout.keepFree(HudLayout.ARMOR, gameUnit, 0, 0, 0, 0);
			return;
		}
		Window window = Minecraft.getInstance().getWindow();
		int screenWidth = window.getGuiScaledWidth(), screenHeight = window.getGuiScaledHeight();
		boolean upright = config.getOrientation() == ArmorHudConfig.Orientation.VERTICAL;
		boolean onLeft = config.getSide() == ArmorHudConfig.Side.LEFT;
		int width = upright ? SLOT : LONG, height = upright ? LONG : SLOT;
		Anchor anchor = config.getAnchor();
		if (anchor == Anchor.HOTBAR && config.getOffhandSlotBehavior() != ArmorHudConfig.OffhandSlotBehavior.ALWAYS_IGNORE) width += OFF_HAND;
		int x, y;
		if (anchor == Anchor.HOTBAR) x = screenWidth / 2 + (onLeft ? -BESIDE_HOTBAR - width - config.getOffsetX() : BESIDE_HOTBAR + config.getOffsetX());
		else if (anchor == Anchor.TOP_CENTER) x = (screenWidth - width) / 2 + (onLeft ? config.getOffsetX() : -config.getOffsetX());
		else x = onLeft ? config.getOffsetX() : screenWidth - width - config.getOffsetX();
		if (anchor == Anchor.HOTBAR || anchor == Anchor.BOTTOM) y = screenHeight - height - config.getOffsetY();
		else if (anchor == Anchor.TOP || anchor == Anchor.TOP_CENTER) y = config.getOffsetY();
		// Halfway down, which only the version for 26.4.1 has.
		else y = (screenHeight - height) / 2 + config.getOffsetY();
		if (config.getDurabilityDisplay() != ArmorHudConfig.DurabilityDisplay.BAR) {
			if (upright) {
				if (onLeft == (anchor == Anchor.HOTBAR)) x -= NUMBER_WIDTH;
				width += NUMBER_WIDTH;
			} else {
				if (!anchor.isTop()) y -= NUMBER_HEIGHT;
				height += NUMBER_HEIGHT;
			}
		}
		layout.keepFree(HudLayout.ARMOR, gameUnit, x, y, x + width, y + height);
	}
}
