package dev.pneumono.client.gui;

import com.google.common.collect.Iterables;
import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.Benchmark;
import dev.pneumono.client.Look;
import dev.pneumono.client.Modules;
import dev.pneumono.client.OwnKeys;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.Looks;
import dev.pneumono.client.Presets;
import dev.pneumono.client.ZoomState;
import dev.pneumono.client.media.Media;
import dev.pneumono.client.media.MediaSource.Press;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.mods.OtherMod;
import dev.pneumono.client.mods.PackMods;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.slop.EmoteWheel;
import dev.pneumono.client.visual.Capes;
import dev.pneumono.core.Module;
import dev.pneumono.core.Search;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Snapshot;
import dev.pneumono.core.Theme;
import dev.pneumono.core.Wheel;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Every feature as a tile that glows while it is on, with the pages in a bar on the left. Click a tile to switch it. Its
 * description shows while the mouse is on it, and its settings open with a right click or its dots.
 */
public final class MenuScreen extends ClientScreen {
	private enum Tab {
		FAVORITES("Quick access", "favorites", List.of()), HUD("HUD", "hud", TileOrder.HUD), GAME("Game", "game", TileOrder.GAME), SPEED("Boost", "boost", TileOrder.SPEED), MODS("Mods", "mods", TileOrder.MODS), SLOP("Slop", "slop", TileOrder.SLOP),
		THEMES("Themes", "themes", List.of()), PRESETS("Presets", "presets", List.of());

		private final String label;
		/** One of the pictures in icons.txt. */
		private final String icon;
		private final List<Module> modules;

		Tab(String label, String icon, List<Module> modules) {
			this.label = label;
			this.icon = icon;
			this.modules = modules;
		}
	}

	/** The dots open the settings. They are null for a feature without any. */
	private record Tile(Module module, Button button, Button dots, int row) {}

	private static final int COLUMNS = 4;
	private static final int GAP = 4;
	private static final int PAD = 10;
	private static final int HEADER = 30;
	private static final int TILE_HEIGHT = 66;
	private static final int TILE_CORNER = 6;
	/** Where two rows of the others have no room. */
	private static final int SMALL_TILE_HEIGHT = 58;
	private static final int HINT = 30;
	private static final int FOOTER = 27;
	private static final int FOOTER_BUTTON = 17;
	private static final int TAB_HEIGHT = 16;
	/** From the left edge of a tab to its picture and of the search box to its picture, how big those are, and from there to the text. */
	private static final int TAB_SIDE = 8, TAB_ICON = 9, TAB_BETWEEN = 6;
	/** The bar with the pages, and how wide it is where its names have no room. */
	private static final int SIDE = 110, NARROW_SIDE = 31;
	/** The tiles want this much before the bar gets its names. */
	private static final int TILES_FIRST = 330;
	private static final int SIDE_PAD = 6;
	private static final int DOTS = 14;
	private static final int SETTING_ROW = 17;
	private static final int BACK = 40;
	/** A second click this soon after the page changed was meant for what was there before. */
	static final long DOUBLE_CLICK = 400_000_000L;
	private static final String PICK = "Press the key you want. Escape for no key";
	private static final String UNDO = " You can undo it until you quit the game.";
	private static final String PRESETS_HELP = "Click one to use it. It changes only what it is about.";
	private static final String THEMES_HELP = "Pick one or move the sliders. How blurred the game gets is Menu blur, on the page Slop.";
	private static final String HELP = "Click to switch. Right-click for settings.";

	/** The settings on the first one are not there to measure the game without the client. */
	private static final List<Tab> TABS = PneumonoClient.BASELINE ? List.of(Tab.HUD, Tab.GAME, Tab.SPEED, Tab.MODS, Tab.SLOP) : List.of(Tab.values());
	/** Stays the same the next time the menu opens. */
	private static Tab tab = TABS.getFirst();
	/** What "All off" and "Reset all" changed, the newest first. */
	private static final Deque<Snapshot> UNDOS = new ArrayDeque<>();

	/** The tiles of the open tab, or the ones found, also those that are not scrolled into view. */
	private List<List<Module>> tileRows = List.of();
	private final List<Tile> tiles = new ArrayList<>();
	private final List<Button> tileButtons = new ArrayList<>();
	private final List<Button> tabs = new ArrayList<>();
	/** At the bottom of the bar: the same on every page. */
	private final List<Button> always = new ArrayList<>();
	private final List<Button> footer = new ArrayList<>();
	/** For the keyboard: the switch of the feature whose settings are open, and one for each row of settings on screen. */
	private KeyStop powerStop;
	private final List<KeyStop> rowStops = new ArrayList<>();
	private SmoothBox search;
	/** For the text of the open feature, or null if it has none. */
	private SmoothBox textBox;
	/** How wide the bar with the pages is, and how high each of them. */
	private int side;
	private int tabHeight;
	/** Each of these belongs to a feature, a setting, a tab or a cape: how far it is lit, and how far it is on. */
	private final Map<Object, Motion> lights = new IdentityHashMap<>();
	private final Map<Object, Motion> ons = new IdentityHashMap<>();
	/** What is behind the name of the open tab goes over to the next one. */
	private final Motion pillTop = new Motion();
	/** What is on a page comes up softly. */
	private final Motion page = new Motion();
	private final FavoritesPage favorites = new FavoritesPage(this);
	private final PresetsPage presets = new PresetsPage(this);
	private final ThemesPage themes = new ThemesPage(this);
	/** Whether this is the first thing that a new player sees. */
	private boolean welcome;
	/** Rows of tiles on screen. */
	private int rows;
	private int tileHeight;
	/** The height of the tiles, settings or presets, and of the favorites. The first of the three is the one that shows now. */
	private int body;
	private int tilesBody;
	private int favoritesBody;
	/** The module whose settings are open, or null for the tiles. */
	private Module open;
	/** The first row of tiles or settings on screen. */
	private int firstRow;
	private final Wheel wheel = new Wheel();
	/** Where the tiles were scrolled to before the settings opened. */
	private int tilesRow;
	private Setting.Num dragging;
	private long pageChanged = System.nanoTime() - DOUBLE_CLICK;
	/** Whether the key that was picked for the zoom is still down. It must not search as well. */
	private boolean picking;
	/** The key of the open feature while the player picks another one, or null. */
	private KeyMapping waitingFor;
	/** A held key repeats. Only its first press may switch something. */
	private int heldKey = -1;
	private String message = "";
	/** The key that opened the menu repeats while held, so it may close the menu only after it was let go. */
	private boolean keyReleased;
	/** The hint while nothing is chosen. */
	private String idleHelp = HELP;
	/** The same for the favorites. Built when they are placed. */
	private String favoritesHelp = "";
	/** The feature that was described last, so that its text is not built again for each frame. */
	private Module described;
	private String description = "";
	private String wrapped = "";
	private Look.Font wrappedIn;
	private List<String> wrappedLines = List.of();

	public MenuScreen(Screen parent) {
		super(Component.literal(PneumonoClient.NAME), parent);
		keyReleased = !PneumonoClient.MENU_KEY.isDown();
	}

	/** The favorites, for a new install. What is on them is what everyone would look for first. */
	public static MenuScreen welcome(Screen parent) {
		tab = TABS.getFirst();
		MenuScreen menu = new MenuScreen(parent);
		menu.welcome = true;
		return menu;
	}

	/** The page with the presets. */
	public static MenuScreen presets(Screen parent) {
		tab = Tab.PRESETS;
		return new MenuScreen(parent);
	}

	/** Whether this page shows, and not tiles that were searched or settings. */
	private boolean shows(Tab page) {
		return open == null && tab == page && (search == null || search.getValue().isBlank());
	}

	private boolean favorites() {
		return shows(Tab.FAVORITES);
	}

	/** Without the bar on the left. */
	private int panelWidth() {
		return Math.min(width - 16, 396 + side) - side;
	}

