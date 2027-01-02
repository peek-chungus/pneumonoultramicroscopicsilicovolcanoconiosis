package dev.pneumono.core;

import java.util.function.Supplier;

/** Colors for the title screen and every client menu, each named after a volcanic rock or mineral. All are opaque ARGB. */
public enum Theme {
	//       accent      onAccent    text        dim         panel       hover       sky top     sky middle  horizon     moon        ridge       rock lit    rock shade  lava hot    lava cool   dust lit    dust shade  ground
	OBSIDIAN(0xFFFF9457, 0xFF1D0D14, 0xFFFFF1E6, 0xFFB9A3B4, 0xFF1C1424, 0xFF33233F, 0xFF120D1F, 0xFF2C1A3E, 0xFF9C3F4C, 0xFFFFD9A8, 0xFF3A1F41, 0xFF2E1F38, 0xFF1D1327, 0xFFFFC46B, 0xFFE8472F, 0xFF7E4A5E, 0xFF55324E, 0xFF120B19),
	BASALT(0xFF5CCBFA, 0xFF06141D, 0xFFEAF7FF, 0xFF8FA9B8, 0xFF10202B, 0xFF1D3645, 0xFF06111B, 0xFF0F2B3D, 0xFF2F7387, 0xFFD6F1F5, 0xFF17394A, 0xFF1D3441, 0xFF10212C, 0xFFC9F6FF, 0xFF2E8BE6, 0xFF517A89, 0xFF31525F, 0xFF07131B),
	SULFUR(0xFFF0D83C, 0xFF1B1A05, 0xFFFBF8DC, 0xFFAFB07E, 0xFF1E2010, 0xFF35391C, 0xFF12160A, 0xFF2A3315, 0xFF98922F, 0xFFFFF7B8, 0xFF38401B, 0xFF333720, 0xFF1F2313, 0xFFFFF27A, 0xFFE0A21B, 0xFF8D8C45, 0xFF5C602E, 0xFF0E1108),
	RHYOLITE(0xFFFFA3BD, 0xFF2A0E1D, 0xFFFFF0F4, 0xFFCBA6BD, 0xFF2B1830, 0xFF46284B, 0xFF24173A, 0xFF513061, 0xFFE08C99, 0xFFFFE9D6, 0xFF6B3E68, 0xFF4F2F54, 0xFF35203D, 0xFFFFE0B0, 0xFFF0567F, 0xFFB9748F, 0xFF87516F, 0xFF1C1022),
	PUMICE(0xFFB23A1E, 0xFFFFF6EF, 0xFF24282B, 0xFF575F64, 0xFFF1EEE8, 0xFFDFDAD0, 0xFFC9D6DB, 0xFFDDE3E1, 0xFFF3E4CF, 0xFFFFFDF5, 0xFFB4BFC1, 0xFF8E9797, 0xFF747D7F, 0xFFFFB45A, 0xFFD6492A, 0xFFF7F3EA, 0xFFC9C6BE, 0xFF3C4447);

	private static volatile Supplier<Theme> source = () -> OBSIDIAN;

	public final int accent;
	/** Text on top of the accent color. */
	public final int onAccent;
	public final int text;
	public final int dim;
	public final int panel;
	public final int hover;
	public final int skyTop;
	public final int skyMiddle;
	public final int horizon;
	public final int moon;
	public final int ridge;
	public final int rockLit;
	public final int rockShade;
	public final int lavaHot;
	public final int lavaCool;
	public final int dustLit;
	public final int dustShade;
	public final int ground;

	Theme(int accent, int onAccent, int text, int dim, int panel, int hover, int skyTop, int skyMiddle, int horizon, int moon, int ridge,
			int rockLit, int rockShade, int lavaHot, int lavaCool, int dustLit, int dustShade, int ground) {
		this.accent = accent;
		this.onAccent = onAccent;
		this.text = text;
		this.dim = dim;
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
