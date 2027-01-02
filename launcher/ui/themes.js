// The client's five themes, the same colors as in core/src/main/java/dev/pneumono/core/Theme.java.
const NAMES = ["accent", "onAccent", "text", "dim", "panel", "hover", "lavaCool"];

const colors = (...values) => Object.fromEntries(values.map((value, i) => [NAMES[i], `#${value.toString(16).padStart(6, "0")}`]));

export const THEMES = {
	obsidian: colors(0xFF9457, 0x1D0D14, 0xFFF1E6, 0xB9A3B4, 0x1C1424, 0x33233F, 0xE8472F),
	basalt: colors(0x5CCBFA, 0x06141D, 0xEAF7FF, 0x8FA9B8, 0x10202B, 0x1D3645, 0x2E8BE6),
	sulfur: colors(0xF0D83C, 0x1B1A05, 0xFBF8DC, 0xAFB07E, 0x1E2010, 0x35391C, 0xE0A21B),
	rhyolite: colors(0xFFA3BD, 0x2A0E1D, 0xFFF0F4, 0xCBA6BD, 0x2B1830, 0x46284B, 0xF0567F),
	pumice: colors(0xB23A1E, 0xFFF6EF, 0x24282B, 0x575F64, 0xF1EEE8, 0xDFDAD0, 0xD6492A),
};

/** Makes the colors of a theme known to the style sheet, as --accent and so on, and shows its landscape. */
export function useTheme(name, land) {
	const id = name in THEMES ? name : "obsidian", root = document.documentElement;
	for (const [key, value] of Object.entries(THEMES[id])) root.style.setProperty(`--${key}`, value);
	root.style.colorScheme = id === "pumice" ? "light" : "dark";
	for (const element of [land, ...land.children]) element.style.backgroundImage = `url(land/${id}.jpg)`;
}
