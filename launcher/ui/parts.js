// Parts that more than one page uses.
import { count, h } from "./dom.js";
import { call, Problem } from "./api.js";

/**
 * Builds what is inside an element again, but only if the values it shows have changed. What had the keyboard's focus keeps it,
 * if it has a data-key.
 */
export function fresh(parent, values, build) {
	const text = JSON.stringify(values);
	if (parent.shows === text) return;
	parent.shows = text;
	const focus = parent.contains(document.activeElement) ? document.activeElement.dataset.key : undefined;
	parent.replaceChildren(...[build(values)].flat(Infinity).filter(Boolean));
	if (focus) parent.querySelector(`[data-key="${CSS.escape(focus)}"]`)?.focus();
}

/** A short message that goes away by itself. */
export function note(text, button, action) {
	const element = h("div", { class: "note" }, h("span", {}, text), button && h("button", { class: "link", onclick: guard(async () => { element.remove(); await action(); }) }, button));
	document.getElementById("notes").append(element);
	setTimeout(() => element.remove(), button ? 9000 : 5000);
}

/** Runs something that a click asked for and tells the player if it failed. */
export function guard(action) {
	return async event => {
		try {
			await action(event);
		} catch (error) {
			if (!(error instanceof Problem)) console.error(error);
			note(error.message);
		}
	};
}

/** Opens a box over everything else and waits for the answer that one of its buttons gives. There is none if the player goes back. */
function box(title, build) {
	return new Promise(resolve => {
		const answer = value => () => { dialog.close(); resolve(value); };
		const dialog = h("dialog", { "aria-label": title }, h("h1", {}, title), build(answer));
		dialog.addEventListener("cancel", answer());
		dialog.addEventListener("close", () => dialog.remove());
		document.body.append(dialog);
		dialog.showModal();
		dialog.querySelector(".main, .option").focus();
	});
}

/** Asks a question. True if the player pressed the main button. */
function ask(title, text, yes, no) {
	return box(title, answer => [text.split("\n").map(line => h("p", {}, line)),
		h("div", { class: "actions" }, no && h("button", { class: "button", onclick: answer() }, no), h("button", { class: "button main", onclick: answer(true) }, yes))]);
}

/** Lets the player choose another game whose worlds and settings get copied into this one. Returns whether that is going on now. */
export async function bring(game) {
	const { others } = await call("others", { game });
	if (!others.length) {
		note("There is no other game on this PC, neither in Prism nor in Minecraft's own launcher.");
		return false;
	}
	const about = ({ launcher, minecraft, worlds }) => [launcher, minecraft && `Minecraft ${minecraft}`, worlds ? count(worlds, "world") : "no worlds"].filter(Boolean).join(", ");
	const folder = await box(`Copy your worlds and settings into ${game}`, answer => [
		h("p", {}, "Servers and packs come along too, mods don't. The other game stays as it is."),
		h("div", { class: "options" }, others.map(other => h("button", { class: "option", onclick: answer(other.folder) }, h("b", {}, other.name), h("small", {}, about(other))))),
		h("div", { class: "actions" }, h("button", { class: "button", onclick: answer() }, "Cancel"))]);
	if (folder) await call("bring", { game, folder });
	return !!folder;
}

/**
 * Shows something that the player has to know or decide. If the program knows a way out and the player takes it, that is done.
 * Returns the last answer, or nothing.
 */
export async function settle({ title, text, way_out: way }) {
	if (!await ask(title, text, way?.label ?? "OK", way && "Cancel") || !way) return undefined;
	let answer;
	for (const [name, values] of way.calls) {
		answer = await call(name, values);
		if (answer.trouble) return settle(answer.trouble);
	}
	return answer;
}

/** A row of buttons of which one is chosen. Left and right move between them, as in any such row. */
export function choice(label, options, chosen, choose, className = "choice") {
	const buttons = options.map(({ id, name, look }) => h("button", {
		role: "radio", "aria-checked": String(id === chosen), "aria-label": look ? name : undefined, title: look ? name : undefined, "data-key": `${label} ${id}`,
		class: look ? "swatch" : undefined, tabIndex: id === chosen ? 0 : -1, onclick: guard(() => choose(id)),
	}, look ? [] : name));
	buttons.forEach((button, i) => look(button, options[i].look));
	const row = h("div", { class: className, role: "radiogroup", "aria-label": label }, buttons);
	row.addEventListener("keydown", event => {
		const step = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[event.key];
		if (!step) return;
		event.preventDefault();
		const next = buttons[(buttons.indexOf(document.activeElement) + step + buttons.length) % buttons.length];
		next.focus();
		next.click();
	});
	return row;
}

function look(button, background) {
	if (background) button.style.background = background;
}

export function toggle(label, on, change, key = label) {
	return h("button", { class: "switch", role: "switch", "aria-checked": String(on), "aria-label": label, "data-key": key, onclick: guard(() => change(!on)) });
}

/** The two versions, on the pages where it matters which one is meant. */
export function versions(state) {
	return choice("Minecraft version", state.games.map(game => ({ id: game.id, name: game.id })), state.game, game => call("choose_game", { game }));
}
