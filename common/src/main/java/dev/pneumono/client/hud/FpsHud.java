package dev.pneumono.client.hud;

import dev.pneumono.client.Frames;
import dev.pneumono.core.HudPosition.Anchor;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Frames per second, and for those who ask for it how low they dip when the game stutters. */
public final class FpsHud extends TextHud {
	private static final List<String> SAMPLE = List.of("120 FPS"), WITH_LOW = List.of("120 FPS (90 low)");
	public final Setting.Bool low = add(new Setting.Bool("low", "Also show the lowest FPS", false));

	FpsHud() {
		super("fps", "FPS", "Frames per second. Its settings can also show how low it dips when the game stutters", true, Anchor.START, Anchor.START, 4, 4, SAMPLE, null);
	}

	@Override
	List<String> sample() {
		return low.get() ? WITH_LOW : SAMPLE;
	}

	@Override
	List<String> content(Minecraft mc) {
		long lowest = low.get() ? Math.round(Frames.LOW.get()) : 0;
		return List.of(lowest == 0 ? mc.getFps() + " FPS" : mc.getFps() + " FPS (" + lowest + " low)");
	}
}
