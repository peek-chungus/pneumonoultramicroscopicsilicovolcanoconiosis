package dev.pneumono.core;

import dev.pneumono.core.HudPosition.Anchor;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Everything the player has set in the client: which features are on, their settings, and where the HUD boxes are. It can be
 * shared as a code. The list of features makes it, so a new feature is in it without any work here.
 * <p>
 * A code comes from a stranger. It can only give features and settings that the client knows a value within their limits, and
 * it is checked completely before anything changes. Keys, texts the player typed, files and links are never in one. It names
 * everything it holds, so an older or newer client skips what it does not know, and keeps what the code says nothing about.
 */
public record Setup(Map<String, Map<String, String>> features) {
	/** One thing that a setup would change. The setting is null for the place of a HUD box. */
	public record Change(Module feature, Setting<?> setting, String from, String to) {
		/** Whether this switches the whole feature on or off. */
		public boolean isSwitch() {
			return setting == feature.enabled;
		}
	}

	private static final String START = "magma-", PREFIX = START + "1-";
	private static final String PLACE = "position", AUTOMATIC = "auto";
	private static final int MAX_LENGTH = 8000, MAX_TEXT = 64_000, MAX_OFFSET = 10_000;
	private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,40}"), VALUE = Pattern.compile("[A-Za-z0-9_.-]{1,40}");
	private static final Pattern PLACED = Pattern.compile("([SCE])([SCE])\\.(-?[0-9]{1,5})\\.(-?[0-9]{1,5})");
	/** What people send around a code, and the breaks that a chat puts into a long line. */
	private static final Pattern AROUND = Pattern.compile("[\\s`\"'<>]+");

	public Setup {
		Map<String, Map<String, String>> copy = new LinkedHashMap<>();
		features.forEach((id, values) -> copy.put(id, Collections.unmodifiableMap(new LinkedHashMap<>(values))));
		features = Collections.unmodifiableMap(copy);
	}

	public static Setup of(List<? extends Module> modules) {
		Map<String, Map<String, String>> features = new LinkedHashMap<>();
		for (Module m : modules) {
			if (!m.shared()) continue;
			Map<String, String> values = new LinkedHashMap<>();
			values.put(m.enabled.id, m.enabled.share());
			if (m instanceof HudModule hud) values.put(PLACE, place(hud.position));
			for (Setting<?> s : m.settings()) if (m.shared(s) && s.share() != null) values.put(s.id, s.share());
			features.put(m.id, values);
		}
		return new Setup(features);
	}

	/** A setup written out: one line for each feature, with its id and then its values, such as "zoom enabled=1 factor=6". */
	public static Setup of(String text) {
		return fromText(text);
	}

	/** Only the boxes on the screen, from a code of before there were setups. */
	private static Setup of(HudPreset hud) {
		Map<String, Map<String, String>> features = new LinkedHashMap<>();
		for (HudPreset.Box box : hud.boxes()) {
			Map<String, String> values = new LinkedHashMap<>();
			values.put("enabled", box.on() ? "1" : "0");
			values.put(PLACE, place(box.h(), box.v(), box.dx(), box.dy()));
			values.put("scale", BigDecimal.valueOf(box.scale(), 2).stripTrailingZeros().toPlainString());
			values.put("background", box.background() ? "1" : "0");
			features.put(box.id(), values);
		}
		return new Setup(features);
	}

	/** Whether it is about nothing but the boxes on the screen. */
	public boolean hudOnly() {
		return features.values().stream().allMatch(values -> values.containsKey(PLACE));
	}

	/** Where the boxes would be, for showing them without changing anything. */
	public HudPreset hud(List<? extends HudModule> modules) {
		List<HudPreset.Box> boxes = new ArrayList<>();
		for (HudModule m : modules) {
			Map<String, String> values = features.getOrDefault(m.id, Map.of());
			HudPosition p = m.position;
			if (values.get(PLACE) instanceof String place && placed(place)) {
				p = m.position.defaults();
				move(p, place);
			}
			boxes.add(new HudPreset.Box(m.id, or(m.enabled, values), p.h(), p.v(), p.dx(), p.dy(), (int) Math.round(or(m.scale, values) * 100), or(m.background, values)));
		}
		return new HudPreset(boxes);
	}

	private static <T> T or(Setting<T> s, Map<String, String> values) {
		T next = next(s, values);
		return next == null ? s.get() : next;
	}

	/** What would be different with this setup, in the order of the features. Empty if it is in use. */
	public List<Change> changes(List<? extends Module> modules) {
		List<Change> out = new ArrayList<>();
		for (Module m : modules) {
			Map<String, String> values = m.shared() ? features.get(m.id) : null;
			if (values == null) continue;
			change(out, m, m.enabled, values);
			for (Setting<?> s : m.settings()) if (m.shared(s)) change(out, m, s, values);
			if (m instanceof HudModule hud && values.get(PLACE) instanceof String place && placed(place)) {
				HudPosition next = hud.position.defaults();
				move(next, place);
				if (!place(next).equals(place(hud.position))) out.add(new Change(m, null, place(hud.position), place(next)));
			}
		}
		return out;
	}

	private static <T> void change(List<Change> out, Module m, Setting<T> s, Map<String, String> values) {
		T next = next(s, values);
		if (next != null && !next.equals(s.get())) out.add(new Change(m, s, s.display(), s.display(next)));
	}

	private static <T> T next(Setting<T> s, Map<String, String> values) {
		String text = values.get(s.id);
		return text == null ? null : s.shared(text);
	}

	/** How many features it names that this client does not have, or not with the mods that are loaded. */
	public int unknown(List<? extends Module> modules) {
		return (int) features.keySet().stream().filter(id -> modules.stream().noneMatch(m -> m.id.equals(id) && m.shared())).count();
	}

	/** Takes over everything that {@link #changes} says, and nothing else. */
	public void apply(List<? extends Module> modules) {
		for (Module m : modules) {
			Map<String, String> values = m.shared() ? features.get(m.id) : null;
			if (values == null) continue;
			set(m.enabled, values);
			for (Setting<?> s : m.settings()) if (m.shared(s)) set(s, values);
			if (m instanceof HudModule hud && values.get(PLACE) instanceof String place && placed(place)) move(hud.position, place);
		}
	}

	private static <T> void set(Setting<T> s, Map<String, String> values) {
		T next = next(s, values);
		if (next != null) s.set(next);
	}

	private static String place(HudPosition p) {
		return p.isDefault(p.h(), p.v(), p.dx(), p.dy()) ? AUTOMATIC : place(p.h(), p.v(), p.dx(), p.dy());
	}

	private static String place(Anchor h, Anchor v, int dx, int dy) {
		return "" + h.name().charAt(0) + v.name().charAt(0) + "." + Math.clamp(dx, -MAX_OFFSET, MAX_OFFSET) + "." + Math.clamp(dy, -MAX_OFFSET, MAX_OFFSET);
	}

	private static boolean placed(String place) {
		if (place.equals(AUTOMATIC)) return true;
		var m = PLACED.matcher(place);
		return m.matches() && Math.abs(Integer.parseInt(m.group(3))) <= MAX_OFFSET && Math.abs(Integer.parseInt(m.group(4))) <= MAX_OFFSET;
	}

	private static void move(HudPosition position, String place) {
		var m = PLACED.matcher(place);
		position.reset();
		if (!m.matches()) return;
		Anchor h = anchor(m.group(1)), v = anchor(m.group(2));
		int dx = Integer.parseInt(m.group(3)), dy = Integer.parseInt(m.group(4));
		if (!position.isDefault(h, v, dx, dy)) position.load(h, v, dx, dy, true);
	}

	private static Anchor anchor(String letter) {
		for (Anchor a : Anchor.values()) if (a.name().startsWith(letter)) return a;
		throw new IllegalArgumentException(letter);
	}

	/** One line for each feature: its id, then its values. */
	String text() {
		StringBuilder out = new StringBuilder();
		features.forEach((id, values) -> {
			out.append(id);
			values.forEach((key, value) -> out.append(' ').append(key).append('=').append(value));
			out.append('\n');
		});
		return out.toString();
	}

	private static Setup fromText(String text) {
		Map<String, Map<String, String>> features = new LinkedHashMap<>();
		for (String line : text.split("\n")) {
			String[] parts = line.split(" ", -1);
			Map<String, String> values = new LinkedHashMap<>();
			for (int i = 1; i < parts.length; i++) {
				int is = parts[i].indexOf('=');
				if (is < 0 || !ID.matcher(parts[i].substring(0, is)).matches() || !VALUE.matcher(parts[i].substring(is + 1)).matches()
						|| values.put(parts[i].substring(0, is), parts[i].substring(is + 1)) != null) throw damaged();
			}
			if (!ID.matcher(parts[0]).matches() || features.put(parts[0], values) != null) throw damaged();
		}
		return new Setup(features);
	}

	/** The setup as letters and digits to send to someone, usually 50 to 300 of them. */
	public String code() {
		byte[] text = text().getBytes(StandardCharsets.UTF_8);
		Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try {
			deflater.setDictionary(UsualSetup.TEXT);
			deflater.setInput(text);
			deflater.finish();
			byte[] part = new byte[1024];
			while (!deflater.finished()) out.write(part, 0, deflater.deflate(part));
		} finally {
			deflater.end();
		}
		byte[] packed = out.toByteArray();
		return PREFIX + Base64.getEncoder().withoutPadding().encodeToString(ByteBuffer.allocate(4 + packed.length).putInt(check(packed, 0)).put(packed).array());
	}

	/** Reads a code, also one for the HUD from before. Throws an IllegalArgumentException with a message for the player when it is not a good one. */
	public static Setup parse(String text) {
		String code = AROUND.matcher(text.length() > 4 * MAX_LENGTH ? "" : text).replaceAll("");
		if (code.startsWith(HudPreset.START)) return of(HudPreset.parse(code));
		if (!code.startsWith(START)) throw new IllegalArgumentException("There is no code to paste. Copy one first");
		if (!code.startsWith(PREFIX)) throw new IllegalArgumentException("That code needs a newer client");
		if (code.length() > MAX_LENGTH) throw damaged();
		byte[] all;
		try {
			all = Base64.getDecoder().decode(code.substring(PREFIX.length()));
		} catch (IllegalArgumentException e) {
			throw damaged();
		}
		if (all.length < 5 || ByteBuffer.wrap(all).getInt() != check(all, 4)) throw damaged();
		// A few letters can unpack to gigabytes, so it stops at a size that no real setup has.
		byte[] out = new byte[MAX_TEXT];
		int size = 0;
		Inflater inflater = new Inflater(true);
		try {
			inflater.setDictionary(UsualSetup.TEXT);
			inflater.setInput(all, 4, all.length - 4);
			while (!inflater.finished()) {
				int more = inflater.inflate(out, size, out.length - size);
				if (more == 0 && !inflater.finished()) throw damaged();
				size += more;
			}
		} catch (DataFormatException e) {
			throw damaged();
		} finally {
			inflater.end();
		}
		return fromText(new String(out, 0, size, StandardCharsets.UTF_8));
	}

	private static IllegalArgumentException damaged() {
		return new IllegalArgumentException("That code is damaged or cut off");
	}

	private static int check(byte[] bytes, int from) {
		CRC32 crc = new CRC32();
		crc.update(bytes, from, bytes.length - from);
		return (int) crc.getValue();
	}
}
