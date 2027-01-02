package dev.pneumono.client.mixin;

import dev.pneumono.client.Displays;
import net.minecraft.client.renderer.special.BannerSpecialRenderer;
import net.minecraft.world.level.block.BannerBlock.AttachmentType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Banners on a wall hang lower than the game says, because it only looks at those on the ground. See {@link Displays#exact}. */
@Mixin(BannerSpecialRenderer.class)
abstract class BannerPlaceMixin implements Displays.Elsewhere {
	@Shadow @Final private AttachmentType attachment;

	@Override
	public boolean pneumono$elsewhere() {
		return attachment != AttachmentType.GROUND;
	}
}
