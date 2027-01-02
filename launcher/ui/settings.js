import { h, picture } from "./dom.js";
import { call } from "./api.js";
import { bring, choice, fresh, guard, toggle } from "./parts.js";
import { THEMES } from "./themes.js";

const set = (name, value) => call("set", { [name]: value });

export class SettingsPage {
	constructor(open) {
		this.open = open;
		this.element = h("section", { class: "settings-page" });
	}

	show(state) {
		fresh(this.element, { settings: state.settings, pc: state.pc, version: state.version, game: state.game, drawers: state.games.map(game => [game.id, game.drawers, game.drawer]) }, () => this.build(state));
	}

	build({ settings, pc, games, game: chosen, version }) {
		return [
			this.memory(settings, pc),
			...games.filter(game => game.drawers.length > 1).map(game => setting(`How ${game.id} draws`, game.drawers.find(drawer => drawer.id === game.drawer).text,
				choice(`How ${game.id} draws`, game.drawers, game.drawer, drawer => call("choose_drawer", { game: game.id, drawer })))),
			setting("Close the launcher while you play", "Then it doesn't take up any memory.", toggle("Close the launcher while you play", settings.close, on => set("close", on))),
			setting("Theme", "The same five as in the client.", choice("Theme", Object.entries(THEMES).map(([id, theme]) => ({ id, name: id[0].toUpperCase() + id.slice(1), look: `linear-gradient(135deg, ${theme.accent}, ${theme.lavaCool})` })), settings.theme, id => set("theme", id), "control")),
			setting("Java options", "Only for people who know what they do. Leave it empty if you don't.", this.options(settings)),
			setting("Your files", "Worlds, screenshots, settings and mods of every version.", button("Open the folder", () => call("open", { what: "games" }), "folder")),
			setting("Worlds from other games", `Copies worlds, settings and packs from Prism or from Minecraft's own launcher into ${chosen}.`, button("Choose a game", async () => { if (await bring(chosen)) this.open("play"); })),
			setting("Prism Launcher", "It starts the game with your Microsoft account. This launcher never sees that account.", button("Use another one", () => call("pick_prism"))),
			h("p", { class: "group" }, `Launcher ${version}. Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft. `,
				h("button", { class: "link", "data-key": "licenses", onclick: guard(() => call("open", { what: "licenses" })) }, "What it is made with")),
		];
	}

	memory({ memory }, pc) {
		const amount = h("span", { class: "amount" });
		const slider = h("input", { type: "range", min: pc.least, max: pc.most, step: 512, "aria-label": "Memory for the game", "data-key": "memory", oninput: () => moved(), onchange: guard(() => set("memory", Number(slider.value))) });
		const moved = () => {
			amount.textContent = `${slider.value / 1024} GB`;
			slider.style.setProperty("--part", `${(slider.value - slider.min) / (slider.max - slider.min) * 100}%`);
		};
		slider.value = memory;
		moved();
		return setting("Memory for the game", `${pc.good / 1024} GB is right for this PC. More only helps with very big mod packs.`, [slider, amount]);
	}

	options({ options }) {
		return h("input", { type: "text", spellcheck: "false", value: options, "aria-label": "Java options", "data-key": "options", onchange: guard(event => set("options", event.target.value)) });
	}
}

function setting(name, text, control) {
	return h("div", { class: "setting" }, h("div", {}, h("b", {}, name), h("p", {}, text)), h("div", { class: "control" }, control));
}

function button(name, action, icon) {
	return h("button", { class: "button", "data-key": name, onclick: guard(action) }, icon && picture(icon, 16), name);
}
