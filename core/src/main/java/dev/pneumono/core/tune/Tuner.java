package dev.pneumono.core.tune;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Picks video settings for a PC. The numbers are starting points chosen by judgement around Minecraft's own Fast and
 * Fancy presets, not measured results.
 */
public final class Tuner {
	public enum Level {
		LOW("Low"), MEDIUM("Medium"), HIGH("High"), VERY_HIGH("Very high");

		public final String label;

		Level(String label) {
			this.label = label;
		}
	}

	/** The level, and in plain words what held it back. */
	public record Pick(Level level, List<String> reasons) {}

	/** More pixels than 1440p. */
	private static final int LARGE_SCREEN = 2560 * 1600;

	private Tuner() {}

	public static Pick pick(Hardware pc) {
		GpuPower power = GpuPower.of(pc.gpu(), pc.type());
		Level level = Level.values()[power.ordinal()];
		List<String> reasons = new ArrayList<>();
		reasons.add(switch (power) {
			case WEAK -> "Your graphics are basic";
			case MODEST -> "Your graphics are mid-range";
			case GOOD -> "Your graphics card is good";
			case FAST -> "Your graphics card is fast";
		});
		if (pc.screenPixels() > LARGE_SCREEN && (power == GpuPower.MODEST || power == GpuPower.GOOD)) {
			level = Level.values()[level.ordinal() - 1];
			reasons.add("your screen has a lot of pixels to fill");
		}
		level = cap(level, Level.LOW, pc.threads() > 0 && pc.threads() <= 2, "your processor has few cores", reasons);
		level = cap(level, Level.MEDIUM, pc.threads() > 0 && pc.threads() <= 4, "your processor has few cores", reasons);
		// Windows reports a little less than what is installed, so 6 GB shows up as about 5.9.
		level = cap(level, Level.LOW, pc.ramMb() > 0 && pc.ramMb() < 5_500, "your PC has little memory", reasons);
		level = cap(level, Level.MEDIUM, pc.gameMemoryMb() > 0 && pc.gameMemoryMb() < 1_800, "Minecraft is allowed little memory", reasons);
		level = cap(level, Level.HIGH, pc.gameMemoryMb() > 0 && pc.gameMemoryMb() < 3_500, "far render distances need more than " + gb(pc.gameMemoryMb()) + " GB for Minecraft", reasons);
		return new Pick(level, List.copyOf(reasons));
	}

	private static Level cap(Level level, Level max, boolean applies, String reason, List<String> reasons) {
		if (!applies || level.compareTo(max) <= 0) return level;
		reasons.add(reason);
		return max;
	}

	private static String gb(int mb) {
		return Integer.toString(Math.max(1, Math.round(mb / 1024f)));
	}

	/** Setting id to value. A Minecraft version that lacks one of them skips it. */
	static Map<String, String> settings(Level level) {
		return switch (level) {
			case LOW -> settings(8, 6, 0.75, "FAST", true, false, false, false, 1, 5);
			case MEDIUM -> settings(10, 8, 1, "FAST", true, false, true, false, 2, 8);
			case HIGH -> settings(16, 10, 1, "FANCY", true, true, true, true, 2, 10);
			case VERY_HIGH -> settings(24, 12, 1, "FANCY", true, true, true, true, 2, 10);
		};
	}

	/**
	 * The settings for a level, without anything that would cost speed: whatever the player already has lighter stays. A
	 * fast card at Minecraft's defaults therefore keeps them, instead of losing FPS to a longer render distance.
	 */
	public static Map<String, String> settings(Level level, SettingStore current) {
		return onlyLighter(settings(level), current);
	}

	/**
	 * What costs speed turned down, for weak laptops. Entity distance stays at 75%, like Minecraft's Fast preset, because at
	 * 50% other players would only show up at about half the usual distance.
	 */
	public static Map<String, String> lowEnd(SettingStore current) {
		return onlyLighter(lowEnd(), current);
	}

	private static Map<String, String> onlyLighter(Map<String, String> wanted, SettingStore current) {
		wanted.replaceAll((id, value) -> {
			String now = current.get(id);
			return now != null && weight(now) < weight(value) ? now : value;
		});
		return wanted;
	}

	/** How much work a value is for the PC, compared with other values of the same setting. */
	private static double weight(String value) {
		return switch (value) {
			case "false", "OFF", "NONE" -> 0;
			case "true", "FAST" -> 1;
			case "FANCY" -> 2;
			default -> value.matches("[\\d.]+") ? Double.parseDouble(value) : 3;
		};
	}

	private static Map<String, String> lowEnd() {
		Map<String, String> s = settings(6, 5, 0.75, "OFF", false, false, false, false, 0, 3);
		s.put(VIGNETTE, "false");
		s.put(MENU_BLUR, "0");
		s.put(TEXTURE_FILTERING, "NONE");
		return s;
	}

	public static final String RENDER_DISTANCE = "render_distance";
	public static final String SIMULATION_DISTANCE = "simulation_distance";
	public static final String ENTITY_DISTANCE = "entity_distance";
	public static final String CLOUDS = "clouds";
	/** Never changed any more, because players want to see all of them. Still here to put back what an older version of the client turned down. */
	public static final String PARTICLES = "particles";
	public static final String SMOOTH_LIGHTING = "smooth_lighting";
	public static final String ENTITY_SHADOWS = "entity_shadows";
	public static final String SEE_THROUGH_LEAVES = "see_through_leaves";
	public static final String IMPROVED_FOG = "improved_fog";
	public static final String IMPROVED_TRANSPARENCY = "improved_transparency";
	public static final String BIOME_BLEND = "biome_blend";
	public static final String WEATHER_DISTANCE = "weather_distance";
	public static final String VIGNETTE = "vignette";
	public static final String MENU_BLUR = "menu_blur";
	public static final String TEXTURE_FILTERING = "texture_filtering";

	private static Map<String, String> settings(int renderDistance, int simulationDistance, double entityDistance, String clouds,
			boolean smoothLighting, boolean entityShadows, boolean leaves, boolean fog, int biomeBlend, int weather) {
		Map<String, String> s = new LinkedHashMap<>();
		s.put(RENDER_DISTANCE, Integer.toString(renderDistance));
		s.put(SIMULATION_DISTANCE, Integer.toString(simulationDistance));
		s.put(ENTITY_DISTANCE, Double.toString(entityDistance));
		s.put(CLOUDS, clouds);
		s.put(SMOOTH_LIGHTING, Boolean.toString(smoothLighting));
		s.put(ENTITY_SHADOWS, Boolean.toString(entityShadows));
		s.put(SEE_THROUGH_LEAVES, Boolean.toString(leaves));
		s.put(IMPROVED_FOG, Boolean.toString(fog));
		s.put(IMPROVED_TRANSPARENCY, "false");
		s.put(BIOME_BLEND, Integer.toString(biomeBlend));
		s.put(WEATHER_DISTANCE, Integer.toString(weather));
		return s;
	}
}