	/** The same on every page, so that everything around it stays under the mouse. */
	private int panelHeight() {
		return HEADER + fullBody() + HINT + FOOTER;
	}

	private int fullBody() {
		return Math.max(tilesBody, favoritesBody);
	}

	/** Where the bar ends. */
	private int left() {
		return (width - panelWidth() + side) / 2;
	}

	private int right() {
		return left() + panelWidth();
	}

	private int top() {
		return Math.max(0, (height - panelHeight()) / 2);
	}

	private int searchLeft() {
		return left() + PAD;
	}

	/** The middle of what is next to the bar. */
	private float middle() {
		return (left() + right()) / 2F;
	}

	private int bodyTop() {
		return top() + HEADER;
	}

	private int settingRows() {
		return body / SETTING_ROW;
	}

	private int footerTop() {
		return bodyTop() + fullBody() + HINT;
	}

	@Override
	protected void build() {
		side = width - 16 - SIDE >= TILES_FIRST ? SIDE : NARROW_SIDE;
		int room = height - HEADER - HINT - FOOTER;
		tileHeight = room >= 2 * (TILE_HEIGHT + GAP) - GAP ? TILE_HEIGHT : SMALL_TILE_HEIGHT;
		int row = tileHeight + GAP;
		rows = room >= 3 * row - GAP ? 3 : 2;
		body = tilesBody = rows * row - GAP;
		favorites.layOut(left() + PAD, right() - PAD);
		favoritesBody = PneumonoClient.BASELINE ? 0 : Math.min(favorites.lines(), room / FavoritesPage.ROW) * FavoritesPage.ROW;
		described = null;
		// The panel may have another width now.
		wrapped = "";
		wrappedLines = List.of();
		Modules.SHADERS.sync();
		// Tab goes through the settings of a feature first.
		if (open != null) initSettings(open);
		initSide();
		if (open == null) initTiles();
	}

	/** The pages, and below them what players come back for. It stays while the settings of a feature are open. */
	private void initSide() {
		tabs.clear();
		always.clear();
		int x = left() - side + SIDE_PAD, w = side - 2 * SIDE_PAD, y = top() + HEADER, bottom = top() + panelHeight() - SIDE_PAD;
		List<Action> actions = PneumonoClient.BASELINE ? List.of() : List.of(new Action("Move things around", () -> Game.setScreen(new HudEditorScreen(this))), new Action("Screenshots", () -> Game.setScreen(new ScreenshotScreen(this))));
		// In a low window they move together.
		tabHeight = Math.clamp((bottom - y - GAP) / (TABS.size() + actions.size()), 12, 20);
		for (Tab t : TABS) {
			tabs.add(sideButton(t.label, x, y, w, () -> {
				tab = t;
				message = "";
				firstRow = 0;
				open = null;
				if (search != null) search.setValue("");
				page.restart();
				dragging = null;
				waitingFor = null;
				rebuildWidgets();
			}));
			y += tabHeight;
		}
		y = bottom - actions.size() * tabHeight;
		for (Action action : actions) {
			always.add(sideButton(action.label, x, y, w, action.run));
			y += tabHeight;
		}
	}

	private Button sideButton(String label, int x, int y, int w, Runnable run) {
		Button button = Button.builder(Component.literal(label), b -> run.run()).bounds(x, y, w, tabHeight - 2).build();
		ButtonLook.set(button, ButtonLook.HIDDEN);
		return addRenderableWidget(button);
	}

	private void initTiles() {
		int from = searchLeft() + TAB_SIDE + TAB_ICON + TAB_BETWEEN, to = right() - PAD - 6;
		String query = search == null ? "" : search.getValue();
		search = new SmoothBox(from, top() + 11, to - from, 10, dots(), "Search");
		search.setValue(query);
		search.setResponder(text -> {
			firstRow = 0;
			placeTiles();
		});
		addRenderableWidget(search);
		if (tab == Tab.PRESETS) {
			if (!Presets.load()) message = "Your saved presets could not be read";
			refreshPresets();
		}
		if (tab == Tab.THEMES) {
			if (!Looks.load()) message = "Your saved looks could not be read";
			refreshThemes();
		}
		placeTiles();
	}

	private void refreshPresets() {
		presets.stops().forEach(this::removeWidget);
		presets.refresh();
		presets.layOut(left() + PAD, right() - PAD, tilesBody);
	}

	private void refreshThemes() {
		themes.stops().forEach(this::removeWidget);
		themes.refresh();
		themes.layOut(left() + PAD, right() - PAD, tilesBody);
	}

	/** After something on the page Themes was used. Its cards are made again if there are others now. */
	void themesChanged(boolean others, String said) {
		if (others) refreshThemes();
		placeTiles();
		message = said;
	}

	void showRow(int row) {
		firstRow = row;
		placeTiles();
	}

	/** After a preset was switched to. */
	void presetUsed(String said) {
		refreshPresets();
		placeTiles();
		message = said;
	}

	/** The buttons of the open tab. */
	private void tileFooter() {
		Action theme = new Action("Theme", () -> openSettings(Modules.LOOK));
		Action tune = new Action("Auto-tune", () -> Game.setScreen(new TuneScreen(this)));
		Action benchmark = new Action("Benchmark", this::startBenchmark);
		Action allOff = new Action("All off", () -> changeAll(m -> {
			// A part without a tile could not be switched on again.
			if (m.hasTile()) m.enabled.set(false);
		}));
		Action resetAll = new Action("Reset all", () -> changeAll(m -> {
			m.enabled.reset();
			Snapshot.reset(m);
		}));
		if (PneumonoClient.BASELINE) {
			footer(List.of(benchmark), List.of());
			return;
		}
		Action undo = new Action("Undo", () -> {
			UNDOS.pop().restore();
			changePage();
		});
		List<Action> everything = UNDOS.isEmpty() ? List.of(allOff, resetAll) : List.of(undo, allOff, resetAll);
		// Nothing down there changes while the player types.
		if (!search.getValue().isBlank()) {
			footer(List.of(), List.of());
			return;
		}
		switch (tab) {
			case THEMES -> footer(List.of(), ThemesPage.canUndo() ? List.of(new Action("Undo", themes::undo)) : List.of());
			case FAVORITES -> footer(List.of(tune), List.of(new Action("Done", this::onClose)));
			case GAME -> footer(List.of(theme), everything);
			case SPEED -> footer(List.of(tune, benchmark), List.of());
			case PRESETS -> footer(List.of(new Action("Copy my code", () -> {
				minecraft.keyboardHandler.setClipboard(Presets.now().code());
				message = "Copied. Send it to a friend";
			}), new Action("Paste a code", () -> message = presets.paste(minecraft.keyboardHandler.getClipboard()))), Presets.canUndo() ? List.of(new Action("Undo", () -> {
				Presets.undo();
				presetUsed("Back to what you had");
			})) : List.of());
			case HUD, MODS, SLOP -> footer(List.of(), List.of());
		}
	}

	private void changeAll(Consumer<Module> change) {
		Snapshot done = Snapshot.of(Modules.ALL, () -> Modules.ALL.forEach(change));
		if (!done.isEmpty()) UNDOS.push(done);
		changePage();
	}

	private void changePage() {
		pageChanged = System.nanoTime();
		page.restart();
		dragging = null;
		waitingFor = null;
		rebuildWidgets();
	}

