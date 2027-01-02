package dev.pneumono.client;

import dev.pneumono.client.platform.Game;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;

import java.lang.ref.WeakReference;

/**
 * Tells the player that a server may not allow what they just started to use, once each time they join one. {@link ServerNotice} only
 * knows the rules of a few. Render thread only.
 */
public final class ServerWarning {
	private final String text;
	private WeakReference<Connection> told = new WeakReference<>(null);

	public ServerWarning(String text) {
		this.text = text;
	}

	/** Does nothing in the player's own worlds. Needs a player. */
	public void show(Minecraft mc) {
		Connection connection = mc.player.connection.getConnection();
		if (mc.hasSingleplayerServer() || told.refersTo(connection)) return;
		told = new WeakReference<>(connection);
		Game.showMessage(text);
	}
}
