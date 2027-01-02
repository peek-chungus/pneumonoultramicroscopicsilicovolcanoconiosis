package dev.pneumono.client.gui;

import dev.pneumono.client.Look;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * How one of the game's buttons is drawn on the client's screens. It stays the game's own button underneath, so sounds, keyboard
 * control, tooltips and the narrator keep working. All sizes come from the height of the button.
 */
public final class ButtonLook {
	enum Kind {
		/** One of the two ways to play. It fills with the theme's color under the mouse. */
		BIG(0.24F, 0.44F, 0.315F, true),
		/** A picture and a name, on the left. */
		ROW(0.26F, 0.42F, 0.32F, false),
		/** The same, for something that is on. */
		CHOSEN(0.26F, 0.42F, 0.32F, false),
		/** Quiet, with or without a name. */
		SMALL(0.27F, 0.48F, 0.34F, false),
		/** Only a name, in the middle. */
		PLAIN(0.28F, 0, 0.43F, false),
		/** The same, and the one that most players want next. */
		MAIN(0.28F, 0, 0.43F, true),
		/** Only a small text, without a box around it. */
		LINE(0, 0, 0.6F, false),
		/** The client's logo, or a picture, on one of the game's own buttons, for menus that keep their look. */
		LOGO(0, 0.86F, 0, false),
		/** The screen draws it itself. */
		HIDDEN(0, 0, 0, false);

		private final float corner;
		private final float icon;
		private final float text;
		private final boolean bold;

		Kind(float corner, float icon, float text, boolean bold) {
			this.corner = corner;
			this.icon = icon;
			this.text = text;
			this.bold = bold;
		}

		/** How wide a button with only this text has to be. */
		float width(String text, float height, float dots) {
			return Paint.width(text, height * this.text, bold, dots) + height;
		}
	}

	/** A button that has one. All of the game's have, but it is null until a screen of the client gives it one. */
	public interface Holder {
		ButtonLook pneumono$look();

		void pneumono$look(ButtonLook look);
	}

	/** A button that can have news, like 26.4's button for friends. */
	public interface News {
		/** How many, or 0. */
		int pneumono$news();
	}

	private static final Identifier GAME_BUTTON = Identifier.withDefaultNamespace("widget/button"), GAME_BUTTON_LIT = Identifier.withDefaultNamespace("widget/button_highlighted");
	static final ButtonLook HIDDEN = new ButtonLook(Kind.HIDDEN, null, null);

