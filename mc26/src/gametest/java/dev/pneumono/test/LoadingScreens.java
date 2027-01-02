package dev.pneumono.test;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;

import java.util.Optional;
import java.util.function.Consumer;

/** The loading screen with the logo. It is kept in another place in each Minecraft version. */
final class LoadingScreens {
	private LoadingScreens() {}

	/** Shows the one that comes when resource packs load again. */
	static void show(Minecraft minecraft, ReloadInstance loading, Consumer<Optional<Throwable>> onFinish) {
		minecraft.gui.setOverlay(new LoadingOverlay(minecraft, loading, onFinish, true));
	}
}
