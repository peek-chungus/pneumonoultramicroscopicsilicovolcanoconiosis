package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.gui.GlassPane;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

/** Behind the client's menus there is glass instead of the game's blur. */
@Mixin(GameRenderer.class)
abstract class GlassMixin {
	@WrapMethod(method = "processBlurEffect")
	private void pneumono$glass(Operation<Void> blur) {
		if (!GlassPane.render()) blur.call();
	}
}