	private static final String[] COUNTS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "9+"};

	private final Kind kind;
	/** One of the pictures in icons.txt, or null. */
	private final String icon;
	/** What is written on it. Null for the name that the game gave it, and empty for none. */
	private final String name;
	private final Motion light = new Motion();
	private Component message;
	private String text = "";
	private String fitted = "";
	private float fittedFor;
	private Look.Font fittedIn;

	ButtonLook(Kind kind, String icon, String name) {
		this.kind = kind;
		this.icon = icon;
		this.name = name;
	}

	static void set(AbstractWidget button, ButtonLook look) {
		((Holder) button).pneumono$look(look);
	}

	static ButtonLook of(AbstractWidget button) {
		return button instanceof Holder holder ? holder.pneumono$look() : null;
	}

	/** Buttons on the client's own screens look like this if nothing else was said. */
	public static void plain(List<? extends GuiEventListener> children) {
		for (GuiEventListener child : children) {
			if (child instanceof Button button && of(button) == null && !(button instanceof PlainTextButton) && !square(button)) set(button, new ButtonLook(Kind.PLAIN, null, null));
		}
	}

	/** Another look would hide its picture. The class alone does not tell: 26.4's quit button is an icon button with text. */
	static boolean square(Button button) {
		return button.getWidth() == button.getHeight() || button instanceof SpriteIconButton && button.getWidth() <= 24;
	}

	/** Text only gets built again if the game gives the button another name. */
	private String text(AbstractWidget button) {
		if (name != null) return name;
		if (message != button.getMessage()) {
			message = button.getMessage();
			text = message.getString();
			// These say that another menu opens. Our buttons are quieter without them.
			if (text.endsWith("...")) text = text.substring(0, text.length() - 3);
			fittedFor = 0;
		}
		return text;
	}

	private String fit(Paint paint, String whole, float size, float room) {
		if (fittedFor != room || fittedIn != Modules.LOOK.font.get()) {
			fittedFor = room;
			fittedIn = Modules.LOOK.font.get();
			fitted = paint.fit(whole, size, kind.bold, room);
		}
		return fitted;
	}

	/** Whether the player went to this button with the keyboard. A click also leaves it focused, but it must not stay lit then. */
	static boolean byKeyboard(AbstractWidget button) {
		return button.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
	}

	public void draw(Draw draw, AbstractWidget button) {
		if (kind == Kind.HIDDEN) return;
		if (kind == Kind.LOGO) {
			// A resource pack can change this picture, and then the button still fits to those around it.
			draw.sprite(button.isHovered() || button.isFocused() ? GAME_BUTTON_LIT : GAME_BUTTON, button.getX(), button.getY(), button.getWidth(), button.getHeight());
			Paint paint = Paint.on(draw);
			float size = button.getHeight() * kind.icon;
			// The logo fills its square, the other pictures have some room around them.
			size *= icon == null ? 0.7F : 0.72F;
			float left = button.getX() + (button.getWidth() - size) / 2, top = button.getY() + (button.getHeight() - size) / 2;
			if (icon == null) Logo.draw(paint, left, top, size, false);
			else paint.icon(icon, left, top, size, 0xFFFFFFFF, Theme.current().light() ? 0xFFFFFFFF : Theme.current().accent);
			paint.done();
			return;
		}
		Theme theme = Theme.current();
		float x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight(), corner = h * kind.corner;
		float light = this.light.go(button.active && (button.isHovered() || byKeyboard(button)));
		if (kind == Kind.LINE) {
			Paint paint = Paint.on(draw);
			float size = h * kind.text;
			paint.text(text(button), x, y + h / 2, size, false, Paint.mix(Theme.mix(theme.dim, theme.text, 0.6), theme.text, light));
			if (light > 0) paint.rect(x, y + h - paint.hair(), w * light, paint.hair(), Theme.alpha(theme.text, Math.round(160 * light)));
			paint.done();
			return;
		}
		boolean fills = kind == Kind.BIG, main = kind == Kind.MAIN || kind == Kind.CHOSEN;
		Paint paint = Paint.on(draw);
		if (fills) paint.glow(x, y + h * 0.08F, w, h, corner, h * 0.4F, Theme.alpha(0, 70));
		int base = kind == Kind.PLAIN ? Theme.alpha(theme.hover, 190) : Theme.alpha(theme.panel, button.active ? 200 : 140);
		if (fills || main) {
			if (light > 0 && fills) paint.glow(x, y + h * 0.1F, w, h, corner, h * 0.5F, Theme.alpha(theme.accent, Math.round(95 * light)));
			float full = !button.active ? 0 : main ? 0.88F + 0.12F * light : light;
			int over = theme.light() ? theme.accent : Theme.mix(theme.accent, 0xFFFFFFFF, 0.16), under = Theme.mix(theme.accent, theme.lavaCool, main ? 0 : 0.18);
			paint.round(x, y, w, h, corner, Paint.mix(base, main ? theme.accent : over, full), Paint.mix(base, under, full));
		} else {
			paint.round(x, y, w, h, corner, Paint.mix(base, Theme.alpha(theme.hover, 245), light));
		}
		int edge = Theme.alpha(theme.text, button.active ? 30 : 14);
		paint.ring(x, y, w, h, corner, Paint.mix(edge, fills || main ? Theme.alpha(0xFFFFFF, 90) : Theme.alpha(theme.accent, 200), light));
		int ink = !button.active ? theme.dim : fills ? Theme.mix(theme.text, theme.onAccent, light) : main ? theme.onAccent : kind == Kind.SMALL ? Theme.mix(theme.dim, theme.text, 0.55 + 0.45 * light) : theme.text;
		int second = !button.active || kind == Kind.SMALL ? ink : fills ? Theme.mix(theme.accent, theme.onAccent, light) : main ? theme.onAccent : theme.accent;
		String label = text(button);
		float size = h * kind.text, middle = y + h / 2;
		if (kind == Kind.PLAIN || kind == Kind.MAIN) {
			paint.centered(fit(paint, label, size, w - h * 0.5F), x + w / 2, middle, size, false, ink);
		} else {
			float icon = h * kind.icon, side = label.isEmpty() ? (w - icon) / 2 : h * 0.36F;
			float slide = fills ? h * 0.05F * light : 0;
			paint.icon(this.icon, x + side + slide, middle - icon / 2, icon, ink, second);
			if (!label.isEmpty()) {
				float from = side + icon + h * (fills ? 0.3F : 0.26F) + slide;
				paint.text(fit(paint, label, size, w - from - h * 0.2F), x + from, middle, size, kind.bold, ink);
			}
			if (fills && light > 0) {
				float arrow = h * 0.34F;
				paint.icon("arrow", x + w - arrow - h * 0.36F - h * 0.18F * (1 - light), middle - arrow / 2, arrow, Theme.alpha(ink, Math.round(255 * light)), 0);
			}
		}
		if (button instanceof News news && news.pneumono$news() > 0) {
			float side = h * 0.52F, left = x + w - side * 0.68F, top = y - side * 0.32F;
			paint.round(left, top, side, side, side / 2, theme.accent);
			paint.centered(COUNTS[Math.min(news.pneumono$news(), COUNTS.length) - 1], left + side / 2, top + side / 2, side * 0.66F, true, theme.onAccent);
		}
		paint.done();
	}

	/** How wide a button of this look has to be for its text. */
	float width(AbstractWidget button, float height, float dots) {
		String label = text(button);
		if (label.isEmpty()) return height;
		return height * (0.36F + kind.icon + 0.26F + 0.4F) + Paint.width(label, height * kind.text, kind.bold, dots);
	}
}
