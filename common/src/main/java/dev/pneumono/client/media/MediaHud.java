package dev.pneumono.client.media;

import dev.pneumono.client.gui.Paint;
import dev.pneumono.client.hud.HudItem;
import dev.pneumono.client.hud.HudRenderer;
import dev.pneumono.client.media.MediaSource.Press;
import dev.pneumono.client.platform.Draw;
import dev.pneumono.client.platform.Game;
import dev.pneumono.core.HudLayout;
import dev.pneumono.core.HudPosition.Anchor;
import dev.pneumono.core.Setting;
import dev.pneumono.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

/** What plays on this PC, with buttons for it. They can be clicked while the chat is open, because there is no mouse while playing. */
public final class MediaHud extends HudItem {
	private static final int WIDTH = 136, HEIGHT = 41, SIDE = 7;
	/** From the left edge to the first button, and from one to the next. */
	private static final int BUTTONS = 5, STEP = 15, ICON = 9, BUTTONS_TOP = 27;
	private static final int BAR = BUTTONS + 3 * STEP + 3;
	private static final float TITLE = 7.6F, ARTIST = 6.8F;
	private static final int DIM = 0xFFB8B8B8, OFF = 0xFF808080, EMPTY_BAR = 0x50FFFFFF;
	private static final Song SAMPLE = new Song("Name of the song", "Who made it", false, 40, 100, 0);
	private static final Song NOTHING = new Song("Nothing playing", "Start a song or a video", false, 0, 0, 0);
	private static final Song NOT_HERE = new Song("Media player", "Only works on Windows", false, 0, 0, 0);

	public final Setting.Bool hide = add(new Setting.Bool("hide", "Hide while nothing plays", false));
	private Song shown = NOTHING;

	public MediaHud() {
		super("media_player", "Media player", "Shows what Spotify, your browser or another player plays. Click its buttons while the chat is open, or pick keys for them", false, Anchor.END, Anchor.START, -4, 113);
	}

	@Override
	public void prepare(boolean editing) {
		Song song = Media.song();
		shown = song != null ? song : editing ? SAMPLE : !Media.possible() ? NOT_HERE : hide.get() ? null : NOTHING;
	}

	/** For tests: what it shows right now, or null. */
	public Song shown() {
		return shown;
	}

	@Override
	public int width() {
		return shown == null ? 0 : WIDTH;
	}

	@Override
	public int height() {
		return shown == null ? 0 : HEIGHT;
	}

	@Override
	public void paint(Paint paint, float x, float y, float scale, boolean background) {
		super.paint(paint, x, y, scale, background);
		float room = (WIDTH - 2 * SIDE) * scale, left = x + SIDE * scale;
		paint.text(paint.fit(shown.title(), TITLE * scale, true, room), left, y + 9 * scale, TITLE * scale, true, TEXT);
		if (!shown.artist().isEmpty()) paint.text(paint.fit(shown.artist(), ARTIST * scale, false, room), left, y + 19 * scale, ARTIST * scale, false, DIM);
		boolean usable = shown != NOTHING && shown != NOT_HERE;
		Press over = usable ? under(x, y, scale) : null;
		int accent = Theme.current().accent;
		for (Press press : Press.values()) {
			String icon = switch (press) {
				case PREVIOUS -> "media_previous";
				case PLAY_OR_PAUSE -> shown.playing() ? "media_pause" : "media_play";
				case NEXT -> "media_next";
			};
			int color = !usable ? OFF : press == over ? accent : TEXT;
			paint.icon(icon, x + (BUTTONS + press.ordinal() * STEP + (STEP - ICON) / 2F) * scale, y + BUTTONS_TOP * scale, ICON * scale, color, color);
		}
		float from = x + BAR * scale, wide = (WIDTH - SIDE - BAR) * scale, high = 2.5F * scale, top = y + (BUTTONS_TOP + ICON / 2F) * scale - high / 2;
		if (shown.length() <= 0) return;
		paint.round(from, top, wide, high, high / 2, EMPTY_BAR);
		float done = wide * shown.done(System.currentTimeMillis());
		if (done >= high) paint.round(from, top, done, high, high / 2, accent);
	}

	@Override
	public void draw(Draw draw) {}

	/** The button under the mouse while the chat is open, or null. */
	private static Press under(float x, float y, float scale) {
		if (!(Game.screen() instanceof ChatScreen)) return null;
		Minecraft mc = Minecraft.getInstance();
		float unit = Game.uiScale();
		return at(mc.mouseHandler.getScaledXPos(mc.getWindow()) / unit, mc.mouseHandler.getScaledYPos(mc.getWindow()) / unit, x, y, scale);
	}

	private static Press at(double mouseX, double mouseY, float x, float y, float scale) {
		double right = (mouseX - x) / scale - BUTTONS, down = (mouseY - y) / scale;
		if (right < 0 || right >= 3 * STEP || down < BUTTONS_TOP - 4 || down >= HEIGHT) return null;
		return Press.values()[(int) (right / STEP)];
	}

	/** Returns whether a click in the chat was meant for this. */
	public boolean clicked(double mouseX, double mouseY) {
		if (!on() || !(Game.screen() instanceof ChatScreen) || Game.hudHidden() || Media.song() == null) return false;
		HudLayout.Box box = HudRenderer.OWN.box(this);
		if (!box.shown()) return false;
		Press press = at(mouseX / Game.uiScale(), mouseY / Game.uiScale(), box.x(), box.y(), (float) box.scale());
		if (press == null) return false;
		Media.press(press);
		return true;
	}
}
