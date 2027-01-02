import { count, h, picture, short } from "./dom.js";
import { call } from "./api.js";
import { choice, fresh, guard, note, settle, toggle, versions } from "./parts.js";
import { page as described } from "./text.js";

const KINDS = [{ id: "mod", name: "Mods" }, { id: "resourcepack", name: "Resource packs" }, { id: "shader", name: "Shader packs" }];
const ONE = { mod: "mod", resourcepack: "resource pack", shader: "shader pack" };

export class ModsPage {
	constructor() {
		this.view = "yours";
		this.kind = "mod";
		this.found = [];
		this.adding = new Set();
		this.tabs = h("div");
		this.versions = h("div", { class: "push" });
		this.kinds = h("div");
		this.input = h("input", { type: "search", spellcheck: "false", oninput: () => this.typed() });
		this.box = h("label", { class: "search" }, picture("search", 16), this.input);
		this.buttons = h("div", { class: "side" });
		this.tools = h("div", { class: "tools" }, this.box, this.buttons);
		this.list = h("div", { class: "list" });
		this.list.addEventListener("scroll", () => this.scrolled());
		this.head = h("div", { class: "tools" }, this.tabs, this.kinds, this.versions);
		this.element = h("section", { class: "mods-page" }, this.head, this.tools, this.list);
	}

	show(state) {
		const old = this.state;
		this.state = state;
		this.draw();
		if (old?.game !== state.game) this.load();
		else if (old.mods !== state.mods) this.loadYours();
	}

	draw() {
		const { state, view, kind, opened } = this;
		const mine = this.installed?.filter(item => !item.builtIn).length ?? 0;
		fresh(this.tabs, [view, kind, mine], () => choice("What to show", [{ id: "yours", name: mine ? `Yours (${mine})` : "Yours" }, { id: "more", name: "Get more" }], view, id => this.go({ view: id })));
		fresh(this.versions, [state.games.map(game => game.id), state.game], () => versions(state));
		fresh(this.kinds, [kind], () => choice("Kind", KINDS, kind, id => this.go({ kind: id })));
		this.buttons.hidden = view !== "yours";
		for (const part of [this.head, this.tools]) part.hidden = !!opened;
		this.input.placeholder = view === "yours" ? `Find in your ${ONE[kind]}s` : "Search Modrinth";
		fresh(this.buttons, [kind], () => [
			h("button", { class: "button", "data-key": "file", onclick: guard(() => call("pick_files", { game: this.state.game })) }, "Add a file"),
			h("button", { class: "icon", title: "Open the folder", "aria-label": "Open the folder", "data-key": "folder", onclick: guard(() => call("open", { what: "folder", kind, game: this.state.game })) }, picture("folder")),
		]);
		if (opened) this.drawOne();
		else if (view === "yours") this.drawYours();
		else this.drawFound();
	}

	/** Another list, from its top. What was typed only stays when it means the same. */
	go(change) {
		if ("view" in change) this.input.value = "";
		if ("kind" in change) this.installed = this.updates = undefined;
		Object.assign(this, change, { opened: undefined });
		this.found = [];
		this.list.scrollTop = 0;
		this.draw();
		this.load();
	}

	load() {
		return Promise.all([this.loadYours(), this.view === "more" && this.search()]);
	}

	loadYours = guard(async () => {
		const asked = this.askedYours = { game: this.state.game, kind: this.kind };
		const { items } = await call("installed", asked);
		if (asked !== this.askedYours) return;
		const same = this.updates && JSON.stringify(items) === JSON.stringify(this.installed);
		this.installed = items;
		this.draw();
		if (same) return;
		// The list is there at once. What has a newer version needs the internet, so it comes a moment later, or not at all.
		const { updates } = await call("updates", asked).catch(() => ({}));
		if (asked !== this.askedYours) return;
		this.updates = updates;
		this.draw();
	});

	/* What is installed */

