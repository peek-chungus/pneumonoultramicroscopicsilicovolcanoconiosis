package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.visual.Fog;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Fog settings in a side panel, with the world in clear view so that every change shows right away. */
public final class FogEditorScreen extends ClientScreen {
	private static final int LEFT = 8;
	private static final int WIDTH = 176;
	private static final int TOP = 8;
	private static final int FIRST_ROW = TOP + 20;
	private static final int ROW = 22;
	private static final String NOT_HERE = "Water, lava, snow and Blindness keep their own fog";

	private final Fog fog = Modules.FOG;
	private final List<Setting<?>> settings = fog.settings();
	private final List<KeyStop> stops = new ArrayList<>();
	/** For each setting: how far it is lit, and how far it is on. */
	private final List<Motion> lights = settings.stream().map(s -> new Motion()).toList();
	private final List<Motion> ons = settings.stream().map(s -> new Motion()).toList();
	private Setting.Num dragging;
	private Button onOff;
	private Button reset;

	public FogEditorScreen(Screen parent) {
		super(Component.literal("Edit fog"), parent);
	}

	private int rowsBottom() {
		return FIRST_ROW + settings.size() * ROW;
	}

	/** For the line at the bottom, see below. */
	@Override
	protected int neededWidth() {
		return 320;
	}

	@Override
	protected int neededHeight() {
		return rowsBottom() + 28 + TOP;
	}

	@Override
	protected void build() {
		stops.clear();
		for (int i = 0; i < settings.size(); i++) {
			Setting<?> s = settings.get(i);
			stops.add(addRenderableWidget(KeyStop.of(LEFT, FIRST_ROW + i * ROW, WIDTH, ROW, () -> s, event -> {
				// The same goes for the mouse, see below.
				if (!KeyStop.change(s, event)) return false;
				changed(s);
				return true;
			})));
		}
		int y = rowsBottom() + 4;
		int w = (WIDTH - 16) / 3;
		onOff = addRenderableWidget(Button.builder(onOff(), b -> {
			fog.enabled.toggle();
			b.setMessage(onOff());
		}).bounds(LEFT + 4, y, w, 20).build());
		reset = addRenderableWidget(Button.builder(Component.literal("Reset"), b -> settings.forEach(Setting::reset)).bounds(LEFT + 8 + w, y, w, 20).build());
		Button done = addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(LEFT + 12 + 2 * w, y, w, 20).build());
		ButtonLook.set(done, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
	}

	private Component onOff() {
		return Component.literal(fog.on() ? "Fog: on" : "Fog: off");
	}

	/** The world has to be in clear view right away. */
	@Override
	protected boolean comesUp() {
		return false;
	}

	@Override
	public boolean hidesHud() {
		return true;
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return true;
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, theme, LEFT, TOP, WIDTH, rowsBottom() + 28 - TOP);
		paint.icon("fog", LEFT + 8, TOP + 5, 10, theme.accent, theme.text);
		paint.text("Edit fog", LEFT + 22, TOP + 10, Shapes.HEADING, true, theme.text);
		int color = 0xFF000000 | fog.red.asInt() << 16 | fog.green.asInt() << 8 | fog.blue.asInt();
		paint.round(LEFT + WIDTH - 26, TOP + 5, 18, 10, 5, color);
		paint.ring(LEFT + WIDTH - 26, TOP + 5, 18, 10, 5, Theme.alpha(theme.text, 90));
		for (int i = 0; i < settings.size(); i++) {
			Setting<?> s = settings.get(i);
			int y = FIRST_ROW + i * ROW;
			boolean usable = !isColor(s) || fog.color.get();
			float light = lights.get(i).go(stops.get(i).chosen() || s == dragging || dragging == null && mouseX >= LEFT && mouseX < LEFT + WIDTH && mouseY >= y && mouseY < y + ROW);
			Shapes.lit(paint, theme, LEFT + 3, y, WIDTH - 6, ROW - 1, light);
			Shapes.line(paint, s.name, LEFT + 8, y + (s instanceof Setting.Bool ? 6.5F : 2), usable ? theme.text : theme.dim);
			if (s instanceof Setting.Bool bool) {
				Shapes.toggle(paint, theme, LEFT + WIDTH - 8 - Shapes.SWITCH_WIDTH, y + 5, ons.get(i).at(bool.get()));
				continue;
			}
			String value = s.display();
			paint.text(value, LEFT + WIDTH - 8 - paint.width(value, Shapes.TEXT, false), y + 6, Shapes.TEXT, false, usable ? theme.accent : theme.dim);
			if (s instanceof Setting.Num n) Shapes.slider(paint, theme, sliderLeft(), sliderRight(), y + 15.5F, (float) n.fraction(), light, usable);
		}
		String banner = fog.on() && !fog.showing() ? NOT_HERE : "";
		if (!banner.isEmpty()) Shapes.banner(paint, theme, banner, Math.max(width / 2F, Shapes.bannerWidth(banner, dots()) / 2 + 2), height - 16);
		paint.done();
	}

	private boolean isColor(Setting<?> s) {
		return s == fog.red || s == fog.green || s == fog.blue;
	}

	/** Moving a slider that does nothing yet would look broken, so a change also switches on what it needs. */
	private void changed(Setting<?> s) {
		if (isColor(s)) fog.color.set(true);
		fog.enabled.set(true);
		onOff.setMessage(onOff());
	}

	private static int sliderLeft() {
		return LEFT + 11;
	}

	private static int sliderRight() {
		return LEFT + WIDTH - 11;
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.clicked(event, doubleClick)) return true;
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || event.x() < LEFT || event.x() >= LEFT + WIDTH || event.y() < FIRST_ROW || event.y() >= rowsBottom()) return false;
		Setting<?> setting = settings.get((int) (event.y() - FIRST_ROW) / ROW);
		switch (setting) {
			case Setting.Bool b -> b.toggle();
			case Setting.Choice<?> c -> c.cycle(1);
			case Setting.Num n -> {
				dragging = n;
				slide(event.x());
			}
			// The fog has none.
			case Setting.Text t -> {}
		}
		changed(setting);
		return true;
	}

	private void slide(double x) {
		dragging.setFraction((x - sliderLeft()) / (sliderRight() - sliderLeft()));
	}

	@Override
	protected boolean dragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging == null) return super.dragged(event, dx, dy);
		slide(event.x());
		return true;
	}

	@Override
	protected boolean released(MouseButtonEvent event) {
		dragging = null;
		return super.released(event);
	}

	@Override
	public void removed() {
		PneumonoClient.save();
	}
}
