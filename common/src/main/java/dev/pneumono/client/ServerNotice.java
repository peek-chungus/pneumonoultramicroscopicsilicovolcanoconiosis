package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import dev.pneumono.core.Module;
import dev.pneumono.core.ServerRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** Tells the player once each time they join a server which of the features they have on its rules do not allow. It switches nothing off. */
final class ServerNotice {
	/** The address that was looked up last. The game keeps the same text for as long as the player is there. */
	private static String known;
	/** The connection the player was told about. Networks move players between their servers without ending it. */
	private static WeakReference<Connection> told = new WeakReference<>(null);

	private ServerNotice() {}

	static void tick(Minecraft mc) {
		ServerData server = mc.player == null ? null : mc.getCurrentServer();
		String address = server == null ? null : server.ip;
		if (address == known) return;
		known = address;
		ServerRules.Rule rule = ServerRules.find(address);
		if (rule == null) return;
		Connection connection = mc.player.connection.getConnection();
		if (told.refersTo(connection)) return;
		List<String> on = new ArrayList<>(Modules.TILES.stream().filter(m -> m.on() && rule.modules().contains(m.id)).map(m -> m.name).toList());
		if (Modules.SPRINT_TOGGLE.on() && Modules.SPRINT_TOGGLE.always.get() && rule.modules().contains("always_sprint")) on.add("Always sprint");
		if (on.isEmpty()) return;
		told = new WeakReference<>(connection);
		Game.showMessage("The rules of " + rule.server() + " do not allow: " + String.join(", ", on) + ". The client leaves them on");
	}
}
