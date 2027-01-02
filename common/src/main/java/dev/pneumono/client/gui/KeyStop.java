package dev.pneumono.client.gui;

import dev.pneumono.client.platform.Game;
import dev.pneumono.client.platform.HiddenWidget;
import dev.pneumono.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Predicate;
import java.util.function.Supplier;

/** A place that the Tab key goes to, on something that the screen draws and that the mouse uses without a button. */
final class KeyStop extends HiddenWidget {
	private final Supplier<String> says;
	private final Predicate<KeyEvent> keys;
	/** Enter and Space repeat while they are held. Only the first press may switch something. */
	private int held = -1;

	/** The narrator reads what it says after each key that was used. */
	KeyStop(int x, int y, int width, int height, Supplier<String> says, Predicate<KeyEvent> keys) {
		super(x, y, width, height);
		this.says = says;
		this.keys = keys;
	}

	/** Left and right change a setting. Enter and Space switch it, or go on to the next choice. */
	static KeyStop of(int x, int y, int width, int height, Supplier<Setting<?>> setting, Predicate<KeyEvent> keys) {
		return new KeyStop(x, y, width, height, () -> setting.get().name + ": " + setting.get().display(), keys);
	}

	/** False if this key does nothing for the setting. */
	static boolean change(Setting<?> setting, KeyEvent event) {
		if (event.isLeft()) setting.step(-1);
		else if (event.isRight()) setting.step(1);
		else if (!event.isSelection() || setting instanceof Setting.Num || setting instanceof Setting.Text) return false;
		else if (setting instanceof Setting.Bool bool) bool.toggle();
		else setting.step(1);
		return true;
	}

	/** What the narrator reads for it. */
	String says() {
		return says.get();
	}

	/** Whether the player went here with the keyboard. */
	boolean chosen() {
		return isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isSelection()) {
			if (held == event.key()) return true;
			held = event.key();
		}
		if (!keys.test(event)) return false;
		if (Game.screen() != null) Game.screen().triggerImmediateNarration(true);
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (event.key() == held) held = -1;
		return false;
	}

	@Override
	public void setFocused(boolean focused) {
		super.setFocused(focused);
		held = -1;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, Component.literal(says.get()));
	}
}
