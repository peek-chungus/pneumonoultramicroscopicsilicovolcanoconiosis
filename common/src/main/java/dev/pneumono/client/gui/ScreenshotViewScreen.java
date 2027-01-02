package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.shots.Shot;
import dev.pneumono.client.shots.ShotCopy;
import dev.pneumono.client.shots.ShotPictures;
import dev.pneumono.client.shots.Shots;
import dev.pneumono.core.Theme;
import dev.pneumono.core.Wheel;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** One screenshot as large as it fits, with buttons below it. The arrows go to the next one. */
public final class ScreenshotViewScreen extends ClientScreen {
	private static final int TOP = 26, BOTTOM = 34, SIDES = 30, BUTTON = 18, ARROW = 20, GAP = 5;
	private final ScreenshotScreen list;
	private Shot shot;
	private String title = "";
	private Button favorite;
	private Button delete;
	private Button previous;
	private Button next;
	private boolean sure;
	private String said = "";
	private long saidUntil;
	private final Motion ready = new Motion();
	private final Wheel wheel = new Wheel();

	ScreenshotViewScreen(ScreenshotScreen list, Shot shot) {
		super(Component.literal("Screenshot"), list);
		this.list = list;
		this.shot = shot;
	}

	ScreenshotScreen list() {
		return list;
	}

	@Override
	protected int neededWidth() {
		return 330;
	}

	@Override
	protected int neededHeight() {
		return 160;
	}

	@Override
	protected void build() {
		int y = height - BOTTOM + (BOTTOM - BUTTON) / 2, wide = 76, x = (width - 4 * wide - 3 * GAP) / 2;
		favorite = button("Favorite", x, y, wide, () -> use(ShotArt.Tool.FAVORITE));
		button("Copy", x + wide + GAP, y, wide, () -> use(ShotArt.Tool.COPY));
		button("Open folder", x + 2 * (wide + GAP), y, wide, ScreenshotScreen::openFolder);
		delete = button("Delete", x + 3 * (wide + GAP), y, wide, () -> use(ShotArt.Tool.DELETE));
		int middle = TOP + (height - TOP - BOTTOM - ARROW) / 2;
		previous = button("Newer", (SIDES - ARROW) / 2, middle, ARROW, () -> go(-1));
		next = button("Older", width - (SIDES + ARROW) / 2, middle, ARROW, () -> go(1));
		button("Back", (SIDES - ARROW) / 2, (TOP - 16) / 2, 52, this::onClose);
		update();
	}

	private Button button(String name, int x, int y, int wide, Runnable action) {
		Button button = addRenderableWidget(Button.builder(Component.literal(name), b -> action.run()).bounds(x, y, wide, wide == ARROW ? ARROW : name.equals("Back") ? 16 : BUTTON).build());
		String icon = switch (name) {
			case "Copy" -> "copy";
			case "Open folder" -> "folder";
			case "Newer", "Back" -> "back";
			case "Older" -> "next";
			default -> null;
		};
		if (icon != null) ButtonLook.set(button, new ButtonLook(wide == ARROW ? ButtonLook.Kind.SMALL : ButtonLook.Kind.ROW, icon, wide == ARROW ? "" : name));
		return button;
	}

	/** After every change of what is shown. */
	private void update() {
		List<Shot> shots = list.shots();
		int i = ShotArt.find(shots, shot);
		title = (i < 0 ? "" : i + 1 + " of " + shots.size() + "   ") + ShotArt.date(shot);
		previous.active = i > 0;
		next.active = i >= 0 && i < shots.size() - 1;
		boolean is = Shots.favorite(shot);
		favorite.setMessage(Component.literal(is ? "Favorite, on" : "Favorite"));
		ButtonLook.set(favorite, new ButtonLook(is ? ButtonLook.Kind.CHOSEN : ButtonLook.Kind.ROW, is ? "star" : "favorites", "Favorite"));
		delete.setMessage(Component.literal(sure ? "Really delete?" : "Delete"));
		ButtonLook.set(delete, new ButtonLook(sure ? ButtonLook.Kind.CHOSEN : ButtonLook.Kind.ROW, "trash", sure ? "Really?" : "Delete"));
	}

	private void go(int by) {
		List<Shot> shots = list.shots();
		int now = ShotArt.find(shots, shot), i = Math.clamp(now + by, 0, Math.max(0, shots.size() - 1));
		if (by == 0 || i == now || shots.isEmpty()) return;
		shot = shots.get(i);
		sure = false;
		said = "";
		ready.restart();
		update();
	}

	private void say(String text) {
		said = text;
		saidUntil = System.nanoTime() + 1_500_000_000L;
	}