	private void initSettings(Module m) {
		if (search != null) Game.typing(search, false);
		body = tilesBody;
		Button back = Button.builder(Component.literal("< Back"), b -> onClose()).bounds(left() + PAD, top() + 8, BACK, TAB_HEIGHT).build();
		ButtonLook.set(back, new ButtonLook(ButtonLook.Kind.PLAIN, null, "Back"));
		addRenderableWidget(back);
		powerStop = addRenderableWidget(new KeyStop(switchLeft(), top() + 10, Shapes.SWITCH_WIDTH, Shapes.SWITCH_HEIGHT, () -> m.name + (m.on() ? ": On" : ": Off"), event -> {
			if (!event.isSelection() && !(m.enabled.get() ? event.isLeft() : event.isRight())) return false;
			toggle(m);
			return true;
		}));
		rowStops.clear();
		for (int i = 0; i < settingRows(); i++) {
			int row = i;
			// Which setting this is changes while the player scrolls, and some settings only show while others are on.
			rowStops.add(addRenderableWidget(KeyStop.of(left() + PAD, bodyTop() + i * SETTING_ROW, rowsRight() - left() - PAD, SETTING_ROW,
					() -> m.shownSettings().get(firstRow + row), event -> KeyStop.change(m.shownSettings().get(firstRow + row), event))));
		}
		textBox = null;
		for (Setting<?> s : m.settings()) if (s instanceof Setting.Text text) addTextBox(text);
		placeRows();
		List<Action> actions = new ArrayList<>();
		if (m == Modules.FOG && minecraft.level != null) actions.add(new Action("Edit in world", () -> Game.setScreen(new FogEditorScreen(this))));
		if (m == Modules.ANTI_DROP && minecraft.player != null) actions.add(new Action("Pick items", () -> Game.setScreen(new AntiDropScreen(this))));
		if (m == Modules.SCREENSHOTS) actions.add(new Action("See all", () -> Game.setScreen(new ScreenshotScreen(this))));
		if (m == Modules.SKINS) actions.add(new Action("Change skin", () -> Game.setScreen(new SkinScreen(this))));
		if (m == Modules.MEDIA_PLAYER) {
			actions.add(new Action("Previous", () -> press(Press.PREVIOUS)));
			actions.add(new Action("Play / pause", () -> press(Press.PLAY_OR_PAUSE)));
			actions.add(new Action("Next", () -> press(Press.NEXT)));
		}
		if (m == Modules.KILL_EFFECTS) actions.add(new Action("Try it", Modules.KILL_EFFECTS::tryIt));
		KeyMapping key = keyOf(m);
		if (key != null) actions.add(new Action("Key: " + (key.isUnbound() ? "none" : key.getTranslatedKeyMessage().getString()), () -> {
			waitingFor = key;
			message = PICK;
		}));
		footer(PneumonoClient.BASELINE ? List.of() : actions, m.settings().isEmpty() ? List.of() : List.of(new Action("Reset", () -> {
			// Also what it shows of another feature.
			m.shownSettings().forEach(Setting::reset);
			Snapshot.reset(m);
			if (textBox != null) m.settings().forEach(s -> {
				if (s instanceof Setting.Text text) textBox.setValue(text.get());
			});
		})));
	}

	private void press(Press button) {
		if (!Media.possible()) message = "The media player only works on Windows";
		else if (!Modules.MEDIA_PLAYER.on()) message = "Switch it on first";
		else Media.press(button);
	}

	private void addTextBox(Setting.Text text) {
		textBox = new SmoothBox(sliderLeft() + 4, 0, right() - PAD - 12 - sliderLeft(), 10, dots(), text.name);
		textBox.setMaxLength(text.most);
		textBox.setValue(text.get());
		textBox.setResponder(text::set);
		addRenderableWidget(textBox);
	}

	/** The key that belongs to a feature and that the player can pick in its settings, or null. */
	private static KeyMapping keyOf(Module m) {
		return m == Modules.ZOOM ? null : OwnKeys.of(m); // That one is picked on the Quick access tab.
	}

	private void bindOpen(InputConstants.Key key) {
		if (!key.equals(InputConstants.UNKNOWN) && key.equals(Game.boundKey(PneumonoClient.MENU_KEY))) {
			message = "That key opens this menu. Pick another one";
			return;
		}
		waitingFor.setKey(key);
		KeyMapping.resetMapping();
		minecraft.options.save();
		message = "";
		described = null;
		// Its button says which key it is.
		changePage();
	}

	/** Tab only stops at rows that have a setting. */
	private void placeRows() {
		int settings = open.shownSettings().size();
		firstRow = Math.clamp(firstRow, 0, lastRow());
		for (int i = 0; i < rowStops.size(); i++) rowStops.get(i).active = firstRow + i < settings && !(open.shownSettings().get(firstRow + i) instanceof Setting.Text);
		if (textBox == null) return;
		int row = textRow();
		textBox.setVisible(row >= 0 && row < settingRows());
		textBox.setY(bodyTop() + row * SETTING_ROW + (SETTING_ROW - 10) / 2 + 1);
	}

	/** Which row on screen has the text box. */
	private int textRow() {
		List<Setting<?>> settings = open.shownSettings();
		for (int i = 0; i < settings.size(); i++) if (settings.get(i) instanceof Setting.Text) return i - firstRow;
		return -1;
	}

	private record Action(String label, Runnable run) {}

	/** Buttons that change a lot at once go on the right, away from where the mouse often is. */
	private void footer(List<Action> left, List<Action> right) {
		footer.forEach(this::removeWidget);
		footer.clear();
		int x = left() + PAD, needed = -GAP, count = left.size() + right.size();
		for (Action action : left) needed += footerWidth(action) + GAP;
		for (Action action : right) needed += footerWidth(action) + GAP;
		// In a tiny window they have less space around their texts, and do not cover each other.
		int less = count == 0 ? 0 : Math.ceilDiv(Math.max(0, needed - (right() - PAD - x)), count);
		for (Action action : left) x = footerButton(action, x, less);
		x = right() - PAD + GAP;
		for (Action action : right) x -= footerWidth(action) - less + GAP;
		for (Action action : right) x = footerButton(action, x, less);
	}

	private int footerWidth(Action action) {
		return (int) Math.ceil(ButtonLook.Kind.PLAIN.width(action.label, FOOTER_BUTTON, dots()));
	}

	private int footerButton(Action action, int x, int less) {
		int w = footerWidth(action) - less;
		Button button = Button.builder(Component.literal(action.label), b -> action.run.run()).bounds(x, footerTop(), w, FOOTER_BUTTON).build();
		// The one that closes this, for who does not know another way.
		if (action.label.equals("Done")) ButtonLook.set(button, new ButtonLook(ButtonLook.Kind.MAIN, null, null));
		footer.add(addRenderableWidget(button));
		return x + w + GAP;
	}

	/** Tiles next to each other. */
	private List<List<Module>> findRows() {
		String query = search.getValue();
		List<Module> modules = query.isBlank() ? tab.modules : Search.find(Modules.TILES, query, Icons::words);
		List<List<Module>> found = new ArrayList<>();
		for (int i = 0; i < modules.size(); i += COLUMNS) found.add(modules.subList(i, Math.min(i + COLUMNS, modules.size())));
		return found;
	}

	/** Puts a button under every tile that is on screen. The search box stays, so it keeps the cursor. */
	private void placeTiles() {
		tileButtons.forEach(this::removeWidget);
		tileButtons.clear();
		tiles.clear();
		favorites.leave();
		favorites.stops().forEach(this::removeWidget);
		presets.stops().forEach(this::removeWidget);
		themes.stops().forEach(this::removeWidget);
		if (shows(Tab.THEMES)) {
			body = tilesBody;
			tileRows = List.of();
			firstRow = Math.clamp(firstRow, 0, lastRow());
			themes.place(bodyTop(), firstRow);
			themes.stops().forEach(this::addRenderableWidget);
			tileFooter();
			return;
		}
		if (shows(Tab.PRESETS)) {
			body = tilesBody;
			tileRows = List.of();
			firstRow = Math.clamp(firstRow, 0, lastRow());
			presets.place(bodyTop(), firstRow);
			presets.stops().forEach(this::addRenderableWidget);
			tileFooter();
			return;
		}
		if (favorites()) {
			body = favoritesBody;
			tileRows = List.of();
			firstRow = Math.clamp(firstRow, 0, lastRow());
			placeFavorites();
			favoritesHelp = favoritesHelp();
			favorites.stops().forEach(this::addRenderableWidget);
			tileFooter();
			return;
		}
		body = tilesBody;
		tileRows = findRows();
		firstRow = Math.clamp(firstRow, 0, lastRow());
		idleHelp = HELP + (lastRow() > 0 ? " Scroll for more." : "") + (menuKeyTypes() ? " Escape closes the menu." : "");
		int inner = panelWidth() - 2 * PAD + GAP, y = bodyTop();
		for (int row = firstRow; row < Math.min(tileRows.size(), firstRow + rows); row++) {
			List<Module> tileRow = tileRows.get(row);
			for (int column = 0; column < tileRow.size(); column++) {
				int x = left() + PAD + inner * column / COLUMNS;
				addTile(tileRow.get(column), row, x, y, left() + PAD + inner * (column + 1) / COLUMNS - GAP - x);
			}
			y += tileHeight + GAP;
		}
		tileFooter();
	}

