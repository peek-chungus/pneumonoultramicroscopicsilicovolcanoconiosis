package dev.pneumono.client.hud;

import dev.pneumono.client.platform.Draw;
import dev.pneumono.core.HudPosition.Anchor;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.function.Function;

/** Lines of text, rebuilt ten times a second instead of every frame. */
public class TextHud extends HudItem {
	private static final long REFRESH = 100_000_000L;
	private final Function<Minecraft, List<String>> source;
	private final List<String> sample;
	private final String widest;
	private List<String> lines = List.of();
	private int width;
	private int usualWidth;
	private long next;

	TextHud(String id, String name, String description, boolean on, Anchor h, Anchor v, int dx, int dy, List<String> sample, Function<Minecraft, List<String>> source) {
		this(id, name, description, on, h, v, dx, dy, sample, "", source);
	}

	/** Boxes with a line that gets wider than their sample name the widest one, see {@link #fullWidth}. */
	TextHud(String id, String name, String description, boolean on, Anchor h, Anchor v, int dx, int dy, List<String> sample, String widest, Function<Minecraft, List<String>> source) {
		super(id, name, description, on, h, v, dx, dy);
		this.sample = sample;
		this.widest = widest;
		this.source = source;
	}

	/** One that only shows what the player wrote, so it is just the letters. */
	TextHud(String id, String name, String description, boolean on, Anchor h, Anchor v, int dx, int dy) {
		super(id, name, description, on, h, v, dx, dy, false);
		sample = List.of();
		widest = "";
		source = null;
	}

	@Override
	public void prepare(boolean editing) {
		long now = System.nanoTime();
		if (!editing && next != 0 && now - next < 0) return;
		// The game must not go on with a sample from the editor.
		next = editing ? 0 : now + REFRESH;
		lines = content(Minecraft.getInstance());
		if (editing && lines.isEmpty()) lines = sample();
		width = width(lines);
		usualWidth = Math.max(width(sample()), width(widest));
	}

	List<String> content(Minecraft mc) {
		return source.apply(mc);
	}

	/** What the editor shows when there is nothing else, which is also as much as the box usually takes up. */
	List<String> sample() {
		return sample;
	}

	/** For tests: what it shows right now. */
	public List<String> lines() {
		return lines;
	}

	private static int width(List<String> lines) {
		int width = 0;
		for (String line : lines) width = Math.max(width, width(line));
		return width;
	}

	static int width(String line) {
		return Draw.width(Minecraft.getInstance().font, line) + 6;
	}

	@Override
	public int width() {
		return width;
	}

	@Override
	public int height() {
		return height(lines.size());
	}

	@Override
	public int fullWidth() {
		return Math.max(width, usualWidth);
	}

	@Override
	public int fullHeight() {
		return height(Math.max(lines.size(), sample().size()));
	}

	static int height(int lines) {
		return lines * 10 + 4;
	}

	@Override
	public void draw(Draw draw) {
		for (int i = 0; i < lines.size(); i++) draw.text(lines.get(i), 3, 3 + i * 10, color());
	}

	int color() {
		return TEXT;
	}
}
