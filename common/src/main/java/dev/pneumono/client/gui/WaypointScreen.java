package dev.pneumono.client.gui;

import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.Theme;
import dev.pneumono.core.Waypoint;
import dev.pneumono.core.Waypoint.Spot;
import dev.pneumono.core.Waypoint.Tint;
import dev.pneumono.core.Waypoints;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** One waypoint: its name, its color and where it is. New ones start where the player stands. */
public final class WaypointScreen extends ClientScreen {
	private static final int WIDE = 236, HIGH = 158, PAD = 12, FIELD = 20, SWATCH = 18;
	private static final String[] AXES = {"X", "Y", "Z"};

	/** Null for a new one. */
	private final Waypoint waypoint;
	private final String dimension;
	private final Waypoints points;
	private final String[] typed = new String[4];
	private Tint tint;
	private final SmoothBox[] boxes = new SmoothBox[4];
	private final Motion[] boxLights = {new Motion(), new Motion(), new Motion(), new Motion()};
	private final Motion[] tintLights = new Motion[Tint.values().length];
	private KeyStop colors;
	private String message = "";

	public WaypointScreen(Screen parent, Waypoint waypoint, String dimension) {
		super(Component.literal(waypoint == null ? "New waypoint" : "Edit waypoint"), parent);
		this.waypoint = waypoint;
		this.dimension = dimension;
		points = Modules.WAYPOINTS.points();
		tint = waypoint == null ? points.freeTint(dimension) : waypoint.tint();
		typed[0] = waypoint == null ? points.freeName() : waypoint.name();
		Spot at = waypoint == null ? standing() : waypoint.at();
		typed[1] = Integer.toString(at.x());
		typed[2] = Integer.toString(at.y());
		typed[3] = Integer.toString(at.z());
		for (int i = 0; i < tintLights.length; i++) tintLights[i] = new Motion();
	}

	/** The block that the player's feet are in, as F3 shows it. */
	private Spot standing() {
		BlockPos at = minecraft.player == null ? BlockPos.ZERO : minecraft.player.blockPosition();
		return new Spot(at.getX(), at.getY(), at.getZ());
	}

	private int left() {
		return (width - WIDE) / 2;
	}

	private int top() {
		return Math.max(0, (height - HIGH) / 2);
	}

	private int boxLeft(int i) {
		return i == 0 ? left() + PAD : left() + PAD + (i - 1) * (boxWidth(1) + 6);
	}

	private int boxWidth(int i) {
		return i == 0 ? WIDE - 2 * PAD : (WIDE - 2 * PAD - 12) / 3;
	}

	private int boxTop(int i) {
		return top() + (i == 0 ? 30 : 56);
	}

	private int tintLeft(int i) {
		return left() + PAD + i * (WIDE - 2 * PAD - SWATCH) / (Tint.values().length - 1);
	}

	private int tintTop() {
		return top() + 86;
	}

	@Override
	protected int neededWidth() {
		return WIDE + 8;
	}

	@Override
	protected int neededHeight() {
		return HIGH;
	}

	@Override
	protected void build() {
		for (int i = 0; i < 4; i++) {
			int which = i, before = i == 0 ? 7 : 17;
			SmoothBox box = boxes[i] = new SmoothBox(boxLeft(i) + before, boxTop(i) + 5, boxWidth(i) - before - 6, 10, dots(), i == 0 ? "Name" : AXES[i - 1]);
			box.setMaxLength(i == 0 ? Waypoint.LONGEST_NAME : 9);
			box.setValue(typed[i]);
			box.setResponder(text -> {
				typed[which] = text;
				message = "";
			});
			addRenderableWidget(box);
		}
		colors = addRenderableWidget(new KeyStop(left() + PAD, tintTop(), WIDE - 2 * PAD, SWATCH, () -> "Color: " + name(tint), event -> {
			if (!event.isLeft() && !event.isRight()) return false;
			tint = Tint.values()[Math.floorMod(tint.ordinal() + (event.isRight() ? 1 : -1), Tint.values().length)];
			return true;
		}));
		int y = top() + HIGH - PAD - 20, w = (WIDE - 2 * PAD - 8) / 3, x = left() + PAD;
		if (waypoint != null) button("Delete", x, y, w, this::delete);
		button("Cancel", x + w + 4, y, w, this::onClose);
		ButtonLook.set(button("Save", x + 2 * (w + 4), y, w, this::save), new ButtonLook(ButtonLook.Kind.MAIN, null, null));
	}

	private Button button(String label, int x, int y, int w, Runnable action) {
		return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
	}

	private static String name(Tint tint) {
		return tint.name().charAt(0) + tint.name().substring(1).toLowerCase(Locale.ROOT);
	}

	@Override
	protected void setInitialFocus() {
		setFocused(boxes[0]);
	}

