package dev.pneumono.client;

import dev.pneumono.client.gui.ScreenshotPopup;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.shots.Shots;
import dev.pneumono.core.Loudness;
import dev.pneumono.core.Module;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A sound and a small picture in the corner instead of the line in chat. All screenshots are in {@link dev.pneumono.client.gui.ScreenshotScreen}. */
public final class Screenshots extends Module {
	private static final Identifier SHUTTER = Identifier.fromNamespaceAndPath("pneumono", "screenshot");
	/** If no new frame gets drawn, because the window is minimized, the screenshot is taken anyway. */
	private static final int MOST_FRAMES = 30;

	public final Setting.Bool sound = add(new Setting.Bool("sound", "Camera sound", true));
	public final Setting.Num loudness = add(new Setting.Num("loudness", "Loudness (%)", 50, 10, 100, Loudness.STEP));
	public final Setting.Num seconds = add(new Setting.Num("seconds", "Popup stays (s)", 4, 2, 10, 1));

	private final List<Runnable> waiting = new ArrayList<>();
	private int frames;

	Screenshots() {
		super("screenshots", "Screenshots", "A camera sound and a small picture in the corner when you take a screenshot, and a menu with all of them", Category.VISUAL, true);
	}

	@Override
	public List<Setting<?>> shownSettings() {
		return sound.get() ? settings() : List.of(sound, seconds);
	}

	/**
	 * The player pressed the key for a screenshot.
	 *
	 * @param say  what the game does with its message
	 * @param grab takes the screenshot of the last frame, and gives its message to this
	 */
	public void take(Consumer<Component> say, Consumer<Consumer<Component>> grab) {
		if (!on()) {
			grab.accept(say);
			return;
		}
		if (sound.get()) Game.playSound(SHUTTER, Loudness.strength(loudness.get()));
		Consumer<Component> message = text -> {
			File file = saved(text);
			// The game's own message says what went wrong.
			if (file == null) say.accept(text);
			else Minecraft.getInstance().execute(() -> show(file));
		};
		if (waiting.isEmpty()) frames = 0;
		ScreenshotPopup.makeWay();
		waiting.add(() -> grab.accept(message));
	}

	private static void show(File file) {
		ScreenshotPopup.show(Shots.taken(file.toPath()));
		Minecraft.getInstance().getNarrator().saySystemQueued(Component.literal("Screenshot saved"));
	}

	/** Where the screenshot is, or null if this says something else. */
	private static File saved(Component message) {
		if (!(message.getContents() instanceof TranslatableContents text) || !text.getKey().equals("screenshot.success") || text.getArgs().length == 0) return null;
		return text.getArgs()[0] instanceof Component name && name.getStyle().getClickEvent() instanceof ClickEvent.OpenFile open ? open.file() : null;
	}

	/**
	 * Before each frame, when the last one is complete. VulkanMod may have begun the next one while the key is handled, and that is
	 * nothing but sky. And a popup that was still there must not be in the next screenshot, so that one waits for a frame without it.
	 */
	void frame() {
		if (waiting.isEmpty() || !ScreenshotPopup.outOfTheWay() && ++frames < MOST_FRAMES) return;
		List<Runnable> now = List.copyOf(waiting);
		waiting.clear();
		now.forEach(Runnable::run);
	}
}
