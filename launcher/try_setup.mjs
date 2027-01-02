// Installs the launcher on this Windows, uses it like a player and takes it away again:
//
//   cargo build --release --example prism
//   node try_setup.mjs target/Magma-Client.msi target/newer.msi target/release/examples/prism.exe
//
// Not for a PC that somebody plays on: it puts a stand-in where Prism Launcher would be. Pictures of the screen go to target/pictures.
import { execFileSync, spawn } from "node:child_process";
import { createHash } from "node:crypto";
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join, resolve } from "node:path";

const [setup, newer, standIn] = process.argv.slice(2).map(path => resolve(path));
const { LOCALAPPDATA, APPDATA } = process.env;
const HOME = join(LOCALAPPDATA, "Programs/Magma Client"), DATA = join(LOCALAPPDATA, "Magma Client"), PRISM = join(LOCALAPPDATA, "Programs/PrismLauncher");
const PROGRAM = join(HOME, "Magma.exe"), PORT = 9222, PICTURES = resolve("target/pictures");
const MENU = join(APPDATA, "Microsoft/Windows/Start Menu/Programs/Magma Client.lnk"), DESKTOP = join(homedir(), "Desktop/Magma Client.lnk");
const pause = seconds => new Promise(done => setTimeout(done, seconds * 1000));

async function until(what, test, seconds = 30) {
	for (const end = Date.now() + seconds * 1000; Date.now() < end; await pause(0.2)) {
		const result = await test();
		if (result) {
			console.log(`ok   ${what}`);
			return result;
		}
	}
	picture("failed");
	throw new Error(`Not in ${seconds} seconds: ${what}`);
}

const shell = command => execFileSync("powershell", ["-NoProfile", "-Command", command], { encoding: "utf8" }).trim();
const running = () => Number(shell("@(Get-Process Magma -ErrorAction SilentlyContinue).Count"));
/** Which versions are in Windows' list of apps. */
const versions = () => shell(`@(Get-ItemProperty HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\* | Where-Object DisplayName -eq 'Magma Client').DisplayVersion -join ' '`);
mkdirSync(PICTURES, { recursive: true });
/** Windows' own installer, without a window. */
const installer = (what, file) => execFileSync("msiexec", [what, file, "/qn", "/norestart", "/l*v", join(PICTURES, "installer.log")]);
let taken = 0;
function picture(name) {
	shell(`Add-Type -AssemblyName System.Windows.Forms,System.Drawing; $s = [Windows.Forms.SystemInformation]::VirtualScreen; $b = New-Object Drawing.Bitmap $s.Width, $s.Height;
		[Drawing.Graphics]::FromImage($b).CopyFromScreen($s.Location, [Drawing.Point]::Empty, $s.Size); $b.Save('${join(PICTURES, `${++taken}-${name}.png`)}')`);
}

// For every program from now on, because the installer opens the launcher too.
const WATCH = ["WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS", `--remote-debugging-port=${PORT}`];
process.env[WATCH[0]] = WATCH[1];
shell(`[Environment]::SetEnvironmentVariable('${WATCH.join("', '")}', 'User')`);
const start = () => spawn(PROGRAM, { detached: true, stdio: "ignore" });

/** Waits for the launcher's window and returns a function that runs code inside of its page. */
async function open() {
	const page = await until("the window opens", async () => {
		const pages = await fetch(`http://127.0.0.1:${PORT}/json`).then(answer => answer.json(), () => []);
		return pages.find(one => one.type === "page" && one.url.startsWith("https://magma.localhost/"));
	});
	const socket = new WebSocket(page.webSocketDebuggerUrl), waiting = new Map();
	await new Promise((done, failed) => Object.assign(socket, { onopen: done, onerror: failed }));
	socket.onmessage = ({ data }) => {
		const { id, result } = JSON.parse(data);
		waiting.get(id)?.(result);
	};
	let last = 0;
	const run = expression => new Promise((done, failed) => {
		waiting.set(++last, ({ result, exceptionDetails }) => exceptionDetails ? failed(new Error(exceptionDetails.exception?.description)) : done(result.value));
		socket.send(JSON.stringify({ id: last, method: "Runtime.evaluate", params: { expression, awaitPromise: true, returnByValue: true, userGesture: true } }));
	});
	await until("its page is there", () => run(`!!document.querySelector(".big")?.textContent`));
	return run;
}

const says = text => `document.body.innerText.toLowerCase().includes(${JSON.stringify(text.toLowerCase())})`;
/** Clicks the first button with this text, or with this name for people who can't see it. */
const click = (run, text, inside = "body") => until(`click "${text}"`, () => run(`(button => {
	button?.click();
	return !!button;
})([...document.querySelectorAll(${JSON.stringify(`${inside} button`)})].find(one => !one.disabled && [one.textContent.trim(), one.getAttribute("aria-label")].includes(${JSON.stringify(text)})))`));

