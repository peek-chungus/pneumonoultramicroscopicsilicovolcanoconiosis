package dev.pneumono.client.mixin;

import dev.pneumono.client.slop.Kills;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** At the end of each, because the game starts all of them on another thread first and leaves there before it does anything. */
@Mixin(ClientPacketListener.class)
abstract class KillsMixin {
	@Inject(method = "handleDamageEvent", at = @At("RETURN"))
	private void pneumono$damage(ClientboundDamageEventPacket packet, CallbackInfo info) {
		Kills.damage(packet);
	}

	@Inject(method = "handleEntityEvent", at = @At("RETURN"))
	private void pneumono$event(ClientboundEntityEventPacket packet, CallbackInfo info) {
		if (Minecraft.getInstance().level != null) Kills.event(packet.getEntity(Minecraft.getInstance().level), packet.getEventId());
	}

	@Inject(method = "handlePlayerCombatKill", at = @At("RETURN"))
	private void pneumono$ownDeath(ClientboundPlayerCombatKillPacket packet, CallbackInfo info) {
		if (Minecraft.getInstance().player != null && packet.playerId() == Minecraft.getInstance().player.getId()) Kills.ownDeath();
	}
}
