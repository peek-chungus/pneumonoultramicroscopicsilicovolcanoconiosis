package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.Modules;
import dev.pneumono.client.camera.OwnCamera;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class KeyboardInputMixin extends ClientInput {
	/** Answers for the sprint key only, so that everything else about sprinting is up to the game. */
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z", ordinal = 0),
			slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;keySprint:Lnet/minecraft/client/KeyMapping;")))
	private boolean pneumono$alwaysSprint(boolean down) {
		return down || Modules.SPRINT_TOGGLE.holds();
	}

	/** With Freecam the keys move the camera. For the player it is as if nobody pressed any. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void pneumono$standStill(CallbackInfo info) {
		if (!OwnCamera.flying()) return;
		keyPresses = new Input(false, false, false, false, false, OwnCamera.sneaks(), false);
		moveVector = Vec2.ZERO;
	}
}