	drawYours() {
		const typed = this.input.value.trim(), words = typed.toLowerCase(), { installed: items, kind } = this;
		const { shaders, drawer } = this.state.games.find(game => game.id === this.state.game);
		fresh(this.list, ["yours", items, this.updates, words, kind, shaders, drawer], () => {
			if (!items) return [];
			const matching = items.filter(item => `${item.name} ${item.author ?? ""}`.toLowerCase().includes(words));
			const mine = matching.filter(item => !item.builtIn), ours = matching.filter(item => item.builtIn);
			const nothing = !mine.length && h("div", { class: "empty" },
				h("p", {}, words ? `None of yours matches "${typed}".` : `You have no ${ONE[kind]}s of your own yet. You can also drop files into this window.`),
				h("button", { class: "button main", "data-key": "more", onclick: () => { this.go({ view: "more" }); this.input.value = typed; this.search(); } }, words ? "Search Modrinth" : `Get ${ONE[kind]}s`));
			return [
				kind === "shader" && h("div", { class: "row" }, h("div", { class: "about" }, h("div", { class: "name" }, "Play with shaders"),
					h("p", { class: "whole" }, `Better light, shadows and water, for fewer frames per second.${drawer === "vulkan" ? " Sodium draws the game then, because Vulkan can't run shader packs." : ""}`)),
					toggle("Play with shaders", shaders, on => call("shaders", { game: this.state.game, on }))),
				// Shader packs that are there already are worth more than the way to get others.
				kind !== "shader" && nothing, mine.map(item => this.yours(item)),
				ours.length > 0 && [h("div", { class: "group" }, "These come with the client. They stay up to date by themselves."), ours.map(item => this.yours(item))],
				kind === "shader" && nothing,
			];
		});
	}

	yours(item) {
		const { kind } = this, update = this.updates?.[item.file];
		const change = (name, values) => call(name, { game: this.state.game, kind, file: item.file, ...values });
		const use = kind === "shader" ? item.on ? h("span", { class: "added" }, picture("check", 14), "Chosen") : h("button", { class: "button", "data-key": `use ${item.file}`, onclick: guard(() => change("switch", { on: true })) }, "Choose")
			: !item.fixed && toggle(`${item.name} is on`, item.on, on => change("switch", { on }), `switch ${item.file}`);
		return h("div", { class: `row${item.on || kind === "shader" ? "" : " off"}` }, logo(item),
			h("div", { class: "about" },
				h("div", { class: "name" }, item.name, h("small", {}, item.version ?? "")),
				// What comes with the client says nothing about itself before it was downloaded for the first time.
				h("p", { class: item.warning ? "warning" : "" }, item.warning ?? item.text ?? (item.builtIn ? "" : item.file))),
			update && h("button", { class: "button", "data-key": `update ${item.file}`, title: `Get ${update}`, onclick: guard(async event => {
				event.target.disabled = true;
				try {
					await change("update");
					note(`${item.name} is up to date now.`);
				} finally {
					event.target.disabled = false;
				}
			}) }, "Update"),
			use,
			!item.builtIn && h("button", { class: "icon", title: `Remove ${item.name}`, "aria-label": `Remove ${item.name}`, "data-key": `remove ${item.file}`, onclick: guard(async () => {
				await change("remove");
				note(`${item.name} is removed.`, "Undo", () => change("put_back"));
			}) }, picture("bin")));
	}

	/** After the player dropped or picked files. */
	added({ names, problems, kind }) {
		if (names.length) note(names.length === 1 ? `${names[0]} is added.` : `${names.length} files are added.`);
		for (const problem of problems) note(problem);
		if (kind && kind !== this.kind) this.go({ view: "yours", kind });
		else if (this.view !== "yours" || this.opened) this.go({ view: "yours" });
	}

	/* What can be added */

	typed() {
		if (this.view === "yours") return this.draw();
		clearTimeout(this.timer);
		this.timer = setTimeout(() => this.search(), 250);
	}

	search() {
		this.asked = { game: this.state.game, kind: this.kind, words: this.input.value.trim(), from: 0 };
		return this.ask([]);
	}

	async ask(before) {
		const { asked } = this;
		this.busy = true;
		this.failed = undefined;
		try {
			const { items, total } = await call("search", asked);
			if (asked !== this.asked) return;
			this.total = total;
			// While the player scrolls down, Modrinth may move one from a page to the next.
			this.found = [...before, ...items.filter(item => !before.some(other => other.id === item.id))];
		} catch (error) {
			if (asked !== this.asked) return;
			this.failed = error.message;
		} finally {
			if (asked === this.asked) this.busy = false;
		}
		this.draw();
	}

