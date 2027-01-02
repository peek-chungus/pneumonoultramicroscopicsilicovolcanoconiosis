package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.FilePicker;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.skin.OwnSkin;
import dev.pneumono.client.skin.SkinPictures;
import dev.pneumono.core.Theme;
import dev.pneumono.core.skin.SkinShelf.Skin;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The player's skins. A click puts one on the large character at the side, and one button makes it the skin of their account. */
public final class SkinScreen extends ClientScreen {
	private static final int MARGIN = 14, PAD = 10, HEAD = 34, GAP = 6, BUTTON = 16, BEST_WIDTH = 64, MOST_COLUMNS = 8;
	private static final float CAPTION = 13, CORNER = 5, TOOL = 13;
	private static final int RED = 0xFFE5484D;
	/** How far the character is turned at first. */
	private static final float TURNED = -24;
	private static final long SAID = 5_000_000_000L;
	private static final String HINT = "Player name or link to a skin";

	private List<Skin> skins = List.of();
	private int version = -1;
	private int side;
	private int columns = 1;
	private float cell = 1;
	private float row = 1;
	private float scroll;
	private float shownScroll;
	private final Motion scrolling = new Motion();
	private boolean onBar;
	/** What the large character wears. Null for what the player wears. */
	private Skin chosen;
	private Skin sure;
	private float turn = TURNED;
	private boolean turning;
	private SmoothBox box;
	private String typed = "";
	private boolean adding;
	private Button wear;
	private Button arms;
	private Button add;
	private String saying = "";
	private long saidAt;
	private final Map<Path, Motion> lights = new HashMap<>();
	private final Motion fileLight = new Motion();
	private PlayerSkin shown;
	private final long opened = System.nanoTime();

	public SkinScreen(Screen parent) {
		super(Component.literal("Skins"), parent);
		OwnSkin.look();
	}

	@Override
	protected int neededWidth() {
		return 400;
	}

	@Override
	protected int neededHeight() {
		return 190;
	}

	private int left() {
		return MARGIN + PAD + side + PAD;
	}

	private int right() {
		return width - MARGIN - PAD;
	}

	private int top() {
		return 6 + HEAD;
	}

	private int bottom() {
		return height - 6 - PAD;
	}

	@Override
	protected void build() {
		side = Math.clamp(Math.round(width * 0.25F), 112, 170);
		columns = Math.clamp(Math.round((right() - left() + GAP) / (float) (BEST_WIDTH + GAP)), 2, MOST_COLUMNS);
		cell = (right() - left() - GAP * (columns - 1)) / (float) columns;
		row = cell * 1.5F + CAPTION + GAP;
		int y = 6 + (HEAD - BUTTON) / 2, done = right() - 40, x = left();
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(done, y, 40, BUTTON).build());
		add = addRenderableWidget(Button.builder(Component.literal("Add"), b -> add()).bounds(done - 4 - 34, y, 34, BUTTON).build());
		box = new SmoothBox(x + 7, y + 3, done - 4 - 34 - 4 - 7 - x - 7, 10, dots(), HINT);
		box.setMaxLength(300);
		box.setValue(typed);
		box.setResponder(text -> typed = text);
		addRenderableWidget(box);
		int from = MARGIN + PAD;
		arms = addRenderableWidget(Button.builder(Component.literal("Arms"), b -> changeArms()).bounds(from, bottom() - 20 - 4 - BUTTON, side, BUTTON).build());
		wear = addRenderableWidget(Button.builder(Component.literal("Wear"), b -> wear()).bounds(from, bottom() - 20, side, 20).build());
		ButtonLook.set(wear, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
		version = -1;
		refresh();
	}

	@Override
	protected void setInitialFocus() {
		// Typing goes there anyway, and the line that says what to type stays readable.
	}

	private void refresh() {
		if (version != OwnSkin.version()) {
			version = OwnSkin.version();
			skins = OwnSkin.all();
			if (chosen != null) chosen = skins.stream().filter(s -> s.file().equals(chosen.file())).findFirst().orElse(null);
			scroll = Math.clamp(scroll, 0, most());
		}
		Skin skin = large();
		boolean on = skin != null && OwnSkin.wears(skin);
		wear.active = skin != null && !on && !OwnSkin.changing();
		say(wear, OwnSkin.changing() ? "Changing..." : on || skin == null ? "You wear this" : "Wear this skin");
		arms.active = skin != null && !OwnSkin.changing();
		say(arms, (skin == null ? OwnSkin.now().model() == PlayerModelType.SLIM : skin.slim()) ? "Slim arms" : "Wide arms");
		add.active = !adding && !typed.isBlank();
		say(add, adding ? "..." : "Add");
	}

