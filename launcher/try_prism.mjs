// Temporary, not for main: the launcher with the real Prism Launcher on Windows.
import { execFileSync, spawn } from "node:child_process";
import { mkdirSync, readFileSync, existsSync } from "node:fs";
import { join, resolve } from "node:path";
const { LOCALAPPDATA, APPDATA } = process.env, PICTURES = resolve("target/pictures");
const pause = seconds => new Promise(done => setTimeout(done, seconds * 1000));
const shell = command => execFileSync("powershell", ["-NoProfile", "-Command", command], { encoding: "utf8" }).trim();
let taken = 0;
const picture = name => { mkdirSync(PICTURES, { recursive: true }); shell(`Add-Type -AssemblyName System.Windows.Forms,System.Drawing; $s = [Windows.Forms.SystemInformation]::VirtualScreen; $b = New-Object Drawing.Bitmap $s.Width, $s.Height; [Drawing.Graphics]::FromImage($b).CopyFromScreen($s.Location, [Drawing.Point]::Empty, $s.Size); $b.Save('${join(PICTURES, `prism-${++taken}-${name}.png`)}')`); };
const keys = text => shell(`Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.SendKeys]::SendWait('${text}')`);
console.log("REGISTRY", shell("Get-ItemProperty HKCU:\\Software\\PrismLauncher | Out-String"));
process.env.WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=9223";
spawn(join(LOCALAPPDATA, "Programs/Magma Client/Magma.exe"), { detached: true, stdio: "ignore" });
let page;
for (let i = 0; i < 100 && !page; i++) { await pause(0.3); page = (await fetch("http://127.0.0.1:9223/json").then(a => a.json(), () => [])).find(one => one.type === "page"); }
const socket = new WebSocket(page.webSocketDebuggerUrl); await new Promise(done => { socket.onopen = done; });
const run = expression => new Promise(done => { socket.onmessage = ({ data }) => done(JSON.parse(data).result?.result?.value); socket.send(JSON.stringify({ id: 1, method: "Runtime.evaluate", params: { expression, awaitPromise: true, returnByValue: true, userGesture: true } })); });
await pause(2);
console.log("BUTTON", await run(`document.querySelector(".big").textContent`));
await run(`document.querySelector(".big").click()`);
for (const [seconds, name] of [[12, "asked"], [3, "after"]]) { await pause(seconds); picture(name); }
for (const name of ["next-1", "next-2", "next-3", "next-4"]) { keys("{ENTER}"); await pause(2); picture(name); }
console.log("PAGE", await run(`document.querySelector(".under").textContent`));
const data = existsSync(join(LOCALAPPDATA, "Programs/PrismLauncher/portable.txt")) ? join(LOCALAPPDATA, "Programs/PrismLauncher") : join(APPDATA, "PrismLauncher");
for (const file of ["instances/magma-26.4.1/instance.cfg", "instances/magma-26.4.1/mmc-pack.json", "prismlauncher.cfg", "logs/PrismLauncher-0.log"]) {
	try { console.log("== " + file + "\n" + readFileSync(join(data, file), "utf8").split("\n").filter(line => !/theme|Theme|icon/.test(line)).slice(0, 80).join("\n")); } catch (error) { console.log(String(error)); }
}
console.log(shell("Get-Process | Where-Object { $_.Name -match 'prism|Magma' } | Format-Table Name, Id, MainWindowTitle | Out-String"));
process.exit();