	/** A new window size makes new widgets. Typing goes on where it was. */
	@Override
	protected void repositionElements() {
		int typing = -1;
		for (int i = 0; i < 4; i++) if (boxes[i] != null && getFocused() == boxes[i]) typing = i;
		super.repositionElements();
		if (typing >= 0) setFocused(boxes[typing]);
	}

	private void save() {
		int[] at = new int[3];
		for (int i = 0; i < 3; i++) {
			try {
				at[i] = Integer.parseInt(typed[i + 1].strip());
			} catch (NumberFormatException e) {
				wrong(i + 1, AXES[i] + " has to be a whole number");
				return;
			}
		}
		if (!Spot.possible(at[0], at[1], at[2])) {
			wrong(Math.abs(at[1]) > Spot.HIGHEST ? 2 : Math.abs(at[0]) > Spot.FARTHEST ? 1 : 3, "That is outside of the world");
			return;
		}
		Spot spot = new Spot(at[0], at[1], at[2]);
		if (waypoint == null) {
			points.create(dimension, typed[0], tint, spot);
		} else {
			if (!points.move(waypoint, spot)) {
				wrong(1, "That is outside of the world");
				return;
			}
			points.edit(waypoint, typed[0], tint);
		}
		onClose();
	}

	private void wrong(int box, String why) {
		message = why;
		setFocused(boxes[box]);
	}

	private void delete() {
		points.delete(List.of(waypoint));
		onClose();
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	private int boxAt(double x, double y) {
		for (int i = 0; i < 4; i++) if (x >= boxLeft(i) && x < boxLeft(i) + boxWidth(i) && y >= boxTop(i) && y < boxTop(i) + FIELD) return i;
		return -1;
	}

	private int tintAt(double x, double y) {
		if (y >= tintTop() && y < tintTop() + SWATCH) for (int i = 0; i < Tint.values().length; i++) if (x >= tintLeft(i) && x < tintLeft(i) + SWATCH) return i;
		return -1;
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, theme, left(), top(), WIDE, HIGH);
		for (int i = 0; i < 4; i++) Shapes.field(paint, theme, boxLeft(i), boxTop(i), boxWidth(i), FIELD, boxLights[i].go(boxAt(mouseX, mouseY) == i || getFocused() == boxes[i]));
		paint.done();
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		paint.icon("waypoints", left() + PAD, top() + 10, 12, 0xFF000000 | tint.rgb, 0xFF000000 | tint.rgb);
		paint.text(getTitle().getString(), left() + PAD + 17, top() + 16, Shapes.HEADING, true, theme.text);
		for (int i = 0; i < 4; i++) {
			if (i > 0) paint.text(AXES[i - 1], boxLeft(i) + 6, boxTop(i) + FIELD / 2F, Shapes.TEXT, true, theme.dim);
			else if (typed[0].isEmpty()) paint.text("Name", boxes[0].getX() + 2, boxTop(0) + FIELD / 2F, Shapes.TEXT, false, theme.dim);
			boxes[i].write(paint, theme);
		}
		for (Tint t : Tint.values()) {
			int i = t.ordinal();
			float light = tintLights[i].go(tintAt(mouseX, mouseY) == i), x = tintLeft(i), y = tintTop();
			paint.round(x + 2, y + 2, SWATCH - 4, SWATCH - 4, 4, 0xFF000000 | t.rgb);
			if (t == tint) paint.ring(x, y, SWATCH, SWATCH, 6, theme.text);
			else if (light > 0) paint.ring(x, y, SWATCH, SWATCH, 6, Theme.alpha(theme.text, Math.round(120 * light)));
		}
		if (colors.chosen()) paint.ring(left() + PAD - 3, tintTop() - 3, WIDE - 2 * PAD + 6, SWATCH + 6, 7, theme.text);
		String below = !message.isEmpty() ? message : waypoint != null && waypoint.spots().size() > 1 ? "All " + waypoint.spots().size() + " blocks of it move together." : "";
		paint.centered(below, width / 2F, top() + 114, Shapes.TEXT, false, message.isEmpty() ? theme.dim : theme.accent);
		paint.done();
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		int color = tintAt(event.x(), event.y()), box = boxAt(event.x(), event.y());
		if (color >= 0) {
			tint = Tint.values()[color];
			return true;
		}
		// The boxes are bigger than the lines of text in them.
		if (box >= 0 && !boxes[box].isMouseOver(event.x(), event.y())) {
			setFocused(boxes[box]);
			return true;
		}
		boolean done = super.clicked(event, doubleClick);
		// The game gives the keyboard to the clicked button last of all, but the player has to correct something.
		if (!message.isEmpty()) save();
		return done;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		for (SmoothBox box : boxes) if (getFocused() == box && event.isConfirmation()) {
			save();
			return true;
		}
		return super.keyPressed(event);
	}
}