	private static void say(Button button, String text) {
		if (!button.getMessage().getString().equals(text)) button.setMessage(Component.literal(text));
	}

	/** The one that the large character shows, if it is in the collection. */
	private Skin large() {
		if (chosen != null) return chosen;
		for (int i = 0; i < skins.size(); i++) if (OwnSkin.wears(skins.get(i))) return skins.get(i);
		return null;
	}

	private void say(String text) {
		saying = text;
		saidAt = System.nanoTime();
	}

	// What the buttons do

	private void add() {
		if (adding || typed.isBlank()) return;
		adding = true;
		OwnSkin.add(typed, skin -> {
			added(skin);
			box.setValue("");
		}, this::failed);
	}

	private void add(List<Path> files) {
		if (adding) return;
		adding = true;
		OwnSkin.add(files, this::added, this::failed);
	}

	private void added(Skin skin) {
		adding = false;
		if (skin == null) return;
		refresh();
		chosen = skin;
		sure = null;
		reveal(1 + skins.indexOf(skin));
	}

	private void failed(String problem) {
		adding = false;
		say(problem);
	}

	private void wear() {
		Skin skin = large();
		if (skin != null && !OwnSkin.wears(skin)) OwnSkin.wear(skin, this::say);
	}

	private void changeArms() {
		Skin skin = large();
		if (skin != null) OwnSkin.note(skin, !skin.slim(), skin.favorite(), now -> chosen = now, this::say);
	}

	private void favorite(Skin skin) {
		OwnSkin.note(skin, skin.slim(), !skin.favorite(), now -> {}, this::say);
	}

	private void delete(Skin skin) {
		if (!skin.equals(sure)) {
			sure = skin;
			return;
		}
		sure = null;
		OwnSkin.delete(skin, this::say);
	}

	@Override
	public void onFilesDrop(List<Path> files) {
		add(files);
	}

	// Where things are. Place 0 adds a file, and the skins come after it.

	private float view() {
		return bottom() - top();
	}

	private float most() {
		return Math.max(0, (skins.size() + columns) / columns * row - GAP - view());
	}

	private void reveal(int place) {
		float y = place / columns * row, least = Math.min(y, y + row - GAP - view());
		scroll = Math.clamp(Math.clamp(scroll, least, y), 0, most());
	}

	private float x(int place) {
		return left() + place % columns * (cell + GAP);
	}

	private float y(int place) {
		return top() + place / columns * row - shownScroll;
	}

	private int at(double x, double y) {
		if (y < top() || y >= bottom() || x < left() || x >= right()) return -1;
		int column = (int) ((x - left()) / (cell + GAP)), place = (int) ((y - top() + shownScroll) / row) * columns + column;
		return column >= columns || place > skins.size() || x >= x(place) + cell || y >= y(place) + row - GAP ? -1 : place;
	}

	private boolean onStar(int place, double x, double y) {
		return Math.abs(x - x(place) - 3 - TOOL / 2) <= TOOL / 2 && Math.abs(y - y(place) - 3 - TOOL / 2) <= TOOL / 2;
	}

	private boolean onTrash(int place, double x, double y) {
		return Math.abs(x - x(place) - cell + 3 + TOOL / 2) <= TOOL / 2 && Math.abs(y - y(place) - 3 - TOOL / 2) <= TOOL / 2;
	}

	private boolean onCharacter(double x, double y) {
		return x >= MARGIN && x < left() - PAD && y >= 6 && y < arms.getY() - 2;
	}

	private boolean overBar(double x, double y) {
		return most() > 0 && x >= right() + 1 && x < width - MARGIN && y >= top() && y < bottom();
	}

	private void toBar(double y) {
		scroll = Math.clamp((float) (y - top()) / view() * (most() + view()) - view() / 2, 0, most());
	}