// Somebody played with Minecraft's own launcher before.
const old = join(APPDATA, ".minecraft");
mkdirSync(join(old, "saves/My base"), { recursive: true });
writeFileSync(join(old, "saves/My base/level.dat"), "world");
writeFileSync(join(old, "options.txt"), "fov:0.5\n");

installer("/i", setup);
await until("the installer puts everything in its place", () => [PROGRAM, join(HOME, "licenses.txt"), MENU, DESKTOP].every(existsSync) && readdirSync(join(HOME, "client")).length === 2);
const version = versions();

start();
let page = await open();
await until("it says that Prism is missing", () => page(says("Get Prism Launcher")));
await pause(1);
picture("no-prism");
await click(page, "Maximize", ".window");
await pause(1);
picture("big");
await click(page, "Maximize", ".window");

mkdirSync(PRISM, { recursive: true });
copyFileSync(standIn, join(PRISM, "prismlauncher.exe"));
shell(`New-Item -Force HKCU:\\Software\\PrismLauncher | Out-Null; Set-ItemProperty HKCU:\\Software\\PrismLauncher InstallDir '${PRISM}'`);
await page(`dispatchEvent(new Event("focus"))`);
await until("it finds Prism", () => page(`document.querySelector(".big").textContent === "Play"`));

picture("play");
await click(page, "Copy your worlds and settings", ".under");
await until("it finds the other game", () => page(`!!document.querySelector("dialog .option")`));
picture("worlds");
await page(`document.querySelector("dialog .option").click()`);
await click(page, "OK", "dialog");
await until("the world and the settings are here", () => existsSync(join(DATA, "games/26.4.1/saves/My base/level.dat")) && readFileSync(join(DATA, "games/26.4.1/options.txt"), "utf8").includes("fov:0.5"));

await click(page, "Mods", "nav");
await until("the mods of the client are in the list", () => page(says("Fabric API")));
picture("mods");
await click(page, "Get more");
await until("Modrinth has mods", () => page(`document.querySelectorAll(".row.opens").length > 10`));
picture("more-mods");
await page(`(field => { field.value = "Mod Menu"; field.dispatchEvent(new Event("input", { bubbles: true })); })(document.querySelector("input[type=search], .tools input"))`);
await until("the search finds Mod Menu", () => page(`document.querySelector(".row.opens")?.textContent.includes("Mod Menu")`));
await click(page, "Add", ".row.opens");
const mods = join(DATA, "games/26.4.1/mods");
await until("the mod is in the game's folder", () => existsSync(mods) && readdirSync(mods).some(name => name.startsWith("modmenu")), 60);

await click(page, "Settings", "nav");
await pause(0.5);
picture("settings");
await click(page, "Play", "nav");
await click(page, "Play", ".go");
await until("Prism is asked to start the game", () => existsSync(join(PRISM, "asked.txt")), 120);
picture("starts");
const asked = readFileSync(join(PRISM, "asked.txt"), "utf8").split("\n"), game = join(APPDATA, "PrismLauncher/instances", asked[1]);
await until("Prism sees the mod in its own folder", () => asked[0] === "--launch" && readdirSync(join(game, "minecraft/mods")).some(name => name.startsWith("modmenu")));
await until("the worlds are safe if somebody deletes the game in Prism", () => !(statSync(join(game, readdirSync(game)[0])).mode & 0o200));
await until("Prism has the settings", () => readFileSync(join(game, "instance.cfg"), "utf8").includes("client-mods.txt"));
await until("the launcher closes once the game has a window", () => running() === 0);

start();
page = await open();
execFileSync(PROGRAM);
await until("a second start only shows the first window", () => running() === 1);
await page(`document.querySelector(".window .close").click()`).catch(() => {});
await until("the cross closes it", () => running() === 0);

// As if the launcher had downloaded a new version the last time.
const update = join(DATA, "update"), data = readFileSync(newer);
mkdirSync(update, { recursive: true });
writeFileSync(join(update, "Magma-Client.msi"), data);
writeFileSync(join(update, "launcher.json"), JSON.stringify({ version: "99.0.0", url: "", size: data.length, sha512: createHash("sha512").update(data).digest("hex") }));
start();
await pause(1);
picture("update");
page = await open();
await until("the new version is installed first, and only once", () => versions() === "99.0.0" && !existsSync(join(update, "launcher.json")) && running() === 1);
picture("updated");

await until("the icon on the desktop is still there", () => existsSync(DESKTOP));
rmSync(DESKTOP);
installer("/i", setup);
await until("the installer closes an open launcher", () => running() === 0);
await until("nobody gets the icon back after taking it away", () => versions() === version && existsSync(PROGRAM) && !existsSync(DESKTOP));

installer("/x", setup);
await until("it is gone again", () => ![HOME, MENU].some(existsSync) && versions() === "");
await until("the player's mods are still there", () => readdirSync(mods).length > 0);
process.exit();
