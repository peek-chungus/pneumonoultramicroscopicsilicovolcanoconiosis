package dev.pneumono.client.mixin;

import dev.pneumono.client.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ServerDistanceMixin {
	/**
	 * A server says how far you can see there when you join. The game only took note of that at the end of joining. By then it had got
	 * the world ready for your own view distance, or for the last server's, and in the first frame it threw that away and did it
	 * again. Both while it stands still, which makes it catch up on ticks, and the server sees that.
	 */
	@Inject(method = "handleLogin", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"))
	private void pneumono$tellFirst(ClientboundLoginPacket packet, CallbackInfo info) {
		if (Modules.FEWER_FREEZES.on()) Minecraft.getInstance().options.setServerRenderDistance(packet.chunkRadius());
	}
}
