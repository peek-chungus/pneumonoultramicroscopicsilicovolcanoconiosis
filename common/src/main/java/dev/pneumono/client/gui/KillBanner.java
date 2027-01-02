package dev.pneumono.client.gui;

import com.mojang.blaze3d.platform.Window;
import dev.pneumono.client.Modules;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.client.slop.KillEffects;
import dev.pneumono.core.Theme;
import net.minecraft.client.Minecraft;

import java.util.function.LongSupplier;

/**
 * The emblem of {@link KillEffects}: five shards around a core. Each kill drives in one more of them. With the fifth they light up one
 * after the other and burst apart, in time with the sound. Render thread only.
 */
public final class KillBanner {
	private static final int SHARDS = KillEffects.ACE;
	/** In the client's units. */
	private static final float SIZE = 84, LETTERS = 17, TEXT_ROOM = 20, FLIES = 20;
	/** What the game has above the hotbar, and the crosshair, in its own units. */
	private static final int HOTBAR = 70, CROSSHAIR = 8;
	/** In seconds. The sound of the ace has its big hit at BURST, and a tone every ARPEGGIO before that. */
	private static final float STAYS = 1.5F, ACE_STAYS = 2.7F, GOES = 0.3F, LANDS = 0.1F, ARPEGGIO = 0.062F, BURST = 0.4F;

	/** Only the test changes this, because a slow computer would miss most of it. */
	public static LongSupplier clock = System::nanoTime;

	private static int kills;
	private static long started;
	private static boolean shown;

	private KillBanner() {}

	public static void show(int count) {
		kills = count;
		started = clock.getAsLong();
		shown = true;
	}

	/** Whether there is nothing to draw. Asked in every frame. */
	public static boolean gone() {
		return !shown;
	}

	public static void draw(Draw whole) {
		float age = (clock.getAsLong() - started) / 1e9F;
		boolean ace = KillEffects.step(kills) == SHARDS, moves = Modules.LOOK.animated.get();
		float stays = ace ? ACE_STAYS : STAYS, goes = Math.max(0, (age - stays) / GOES);
		if (goes >= 1 || !moves && goes > 0) {
			shown = false;
			return;
		}
		if (Game.hudHidden() && Game.screen() == null) return;
		if (!moves) age = stays - 0.01F;
		Window window = Minecraft.getInstance().getWindow();
		float scale = Game.uiScale();
		Draw draw = whole.scaled(scale);
		float middle = window.getGuiScaledWidth() / 2F / scale, top = (window.getGuiScaledHeight() / 2F + CROSSHAIR) / scale, bottom = (window.getGuiScaledHeight() - HOTBAR) / scale;
		float size = Math.min(SIZE * Modules.KILL_EFFECTS.size.get().floatValue() / 100, bottom - top - TEXT_ROOM);
		if (size >= 12) {
			float y = bottom - TEXT_ROOM - size / 2;
			// A dull step at the end would look like a mistake, so it also sinks a little.
			paint(draw, Theme.current(), middle, y + 4 * goes * goes, size, age, 1 - goes, ace, moves);
		}
		draw.pop();
	}

	/** Only flat colors: the owner finds that soft lights and colors that run into each other look generated. */
	private static void paint(Draw draw, Theme theme, float x, float y, float size, float age, float visible, boolean ace, boolean moves) {
		int step = KillEffects.step(kills), hot = theme.lavaHot, cool = theme.lavaCool, back = Theme.alpha(0x14101A, 225);
		float hit = ace ? BURST : LANDS, since = age - hit, flash = since < 0 ? 0 : (float) Math.exp(-since * (ace ? 4 : 8));
		if (since > 0 && moves) {
			Paint paint = Paint.on(draw).fade(visible);
			embers(paint, x, y, size, since, ace ? 46 : 7 + 4 * step, hot, cool);
			paint.done();
		}

		Paint paint = Paint.on(draw).fade(visible);
		float left = x - size / 2, up = y - size / 2;
		float apart = ace && since > 0 ? size * (0.05F + 0.10F * flash) : 0;
		float[] right = new float[SHARDS], down = new float[SHARDS];
		for (int i = 0; i < SHARDS; i++) {
			double angle = Math.PI * 2 * i / SHARDS - Math.PI / 2;
			float in = Math.clamp(age / LANDS, 0, 1), away = ace ? apart : i == step - 1 ? FLIES * (1 - in * in) : 0;
			right[i] = left + (float) Math.cos(angle) * away;
			down[i] = up + (float) Math.sin(angle) * away;
			// The dark edge, so that it can be seen in front of anything.
			paint.icon("shard" + i + "_back", right[i], down[i], size, back, 0);
		}
		paint.icon("shard_core_back", left, up, size, back, 0);
		for (int i = 0; i < SHARDS; i++) {
			if (ace ? age < ARPEGGIO * i : i >= step) {
				paint.icon("shard" + i, right[i], down[i], size, 0xFF453D4B, 0xFF544B5B);
				continue;
			}
			float fresh = ace ? Math.max(flash * 0.8F, Math.clamp(1 - (age - ARPEGGIO * i) / 0.2F, 0, 1)) : i == step - 1 ? flash : flash * 0.35F;
			fresh *= fresh;
			paint.icon("shard" + i, right[i], down[i], size, Paint.mix(cool, 0xFFFFFFFF, fresh), Paint.mix(hot, 0xFFFFFFFF, fresh));
		}
		paint.icon("shard_core", left, up, size, hot, 0xFFFFFFFF);
		// The hit pushes it: larger for a moment, and everything that was painted is moved at once for that.
		float push = moves ? 1 + (since < 0 ? 0 : (ace ? 0.34F : 0.2F) * (float) Math.exp(-since * 13)) : 1;
		draw.push(x * (1 - push), y * (1 - push), push);
		paint.done();
		draw.pop();

		if (!ace || since < 0) return;
		String text = kills > SHARDS ? "ACE x" + kills / SHARDS : "ACE";
		float comes = moves ? Math.min(1, since / 0.12F) : 1, low = y + size / 2 + 12;
		paint = Paint.on(draw).fade(visible * comes);
		float wide = paint.width(text, LETTERS, true) + 14;
		paint.round(x - wide / 2, low - 9, wide, 18, 4, back);
		paint.centered(text, x, low, LETTERS, true, hot);
		paint.done();
	}

	/** Small squares that fly away and then rise, the same ones each time. */
	private static void embers(Paint paint, float x, float y, float size, float since, int count, int hot, int cool) {
		for (int i = 0; i < count; i++) {
			float a = part(i, 0.618034F), b = part(i, 0.754878F), c = part(i, 0.569840F);
			float life = 0.45F + 0.75F * b, t = since / life;
			if (t >= 1) continue;
			double angle = a * Math.PI * 2;
			float far = size * (0.2F + (0.45F + 0.5F * c) * (1 - (float) Math.exp(-5 * t))), side = (1 + 1.6F * c) * (1 - 0.5F * t);
			float px = x + (float) Math.cos(angle) * far * 1.25F, py = y + (float) Math.sin(angle) * far - 16 * t * t;
			paint.rect(px - side / 2, py - side / 2, side, side, Theme.alpha(Paint.mix(hot, cool, t), Math.round(255 * (1 - t * t))));
		}
	}

	private static float part(int i, float step) {
		float all = (i + 1) * step;
		return all - (float) Math.floor(all);
	}
}
