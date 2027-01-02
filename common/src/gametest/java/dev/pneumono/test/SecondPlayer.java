package dev.pneumono.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Another player on the server of a test. Nobody is behind it, but for the server and for our game it is like any other. */
final class SecondPlayer {
	final ServerPlayer player;
	private final ClientGameTestContext context;
	private final TestSingleplayerContext world;

	/** Comes in this many blocks in front of the player. */
	SecondPlayer(ClientGameTestContext context, TestSingleplayerContext world, String name, double away) {
		this.context = context;
		this.world = world;
		player = world.getServer().computeOnServer(server -> {
			ServerPlayer first = server.getPlayerList().getPlayers().getFirst();
			GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
			CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
			ServerPlayer made = new ServerPlayer(server, first.level(), profile, cookie.clientInformation());
			Connection connection = new Connection(PacketFlow.SERVERBOUND) {
				/** The tests wait until every packet has arrived, and these never would. */
				@Override
				public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {}
			};
			new EmbeddedChannel(connection);
			server.getPlayerList().placeNewPlayer(connection, made, cookie);
			made.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			made.snapTo(first.getX(), first.getY(), first.getZ() + away, 180, 0);
			made.setYHeadRot(180);
			return made;
		});
		context.waitFor(mc -> mc.level.getEntity(player.getId()) != null && mc.level.getEntity(player.getId()).distanceTo(mc.player) < away + 1, 200);
	}

	void leave() {
		world.getServer().runOnServer(server -> server.getPlayerList().remove(player));
		context.waitFor(mc -> mc.level.getEntity(player.getId()) == null, 200);
	}
}
