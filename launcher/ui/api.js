// How the pages talk to the program. Every call is a request to the program itself, which answers inside of this window.
// Nothing here reaches the internet.

/** Something that the player should read. Any other error is a mistake in the launcher. */
export class Problem extends Error {}

export async function call(name, values = {}) {
	const response = await fetch(`/api/${name}`, { method: "POST", body: JSON.stringify(values) });
	const answer = await response.json();
	if (!response.ok) throw new Problem(answer.problem ?? "Something went wrong.");
	return answer;
}

/** Calls listener with everything the pages show, now and whenever it changes. */
export async function follow(listener) {
	let seen = 0;
	for (;;) {
		try {
			const state = await call("state", { seen });
			seen = state.number;
			listener(state);
		} catch (error) {
			console.error(error);
			await new Promise(resolve => setTimeout(resolve, 1000));
		}
	}
}
