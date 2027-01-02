package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pneumono.client.AntiDrop;
import dev.pneumono.client.Modules;
import dev.pneumono.client.PneumonoClient;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.Theme;
import dev.pneumono.core.Wheel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Every item of the game, those in the player's inventory first. A click locks one or lets it go. Only for in a world. */
public final class AntiDropScreen extends ClientScreen {
	private static final int CELL = 20;
	private static final int TOP = 34;
	private static final int BELOW = 44;
	private static final int MOST_COLUMNS = 18;
	private static final int SEARCH = 104;

	private record Entry(String id, String name, String words, ItemStack stack) {}

	private final List<Entry> all = new ArrayList<>();
	private List<Entry> shown = List.of();
	private SmoothBox search;
	private String typed = "";
	private int columns;
	private int rows;
	private int firstRow;
	private final Wheel wheel = new Wheel();
	private String help = "";

	public AntiDropScreen(Screen parent) {
		super(Component.literal("Anti-drop"), parent);
		Set<Item> own = new HashSet<>();
		Inventory inventory = Minecraft.getInstance().player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) own.add(inventory.getItem(i).getItem());
		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack stack = new ItemStack(item);
			if (stack.isEmpty()) continue;
			String id = AntiDrop.id(item), name = stack.getHoverName().getString();
			all.add(new Entry(id, name, (name + " " + id).toLowerCase(Locale.ROOT), stack));
		}
		all.sort(Comparator.comparing(e -> !own.contains(e.stack.getItem())));
	}

	private int left() {
		return (width - columns * CELL) / 2;
	}

	private int right() {
		return left() + columns * CELL;
	}

	@Override
	protected void build() {
		columns = Math.clamp((width - 44) / CELL, 1, MOST_COLUMNS);
		rows = Math.max(1, (height - TOP - BELOW) / CELL);
		search = new SmoothBox(right() - SEARCH + 7, 14, SEARCH - 14, 10, dots(), "Search");
		search.setValue(typed);
		search.setResponder(text -> {
			typed = text;
			firstRow = 0;
			find();
		});
		addRenderableWidget(search);
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(right() - 60, height - 28, 60, 18).build());
		String key = PneumonoClient.ANTI_DROP_KEY.getTranslatedKeyMessage().getString();
		help = !Modules.ANTI_DROP.on() ? "Anti-drop is off. Switch it on in the Mods tab of the menu" : "Click items to lock them. Hold " + key + " to drop one anyway";
		find();
	}

	@Override
	protected void setInitialFocus() {
		setInitialFocus(search);
	}

	private void find() {
		String wanted = typed.strip().toLowerCase(Locale.ROOT);
		shown = all.stream().filter(e -> e.words.contains(wanted)).toList();
		firstRow = Math.clamp(firstRow, 0, lastRow());
	}

	private int lastRow() {
		return Math.max(0, (shown.size() + columns - 1) / columns - rows);
	}

	private Entry at(double x, double y) {
		if (x < left() || x >= right() || y < TOP || y >= TOP + rows * CELL) return null;
		int i = (firstRow + (int) (y - TOP) / CELL) * columns + (int) (x - left()) / CELL;
		return i < shown.size() ? shown.get(i) : null;
	}

	@Override
	protected boolean drawBackground(Draw draw) {
		return Backdrop.draw(draw);
	}

	@Override
	protected void drawUnder(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		Shapes.panel(paint, theme, left() - 10, 4, right() - left() + 20, height - 8);
		Shapes.field(paint, theme, right() - SEARCH, 9, SEARCH, 20, getFocused() == search ? 1 : 0);
		paint.done();
	}

	@Override
	protected void drawOver(Draw draw, int mouseX, int mouseY) {
		Theme theme = Theme.current();
		Paint paint = Paint.on(draw);
		paint.icon("anti_drop", left(), 13, 12, theme.accent, theme.text);
		paint.text("Anti-drop", left() + 16, 19, Shapes.HEADING, true, theme.text);
		if (typed.isEmpty()) paint.text("Search items", search.getX() + 2, search.getY() + 5, Shapes.TEXT, false, theme.dim);
		search.write(paint, theme);
		Entry over = at(mouseX, mouseY);
		int from = firstRow * columns, to = Math.min(shown.size(), from + rows * columns);
		for (int i = from; i < to; i++) {
			Entry entry = shown.get(i);
			int color = Modules.ANTI_DROP.locked(entry.id) ? theme.accent : Theme.alpha(theme.text, entry == over ? 50 : 14);
			paint.round(x(i), y(i), CELL - 2, CELL - 2, 4, color);
			if (entry == over) paint.ring(x(i), y(i), CELL - 2, CELL - 2, 4, theme.text);
		}
		float lines = lastRow() + rows;
		if (lastRow() > 0) Shapes.scrollBar(paint, theme, right() + 3, TOP, rows * CELL, firstRow / lines, (firstRow + rows) / lines);
		String line = over == null ? help : Modules.ANTI_DROP.locked(over.id) ? over.name + " (locked)" : over.name;
		paint.text(paint.fit(line, Shapes.TEXT, false, right() - left() - 68), left(), height - 19, Shapes.TEXT, false, over == null ? theme.dim : theme.text);
		paint.done();
		for (int i = from; i < to; i++) draw.item(shown.get(i).stack, x(i) + 1, y(i) + 1);
	}

	private int x(int i) {
		return left() + i % columns * CELL + 1;
	}

	private int y(int i) {
		return TOP + (i / columns - firstRow) * CELL + 1;
	}

	@Override
	protected boolean clicked(MouseButtonEvent event, boolean doubleClick) {
		wheel.stop();
		Entry entry = event.button() == InputConstants.MOUSE_BUTTON_LEFT ? at(event.x(), event.y()) : null;
		if (entry == null) return super.clicked(event, doubleClick);
		if (!Modules.ANTI_DROP.toggle(entry.id)) help = "Could not save this. It will be gone after you quit";
		return true;
	}

	@Override
	protected boolean scrolled(double x, double y, double scrollX, double scrollY) {
		firstRow = Math.clamp(firstRow - wheel.turn(scrollY / minecraft.options.mouseWheelSensitivity().get()), 0, lastRow());
		return true;
	}
}
