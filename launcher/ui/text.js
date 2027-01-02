// What authors wrote about their mods. It comes from strangers, so nothing of it is used as HTML in this window: it is read in a
// document of its own, in which nothing loads or runs, and only the plain parts below are built again from it.
import { h } from "./dom.js";
import { call } from "./api.js";
import { guard } from "./parts.js";

const KEPT = new Set(["P", "BR", "HR", "STRONG", "B", "EM", "I", "U", "S", "DEL", "SUB", "SUP", "CODE", "PRE", "BLOCKQUOTE", "UL", "OL", "LI", "H1", "H2", "H3", "H4", "H5", "H6", "TABLE", "THEAD", "TBODY", "TR", "TH", "TD", "DETAILS", "SUMMARY"]);
/** Their content isn't text for people. */
const DROPPED = new Set(["SCRIPT", "STYLE", "TEMPLATE", "NOSCRIPT", "TITLE", "HEAD", "IFRAME", "OBJECT", "EMBED", "SVG", "MATH", "FORM", "INPUT", "BUTTON", "SELECT", "TEXTAREA", "VIDEO", "AUDIO"]);
const DEEPEST = 60;

export function page(html) {
	return copy(new DOMParser().parseFromString(html, "text/html").body, 0);
}

function copy(from, depth) {
	return depth > DEEPEST ? [] : [...from.childNodes].map(node => {
		if (node.nodeType === Node.TEXT_NODE) return node.data;
		if (node.nodeType !== Node.ELEMENT_NODE) return [];
		const tag = node.tagName.toUpperCase();
		if (DROPPED.has(tag)) return [];
		const inside = copy(node, depth + 1);
		if (KEPT.has(tag)) return h(tag, {}, inside);
		if (tag === "A") return link(node, inside);
		if (tag === "IMG") return image(node);
		return ["CENTER", "DIV", "SECTION", "ARTICLE", "FIGURE"].includes(tag) ? h("div", {}, inside) : inside;
	});
}

/** Opens in the player's browser. The program only takes addresses that start with https:// or http://. */
function link(node, inside) {
	const address = web(node.getAttribute("href"));
	return address ? h("a", { href: address, title: address, onclick: event => { event.preventDefault(); guard(() => call("open", { what: "link", address }))(); } }, inside) : inside;
}

/** Pictures from anywhere else could tell a stranger who looks at this page. The window doesn't load them either, see api.rs. */
function image(node) {
	const address = web(node.getAttribute("src"));
	if (!address?.startsWith("https://cdn.modrinth.com/")) return [];
	const picture = h("img", { src: address, alt: node.getAttribute("alt") ?? "", loading: "lazy", referrerpolicy: "no-referrer" });
	const [, width, unit] = /^(\d+)(%|px)?$/.exec(node.getAttribute("width") ?? "") ?? [];
	if (width) picture.style.width = `${width}${unit ?? "px"}`;
	picture.addEventListener("error", () => picture.remove());
	return picture;
}

function web(address) {
	try {
		const url = new URL(address);
		return url.protocol === "https:" || url.protocol === "http:" ? url.href : undefined;
	} catch {
		return undefined;
	}
}