	scrolled() {
		const { list, found, total, busy, view, opened, asked } = this;
		if (view !== "more" || opened || busy || asked.from + 20 >= total || list.scrollTop + list.clientHeight < list.scrollHeight - 400) return;
		this.asked = { ...asked, from: asked.from + 20 };
		this.ask(found);
	}

	drawFound() {
		const { found, failed, busy } = this;
		fresh(this.list, ["found", found.map(item => [item.id, this.has(item), this.adding.has(item.id)]), failed, busy && !found.length], () => {
			if (failed) return h("div", { class: "empty" }, h("p", {}, failed), h("button", { class: "button main", "data-key": "again", onclick: () => this.search() }, "Try again"));
			if (!found.length) return busy ? [] : h("div", { class: "empty" }, h("p", {}, `Modrinth has nothing like that for Minecraft ${this.state.game}.`));
			return found.map(item => {
				const row = h("div", { class: "row opens" }, logo(item),
					h("div", { class: "about" }, h("div", { class: "name" }, h("button", { "data-key": `open ${item.id}`, onclick: () => this.open(item) }, item.name), h("small", {}, `by ${item.author}`)),
						h("p", {}, item.text)),
					h("span", { class: "dim" }, `${short(item.downloads)} downloads`), this.adder(item));
				row.addEventListener("click", event => { if (!event.target.closest("button")) this.open(item); });
				return row;
			});
		});
	}

	/** Whether it is installed, comes with the client, or neither. */
	has(item) {
		const there = this.installed?.find(one => one.project === item.id);
		return there ? there.builtIn ? "Built in" : "Added" : undefined;
	}

	adder(item) {
		const has = this.has(item), busy = this.adding.has(item.id);
		if (has) return h("span", { class: "added", title: has === "Added" ? undefined : "It comes with the client" }, picture("check", 14), has);
		return h("button", { class: "button main", "data-key": `add ${item.id}`, disabled: busy, "aria-label": `Add ${item.name}`, onclick: guard(() => this.add(item)) }, busy ? "Adding" : "Add");
	}

	async add(item) {
		this.adding.add(item.id);
		this.draw();
		try {
			let answer = await call("add", { game: this.state.game, kind: this.kind, id: item.id });
			if (answer.trouble) answer = await settle(answer.trouble);
			if (answer?.with) note(answer.with.length ? `${item.name} is added, with ${answer.with.length > 2 ? count(answer.with.length, "mod") : answer.with.join(" and ")} that it needs.` : `${item.name} is added.`);
		} finally {
			this.adding.delete(item.id);
			this.draw();
		}
	}

	/* One of them, with everything its page says */

	open = guard(async item => {
		this.before = this.list.scrollTop;
		this.opened = { item };
		this.draw();
		this.list.scrollTop = 0;
		this.list.querySelector("[data-key=back]").focus({ preventScroll: true });
		const { html } = await call("page", { id: item.id });
		if (this.opened?.item !== item) return;
		this.opened = { item, html };
		this.draw();
	});

	drawOne() {
		const { item, html } = this.opened;
		fresh(this.list, ["one", item.id, this.has(item), this.adding.has(item.id), html !== undefined], () => h("article", { class: "mod" },
			h("div", { class: "tools" }, h("button", { class: "button", "data-key": "back", onclick: () => this.close() }, picture("back", 14), "Back"),
				h("button", { class: "button push", "data-key": "site", onclick: guard(() => call("open", { what: "page", id: item.id, kind: this.kind })) }, "Open on Modrinth", picture("out", 13))),
			h("div", { class: "top" }, logo(item), h("div", { class: "about" }, h("h1", {}, item.name), h("div", { class: "dim" }, `by ${item.author}, ${short(item.downloads)} downloads`), h("p", {}, item.text)), this.adder(item)),
			html !== undefined && h("div", { class: "text" }, described(html))));
	}

	close() {
		this.opened = undefined;
		this.draw();
		this.list.scrollTop = this.before;
	}
}

function logo(item) {
	const letter = () => h("span", { class: "logo letter", "aria-hidden": "true" }, item.name.trim().charAt(0).toUpperCase());
	if (!item.logo) return letter();
	const image = h("img", { class: "logo", src: item.logo, alt: "", loading: "lazy", draggable: "false" });
	image.addEventListener("error", () => image.replaceWith(letter()));
	return image;
}
