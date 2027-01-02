package dev.pneumono.client.platform;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.SpacerElement;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;

/** What few players need from the pause menu. These are the buttons that the game made for that menu, so they do the same as there and lead back to it. */
public final class MorePauseScreen extends Screen {
	private static final Component TITLE = Component.literal("Useless"), OPEN = Component.literal("Useless...");
	/** As wide as the pause menu, and as wide as one of two buttons next to each other there. */
	private static final int WIDE = 204, HALF = 98;

	private final Screen parent;
	private final List<AbstractWidget> buttons;

	private MorePauseScreen(Screen parent, List<AbstractWidget> buttons) {
		super(TITLE);
		this.parent = parent;
		this.buttons = buttons;
	}

	/** The button that opens it. */
	public static Button button(Screen parent, List<AbstractWidget> buttons) {
		return Button.builder(OPEN, b -> Game.setScreen(new MorePauseScreen(parent, buttons))).width(HALF).build();
	}

	/** Shows its name instead of its picture, as wide as one of two buttons next to each other. */
	public static void half(SpriteIconButton button) {
		named(button, HALF);
	}

	private static void named(SpriteIconButton button, int width) {
		button.setWidth(width);
		button.setDisplayState(SpriteIconButton.DisplayState.TEXT_ONLY);
		// It says the name again. On a button that can't be pressed it can say why.
		if (button.active) button.setTooltip(null);
	}

	/** The rows are where those of the pause menu are. */
	@Override
	protected void init() {
		GridLayout grid = new GridLayout();
		grid.defaultCellSetting().padding(4, 4, 4, 0).alignHorizontallyCenter();
		GridLayout.RowHelper rows = grid.createRowHelper(1);
		for (int i = 0; i < buttons.size(); i++) {
			AbstractWidget button = buttons.get(i);
			if (button instanceof SpriteIconButton icon) named(icon, WIDE);
			if (i == 0) rows.addChild(button, grid.newCellSettings().paddingTop(50));
			else rows.addChild(button);
		}
		rows.addChild(SpacerElement.height(20));
		rows.addChild(Button.builder(CommonComponents.GUI_BACK, b -> onClose()).width(WIDE).build());
		grid.arrangeElements();
		FrameLayout.alignInRectangle(grid, 0, 0, width, height, 0.5F, 0.25F);
		grid.visitWidgets(this::addRenderableWidget);
		int wide = font.width(title);
		addRenderableWidget(new StringWidget((width - wide) / 2, 40, wide, 9, title, font));
	}

	@Override
	public void onClose() {
		Game.setScreen(parent);
	}
}
