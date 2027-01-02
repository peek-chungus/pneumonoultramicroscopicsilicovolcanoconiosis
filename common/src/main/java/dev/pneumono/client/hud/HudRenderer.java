package dev.pneumono.client.hud;

import com.mojang.blaze3d.platform.Window;
import dev.pneumono.client.Modules;
import dev.pneumono.client.gui.Paint;
import dev.pneumono.client.platform.ClientScreen;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.HudPosition;
import dev.pneumono.core.HudPreset;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.world.entity.HumanoidArm;

/** Draws the HUD boxes, each at the place that {@link HudLayout} finds for it. */
public final class HudRenderer {
	/** The player's own HUD, in the game and in the editor. */
	public static final HudRenderer OWN = new HudRenderer();

	private final HudLayout layout = new HudLayout(Modules.HUD.size());
	private final boolean[] backgrounds = new boolean[Modules.HUD.size()];

	public static void draw(Draw draw) {
		if (Game.screen() instanceof ClientScreen screen && screen.hidesHud() || Game.debugScreen()) return;
		Draw scaled = draw.scaled(Game.uiScale());
		OWN.draw(scaled, scaled.screenWidth(), scaled.screenHeight(), false);
		scaled.pop();
	}

	/** Draws the boxes as the player has set them up. In the editor, a box with nothing to show gets a sample. */
	public void draw(Draw draw, int screenWidth, int screenHeight, boolean editing) {
		for (int i = 0; i < backgrounds.length; i++) {
			HudItem item = Modules.HUD.get(i);
			prepare(i, item.on() && (editing || item.possible()), item.position, item.scale.get(), item.background.get(), editing);
		}
		drawBoxes(draw, screenWidth, screenHeight);
	}

	/** Draws the boxes as a preset would set them up, without changing anything. */
	public void draw(Draw draw, int screenWidth, int screenHeight, HudPreset preset) {
		for (int i = 0; i < backgrounds.length; i++) {
			HudItem item = Modules.HUD.get(i);
			HudPreset.Box box = preset.box(item.id);
			if (box == null) prepare(i, false, item.position, 1, false, true);
			else prepare(i, box.on(), box.position(item), box.scale() / 100.0, box.background(), true);
		}
		drawBoxes(draw, screenWidth, screenHeight);
	}

	private void prepare(int i, boolean shown, HudPosition position, double scale, boolean background, boolean editing) {
		if (!shown) {
			layout.box(i).hide();
			return;
		}
		HudItem item = Modules.HUD.get(i);
		item.prepare(editing);
		backgrounds[i] = background;
		layout.box(i).show(position, scale, item.width(), item.height(), item.fullWidth(), item.fullHeight());
	}

	private void drawBoxes(Draw draw, int screenWidth, int screenHeight) {
		Options options = Minecraft.getInstance().options;
		float gameUnit = 1 / Game.uiScale();
		OtherTexts.keepFree(layout, gameUnit);
		Minimap.keepFree(layout, gameUnit);
		Modules.ARMOR.keepFree(layout, gameUnit);
		PotionIcons.keepFree(layout, gameUnit);
		Modules.SIDEBAR_AND_CHAT.keepFree(layout, gameUnit);
		keepSubtitlesFree(options.showSubtitles().get(), gameUnit);
		layout.place(screenWidth, screenHeight, gameUnit, options.mainHand().get() == HumanoidArm.LEFT, options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR);
		Paint paint = Paint.on(draw);
		for (int i = 0; i < backgrounds.length; i++) {
			HudLayout.Box box = layout.box(i);
			if (!box.shown()) continue;
			HudItem item = Modules.HUD.get(i);
			item.placed((int) (box.room() / box.scale()), box.growsUp());
			item.paint(paint, box.x(), box.y(), (float) box.scale(), backgrounds[i]);
		}
		paint.done();
		for (int i = 0; i < backgrounds.length; i++) {
			HudItem item = Modules.HUD.get(i);
			HudLayout.Box box = layout.box(i);
			if (!box.shown()) continue;
			draw.push(box.x(), box.y(), (float) box.scale());
			item.draw(draw);
			draw.pop();
		}
	}

	/**
	 * The game's subtitles come and go with every sound, so their corner stays free as long as they are switched on. It has room
	 * for five of them, 10 units high each, and most are narrower than this.
	 */
	private void keepSubtitlesFree(boolean on, float gameUnit) {
		Window window = Minecraft.getInstance().getWindow();
		int right = window.getGuiScaledWidth(), bottom = window.getGuiScaledHeight() - 30;
		layout.keepFree(HudLayout.SUBTITLES, gameUnit, right - 120, bottom - 50, on ? right : 0, bottom);
	}

	/** Moves a box to where the player drags it, given by the corner of its space, in line with whatever is within reach. */
	public void drag(HudItem item, int x, int y, int reach) {
		layout.drag(box(item), x, y, reach);
	}

	/** Moves a box a little with the keyboard. */
	public void nudge(HudItem item, int dx, int dy) {
		layout.nudge(box(item), dx, dy);
	}

	/** The player let go of it, so the others make room. */
	public void drop() {
		layout.drop();
	}

	/** Where a box was drawn last. */
	public HudLayout.Box box(HudItem item) {
		return layout.box(Modules.HUD.indexOf(item));
	}
}
