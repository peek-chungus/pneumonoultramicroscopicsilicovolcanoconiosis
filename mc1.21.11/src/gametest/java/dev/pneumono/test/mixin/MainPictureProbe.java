package dev.pneumono.test.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a test draw somewhere else than on the screen, the way that map mods do. */
@Mixin(Minecraft.class)
public interface MainPictureProbe {
	@Mutable
	@Accessor("mainRenderTarget")
	void pneumono$drawInto(RenderTarget target);
}
