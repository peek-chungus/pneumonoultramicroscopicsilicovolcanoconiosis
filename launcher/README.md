# Launcher

A small program for Windows that gets the client ready and starts it: pick a version, press Play. The mod loader (Fabric) and our mods are
set up by themselves, and mods, resource packs and shader packs from [Modrinth](https://modrinth.com) are one click away.

It needs [Prism Launcher](https://prismlauncher.org) for now, which signs in to Microsoft, downloads Minecraft and starts it. An own sign-in
needs a permission from Mojang that we don't have yet. `src/prism.rs` is the only file that knows about Prism.

## How it works

| Folder | What is in it |
|---|---|
| `%LOCALAPPDATA%\Programs\Magma Client` | The program, our own mods, and `catalog.json`: the exact files the client is made of, with their fingerprints |
| `%LOCALAPPDATA%\Magma Client\games\<version>` | Worlds, settings, screenshots. `mods` in there only has the mods that the player added |
| `%LOCALAPPDATA%\Magma Client\client` | The mods that come with the client. The game gets a list of them (`.pneumono/client-mods.txt`) when it starts |
| `%LOCALAPPDATA%\Magma Client\removed` | What the player removed. "Undo" gets it back. The next start of the launcher moves it to the recycle bin |

Play does this, in this order:

1. Looks whether all mods can run together: the version of Minecraft and Fabric, other mods they need, and mods that crash next to VulkanMod.
   If not, it asks before the start, and one click solves it.
2. Looks whether every file of the client is there and unchanged, and downloads the ones that aren't.
3. Makes a game in Prism whose folder is a link to ours, and runs `prismlauncher --launch` for it. It never looks at Prism's accounts.
4. Closes itself once the game has a window.

"Copy your worlds and settings" takes them from another game in Prism, from Minecraft's own launcher or from another version in here
(`src/bring.rs`). That game stays as it is, and nothing here gets lost: worlds with the same name get a number, old settings go to `removed`.

The installer is a package for the one that Windows has itself (`installer.wxs`), so none of our own programs installs anything. Taking the
launcher away in Windows' settings leaves the second folder there, with the worlds, mods and settings.

New versions come by themselves: while it is open, the launcher looks into `launcher.json` on the branch `pack` and downloads the installer
that is named there. It runs when the player says so, otherwise before the launcher opens the next time. The list of mods and our own mods
come along with it, so launcher and client always fit together.

The pages in `ui/` are plain HTML and JavaScript inside of the program. Windows' own web view shows them, so there is no browser in the
download. They ask the program for everything through `src/api.rs`, and can't reach the internet themselves.

## What is safe about it

- Downloads only come over https from Modrinth, or from this repository, and only get used if their fingerprint (SHA-512) is right.
- Names of files from outside can't lead out of the folder they belong in (`files::safe_name`).
- Texts from Modrinth are cleaned before they are shown, and a link in them opens in the player's browser, not in the launcher.
- It asks for no administrator, and nothing of it keeps running after it closes.

## Build and try it

```
cd launcher
cargo test
python3 package.py --jar 26.4.1=... --jar 1.21.11=...   # The jars that ./gradlew assemble made. Writes target/files
MAGMA_PROGRAM=target/files MAGMA_DATA=/tmp/launcher PORT=4400 cargo run --features dev
```

That shows the pages in any browser, on any system: http://127.0.0.1:4400. A changed file in `ui/` only needs a reload.
On Windows with the [WiX Toolset 3](https://github.com/wixtoolset/wix3), `package.py` with `--exe` also makes the installer, and
`try_setup.mjs` uses it like a player. GitHub does both for every change (`.github/workflows/launcher.yml`).

The pages have the same look as the client's own menus: its landscapes, its logo and its font come from `common/src/main/resources/assets/pneumono`,
and the colors in `ui/themes.js` are the ones in its `Theme.java`.
