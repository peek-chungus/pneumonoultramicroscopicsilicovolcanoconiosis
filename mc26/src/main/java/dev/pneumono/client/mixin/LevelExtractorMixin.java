package dev.pneumono.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.pneumono.client.camera.OwnCamera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
	/** The game covers the screen with the block that the camera is in, also when the player stands somewhere else. Not for spectators. */
	@ModifyExpressionValue(method = "getViewBlockingState", at = @At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;noPhysics:Z"))
	private static boolean pneumono$seeFromBlocks(boolean spectator) {
		return spectator || OwnCamera.throughBlocks();
	}
}
