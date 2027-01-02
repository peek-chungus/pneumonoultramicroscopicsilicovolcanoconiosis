import { h, size } from "./dom.js";
import { call } from "./api.js";
import { bring, fresh, guard, versions } from "./parts.js";

export class PlayPage {
	constructor(open) {
		this.open = open;
		const name = h("h1", { class: "word" }, h("img", { src: "logo.png", alt: "", draggable: "false" }), h("div", {}, h("b", {}, "Magma "), h("span", {}, "Client")));
		this.versions = h("div");
		this.fill = h("div", { class: "bar" });
		this.label = h("span");
		this.button = h("button", { class: "big", "data-key": "play", onclick: guard(() => this.press()) }, this.fill, this.label);
		this.under = h("div", { class: "under" });
		this.element = h("section", { class: "play-page" }, name, h("div", { class: "go" }, this.versions, this.button, this.under));
	}

	show(state) {
		this.state = state;
		const { task, prism } = state, starting = state.started && !state.started.slow, busy = !!task || !!starting;
		fresh(this.versions, [state.games.map(game => game.id), state.game, busy], () => versions(state));
		for (const button of this.versions.querySelectorAll("button")) button.disabled = busy;
		this.label.textContent = task ? task.name : starting ? "Starting" : prism ? "Play" : "Get Prism Launcher";
		this.button.disabled = busy;
		this.fill.hidden = !task;
		this.fill.style.transform = `scaleX(${task?.total ? task.done / task.total : 0})`;
		const [text, button, action] = this.explain(state);
		this.follow = action;
		fresh(this.under, [text, button], () => [h("span", {}, text), button && h("button", { class: "link", "data-key": "under", onclick: guard(() => this.follow()) }, button)]);
	}

	/** The line under the big button, and what the link in it does. */
	explain({ task, started, update, prism, games, game }) {
		if (task) return task.total ? [`${size(Math.min(task.done, task.total))} of ${size(task.total)}`, "Cancel", () => call("stop")] : [""];
		if (started) return [started.slow ? "Prism is still getting Minecraft ready. The first time takes a few minutes." : "Prism opens Minecraft now."];
		if (update) return [`Version ${update} is ready.`, "Restart the launcher", () => call("install_update")];
		if (!prism) return ["It is free, signs you in and starts the game for us.", "I have it already", () => call("pick_prism")];
		const { own, others } = games.find(one => one.id === game), mods = () => this.open("mods");
		if (others) return ["Played before?", "Copy your worlds and settings", () => bring(game)];
		return own ? [`With ${own} ${own === 1 ? "mod" : "mods"} of yours.`, "Change", mods] : ["Mods work right away.", "Add some", mods];
	}

	press() {
		return this.state.prism ? call("play", { game: this.state.game }) : call("open", { what: "prism" });
	}
}
