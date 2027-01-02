package dev.pneumono.client.mixin;

import dev.pneumono.client.hud.TextHuds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** For the TPS display. The game comes here twice, first on the thread of the network, where nothing on this computer has delayed it yet. */
@Mixin(ClientPacketListener.class)
abstract class ServerTimeMixin {
	@Inject(method = "handleSetTime", at = @At("HEAD"))
	private void pneumono$told(ClientboundSetTimePacket packet, CallbackInfo info) {
		if (!Minecraft.getInstance().isSameThread()) TextHuds.TPS.told(packet.gameTime(), System.nanoTime());
	}
}
