package dev.pneumono.client.mixin;

import dev.pneumono.client.slop.Kills;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Some servers don't say who hurt whom, so the client remembers whom the player hit. */
@Mixin(MultiPlayerGameMode.class)
abstract class HitMixin {
	@Inject(method = "attack", at = @At("HEAD"))
	private void pneumono$hit(Player player, Entity target, CallbackInfo info) {
		Kills.hit(target);
	}
}
