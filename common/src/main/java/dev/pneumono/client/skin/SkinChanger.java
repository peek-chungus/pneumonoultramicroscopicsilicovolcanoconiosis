package dev.pneumono.client.skin;

import dev.pneumono.core.Module;

/** The player's character on the title screen, which leads to {@link dev.pneumono.client.gui.SkinScreen}. */
public final class SkinChanger extends Module {
	public SkinChanger() {
		super("skins", "Skin changer", "Shows your character on the title screen. Click it to change your skin, without the Minecraft website", Category.VISUAL, true);
	}
}
