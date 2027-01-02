package dev.pneumono.client.platform;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** How the game draws things on a body whose picture has holes, seen from both sides. */
public final class Cutout {
	private Cutout() {}

	public static RenderType of(Identifier picture) {
		return RenderTypes.entityCutoutNoCull(picture);
	}
}
