# Magma Client

A Minecraft client for people who want high FPS and an honest answer about how high. It is a Fabric mod, so it runs
next to your other Fabric mods.

**Status:** early. It works in singleplayer and on multiplayer servers, on Minecraft 26.4.1 and 1.21.11. There are no FPS
claims here until they have been measured against normal Minecraft.

## Features

- First start: Auto-tune says what suits your PC and changes nothing unless you say yes. After that comes one page with the settings
  nearly everyone changes, Minecraft's own on one side and the client's on the other. It stays the first tab, Quick access, of the menu
- One menu for everything (Right Shift): a tile for each feature that glows while it is on, a tab with the mods that come along, search by typing, and a drag-and-drop HUD editor
- Its own title screen, with a landscape of blocks and a volcano that throws sparks. Five themes change its time of day and
  recolor every menu. Minecraft's own menus outside of a world get the same rounded look and background, and the Right Shift key opens the
  client's settings from there too. On 26.4.1 the pause menu has two more normal buttons instead of a row of icons: Friends, and Useless...
  for the rest of them. All of it can be turned off, and so can the smooth font
- HUD presets you can share as a line of text. A shared preset can only change which HUD boxes show, where, and how big
- HUD: FPS (with 1% low if you like), CPS, keystrokes (with or without the mouse buttons, their CPS and the space bar), coordinates (with or without the way you face), ping, clock, item counter
- Saturation on the hunger bar, and what food gives, by the mod [AppleSkin](https://modrinth.com/mod/appleskin), which comes along. Off until you switch it on in our menu
- Armor next to the hotbar with its durability, by the mod [uku's Armor HUD](https://modrinth.com/mod/ukus-armor-hud), which comes along too. Off until you switch it on in our menu,
  which also opens its settings
- Popular PvP mods made by others come along, each with its own switch in the Mods tab. All of them are off until you switch them on:
  - [Marlow's Crystal Optimizer](https://modrinth.com/mod/marlow-crystal-optimizer): a crystal that you hit is gone at once
  - [Hero's Anchor Optimizer](https://modrinth.com/mod/anchor) and [Consumable Optimizer](https://modrinth.com/mod/consumableoptimizer): the same for respawn anchors, and for eating and drinking (only 1.21.11)
  - [Shield Fixes](https://modrinth.com/mod/complete-shield-fixes) (only 1.21.11) and [Shield Statuses](https://modrinth.com/mod/shield-statuses), which colors shields by whether they are up or broken
  - [Combat Hitboxes+](https://modrinth.com/mod/combat-hitboxes-plus), [Totem Counter](https://modrinth.com/mod/totemcounter), [Shulker Box Tooltip](https://modrinth.com/mod/shulkerboxtooltip),
    [Status Effect Timer](https://modrinth.com/mod/statuseffecttimer) and [3D Skin Layers](https://modrinth.com/mod/3dskinlayers)
- Zoom (pick a key on the Quick access tab, scroll to change), fullbright, block outline color, your own crosshair (also in a color that changes with what is behind it, like Minecraft's), sprint and sneak toggle, always sprint
- Clear view, the small changes many people get from a texture pack, in one tile: low fire, no explosion particles, a smaller totem animation, smaller totem particles, and a smaller shield and sword in your hand. No explosion sounds and no particles at all are there too, off until you want them. Each can be picked on its own, and the rest of the game looks as always
- Freelook (Left Alt) to look around while your character keeps facing the same way, and Freecam (F6) to fly the camera away while
  your character stays where it is. Both are off until you turn them on. They only move your own view: the server gets what it gets
  from a player who stands still. Freecam also flies through blocks, if you like
- Sidebar you can shrink, move or hide, and a chat that scrolls back 1000 lines
- The Slop tab, for fun only, all of it off until you switch it on:
  - Wings (four designs), capes and a small pet on your shoulder. They are only drawn on your own screen, other players don't see them
  - A media player: what Spotify, a browser or another player plays on your PC, with previous, pause and next. It asks Windows, so there is no account to sign in to, and nothing is sent anywhere. Only on Windows
  - Your own text on the screen, in the place, size and color you like
  - Kill effects, and an empty spot for an emote wheel that is still to come
  - The pet is from the mod [Panda Plushies](https://modrinth.com/mod/panda-plushies) by bebebea_loste (MIT License)
- Play while loading: when resource packs load in a world, the loading screen is see-through and you can go on walking, fighting and
  using your inventory behind it, and singleplayer does not pause. Servers hear that their pack is loaded no sooner than from normal Minecraft
- Auto clicker for farms, off until you switch it on: left or right click, your own pauses with a random part if you like, and ways to stop by itself. A key starts and stops it (K). It does not aim, and many servers do not allow it
- Screenshots: F2 plays a short sound and shows the picture in the corner instead of a line in chat. F9 opens a menu with all of them: look at them large, copy, favorite and delete
- Anti-drop, off until you switch it on in the Mods tab: pick items with `/antidrop`, and they can't be dropped by accident. Hold Z to
  drop one anyway
- Themes page: the menus are glass, with six ready looks, sliders for darkness, shine, shadow, bend and radius, your own color, and looks you save. How much the game behind them is blurred is in the Slop tab. It costs nothing while no menu is open
- Kill effects, off until you switch it on in the Slop tab: a sound, an emblem and a burst of lava for every player you kill, which build up until the fifth kill without dying, the ace. Only you see and hear them
- Your own numbers for each day (time played, kills, deaths, aces, best streak, totems) in `.pneumono/stats.json` in the game folder. They stay on your computer. A kill that is not clearly yours is not counted
- Motion blur that lasts equally long at any FPS, no fog in the distance (and in the Nether, a setting if you use Sodium), a live fog editor, and six moving capes that only you can see
- Change your skin inside the game: add skins from a file, a link or a player's name, keep them in a collection, and wear one with a click. Your character stands on the title screen
- Less input delay: the mouse is read again right before each frame is drawn. On 1.21.11 without VulkanMod, fewer finished frames wait in line too
- Smooth motion: movement is drawn at the exact time of each frame, not rounded to a millisecond
- Fewer freezes: gets menus, blocks, mobs and shaders ready while you are on the title screen, not the moment you first need them.
  On 1.21.11 with Vulkan it also makes clouds and drawing settings in the background, and updates chunks a few per frame
- Shaders with one click, on every version. [Iris](https://modrinth.com/mod/iris) runs real shader packs, and three looks come along:
  MakeUp, Mellow and Glimmer. They cost nothing until you turn them on, because the game only loads Iris after that. On 1.21.11 with
  Vulkan no mod can run shader packs, so while shaders are on, that game draws with Sodium and OpenGL instead
- Quicker start: uses spare processor cores before the title screen, keeps work from the last start, and skips most of the logo fade. It also asks Windows for full speed while the game loads, because behind another window Windows may move it to slow cores.
  With the Prism files, a small program sometimes works on for about ten seconds after you close the game: the first time, and
  after updates. It gets the game's code ready for the next start, in a file of about 150 MB in the game's folder
- Faster world loading: while you are still in the menus, the game loads what your worlds need and already makes the next new one.
  In your own worlds it also loads the land at the other end of a Nether portal while you stand in it, and at your spawn point
  while you look at "You died!" New land around you is there sooner too: more of it is made at the same time, by more of your
  processor's cores, and each piece takes less work
- Background FPS limit, particle reducer
- Busy servers: works out the sidebar, the player list and the names over players once per game tick instead of every frame, and redraws enchanted icons at most 60 times a second
- Faster drawing: finds out what is in view once for several frames, works out the hotbar, hearts and texts on the screen at most about 300 times a second, leaves out the texture filter and the dark edge of the screen where they change nothing, skips the sides of items and (on 1.21.11 with VulkanMod) mobs that you can't see, and does less work for texts, items, item frames, mobs, players and their heads, particles, rain, the F3 screen and see-through things, without changing how anything looks
- Smoother singleplayer: long redstone lines no longer slow your own worlds down when they switch. Every farm and every
  contraption works exactly as before, because all updates still happen in the same order. On 1.21.11 a world also stops for a
  shorter time when a villager learns to sell a map, or when you use `/locate`
- Auto-tune: looks at your PC at the first start and when you press its button, suggests turning down what is too heavy for it, and changes settings
  only if you say yes. One button for a low-end mode, and one to undo. What it finds out about your PC stays on your PC
- A built-in benchmark that saves its results, and a baseline mode (`-Dpneumono.baseline=true`) to compare against

It has no combat or movement cheats, and it adds no network packets of its own. AppleSkin tells servers while joining that
it is there, also while it is switched off. Marlow's Crystal Optimizer, Consumable Optimizer and Shield Statuses tell them too, but only
while you have them on. Servers can switch these three off for you, and the client obeys. Some servers do not allow crystal or anchor optimizers, hitboxes, showing saturation,
fullbright, Freelook, Freecam, seeing without fog or sprinting without a key, and many do not allow auto clickers. All but No fog
and saturation are off by default. The client does not turn anything off by itself on a server, and it does not warn you, so read the rules of the one you play on: you can be
banned for these. The auto clicker sends what a click of your own sends, once per game tick at most. It waits while a player is in front of you, and its random pauses are no protection from a ban.

## Install (Windows)

There is no public release yet. Once there is one, this is how to install it. Mac support may come later.

You need a Minecraft: Java Edition account and [Prism Launcher](https://prismlauncher.org/download/), which signs you in and starts the game.

1. Go to the [latest release](https://github.com/peek-chungus/magma-client/releases/latest),
   download `Magma-Client.msi` and open it. Windows warns about it, because it has no paid signature yet.
   [Below](#why-you-can-trust-it) is how to check that the file is really ours.
2. Pick a version and press **Play**. The first time takes a while, because Prism asks you to sign in with Microsoft and downloads Minecraft.

The launcher sets up the mod loader (Fabric) and our mods by itself, and gets mods, resource packs and shader packs from Modrinth for you:
search, click **Add**, play. It says so if two mods can't run together, and it can copy your worlds and settings from Prism or Minecraft's own
launcher. New versions of the launcher, the client and its mods come by themselves. [`launcher/`](launcher/) says how it works.

### With only Prism Launcher

1. Open Prism and sign in with Microsoft, if you have not already.
2. Go to the [latest release](https://github.com/peek-chungus/magma-client/releases/latest)
   and download `Magma-Client-26.4.1.zip`, or the `1.21.11` one. Do not unzip it.
   The `1.21.11` one uses Vulkan. If it crashes or looks wrong, get `1.21.11-sodium` instead.
3. In Prism, click **Add Instance**, then **Import**. Choose the file, or paste the link. Click **OK**.
4. Select it and click **Launch**. The first start takes a while because it downloads Minecraft.

It updates itself: while you play, it looks for a new version, and the next click on Launch installs it. Your worlds, settings and any mods
you add are left alone.

For shaders, press Right Shift in the game, click **Shaders** on the Game tab and restart the game. From then on the tile switches
them right away. If they are off when you close the game, the next start leaves them out completely. A right click on the
tile opens the list of shader packs, and you can get more of them in Prism: select the game, click **Edit** and open **Shader packs**.
The first time you enter a world, the Nether or the End, Iris needs a moment to prepare the shaders, and the game stands still for that.

If you use the Modrinth App, download the `.mrpack` file and open it there. That one does not update itself, and it
cannot set Java options. For fewer stutters, add these in the app's Java arguments for that game: `-XX:+UseZGC` on 26.4.1, or
`-XX:+UseZGC -XX:+ZGenerational` on 1.21.11. It also comes without shaders. For `26.4.1` and
`1.21.11-sodium` you can add the Iris mod in the app.

### Why you can trust it

- You sign in to Prism, never to us. Nothing here asks for your password, and our launcher never looks at Prism's accounts.
- Minecraft comes from Mojang, and the other mods come from Modrinth. We do not re-upload them.
- Every download is checked against a fingerprint, and a changed file is refused. The ones of our own files are in this repository, in the
  `pack` branch and in the launcher. For mods that you add in the launcher, Modrinth says what they are.
- GitHub builds the files from the code you see here. [`pack/`](pack/) has the script and the full mod list. GitHub also signs which
  commit each file was made from. With [GitHub's command line tool](https://cli.github.com/) you can check a download yourself:
  `gh attestation verify <file> --repo peek-chungus/magma-client`

### What it connects to

Minecraft talks to Mojang and to the server you join, with or without this client. We recorded every connection while each pack
started and joined a server. With what the updater downloads, this is everything else:

| Where | When | What for |
|---|---|---|
| `raw.githubusercontent.com` | Once while you play, and at some starts | Our client looks for a new version of itself. It only downloads a small file and sends nothing about you |
| `cdn.modrinth.com` and `github.com` | At the first start and when there is an update | The updater downloads the mods and our client |
| `api.modrinth.com` | At every start of the `1.21.11` pack | VulkanMod looks for a new version of itself. It sends your Minecraft version |
| `api.minecraftservices.com` | When you press "Wear this skin" | The skin goes to Mojang with your sign-in, as on minecraft.net. The sign-in goes nowhere else and is never saved |
| Mojang's servers, or the site of your link | When you add a skin by a player's name or by a link, and once when you first open the Skins screen, for your own skin | The picture is downloaded. Nothing about you is sent |

Our launcher connects to these, and starts Prism Launcher, which gets Minecraft and signs you in:

| Where | When | What for |
|---|---|---|
| `raw.githubusercontent.com` and `github.com` | When you open it | It looks for a new version of itself and downloads it. It sends nothing about you |
| `api.modrinth.com` and `cdn.modrinth.com` | When you look at mods or packs, and when something has to be downloaded | It sends what you search for, your Minecraft version and the fingerprints of the mods and packs you added, to find newer versions of them |

The EntityCulling mod can send crash reports to its author (`ingest.de.sentry.io`), but only if you allow it. It is off in our packs.
The library of uku's Armor HUD (ukulib) can send a log to `api.mclo.gs`, but only if one of its settings files is broken and you press the button for it.
Mods that you add yourself may connect to other places.

## Build

You need Java 25.

```
./gradlew build                      # builds the mod for every version and runs the unit tests
./gradlew :mc26:runClient            # starts the game with the mod
./gradlew :mc26:runClientGameTest    # plays the game by itself: singleplayer, then a multiplayer server
```

Each version's jar ends up in its own `build/libs/`.

| Folder | What is in it |
|---|---|
| `core/` | Settings, config, HUD positions and statistics. Plain Java, no Minecraft |
| `common/` | Features, HUD, menus and game tests, shared by every version |
| `mc26/` | What is specific to Minecraft 26.4.1 |
| `mc1.21.11/` | What is specific to Minecraft 1.21.11 |
| `pack/` | Makes the files people install |
| `updater/` | A small program in those files that starts the updater only when there is something to update |
| `launcher/` | Our launcher for Windows, written in Rust. It has a README of its own |

The smooth letters are the font [Rubik](https://github.com/googlefonts/rubik), under the SIL Open Font License, which comes along in the jar.

The sounds of the kill effects are our own, made by a script.

The camera sound is [camera shutter click](https://pixabay.com/sound-effects/technology-camera-13695/) by irinairinafomicheva from Pixabay, made louder, under the [Pixabay Content License](https://pixabay.com/service/license-summary/). It is here as a part of the client and must not be passed on by itself.
