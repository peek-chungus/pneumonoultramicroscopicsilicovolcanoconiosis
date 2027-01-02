package dev.pneumono.client.hud;

import dev.pneumono.core.HudPosition.Anchor;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Any text that the player likes to have on the screen. */
public final class CustomTextHud extends TextHud {
	public enum Color {
		WHITE(0xFFFFFFFF), RED(0xFFFF5B4D), ORANGE(0xFFFF9A3D), YELLOW(0xFFFFE04D), GREEN(0xFF6BE36B), BLUE(0xFF5CB3FF), PURPLE(0xFFB98CFF), PINK(0xFFFF8AC6), GRAY(0xFFAAAAAA);

		private final int argb;

		Color(int argb) {
			this.argb = argb;
		}
	}

	public final Setting.Text text = add(new Setting.Text("text", "Text", "Your text", 60));
	public final Setting.Choice<Color> color = add(new Setting.Choice<>("color", "Color", Color.WHITE));

	public CustomTextHud() {
		super("custom_text", "Custom text", "Puts your own text on the screen. Type it in the settings, and drag it where you want it", false, Anchor.START, Anchor.START, 4, 72);
	}

	@Override
	List<String> content(Minecraft mc) {
		return text.get().isBlank() ? List.of() : List.of(text.get());
	}

	@Override
	List<String> sample() {
		return List.of(text.get().isBlank() ? text.defaultValue : text.get());
	}

	@Override
	int color() {
		return color.get().argb;
	}
}
