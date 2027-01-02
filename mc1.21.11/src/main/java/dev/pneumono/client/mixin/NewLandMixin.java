package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pneumono.client.Modules;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LevelRenderer.class)
abstract class NewLandMixin {
	/** All land would vanish a second time while the player looks at it. */
	@WrapMethod(method = "allChanged")
	private void pneumono$onlyOnce(Operation<Void> all) {
		if (!Modules.KEEP_PLAYING.skipsNewLand()) all.call();
	}
}
