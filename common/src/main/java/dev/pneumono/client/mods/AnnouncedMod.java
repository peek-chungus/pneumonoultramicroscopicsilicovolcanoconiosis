package dev.pneumono.client.mods;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.PlayPayloadHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * Tells servers that a mod is there, the way that mod does it, but only while it is on. It must never be on without telling them: its
 * author lets servers switch it off, and that only works if they know.
 */
public final class AnnouncedMod {
	private record Receiver<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler) {
		void on() {
			ClientPlayNetworking.registerGlobalReceiver(type, handler);
		}

		void off() {
			ClientPlayNetworking.unregisterGlobalReceiver(type.id());
		}
	}

	private final List<Receiver<?>> receivers = new ArrayList<>();
	private boolean on;

	/** Instead of what the mod does while the game starts. Fabric sends the names of all receivers to every server. */
	public <T extends CustomPacketPayload> void add(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler) {
		receivers.add(new Receiver<>(type, handler));
		if (on) receivers.getLast().on();
	}

	/** On a server this also tells that server, at once. */
	void set(boolean on) {
		if (this.on == on) return;
		this.on = on;
		receivers.forEach(on ? Receiver::on : Receiver::off);
	}

	/** Whether the player is on a server of somebody else. */
	static boolean onServer(Minecraft mc) {
		return mc.getConnection() != null && !mc.isLocalServer();
	}
}
