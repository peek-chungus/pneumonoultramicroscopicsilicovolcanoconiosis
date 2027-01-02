package dev.pneumono.test.mixin;

import dev.pneumono.test.OwnCameraTest;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
abstract class SentPacketsProbe {
	@Shadow public abstract PacketFlow getSending();

	@Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
	private void pneumono$sends(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo info) {
		if (getSending() == PacketFlow.SERVERBOUND) OwnCameraTest.sent(packet);
	}
}