	private void use(ShotArt.Tool tool) {
		boolean really = sure;
		sure = false;
		switch (tool) {
			case COPY -> ShotCopy.copy(shot, this::say);
			case FAVORITE -> {
				List<Shot> before = list.shots();
				int i = ShotArt.find(before, shot);
				if (!Shots.toggleFavorite(shot)) say("Could not save this");
				// Among the favorites it is gone from the list now, but it stays here so that a second click can bring it back.
				if (i >= 0 && list.shots().size() < before.size()) say("Taken out of favorites");
			}
			case DELETE -> {
				if (!really) {
					sure = true;
				} else {
					List<Shot> before = list.shots();
					int i = ShotArt.find(before, shot);
					if (!Shots.delete(shot)) {
						say("Could not delete it");
					} else {
						List<Shot> after = list.shots();
						if (after.isEmpty() || i < 0) {
							onClose();
							return;
						}
						shot = after.get(Math.min(i, after.size() - 1));
						ready.restart();
					}
				}
			}
		}
		update();
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		ShotPictures.frame();
		Theme theme = Theme.current();
		float dots = draw.dots(), roomX = width - 2 * SIDES, roomY = height - TOP - BOTTOM;
		Paint paint = Paint.on(draw);
		// It also covers what comes up from below while the screen opens.
		paint.rect(0, -10, width, height + 20, Theme.alpha(theme.light() ? theme.panel : 0, theme.light() ? 190 : 150));
		ShotPictures.Picture large = ShotPictures.get(shot, Math.max(1, Math.round(roomX * dots)), Math.max(1, Math.round(roomY * dots)));
		// The one from the list is there at once.
		ShotPictures.Picture small = ShotPictures.get(shot, 512, 320);
		ShotPictures.Picture known = large.ready() ? large : small;
		float shape = known.ready() ? known.width() / (float) known.height() : 16 / 9F;
		float w = Math.min(roomX, roomY * shape), h = w / shape, x = (width - w) / 2, y = TOP + (roomY - h) / 2;
		// A small one is not blown up more than twice. A map or an icon would only be a blur.
		if (large.ready() && w * dots > large.width() * 2) {
			w = large.width() * 2 / dots;
			h = w / shape;
			x = (width - w) / 2;
			y = TOP + (roomY - h) / 2;
		}
		paint.glow(x, y + 4, w, h, 6, 16, Theme.alpha(0, 120));
		paint.round(x, y, w, h, 5, Theme.mix(theme.panel, theme.hover, 0.4));
		if (large.broken()) paint.centered("This picture can't be shown. The file may be damaged", width / 2F, y + h / 2, Shapes.TEXT, false, theme.dim);
		paint.done();
		float visible = ready.go(large.ready()) * Paint.screenFade();
		if (small.ready() && visible < 1) ShotArt.draw(draw, small, x, y, w, h, 5, Paint.screenFade());
		ShotArt.draw(draw, large, x, y, w, h, 5, visible);
		paint = Paint.on(draw);
		paint.ring(x, y, w, h, 5, Theme.alpha(theme.text, 40));
		paint.centered(title, width / 2F, TOP / 2F, Shapes.TEXT, false, theme.text);
		if (System.nanoTime() < saidUntil) Shapes.banner(paint, theme, said, width / 2F, height - BOTTOM - 14);
		paint.done();
		// So that the arrows show the next ones without a wait.
		List<Shot> shots = list.shots();
		int i = ShotArt.find(shots, shot);
		if (i < 0 || !large.ready()) return;
		for (int by = -1; by <= 1; by += 2) if (i + by >= 0 && i + by < shots.size()) ShotPictures.get(shots.get(i + by), Math.max(1, Math.round(roomX * dots)), Math.max(1, Math.round(roomY * dots)));
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		boolean was = sure;
		boolean used = super.clicked(event, doubleClick);
		if (was && sure && !delete.isHovered()) {
			sure = false;
			update();
		}
		return used;
	}

	@Override
	protected boolean scrolled(double x, double y, double scrollX, double scrollY) {
		go(-wheel.turn(scrollY / minecraft.options.mouseWheelSensitivity().get()));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (Modules.SCREENSHOTS.on() && PneumonoClient.SCREENSHOTS_KEY.matches(event)) {
			onClose();
			return true;
		}
		if (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT) {
			go(event.key() == InputConstants.KEY_LEFT ? -1 : 1);
			return true;
		}
		ShotArt.Tool tool = ScreenshotScreen.tool(event);
		if (tool == null) return super.keyPressed(event);
		use(tool);
		return true;
	}

	@Override
	public void onClose() {
		super.onClose();
		list.choose(shot);
	}
}
