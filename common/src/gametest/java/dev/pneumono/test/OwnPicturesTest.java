package dev.pneumono.test;

import dev.pneumono.client.PneumonoClient;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Map mods draw their land into pictures of their own, and the game draws those on the screen later. Checks that everything in such a
 * picture is where OpenGL puts it, also next to VulkanMod. No world is needed for that.
 */
public final class OwnPicturesTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (WorldLoadTest.requested() || PneumonoClient.BASELINE) return;
		List<String> problems = new ArrayList<>();
		context.runOnClient(mc -> OwnPictures.draw(mc, problems));
		// What is drawn only reaches the graphics card at the end of a frame.
		context.waitTicks(3);
		context.runOnClient(mc -> OwnPictures.read());
		context.waitFor(mc -> OwnPictures.isRead(), 200);
		context.runOnClient(mc -> OwnPictures.check(problems));
		if (!problems.isEmpty()) throw new AssertionError(String.join("\n", problems));
	}
}
