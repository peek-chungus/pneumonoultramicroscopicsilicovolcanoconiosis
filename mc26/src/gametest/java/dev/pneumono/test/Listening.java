package dev.pneumono.test;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.sounds.SoundEventListener;

import java.util.function.Consumer;

/** What the game says and plays, which each version keeps somewhere else. */
final class Listening {
	private Listening() {}

	/** Tells the name of every sound that the game plays. */
	static SoundEventListener to(Consumer<String> names) {
		return (sound, set, range, looping) -> names.accept(sound.getIdentifier().toString());
	}

	/** The game's popups. */
	static ToastManager notices(Minecraft mc) {
		return mc.gui.toastManager();
	}
}
