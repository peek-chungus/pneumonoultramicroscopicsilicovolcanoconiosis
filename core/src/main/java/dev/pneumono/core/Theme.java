package dev.pneumono.core;

import java.util.Locale;
import java.util.function.Supplier;

/** Colors for the title screen and every client menu, each named after a volcanic rock or mineral. All are opaque ARGB. Only those of {@link #CUSTOM} and {@link #dim} ever change. */
public enum Theme {
	//       accent      onAccent    text        dim         panel       hover       sky top     sky middle  horizon     moon        ridge       rock lit    rock shade  lava hot    lava cool   dust lit    dust shade  ground
	OBSIDIAN(0xFFFF9457, 0xFF1D0D14, 0xFFFFF1E6, 0xFFB9A3B4, 0xFF1C1424, 0xFF33233F, 0xFF120D1F, 0xFF2C1A3E, 0xFF9C3F4C, 0xFFFFD9A8, 0xFF3A1F41, 0xFF2E1F38, 0xFF1D1327, 0xFFFFC46B, 0xFFE8472F, 0xFF7E4A5E, 0xFF55324E, 0xFF120B19),
	BASALT(0xFF5CCBFA, 0xFF06141D, 0xFFEAF7FF, 0xFF8FA9B8, 0xFF10202B, 0xFF1D3645, 0xFF06111B, 0xFF0F2B3D, 0xFF2F7387, 0xFFD6F1F5, 0xFF17394A, 0xFF1D3441, 0xFF10212C, 0xFFC9F6FF, 0xFF2E8BE6, 0xFF517A89, 0xFF31525F, 0xFF07131B),
	SULFUR(0xFFF0D83C, 0xFF1B1A05, 0xFFFBF8DC, 0xFFAFB07E, 0xFF1E2010, 0xFF35391C, 0xFF12160A, 0xFF2A3315, 0xFF98922F, 0xFFFFF7B8, 0xFF38401B, 0xFF333720, 0xFF1F2313, 0xFFFFF27A, 0xFFE0A21B, 0xFF8D8C45, 0xFF5C602E, 0xFF0E1108),
	RHYOLITE(0xFFFFA3BD, 0xFF2A0E1D, 0xFFFFF0F4, 0xFFCBA6BD, 0xFF2B1830, 0xFF46284B, 0xFF24173A, 0xFF513061, 0xFFE08C99, 0xFFFFE9D6, 0xFF6B3E68, 0xFF4F2F54, 0xFF35203D, 0xFFFFE0B0, 0xFFF0567F, 0xFFB9748F, 0xFF87516F, 0xFF1C1022),
	PUMICE(0xFFB23A1E, 0xFFFFF6EF, 0xFF24282B, 0xFF575F64, 0xFFF1EEE8, 0xFFDFDAD0, 0xFFC9D6DB, 0xFFDDE3E1, 0xFFF3E4CF, 0xFFFFFDF5, 0xFFB4BFC1, 0xFF8E9797, 0xFF747D7F, 0xFFFFB45A, 0xFFD6492A, 0xFFF7F3EA, 0xFFC9C6BE, 0xFF3C4447),
	/** The player's own color, see {@link #custom}. */
	CUSTOM(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

	private static volatile Supplier<Theme> source = () -> OBSIDIAN;

	static {
		custom(Own.DEFAULT);
	}

	/**
	 * What the player picks for a theme of their own.
	 *
	 * @param hue of the main color, in degrees
	 * @param strength how colorful that is, from 0 to 1
	 * @param brightness of it, from 0 to 1
	 * @param tint how much of it is in the panels, from 0 for black ones to 1
	 */
	public record Own(double hue, double strength, double brightness, double tint) {
		public static final Own DEFAULT = new Own(125, 0.75, 0.8, 0);

		public int panel() {
			return hsv(hue, 0.6 * tint, 0.055 + 0.115 * tint);
		}

		/** As the player picked it, or brighter if it could not be read on the panels. */
		public int accent() {
			int color = hsv(hue, strength, brightness), hover = panel();
			for (int i = 1; i <= 50 && contrast(color, hover) < 5; i++) color = mix(hsv(hue, strength, brightness), 0xFFFFFFFF, i / 50.0);
			return color;
		}

		/** The theme whose picture goes best with it. */
		public Theme land() {
			return strength < 0.12 ? BASALT : hue < 45 ? OBSIDIAN : hue < 160 ? SULFUR : hue < 265 ? BASALT : hue < 345 ? RHYOLITE : OBSIDIAN;
		}
	}

	private static Own own;

	public int accent;
	/** Text on top of the accent color. */
	public int onAccent;
	public int text;
	/** Quieter than the text. The more shows through the panels, the closer it gets to the text, so that it can be read. */
	public int dim;
	private int quiet;
	public int panel;
	public int hover;
	public int skyTop;
	public int skyMiddle;
	public int horizon;
	public int moon;
	public int ridge;
	public int rockLit;
	public int rockShade;
	public int lavaHot;
	public int lavaCool;
	public int dustLit;
	public int dustShade;
	public int ground;

	Theme(int accent, int onAccent, int text, int dim, int panel, int hover, int skyTop, int skyMiddle, int horizon, int moon, int ridge,
			int rockLit, int rockShade, int lavaHot, int lavaCool, int dustLit, int dustShade, int ground) {
		this.accent = accent;
		this.onAccent = onAccent;
		this.text = text;
		this.dim = quiet = dim;
		this.panel = panel;
		this.hover = hover;
		this.skyTop = skyTop;
		this.skyMiddle = skyMiddle;
		this.horizon = horizon;
		this.moon = moon;
		this.ridge = ridge;
		this.rockLit = rockLit;
		this.rockShade = rockShade;
		this.lavaHot = lavaHot;
		this.lavaCool = lavaCool;
		this.dustLit = dustLit;
		this.dustShade = dustShade;
		this.ground = ground;
	}

	/** Gives {@link #CUSTOM} its colors. Only the thread that draws may do that. */
	public static void custom(Own next) {
		if (next.equals(own)) return;
		own = next;
		Theme t = CUSTOM;
		double h = next.hue, soft = next.tint * 0.5;
		t.panel = next.panel();
		t.hover = mix(t.panel, hsv(h, soft, 1), 0.11);
		t.accent = next.accent();
		t.onAccent = contrast(t.accent, 0xFF101010) >= 4.5 ? 0xFF101010 : 0xFFFFFFFF;
		t.text = hsv(h, 0.03, 0.97);
		t.dim = t.quiet = hsv(h, 0.08 + 0.1 * next.tint, 0.7);
		t.skyTop = hsv(h, 0.55, 0.09);
		t.skyMiddle = hsv(h, 0.5, 0.16);
		t.horizon = hsv(h, 0.45, 0.34);
		t.moon = hsv(h, 0.1, 1);
		t.ridge = hsv(h, 0.45, 0.24);
		t.rockLit = hsv(h, 0.35, 0.2);
		t.rockShade = hsv(h, 0.4, 0.12);
		t.lavaHot = mix(t.accent, 0xFFFFFFFF, 0.45);
		t.lavaCool = mix(t.accent, 0xFF000000, 0.2);
		t.dustLit = hsv(h, 0.35, 0.45);
		t.dustShade = hsv(h, 0.4, 0.3);
		t.ground = hsv(h, 0.5, 0.07);
	}

	/** @param darkness how little shows through the panels, from 0 to 1 */
	public void overGlass(double darkness) {
		dim = mix(quiet, text, Math.max(0, Math.min(0.6, (0.75 - darkness) * 1.6)));
	}

	/** The theme that has the picture for this one. */
	public Theme land() {
		return this == CUSTOM ? own.land() : this;
	}

	/** How it is called in the menu. */
	public String label() {
		return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
	}

	private static int hsv(double hue, double strength, double brightness) {
		double[] parts = {5, 3, 1};
		int color = 0xFF;
		for (double part : parts) {
			double k = (part + hue / 60) % 6;
			color = color << 8 | (int) Math.round(255 * brightness * (1 - strength * Math.max(0, Math.min(1, Math.min(k, 4 - k)))));
		}
		return color;
	}

	/** How well two colors can be told apart, from 1 to 21. Small text needs 4.5. */
	public static double contrast(int a, int b) {
		double x = luminance(a) + 0.05, y = luminance(b) + 0.05;
		return Math.max(x, y) / Math.min(x, y);
	}

	private static double luminance(int c) {
		return 0.2126 * linear(c >> 16 & 255) + 0.7152 * linear(c >> 8 & 255) + 0.0722 * linear(c & 255);
	}

	private static double linear(int v) {
		double s = v / 255.0;
		return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
	}

	/** Whether its text is dark on a light panel. */
	public boolean light() {
		return this == PUMICE;
	}

	/** The theme every client screen draws with. */
	public static Theme current() {
		return source.get();
	}

	/** Makes {@link #current} follow a setting. */
	public static void follow(Supplier<Theme> setting) {
		source = setting;
	}

	/** The same color with another opacity, from 0 to 255. */
	public static int alpha(int color, int alpha) {
		return alpha << 24 | color & 0xFFFFFF;
	}

	/** Blends two opaque colors. */
	public static int mix(int a, int b, double t) {
		int r = channel(a, b, t, 16);
		int g = channel(a, b, t, 8);
		return 0xFF000000 | r << 16 | g << 8 | channel(a, b, t, 0);
	}

	private static int channel(int a, int b, double t, int shift) {
		int from = a >> shift & 255;
		return (int) Math.round(from + ((b >> shift & 255) - from) * t);
	}

	/** Sky color from the top (0) to the horizon (1). */
	public int sky(double t) {
		return t < 0.55 ? mix(skyTop, skyMiddle, t / 0.55) : mix(skyMiddle, horizon, (t - 0.55) / 0.45);
	}
}