	private void addTile(Module m, int row, int x, int y, int w) {
		Button button = Button.builder(Component.literal(m.name), b -> toggle(m))
				.createNarration(text -> Component.literal(m.name + (m.on() ? ", on. " : ", off. ") + describe(m))).bounds(x, y, w, tileHeight).build();
		ButtonLook.set(button, ButtonLook.HIDDEN);
		tileButtons.add(addRenderableWidget(button));
		Button dots = null;
		if (hasSettings(m)) {
			// After its tile, so that Tab goes there second. clicked() gives it the mouse first.
			dots = Button.builder(Component.literal(m.name + " settings"), b -> openSettings(m)).bounds(x + w - DOTS, y, DOTS, DOTS).build();
			ButtonLook.set(dots, ButtonLook.HIDDEN);
			tileButtons.add(addRenderableWidget(dots));
		}
		tiles.add(new Tile(m, button, dots, row));
	}

	private void placeFavorites() {
		favorites.place(bodyTop(), favoritesBody / FavoritesPage.ROW, firstRow);
	}

	private int lastRow() {
		if (favorites()) return Math.max(0, favorites.lines() - favoritesBody / FavoritesPage.ROW);
		if (shows(Tab.THEMES)) return Math.max(0, themes.rows() - themes.visible());
		if (shows(Tab.PRESETS)) return Math.max(0, presets.rows() - presets.visible());
		return Math.max(0, open == null ? tileRows.size() - rows : open.shownSettings().size() - settingRows());
	}

	/** In baseline mode the menu is only there for the benchmark. */
	void toggle(Module m) {
		if (PneumonoClient.BASELINE) return;
		if (m == Modules.EMOTE_WHEEL) {
			message = EmoteWheel.SOON;
			return;
		}
		m.enabled.toggle();
		message = m == Modules.SHADERS ? Modules.SHADERS.sync() : "";
	}

	static boolean hasSettings(Module m) {
		return !m.settings().isEmpty() || m == Modules.ANTI_DROP || (m == Modules.ARMOR || m == PackMods.SKINS || m == PackMods.TOTEMS || m == PackMods.SHULKERS || m == PackMods.SHIELDS || m == PackMods.SHIELD_FIXES) && m.hasTile() || m == Modules.SHADERS && Modules.SHADERS.loaded();
	}

	void openSettings(Module m) {
		if (m == Modules.SHADERS) {
			Game.setScreen(Modules.SHADERS.screen(this));
			return;
		}
		if (m == Modules.ARMOR) {
			Game.setScreen(Modules.ARMOR.screen(this));
			return;
		}
		if (m instanceof OtherMod mod && mod.settings().isEmpty()) {
			Game.setScreen(mod.screen(this));
			return;
		}
		if (open == null) tilesRow = firstRow;
		open = m;
		firstRow = 0;
		changePage();
	}