	// Drawing

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		refresh();
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, theme, MARGIN, 6, width - 2 * MARGIN, height - 12);
		Shapes.field(paint, theme, box.getX() - 7, box.getY() - 3, box.getWidth() + 14, BUTTON, getFocused() == box ? 1 : 0);
		float line = left() - PAD / 2F;
		paint.rect(line, 6 + PAD, paint.hair(), height - 12 - 2 * PAD, Theme.alpha(theme.text, 22));
		paint.done();
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		SkinPictures.frame();
		Theme theme = Theme.current();
		drawCharacter(draw, theme, mouseX, mouseY);
		Paint paint = Paint.on(draw);
		if (typed.isEmpty() && getFocused() != box) paint.text(paint.fit(HINT, Shapes.TEXT, false, box.getWidth()), box.getX(), box.getY() + 5, Shapes.TEXT, false, theme.dim);
		box.write(paint, theme);
		paint.done();

		shownScroll = scrolling.follow(scroll);
		int over = onBar || turning ? -1 : at(mouseX, mouseY);
		if (sure != null && (over < 1 || !skins.get(over - 1).equals(sure))) sure = null;
		int from = (int) (shownScroll / row) * columns, to = Math.min(skins.size() + 1, ((int) ((shownScroll + view()) / row) + 1) * columns);
		Skin large = large();
		draw.clip(MARGIN, top(), width - MARGIN, bottom());
		paint = Paint.on(draw);
		for (int i = from; i < to; i++) {
			boolean lit = i > 0 && skins.get(i - 1).equals(large);
			float light = light(i).go(i == over);
			paint.round(x(i), y(i), cell, row - GAP, CORNER, Theme.alpha(lit ? theme.accent : theme.text, (lit ? 34 : 14) + Math.round(16 * light)));
			paint.ring(x(i), y(i), cell, row - GAP, CORNER, lit ? theme.accent : Theme.alpha(theme.text, 24 + Math.round(50 * light)));
			if (i == 0) {
				paint.icon("plus", x(0) + cell / 2 - 8, y(0) + row / 2 - 20, 16, Paint.mix(theme.dim, theme.accent, light), 0);
				paint.centered("From a file", x(0) + cell / 2, y(0) + row / 2 + 6, Shapes.SMALL, false, Paint.mix(theme.dim, theme.text, light));
			}
		}
		paint.done();
		for (int i = Math.max(1, from); i < to; i++) SkinPictures.draw(draw, skins.get(i - 1), x(i) + 3, y(i) + 4, cell - 6, row - GAP - CAPTION - 5);
		paint = Paint.on(draw);
		for (int i = Math.max(1, from); i < to; i++) drawCard(paint, theme, i, i == over, mouseX, mouseY);
		paint.done();
		draw.unclip();

		paint = Paint.on(draw);
		if (most() > 0) {
			float whole = most() + view();
			Shapes.scrollBar(paint, theme, right() + 4, top(), view(), shownScroll / whole, (shownScroll + view()) / whole);
		}
		if (System.nanoTime() - saidAt < SAID && !saying.isEmpty()) Shapes.banner(paint, theme, saying, (left() + right()) / 2F, bottom() - 10);
		paint.done();
	}

	private Motion light(int place) {
		return place == 0 ? fileLight : lights.computeIfAbsent(skins.get(place - 1).file(), f -> new Motion());
	}

	private void drawCharacter(Draw draw, Theme theme, int mouseX, int mouseY) {
		Skin large = large();
		PlayerSkin skin = large == null ? OwnSkin.now() : OwnSkin.preview(large);
		// Until the next one is loaded, the last one stays.
		if (skin != null) shown = skin;
		float name = arms.getY() - 11, top = 6 + PAD + 4, room = name - 12 - top, middle = MARGIN + PAD + side / 2F, high = Math.min(room * 0.9F, side * 1.05F);
		float feet = top + room / 2 + high / 2;
		Paint paint = Paint.on(draw);
		paint.glow(middle - high * 0.16F, feet - 1.5F, high * 0.32F, 3, 1.5F, high * 0.07F, Theme.alpha(0, 110));
		String text = large == null ? minecraft.getUser().getName() : large.name();
		paint.centered(paint.fit(text, Shapes.HEADING, true, side), middle, name, Shapes.HEADING, true, theme.text);
		paint.done();
		if (shown == null) return;
		// It looks at the mouse, as far as its neck goes.
		boolean away = mouseX < 0 || turning;
		float aside = away ? 0 : (float) Math.toDegrees(Math.atan((middle - mouseX) / 160)), down = away ? 0 : (float) Math.toDegrees(Math.atan((mouseY - feet + high * 0.9F) / 220));
		float facing = (float) Math.IEEEremainder(turn, 360), head = Math.abs(facing) > 100 ? 0 : Math.clamp(aside - facing, -40, 40);
		draw.character(shown, middle, top + room / 2, high, turn, head, 6, down * 0.35F, ClientTitleScreen.breath(opened));
	}

	private void drawCard(Paint paint, Theme theme, int i, boolean over, int mouseX, int mouseY) {
		Skin skin = skins.get(i - 1);
		float x = x(i), y = y(i), middle = y + row - GAP - CAPTION / 2 - 1;
		boolean asks = skin.equals(sure), on = OwnSkin.wears(skin);
		paint.centered(paint.fit(asks ? "Click again" : skin.name(), Shapes.SMALL, false, cell - 8), x + cell / 2, middle, Shapes.SMALL, false, asks ? RED : on ? theme.accent : theme.text);
		float light = light(i).go(over);
		if (skin.favorite() || light > 0) {
			paint.fade(skin.favorite() ? 1 : light);
			tool(paint, theme, skin.favorite() ? "star" : "favorites", x + 3, y + 3, over && onStar(i, mouseX, mouseY), skin.favorite(), theme.accent);
		}
		if (light > 0) {
			paint.fade(light);
			tool(paint, theme, "trash", x + cell - 3 - TOOL, y + 3, over && onTrash(i, mouseX, mouseY) || asks, false, RED);
		} else if (on) {
			paint.round(x + cell - 3 - TOOL, y + 3, TOOL, TOOL, TOOL / 2, theme.accent);
			paint.icon("check", x + cell - 3 - TOOL + 2.5F, y + 5.5F, TOOL - 5, theme.onAccent, theme.onAccent);
		}
		paint.fade(1);
	}

	private static void tool(Paint paint, Theme theme, String icon, float x, float y, boolean lit, boolean on, int color) {
		paint.round(x, y, TOOL, TOOL, 4, lit ? color : Theme.alpha(theme.panel, on ? 0 : 210));
		int ink = lit ? color == RED ? 0xFFFFFFFF : theme.onAccent : on ? theme.accent : theme.text;
		paint.icon(icon, x + 2.2F, y + 2.2F, TOOL - 4.4F, ink, ink);
	}

	// Mouse and keys

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.clicked(event, doubleClick);
		double x = event.x(), y = event.y();
		if (overBar(x, y)) {
			onBar = true;
			toBar(y);
			return true;
		}
		int place = at(x, y);
		if (place < 0) {
			if (super.clicked(event, doubleClick)) return true;
			setFocused(null);
			return turning = onCharacter(x, y);
		}
		setFocused(null);
		ShotArt.click();
		if (place == 0) {
			FilePicker.png("Pick a skin", this::add);
			return true;
		}
		Skin skin = skins.get(place - 1);
		if (onTrash(place, x, y)) delete(skin);
		else if (onStar(place, x, y)) favorite(skin);
		else {
			boolean again = doubleClick && skin.equals(chosen);
			chosen = skin;
			if (again) wear();
		}
		return true;
	}

	@Override
	protected boolean dragged(MouseButtonEvent event, double dx, double dy) {
		if (onBar) toBar(event.y());
		else if (turning) turn -= (float) dx * 1.2F;
		else return super.dragged(event, dx, dy);
		return true;
	}

	@Override
	protected boolean released(MouseButtonEvent event) {
		onBar = turning = false;
		return super.released(event);
	}

	@Override
	protected boolean scrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.clamp(scroll - (float) scrollY * row / 2, 0, most());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && getFocused() == box) {
			add();
			return true;
		}
		int step = getFocused() != null ? 0 : event.key() == InputConstants.KEY_LEFT ? -1 : event.key() == InputConstants.KEY_RIGHT ? 1 : event.key() == InputConstants.KEY_UP ? -columns : event.key() == InputConstants.KEY_DOWN ? columns : 0;
		if (step != 0 && !skins.isEmpty()) {
			Skin skin = large();
			int now = skin == null ? -1 : skins.indexOf(skin), next = now < 0 ? 0 : now + step;
			if (next >= 0 && next < skins.size()) {
				chosen = skins.get(next);
				reveal(next + 1);
			}
			return true;
		}
		if (getFocused() == null && event.isConfirmation()) {
			wear();
			return true;
		}
		if (getFocused() == null && event.isPaste()) setFocused(box);
		return super.keyPressed(event);
	}
}
