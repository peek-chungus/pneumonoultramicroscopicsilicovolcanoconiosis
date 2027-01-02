package dev.pneumono.test.mixin;

import dev.pneumono.test.ClientTest;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class JoinProbe {
	/** The game gets the land of a new world ready in here, for this view distance. */
	@Inject(method = "setLevel", at = @At("HEAD"))
	private void pneumono$newWorld(CallbackInfo info) {
		ClientTest.distance = Minecraft.getInstance().options.getEffectiveRenderDistance();
	}
}
