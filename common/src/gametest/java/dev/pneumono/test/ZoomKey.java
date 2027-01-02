package dev.pneumono.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.PneumonoClient;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.KeyMapping;

/** The zoom starts out without a key, and every test starts with the keys that players start with. */
final class ZoomKey {
	private ZoomKey() {}

	/** Where the game saves hotbars and where other mods zoom, so a test with this key finds out more. */
	static void onC(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			PneumonoClient.ZOOM_KEY.setKey(InputConstants.getKey("key.keyboard.c"));
			KeyMapping.resetMapping();
		});
	}
}
