package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game has just worked out what the player looks at, and comes here once per tick while no menu is open. */
@Mixin(Minecraft.class)
abstract class AutoClickerMixin {
	@Inject(method = "handleKeybinds", at = @At("HEAD"))
	private void pneumono$autoClick(CallbackInfo info) {
		Modules.AUTO_CLICKER.beforeKeys((Minecraft) (Object) this);
	}
}