	private void startBenchmark() {
		Game.setScreen(null);
		String problem = Benchmark.start(minecraft);
		if (problem != null) {
			message = problem;
			Game.setScreen(this);
		}
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, theme, left() - side, top(), panelWidth() + side, panelHeight());
		paint.roundLeft(left() - side, top(), side, panelHeight(), Shapes.corner(Shapes.PANEL), Theme.alpha(0, theme.light() ? 10 : 42));
		paint.rect(left(), top() + 1, paint.hair(), panelHeight() - 2, Theme.alpha(theme.text, 24));
		if (open == null) {
			boolean over = mouseX >= searchLeft() && mouseX < right() - PAD && mouseY >= top() + 8 && mouseY < top() + 8 + TAB_HEIGHT;
			Shapes.field(paint, theme, searchLeft(), top() + 8, right() - PAD - searchLeft(), TAB_HEIGHT, light(search, over || !search.getValue().isBlank()));
		}
		paint.done();
	}

	private float light(Object thing, boolean lit) {
		return lights.computeIfAbsent(thing, t -> new Motion()).go(lit);
	}

	private float on(Object thing, boolean on) {
		return ons.computeIfAbsent(thing, t -> new Motion()).at(on);
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		drawSide(paint, theme, mouseX, mouseY);
		if (open == null) drawTiles(paint, theme, mouseX, mouseY);
		else drawSettings(paint, theme, open, mouseX, mouseY);
		if (!message.isEmpty()) Shapes.banner(paint, theme, message, middle(), bodyTop() + fullBody() + HINT / 2F);
		paint.done();
		if (shows(Tab.PRESETS)) presets.drawPictures(draw, theme, width, height);
		if (shows(Tab.THEMES)) themes.drawPictures(draw, theme, page.now());
		// These two are made of the game's own squares.
		if (open == Modules.CROSSHAIR) Modules.CROSSHAIR.drawPreview(draw, switchLeft() - 30, top() + HEADER / 2);
		if (open == Modules.CLEAR_VIEW) {
			int wide = previewWidth(), high = Math.round(wide / ViewPreview.SHAPE);
			ViewPreview.draw(draw, right() - PAD - wide, bodyTop() + 2, wide, high, Modules.CLEAR_VIEW);
		}
		if (open == Modules.CAPES) for (Capes.Design design : Capes.Design.values()) {
			Modules.CAPES.drawPreview(draw, design, (capeLeft(design.ordinal()) + capeLeft(design.ordinal() + 1) - GAP - 10 * capeCell()) / 2, capesTop() + 6, capeCell());
		}
	}

	private void drawSide(Paint paint, Theme theme, int mouseX, int mouseY) {
		boolean named = side == SIDE, searching = open == null && !search.getValue().isBlank();
		float x = left() - side + SIDE_PAD, w = side - 2 * SIDE_PAD, h = tabHeight - 2, logo = 12, head = top() + 8 + TAB_HEIGHT / 2F;
		Logo.draw(paint, named ? x + TAB_SIDE - 2 : left() - (side + logo) / 2F, head - logo / 2, logo, theme.light());
		if (named) paint.text(PneumonoClient.NAME, x + TAB_SIDE + 15, head, Shapes.HEADING, true, theme.text);
		if (!searching) {
			float y = pillTop.follow(tabs.get(TABS.indexOf(tab)).getY());
			paint.round(x, y, w, h, Shapes.corner(5), theme.accent);
		}
		for (int i = 0; i < tabs.size(); i++) {
			Tab t = TABS.get(i);
			drawSideButton(paint, theme, tabs.get(i), t.label, t.icon, t, on(t, !searching && t == tab), mouseX, mouseY);
		}
		if (always.isEmpty()) return;
		paint.rect(x + 4, always.getFirst().getY() - GAP, w - 8, paint.hair(), Theme.alpha(theme.text, 26));
		drawSideButton(paint, theme, always.getFirst(), "Move things around", "move", always.getFirst(), 0, mouseX, mouseY);
		drawSideButton(paint, theme, always.getLast(), "Screenshots", "screenshots", always.getLast(), 0, mouseX, mouseY);
	}

	/** @param on how far it is the open page, from 0 to 1 */
	private void drawSideButton(Paint paint, Theme theme, Button b, String label, String icon, Object key, float on, int mouseX, int mouseY) {
		float light = light(key, b.isMouseOver(mouseX, mouseY) || ButtonLook.byKeyboard(b)), middle = b.getY() + b.getHeight() / 2F;
		if (light > 0 && on < 1) paint.round(b.getX(), b.getY(), b.getWidth(), b.getHeight(), Shapes.corner(5), Theme.alpha(theme.text, Math.round(16 * light * (1 - on))));
		if (ButtonLook.byKeyboard(b)) paint.ring(b.getX(), b.getY(), b.getWidth(), b.getHeight(), Shapes.corner(5), theme.text);
		int color = Paint.mix(Paint.mix(theme.dim, theme.text, light), theme.onAccent, on);
		if (side != SIDE) {
			paint.icon(icon, b.getX() + (b.getWidth() - TAB_ICON) / 2F, middle - TAB_ICON / 2F, TAB_ICON, color, color);
			return;
		}
		paint.icon(icon, b.getX() + TAB_SIDE, middle - TAB_ICON / 2F, TAB_ICON, color, color);
		float from = TAB_SIDE + TAB_ICON + TAB_BETWEEN;
		paint.text(paint.fit(label, Shapes.TEXT, false, b.getWidth() - from), b.getX() + from, middle, Shapes.TEXT, false, color);
	}

	private void drawSearch(Paint paint, Theme theme, boolean searching) {
		float middle = top() + 8 + TAB_HEIGHT / 2F;
		paint.icon("search", searchLeft() + TAB_SIDE - 1, middle - TAB_ICON / 2F, TAB_ICON, searching ? theme.accent : theme.dim, theme.dim);
		// Not the box's own hint, because that one is in the game's letters. Leaves room for the cursor.
		if (search.getValue().isEmpty()) paint.text("Type to search", search.getX() + 2, middle, Shapes.TEXT, false, theme.dim);
		search.write(paint, theme);
	}

	private void drawTiles(Paint paint, Theme theme, int mouseX, int mouseY) {
		boolean searching = !search.getValue().isBlank();
		drawSearch(paint, theme, searching);
		float shown = page.go(true), sink = (1 - shown) * 4;
		if (favorites()) {
			paint.fade(shown);
			String help = favorites.draw(paint, theme, sink, mouseX, mouseY);
			paint.fade(1);
			scrollBar(paint, theme, favorites.lines(), favoritesBody / FavoritesPage.ROW);
			if (help == null) help = footerHelp(mouseX, mouseY);
			drawHint(paint, help != null ? help : favoritesHelp, theme);
			return;
		}
		paint.fade(shown);
		if (shows(Tab.THEMES)) {
			String help = themes.draw(paint, theme, sink, mouseX, mouseY);
			paint.fade(1);
			scrollBar(paint, theme, themes.rows(), themes.visible());
			if (help == null) help = footerHelp(mouseX, mouseY);
			drawHint(paint, help != null ? help : THEMES_HELP, theme);
			return;
		}
		if (shows(Tab.PRESETS)) {
			String help = presets.draw(paint, theme, sink, mouseX, mouseY);
			paint.fade(1);
			scrollBar(paint, theme, presets.rows(), presets.visible());
			if (help == null) help = footerHelp(mouseX, mouseY);
			drawHint(paint, help != null ? help : lastRow() > 0 ? PRESETS_HELP + " Scroll for more." : PRESETS_HELP, theme);
			return;
		}
		Module chosen = null;
		boolean overTile = tiles.stream().anyMatch(t -> t.button.isMouseOver(mouseX, mouseY));
		for (int i = 0; i < tiles.size(); i++) {
			Tile tile = tiles.get(i);
			boolean hover = tile.button.isMouseOver(mouseX, mouseY);
			boolean dotsChosen = tile.dots != null && ButtonLook.byKeyboard(tile.dots);
			boolean lit = hover || dotsChosen || ButtonLook.byKeyboard(tile.button) || searching && i == 0 && !overTile;
			drawTile(paint, theme, tile, sink, light(tile.module, lit), dotsChosen || tile.dots != null && tile.dots.isMouseOver(mouseX, mouseY));
			if (hover || chosen == null && lit) chosen = tile.module;
		}
		if (tiles.isEmpty()) paint.centered(!search.getValue().isBlank() ? "Nothing found" : "See the buttons below", middle(), bodyTop() + body / 2F, Shapes.TEXT, false, theme.dim);
		paint.fade(1);
		scrollBar(paint, theme, tileRows.size(), rows);
		String help = footerHelp(mouseX, mouseY);
		if (help == null) help = chosen != null ? description(chosen) : tiles.isEmpty() ? "" : idleHelp;
		drawHint(paint, help, theme);
	}

	private String favoritesHelp() {
		String scroll = lastRow() > 0 ? " Scroll for more." : "";
		if (!welcome) return "What most players change. Right-click a client mod for its settings." + scroll;
		KeyMapping key = PneumonoClient.MENU_KEY;
		return "Welcome! Set what you like and press Done." + scroll + (key.isUnbound() ? "" : " " + key.getTranslatedKeyMessage().getString() + " brings you back here while you play.");
	}

	/** What the button under the mouse or chosen with Tab does, or null when there is nothing to explain. */
	private String footerHelp(int mouseX, int mouseY) {
		if (side != SIDE) for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).isMouseOver(mouseX, mouseY) || ButtonLook.byKeyboard(tabs.get(i))) return TABS.get(i).label;
		for (Button b : Iterables.concat(always, footer)) {
			if (!b.isMouseOver(mouseX, mouseY) && !ButtonLook.byKeyboard(b)) continue;
			switch (b.getMessage().getString()) {
				case "All off" -> {
					return "Turns off every feature on every page." + UNDO;
				}
				case "Reset all" -> {
					return "Puts every feature, setting and HUD position back to how it came." + UNDO;
				}
				case "Auto-tune" -> {
					return "Looks at this PC and suggests which video settings to turn down for more FPS.";
				}
				case "Move things around" -> {
					return "Drag the boxes on your screen to where you want them.";
				}
				case "Screenshots" -> {
					return "Shows all your screenshots.";
				}
				case "Copy my code" -> {
					return "A code with everything you have set up. Your name, keys and worlds are not in it.";
				}
				case "Paste a code" -> {
					return "Shows what a friend's code would change, before you use it.";
				}
				default -> {}
			}
		}
		return null;
	}

	private void drawTile(Paint paint, Theme theme, Tile tile, float sink, float light, boolean onDots) {
		Module m = tile.module;
		float x = tile.button.getX(), y = tile.button.getY() + sink - 1.4F * light, w = tile.button.getWidth(), h = tileHeight, middle = x + w / 2;
		float on = on(m, m.on());
		float corner = Shapes.corner(TILE_CORNER);
		paint.round(x, y, w, h, corner, Paint.mix(Theme.alpha(theme.text, 10 + Math.round(9 * light)), Theme.alpha(theme.accent, 46 + Math.round(12 * light)), on));
		int edge = Paint.mix(Theme.alpha(theme.text, 20), Theme.alpha(theme.accent, 105), on);
		paint.ring(x, y, w, h, corner, Paint.mix(edge, on > 0.5F ? theme.accent : Theme.alpha(theme.text, 150), light));
		if (on > 0) {
			float bar = 17 * on;
			paint.round(middle - bar / 2, y + h - 2, bar, 1.4F, 0.7F, theme.accent);
		}
		int main = Paint.mix(Paint.mix(theme.dim, theme.text, light * 0.6F), theme.accent, on);
		float icon = h * 0.27F;
		Icons.paint(paint, m, middle - icon / 2, y + h * 0.36F - icon / 2, icon, main, Paint.mix(Theme.alpha(main, 170), theme.text, on));
		paint.centered(paint.fit(Icons.label(m), Shapes.TEXT, true, w - 6), middle, y + h * 0.7F, Shapes.TEXT, true, Paint.mix(Paint.mix(theme.dim, theme.text, light * 0.6F), theme.text, on));
		if (m == Modules.EMOTE_WHEEL) paint.centered(paint.fit("Work in progress", Shapes.SMALL, false, w - 6), middle, y + h * 0.86F, Shapes.SMALL, false, theme.dim);
		if (tile.dots != null) Shapes.dots(paint, x + w - 12, y + 6.5F, onDots ? theme.accent : Paint.mix(Theme.alpha(theme.dim, 150), theme.text, light));
	}

	private void drawSettings(Paint paint, Theme theme, Module m, int mouseX, int mouseY) {
		float shown = page.go(true), sink = (1 - shown) * 4, middle = top() + 8 + TAB_HEIGHT / 2F, name = left() + PAD + BACK + 9;
		Icons.paint(paint, m, name, middle - 5.5F, 11, theme.accent, theme.text);
		paint.text(m.name, name + 16, middle, Shapes.HEADING, true, theme.text);
		if (powerStop.chosen()) paint.ring(switchLeft() - 2, top() + 8, Shapes.SWITCH_WIDTH + 4, Shapes.SWITCH_HEIGHT + 4, 8, theme.text);
		Shapes.toggle(paint, theme, switchLeft(), top() + 10, on(m, m.on()));
		List<Setting<?>> settings = m.shownSettings();
		String hint = description(m);
		placeRows();
		paint.fade(shown);
		boolean byKeyboard = rowStops.stream().anyMatch(KeyStop::chosen);
		for (int i = 0; i < Math.min(settingRows(), settings.size() - firstRow); i++) {
			int y = bodyTop() + i * SETTING_ROW;
			boolean hover = byKeyboard ? rowStops.get(i).chosen() : mouseX >= left() + PAD && mouseX < rowsRight() && mouseY >= y && mouseY < y + SETTING_ROW;
			Setting<?> s = settings.get(firstRow + i);
			drawSetting(paint, theme, s, y + sink, light(s, hover), mouseX);
			if (!hover) continue;
			if (paint.width(s.name, Shapes.TEXT, false) > nameWidth(s)) hint = s.name;
			if (s instanceof Setting.Choice<?> c && c.get() instanceof Theme) {
				for (Theme t : Theme.values()) if (byKeyboard ? t == c.get() : overSwatch(t, mouseX)) hint = t.name().charAt(0) + t.name().substring(1).toLowerCase(Locale.ROOT);
			}
		}
		paint.fade(1);
		if (m == Modules.CAPES) drawCapes(paint, theme, mouseX, mouseY);
		scrollBar(paint, theme, settings.size(), settingRows());
		drawHint(paint, hint, theme);
	}

	private void drawSetting(Paint paint, Theme theme, Setting<?> s, float y, float light, int mouseX) {
		Shapes.lit(paint, theme, left() + PAD, y, rowsRight() - left() - PAD, SETTING_ROW, light);
		float middle = y + SETTING_ROW / 2F;
		paint.text(paint.fit(s.name, Shapes.TEXT, false, nameWidth(s)), left() + PAD + 5, middle, Shapes.TEXT, false, theme.text);
		int valueRight = rowsRight() - 4;
		switch (s) {
			case Setting.Bool b -> Shapes.toggle(paint, theme, rowsRight() - 4 - Shapes.SWITCH_WIDTH, middle - Shapes.SWITCH_HEIGHT / 2F, on(b, b.get()));
			case Setting.Choice<?> c when c.get() instanceof Theme chosen -> {
				for (Theme t : Theme.values()) {
					float x = swatchLeft(t.ordinal()), side = 13;
					float over = light(t, light > 0 && overSwatch(t, mouseX)), on = on(t, t == chosen);
					paint.round(x, middle - side / 2, side, side, side / 2, t.panel);
					paint.ring(x, middle - side / 2, side, side, side / 2, Paint.mix(Theme.alpha(theme.text, 70 + Math.round(130 * over)), theme.text, on));
					float dot = 5 + 2 * on;
					paint.round(x + (side - dot) / 2, middle - dot / 2, dot, dot, dot / 2, t.accent);
				}
			}
			case Setting.Choice<?> c -> Shapes.choice(paint, theme, c.display(), sliderLeft(), valueRight, middle, light, mouseX);
			case Setting.Text t -> {
				Shapes.field(paint, theme, sliderLeft() - 4, middle - 6.5F, valueRight - sliderLeft() + 4, 13, Math.max(light, textBox.isFocused() ? 1 : 0));
				textBox.write(paint, theme);
			}
			case Setting.Num n -> {
				String value = n.display();
				paint.text(value, valueRight - paint.width(value, Shapes.TEXT, false), middle, Shapes.TEXT, false, theme.accent);
				Shapes.slider(paint, theme, sliderLeft(), sliderRight(), middle, (float) n.fraction(), n == dragging ? 1 : light, true);
			}
		}
	}

	/** Every cape next to each other, because a name does not say what it looks like. */
	private void drawCapes(Paint paint, Theme theme, int mouseX, int mouseY) {
		for (Capes.Design design : Capes.Design.values()) {
			float x = capeLeft(design.ordinal()), w = capeLeft(design.ordinal() + 1) - GAP - x;
			float on = on(design, design == Modules.CAPES.design.get()), light = light(design, capeAt(mouseX, mouseY) == design);
			paint.round(x, capesTop(), w, capesHeight(), TILE_CORNER, Paint.mix(Theme.alpha(theme.text, 10 + Math.round(9 * light)), Theme.alpha(theme.accent, 46 + Math.round(12 * light)), on));
			paint.ring(x, capesTop(), w, capesHeight(), TILE_CORNER, Paint.mix(Paint.mix(Theme.alpha(theme.text, 20), Theme.alpha(theme.text, 150), light), theme.accent, on));
			paint.centered(paint.fit(design.label, Shapes.SMALL, false, w - 4), x + w / 2, capesTop() + capesHeight() - 8, Shapes.SMALL, false, Paint.mix(theme.dim, theme.text, Math.max(on, light)));
		}
	}

	private int capesTop() {
		return bodyTop() + Modules.CAPES.shownSettings().size() * SETTING_ROW + 6;
	}

	/** Real cells of the picture, so that every one of them is as big as the others. */
	private int capeCell() {
		return Math.min((bodyTop() + body - capesTop() - 22) / 16, (panelWidth() - 2 * PAD) / Capes.Design.values().length / 12);
	}

	private int capesHeight() {
		return 16 * capeCell() + 22;
	}

	private int capeLeft(int i) {
		return left() + PAD + (panelWidth() - 2 * PAD + GAP) * i / Capes.Design.values().length;
	}

	private Capes.Design capeAt(double x, double y) {
		if (y < capesTop() || y >= capesTop() + capesHeight()) return null;
		for (Capes.Design design : Capes.Design.values()) if (x >= capeLeft(design.ordinal()) && x < capeLeft(design.ordinal() + 1) - GAP) return design;
		return null;
	}

	private int nameWidth(Setting<?> s) {
		return (s instanceof Setting.Bool ? rowsRight() - 4 - Shapes.SWITCH_WIDTH : sliderLeft()) - left() - PAD - 10;
	}

	private boolean overSwatch(Theme t, double x) {
		return x >= swatchLeft(t.ordinal()) - 2 && x < swatchLeft(t.ordinal()) + 16;
	}

	private void scrollBar(Paint paint, Theme theme, int rows, int visible) {
		if (rows > visible) Shapes.scrollBar(paint, theme, right() - 6, bodyTop(), body, firstRow / (float) rows, (firstRow + visible) / (float) rows);
	}

	String description(Module m) {
		if (m != described) {
			described = m;
			description = describe(m);
		}
		return description;
	}

	private static String describe(Module m) {
		if (PneumonoClient.BASELINE) return "The game was started in baseline mode, to measure it without the client's features";
		if (m == Modules.FULLBRIGHT && Modules.SHADERS.running()) return "Lights up dark areas, but little or nothing while shaders are on. Some servers do not allow it";
		if (m == Modules.FREELOOK || m == Modules.FREECAM) return withKey(m, keyOf(m));
		if (m == Modules.AUTO_CLICKER) {
			KeyMapping key = PneumonoClient.AUTO_CLICK_KEY, other = OwnKeys.takenBy(key);
			if (other != null) return OwnKeys.taken(key, other) + ". To use the auto clicker, pick another key in its settings";
			return m.description + ". " + (key.isUnbound() ? "Pick a key for it in its settings" : key.getTranslatedKeyMessage().getString() + " starts and stops it") + ". Many servers do not allow this";
		}
		if (m == Modules.ANTI_DROP) {
			KeyMapping key = PneumonoClient.ANTI_DROP_KEY, other = OwnKeys.takenBy(key);
			if (other != null) return OwnKeys.taken(key, other) + ". To drop a locked item, pick another key in the settings";
			return m.description + ". Pick them with /antidrop or in the settings" + (key.isUnbound() ? "" : ", and hold " + key.getTranslatedKeyMessage().getString() + " to drop one anyway");
		}
		if (m != Modules.ZOOM) return m.description;
		if (PneumonoClient.ZOOM_KEY.isUnbound()) return "Has no key yet. Pick one on the Quick access page";
		String key = PneumonoClient.ZOOM_KEY.getTranslatedKeyMessage().getString();
		if (ZoomState.takenBy() == null) return "Hold " + key + " to look closer";
		return "Another mod already zooms with " + key + ". To use this zoom, give one of them another key in the game's Controls";
	}

	private static String withKey(Module m, KeyMapping key) {
		return (key.isUnbound() ? "Has no key yet, see its settings. " : key.getTranslatedKeyMessage().getString() + ": ") + m.description;
	}

	/** One or two quiet lines. Wrapped once for each text and size, not for each frame. */
	private void drawHint(Paint paint, String text, Theme theme) {
		if (!message.isEmpty()) return;
		if (!wrapped.equals(text) || wrappedIn != Modules.LOOK.font.get()) {
			wrapped = text;
			wrappedIn = Modules.LOOK.font.get();
			int max = panelWidth() - 2 * PAD - 2, end = text.length();
			while (paint.width(text.substring(0, end), Shapes.TEXT, false) > max && text.lastIndexOf(' ', end - 1) > 0) end = text.lastIndexOf(' ', end - 1);
			wrappedLines = end == text.length() ? List.of(text) : List.of(text.substring(0, end), paint.fit(text.substring(end).strip(), Shapes.TEXT, false, max));
		}
		float y = bodyTop() + fullBody() + (wrappedLines.size() == 1 ? HINT / 2F : HINT / 2F - 5);
		for (int i = 0; i < wrappedLines.size(); i++) paint.text(wrappedLines.get(i), left() + PAD + 1, y + 10 * i, Shapes.TEXT, false, theme.dim);
	}

	private int switchLeft() {
		return right() - PAD - 4 - Shapes.SWITCH_WIDTH;
	}

	/** Where the settings end. The picture of the clear view is next to them. */
	private int rowsRight() {
		return right() - PAD - (open == Modules.CLEAR_VIEW ? previewWidth() + 8 : 0);
	}

	/** Smaller in a small window, where the settings need the room. */
	private int previewWidth() {
		return Math.min(140, panelWidth() - 2 * PAD - 224);
	}

	private int sliderLeft() {
		return rowsRight() - (open == Modules.CLEAR_VIEW ? 108 : 130);
	}

	private int sliderRight() {
		return rowsRight() - 36;
	}

	private int swatchLeft(int i) {
		return right() - PAD - 18 * (Theme.values().length - i) + 1;
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		message = "";
		wheel.stop();
		// The menu key can be a mouse button. The left and right ones are needed in here.
		if (PneumonoClient.MENU_KEY.matchesMouse(event) && event.button() != InputConstants.MOUSE_BUTTON_LEFT && event.button() != InputConstants.MOUSE_BUTTON_RIGHT) {
			open = null;
			onClose();
			return true;
		}
		if (System.nanoTime() - pageChanged < DOUBLE_CLICK) return true;
		if (waitingFor != null) {
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT || event.button() == InputConstants.MOUSE_BUTTON_RIGHT) waitingFor = null;
			else bindOpen(InputConstants.Type.MOUSE.getOrCreate(event.button()));
			return true;
		}
		if (favorites.waiting()) {
			// Clicking is needed to play, so these two only stop waiting.
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT || event.button() == InputConstants.MOUSE_BUTTON_RIGHT) favorites.leave();
			else bindZoom(InputConstants.Type.MOUSE.getOrCreate(event.button()));
			return true;
		}
		if (open == null) {
			for (Tile tile : tiles) {
				if (tile.dots == null || !tile.button.isMouseOver(event.x(), event.y())) continue;
				if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
					openSettings(tile.module);
					return true;
				}
				if (tile.dots.isMouseOver(event.x(), event.y())) return tile.dots.mouseClicked(event, doubleClick);
			}
		}
		if (themes.names(getFocused()) && ((SmoothBox) getFocused()).isMouseOver(event.x(), event.y())) return super.clicked(event, doubleClick);
		if (super.clicked(event, doubleClick)) {
			themes.named();
			// A clicked tile would keep the keyboard, and Space would switch it back.
			if (open == null && Game.screen() == this) {
				// The mouse often moves a little before the button is up. That is no drag over the letters in the search box.
				if (getFocused() != search) setDragging(false);
				setFocused(search);
			}
			return true;
		}
		if (open == null && event.x() >= searchLeft() && event.x() < right() - PAD && event.y() >= top() + 7 && event.y() < bodyTop() - 6) {
			setFocused(search);
			return true;
		}
		if (favorites()) return favorites.clicked(event);
		if (shows(Tab.PRESETS)) return presets.clicked(event);
		if (shows(Tab.THEMES)) return themes.clicked(event);
		if (open == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT || event.x() < left() + PAD || event.x() >= right() - PAD) return false;
		if (event.y() >= top() && event.y() < bodyTop()) {
			if (event.x() < switchLeft() - 4) return false;
			toggle(open);
			return true;
		}
		if (open == Modules.CAPES && capeAt(event.x(), event.y()) != null) {
			Modules.CAPES.design.set(capeAt(event.x(), event.y()));
			// Who picks a cape wants to wear it.
			Modules.CAPES.enabled.set(true);
			return true;
		}
		int row = (int) Math.floor((event.y() - bodyTop()) / SETTING_ROW);
		if (row < 0 || row >= settingRows() || firstRow + row >= open.shownSettings().size() || event.x() >= rowsRight()) return false;
		switch (open.shownSettings().get(firstRow + row)) {
			case Setting.Bool b -> b.toggle();
			case Setting.Text t -> setFocused(textBox);
			case Setting.Choice<?> c when c.get() instanceof Theme -> {
				for (Theme t : Theme.values()) {
					if (overSwatch(t, event.x())) Modules.LOOK.theme.set(t);
				}
			}
			case Setting.Choice<?> c -> c.cycle(event.x() >= sliderLeft() - 4 && event.x() < (sliderLeft() + right() - PAD) / 2.0 ? -1 : 1);
			case Setting.Num n -> {
				if (event.x() < sliderLeft() - 4) return true;
				dragging = n;
				slide(event.x());
			}
		}
		return true;
	}

	private void bindZoom(InputConstants.Key key) {
		message = favorites.bind(key);
		described = null;
	}

	private void slide(double x) {
		dragging.setFraction((x - sliderLeft()) / (sliderRight() - sliderLeft()));
	}

	@Override
	protected boolean dragged(MouseButtonEvent event, double dx, double dy) {
		if (favorites.dragged(event.x()) || themes.dragged(event.x())) return true;
		if (dragging == null) return super.dragged(event, dx, dy);
		slide(event.x());
		return true;
	}

	@Override
	protected boolean released(MouseButtonEvent event) {
		dragging = null;
		favorites.released();
		themes.released();
		if (PneumonoClient.MENU_KEY.matchesMouse(event)) keyReleased = true;
		return super.released(event);
	}

	@Override
	protected boolean scrolled(double x, double y, double scrollX, double scrollY) {
		// The game has multiplied it with its own setting for lists that move smoothly.
		int next = Math.clamp(firstRow - wheel.turn(scrollY / minecraft.options.mouseWheelSensitivity().get()), 0, lastRow());
		if (next == firstRow) return true;
		firstRow = next;
		if (favorites()) placeFavorites();
		else if (shows(Tab.PRESETS)) presets.place(bodyTop(), firstRow);
		else if (shows(Tab.THEMES)) themes.place(bodyTop(), firstRow);
		else if (open == null) placeTiles();
		return true;
	}

	/** The game only sends typed characters while a text box is chosen, so the search box is, from the start. */
	@Override
	protected void setInitialFocus() {
		if (open == null) setFocused(search);
		else super.setInitialFocus();
	}

	/** The player can type at any time, also after going to a tile with Tab. */
	@Override
	public void setFocused(GuiEventListener listener) {
		super.setFocused(listener);
		if (favorites()) {
			firstRow = favorites.firstFor(listener);
			placeFavorites();
		} else if (shows(Tab.PRESETS)) {
			firstRow = presets.firstFor(listener);
			presets.place(bodyTop(), firstRow);
		} else if (shows(Tab.THEMES)) {
			firstRow = themes.firstFor(listener);
			themes.place(bodyTop(), firstRow);
		}
		if (open == null && search != null && listener != search) Game.typing(search, true);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (picking) return true;
		if (waitingFor != null || favorites.waiting()) {
			// Enter can start this, and repeats while it is held.
			if (heldKey == event.key()) return true;
			heldKey = event.key();
			picking = true;
			InputConstants.Key key = event.isEscape() ? InputConstants.UNKNOWN : InputConstants.getKey(event);
			if (waitingFor != null) bindOpen(key);
			else bindZoom(key);
			return true;
		}
		if (open != null && textBox != null && getFocused() == textBox && !event.isEscape() && !event.isCycleFocus()) {
			// Shift is needed for big letters, also when it is the key that closes the menu.
			if (event.isConfirmation()) setFocused(null);
			else textBox.keyPressed(event);
			return true;
		}
		if (themes.names(getFocused()) && !event.isCycleFocus()) {
			// Enter and Escape both end it, and every other key is for the name.
			if (event.isConfirmation() || event.isEscape()) {
				themes.named();
				setFocused(search);
			} else getFocused().keyPressed(event);
			return true;
		}
		boolean typing = open == null && getFocused() == search;
		boolean presses = event.isConfirmation() || event.isSelection() && !typing;
		if (presses && heldKey == event.key()) return true;
		if (presses) heldKey = event.key();
		if (typing && event.isConfirmation()) {
			if (!search.getValue().isBlank() && !tiles.isEmpty()) toggle(tiles.getFirst().module);
			return true;
		}
		if (PneumonoClient.MENU_KEY.matches(event) && !(open == null && menuKeyTypes())) {
			if (!keyReleased) return true;
			open = null;
			onClose();
			return true;
		}
		if (scrolledByKey(event)) return true;
		boolean outside = !inList(getFocused());
		boolean done = super.keyPressed(event);
		if (event.isCycleFocus() && outside && inList(getFocused())) enterList(!event.hasShiftDown());
		return done;
	}

	/** Whether this is one of the tiles or settings, and not a button around them. */
	private boolean inList(GuiEventListener focused) {
		return open == null ? tileButtons.contains(focused) : rowStops.contains(focused);
	}

	/** Tab comes in at the start of the whole list and Shift with Tab at its end, wherever it was scrolled to. */
	private void enterList(boolean atStart) {
		int row = atStart ? 0 : lastRow();
		if (firstRow == row) return;
		firstRow = row;
		if (open == null) {
			placeTiles();
			setFocused(atStart ? tileButtons.getFirst() : tileButtons.getLast());
		}
		triggerImmediateNarration(true);
	}

	/** The arrow keys go straight up and down, so they would jump over a row that has no tile in this column. */
	private boolean toShorterRow(int way) {
		Tile from = tiles.stream().filter(t -> getFocused() == t.button || t.dots != null && getFocused() == t.dots).findFirst().orElse(null);
		if (from == null) return false;
		List<Tile> there = tiles.stream().filter(t -> t.row == from.row + way).toList();
		long column = tiles.stream().filter(t -> t.row == from.row && t.button.getX() < from.button.getX()).count();
		if (there.isEmpty() || column < there.size()) return false;
		setFocused(there.getLast().button);
		triggerImmediateNarration(true);
		return true;
	}

	/** Tab and the arrow keys only know what is on screen. At the first and the last row of it, this scrolls on to the next one. */
	private boolean scrolledByKey(KeyEvent event) {
		boolean tab = event.isCycleFocus();
		int way = event.isDown() || tab && !event.hasShiftDown() ? 1 : event.isUp() || tab ? -1 : 0;
		if (way == 0) return false;
		if (!tab && toShorterRow(way)) return true;
		if (firstRow + way < 0 || firstRow + way > lastRow()) return false;
		if (open != null) {
			if (getFocused() != rowStops.get(way > 0 ? settingRows() - 1 : 0)) return false;
			// The stop stays where it is, and the next setting comes to it.
			firstRow += way;
			triggerImmediateNarration(true);
			return true;
		}
		int at = -1;
		for (int i = 0; i < tiles.size(); i++) if (getFocused() == tiles.get(i).button || tiles.get(i).dots != null && getFocused() == tiles.get(i).dots) at = i;
		if (at < 0) return false;
		boolean leaves = tab ? getFocused() == (way > 0 ? tileButtons.getLast() : tileButtons.getFirst()) : tiles.get(at).row == (way > 0 ? firstRow + rows - 1 : firstRow);
		if (!leaves) return false;
		int next = tiles.get(at).row + way, column = 0;
		while (at > column && tiles.get(at - column - 1).row == tiles.get(at).row) column++;
		firstRow += way;
		placeTiles();
		List<Tile> there = tiles.stream().filter(t -> t.row == next).toList();
		Tile tile = tab ? way > 0 ? there.getFirst() : there.getLast() : there.get(Math.min(column, there.size() - 1));
		setFocused(tab && way < 0 && tile.dots != null ? tile.dots : tile.button);
		triggerImmediateNarration(true);
		return true;
	}

	/** The menu key can be set to a letter, digit or sign. On the tiles it types then, and Escape closes the menu. Their names are one character long, unlike the numbers of keys, which differ by version. */
	private static boolean menuKeyTypes() {
		return PneumonoClient.MENU_KEY.getTranslatedKeyMessage().getString().length() == 1;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (PneumonoClient.MENU_KEY.matches(event)) keyReleased = true;
		if (event.key() == heldKey) {
			heldKey = -1;
			picking = false;
		}
		return super.keyReleased(event);
	}

	/** Typing on the tiles searches, whatever was chosen with Tab. A menu key that is still held does not type. */
	@Override
	public boolean charTyped(CharacterEvent event) {
		if (open != null) return super.charTyped(event);
		if (!keyReleased || picking) return true;
		if (getFocused() != search && !themes.names(getFocused())) {
			if (event.codepoint() == ' ') return true;
			setFocused(search);
		}
		return super.charTyped(event);
	}

	/** Leaves the settings first, then the menu. */
	@Override
	public void onClose() {
		if (open == null) {
			super.onClose();
			return;
		}
		Module left = open;
		open = null;
		firstRow = tilesRow;
		changePage();
		if (!minecraft.getLastInputType().isKeyboard()) return;
		for (Tile tile : tiles) if (tile.module == left) setFocused(tile.dots != null ? tile.dots : tile.button);
	}

	@Override
	public void removed() {
		setFocused(null);
		if (search != null) Game.typing(search, false);
		// The next screen gets its release.
		heldKey = -1;
		picking = false;
		waitingFor = null;
		favorites.leave();
		PneumonoClient.save();
	}
}
