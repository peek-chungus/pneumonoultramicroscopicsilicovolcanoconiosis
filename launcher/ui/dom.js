// Small helpers to build pages. Everything that comes from outside goes in as text, never as HTML.

/** h("button", { class: "big", onclick: play }, "Play") */
export function h(tag, props = {}, ...children) {
	const element = document.createElement(tag);
	for (const [key, value] of Object.entries(props ?? {})) {
		if (value === undefined || value === null || value === false) continue;
		if (key.startsWith("on")) element.addEventListener(key.slice(2), value);
		else if (key in element && typeof value !== "string") element[key] = value;
		else element.setAttribute(key, value === true ? "" : value);
	}
	element.append(...children.flat(Infinity).filter(child => child !== undefined && child !== null && child !== false));
	return element;
}

/** Lines on a field of 24 by 24, written as in the client's icons.txt: O is a circle, R a rounded rectangle, ~ starts a quiet part. */
const PICTURES = {
	play: "M7.8 7H16.2C19.6 7 21.4 11.4 21.4 15C21.4 17.8 18.6 18.4 17 16.4L15.6 14.8H8.4L7 16.4C5.4 18.4 2.6 17.8 2.6 15C2.6 11.4 4.4 7 7.8 7Z |~ M8.4 9.6V12.4 M7 11H9.8 M15.6 11H15.7",
	mods: "R3.5 3.5 7 7 2 R3.5 13.5 7 7 2 R13.5 13.5 7 7 2 |~ M17 3.8V10.2 M13.8 7H20.2",
	settings: "M3.5 7H12.5 M18.5 7H20.5 M3.5 17H5.5 M11.5 17H20.5 |~ O15.5 7 2.8 O8.5 17 2.8",
	folder: "M3 6.6A1.8 1.8 0 0 1 4.8 4.8H9.2L11.4 7.2H19.2A1.8 1.8 0 0 1 21 9V17.4A1.8 1.8 0 0 1 19.2 19.2H4.8A1.8 1.8 0 0 1 3 17.4Z",
	search: "O10.8 10.8 6.4 M15.6 15.6L20.6 20.6",
	back: "M14.5 5.5L8 12L14.5 18.5",
	cross: "M6 6L18 18 M18 6L6 18",
	smaller: "M5.5 12H18.5",
	bigger: "R5.5 5.5 13 13 2",
	check: "M5 12.5L10 17.5L19.5 7",
	bin: "M4.5 6.5H19.5 M6.5 6.5L7.4 19.5H16.6L17.5 6.5 |~ M9.5 6.5V4H14.5V6.5 M10.3 10.5V15.8 M13.7 10.5V15.8",
	out: "M13.5 4.5H19.5V10.5 M19.5 4.5L11 13 |~ M17 14V18.5A1.5 1.5 0 0 1 15.5 20H5.5A1.5 1.5 0 0 1 4 18.5V8.5A1.5 1.5 0 0 1 5.5 7H10",
};

const LINES = "http://www.w3.org/2000/svg";

export function picture(name, size = 18) {
	const svg = document.createElementNS(LINES, "svg");
	for (const [key, value] of Object.entries({ viewBox: "0 0 24 24", width: size, height: size, "aria-hidden": "true", fill: "none", stroke: "currentColor", "stroke-width": 1.9, "stroke-linecap": "round", "stroke-linejoin": "round" })) svg.setAttribute(key, value);
	for (const part of PICTURES[name].split("|")) {
		const path = document.createElementNS(LINES, "path");
		if (part.startsWith("~")) path.setAttribute("opacity", 0.6);
		path.setAttribute("d", part.replace("~", "")
			.replace(/O([\d.]+) ([\d.]+) ([\d.]+)/g, (_, x, y, r) => `M${x - r} ${y}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0`)
			.replace(/R([\d.]+) ([\d.]+) ([\d.]+) ([\d.]+) ([\d.]+)/g, (_, ...numbers) => {
				const [x, y, width, height, r] = numbers.map(Number), corner = (dx, dy) => `a${r} ${r} 0 0 1 ${dx * r} ${dy * r}`;
				return `M${x + r} ${y}h${width - 2 * r}${corner(1, 1)}v${height - 2 * r}${corner(-1, 1)}h${2 * r - width}${corner(-1, -1)}v${2 * r - height}${corner(1, -1)}z`;
			}));
		svg.append(path);
	}
	return svg;
}

/** 309983559 becomes "310M". */
export function short(number) {
	return new Intl.NumberFormat("en", { notation: "compact", maximumSignificantDigits: 3 }).format(number);
}

export function size(bytes) {
	return bytes < 1e6 ? `${Math.max(1, Math.round(bytes / 1e3))} KB` : bytes < 1e9 ? `${Math.round(bytes / 1e6)} MB` : `${(bytes / 1e9).toFixed(1)} GB`;
}

/** "1 mod", "2 mods" */
export function count(number, word) {
	return `${number} ${word}${number === 1 ? "" : "s"}`;
}
