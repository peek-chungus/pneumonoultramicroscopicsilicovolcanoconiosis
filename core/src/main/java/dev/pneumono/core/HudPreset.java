package dev.pneumono.core;

import dev.pneumono.core.HudPosition.Anchor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * A HUD layout. Players shared these as text before there was {@link Setup}, and those codes still work. A code comes from a
 * stranger, so it can only say which boxes show, where, how big, and whether they have a background.
 */
public record HudPreset(List<Box> boxes) {
	public record Box(String id, boolean on, Anchor h, Anchor v, int dx, int dy, int scale, boolean background) {
		/** Where this preset would put the box, for showing it without applying it. */
		public HudPosition position(HudModule of) {
			return of.position.at(h, v, dx, dy);
		}
	}

	static final String START = "pneumo-hud-";
	private static final String PREFIX = START + "1";
	private static final int MAX_LENGTH = 4000;
	private static final int MAX_BOXES = 64;
	private static final int MAX_OFFSET = 10_000;
	private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");
	private static final Pattern NUMBER = Pattern.compile("-?[0-9]{1,5}");
	private static final Pattern CHECK = Pattern.compile("[0-9a-z]{1,7}");

	public HudPreset {
		boxes = List.copyOf(boxes);
	}

	public static HudPreset of(List<? extends HudModule> modules) {
		List<Box> boxes = new ArrayList<>();
		for (HudModule m : modules) {
			HudPosition p = m.position;
			boxes.add(new Box(m.id, m.enabled.get(), p.h(), p.v(), limit(p.dx()), limit(p.dy()), percent(m.scale.get()), m.background.get()));
		}
		return new HudPreset(boxes);
	}

	/** The layout every box starts with, showing only the boxes named here, or the usual ones when none are. */
	public static HudPreset defaults(List<? extends HudModule> modules, String... shown) {
		Set<String> ids = Set.of(shown);
		List<Box> boxes = new ArrayList<>();
		for (HudModule m : modules) {
			HudPosition p = m.position.defaults();
			boolean on = ids.isEmpty() ? m.enabled.defaultValue : ids.contains(m.id);
			boxes.add(new Box(m.id, on, p.h(), p.v(), p.dx(), p.dy(), percent(m.scale.defaultValue), m.background.defaultValue));
		}
		return new HudPreset(boxes);
	}

	/** The same preset with one box shown somewhere else. */
	public HudPreset with(String id, Anchor h, Anchor v, int dx, int dy, int scale, boolean background) {
		List<Box> out = new ArrayList<>();
		for (Box b : boxes) out.add(b.id.equals(id) ? new Box(id, true, h, v, dx, dy, scale, background) : b);
		return new HudPreset(out);
	}

	private static int limit(int offset) {
		return Math.clamp(offset, -MAX_OFFSET, MAX_OFFSET);
	}

	private static int percent(double scale) {
		return (int) Math.round(scale * 100);
	}

	/** Changes the layout of the boxes this preset names and leaves every other box and setting alone. */
	public void apply(List<? extends HudModule> modules) {
		for (HudModule m : modules) {
			Box box = box(m.id);
			if (box == null) continue;
			m.enabled.set(box.on);
			m.position.load(box.h, box.v, box.dx, box.dy, false);
			m.scale.set(box.scale / 100.0);
			m.background.set(box.background);
		}
	}

	/** The box with this id, or null. */
	public Box box(String id) {
		for (Box box : boxes) if (box.id.equals(id)) return box;
		return null;
	}

	/** Text to share: one part per box, then a checksum that catches a code that was cut off or mistyped. */
	public String code() {
		StringBuilder out = new StringBuilder(PREFIX);
		for (Box b : boxes) {
			out.append('/').append(b.id).append('.').append(b.on ? 1 : 0).append('.').append(letter(b.h)).append(letter(b.v))
					.append('.').append(b.dx).append('.').append(b.dy).append('.').append(b.scale).append('.').append(b.background ? 1 : 0);
		}
		return out + "/" + check(out.toString());
	}

	/** Reads a shared code. Throws an IllegalArgumentException with a message for the player when it is not a valid one. */
	public static HudPreset parse(String text) {
		String code = text.strip();
		if (!code.startsWith(START)) throw new IllegalArgumentException("That is not a HUD code");
		if (!code.startsWith(PREFIX + "/")) throw new IllegalArgumentException("That code needs a newer client");
		int end = code.lastIndexOf('/');
		if (code.length() > MAX_LENGTH || end <= PREFIX.length() || !CHECK.matcher(code.substring(end + 1)).matches()
				|| !check(code.substring(0, end)).equals(code.substring(end + 1))) {
			throw new IllegalArgumentException("That code is damaged or cut off");
		}
		List<Box> boxes = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (String part : code.substring(PREFIX.length() + 1, end).split("/", -1)) {
			String[] f = part.split("\\.", -1);
			if (f.length != 7 || !ID.matcher(f[0]).matches() || !seen.add(f[0]) || boxes.size() == MAX_BOXES || f[2].length() != 2) throw broken();
			boxes.add(new Box(f[0], flag(f[1]), anchor(f[2].charAt(0)), anchor(f[2].charAt(1)), number(f[3], -MAX_OFFSET, MAX_OFFSET),
					number(f[4], -MAX_OFFSET, MAX_OFFSET), number(f[5], 50, 300), flag(f[6])));
		}
		return new HudPreset(boxes);
	}

	private static IllegalArgumentException broken() {
		return new IllegalArgumentException("That code has values the client does not allow");
	}

	private static boolean flag(String s) {
		if (s.equals("1")) return true;
		if (s.equals("0")) return false;
		throw broken();
	}

	private static int number(String s, int min, int max) {
		if (!NUMBER.matcher(s).matches()) throw broken();
		int n = Integer.parseInt(s);
		if (n < min || n > max) throw broken();
		return n;
	}

	private static char letter(Anchor a) {
		return a.name().charAt(0);
	}

	private static Anchor anchor(char c) {
		for (Anchor a : Anchor.values()) if (letter(a) == c) return a;
		throw broken();
	}

	private static String check(String body) {
		CRC32 crc = new CRC32();
		crc.update(body.getBytes(StandardCharsets.UTF_8));
		return Long.toString(crc.getValue(), 36);
	}
}
