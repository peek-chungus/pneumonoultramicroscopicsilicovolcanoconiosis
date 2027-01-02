package dev.pneumono.client.mixin;

import dev.pneumono.client.ReloadStep;
import dev.pneumono.client.gui.GameWidgets;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.Executor;

@Mixin(ReloadableResourceManager.class)
abstract class ReloadableResourceManagerMixin {
	/** The first one is for the threads in the background, the second one is the game itself. */
	@ModifyVariable(method = "createReload", at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private Executor pneumono$steps(Executor game) {
		return ReloadStep.on(game);
	}

	/** The resource packs may be others now. */
	@Inject(method = "createReload", at = @At("RETURN"))
	private void pneumono$packsChanged(CallbackInfoReturnable<ReloadInstance> info) {
		GameWidgets.packsChanged();
	}
}
