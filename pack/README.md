# Install files

`build_pack.py` makes what people install. It needs Python 3 and what `./gradlew build` made.

| File | What it is |
|---|---|
| `mods.json` | Which mods go in, for each Minecraft version. Edit this one |
| `lock.json` | The exact files and their fingerprints. Made by `build_pack.py update` |
| `config/<mod>/` | Settings a mod starts with. A player's own changes are never overwritten |

EntityCulling starts with `tickCulling` off. When it is on, hidden mobs and minecarts update less often, so one can briefly be in an old
position when you turn around. Turning it off costs some speed near big mob farms.

AppleSkin shows the saturation. Our Saturation tile switches it through the part of AppleSkin that is made for other mods
(`AppleSkinSwitch`), so the player's own settings in `config/appleskin.json5` stay as they are.

uku's Armor HUD shows the armor. Our Armor tile switches it (`UkuArmorMixin`), and the dots on the tile open its own settings. It
starts on the right of the hotbar, with a number above each piece that says how much durability is left. Its library ukulib starts with
`buttonInOptions` off. That button would be in Minecraft's menus, and on 1.21.11 it asks Mojang for the skin of the mod's author.

The mods for PvP are switched by the classes in `client/mods`. Off means that the game is as if the mod was not there. Where a mod has a switch
of its own, ours sets it. Three of them tell servers about themselves, and only do so while they are on. Things to know:

- WalksyLib (for Consumable Optimizer, Shield Fixes and Shield Statuses) would look for updates at every start and could install them. The client stops that.
- Shulker Box Tooltip would ask servers for more than they send to normal Minecraft, such as what is in your ender chest. The client keeps that part off.
  In our packs Alt alone shows everything in a box, instead of Shift and Alt.
- Shield Statuses starts with half see-through colors (`"a": 128`). One looks through the front and the back of a shield, so it looks 75% solid.
- Status Effect Timer and Marlow's Crystal Optimizer are not listed for 26.4.1, only for 26.4. `statuseffecttimer:26.4` in `mods.json` takes that file.
- Hero's Anchor Optimizer, Consumable Optimizer and Shield Fixes have no version for 26.4.1.

## Mods that players add

The `1.21.11` pack draws with VulkanMod, and a mod that draws with OpenGL itself can't run there. These were tried and crash the game: Physics
Mod and Cubes Without Borders at the start, Flashback and Distant Horizons when a world opens, and Essential as soon as it shows something of
its own. The client stops before that and says in a window what to do. All of them work in the `1.21.11-sodium` pack. The list is in
`VulkanClash`. To try a newer version of one, add `-Dpneumono.allowClashes=true` to the Java options.

Xaero's Minimap and World Map draw with OpenGL too, but the client does that part with Vulkan for them (`MapPictures`), so they run. If a
future version of them works in another way inside, the window comes for it as well.

## Shaders

A line in `mods.json` such as `shader-mod/iris` puts that mod in the `shader-mod` folder instead of `mods`, where nothing loads it.
The Prism files start the game with `-Dfabric.addMods=@.pneumono/shader-mod.txt`. When a player turns shaders on, the client
writes the folder's name into that file, and Fabric Loader loads the mods in it at the next start. So a player without shaders runs
the same game as if they were not there.
It is not in `config`, because players share that folder with each other.

Mods in `no-shader-mod` are the opposite: they load in all starts without shaders, and the file names that folder then. On 1.21.11 no
mod can run shader packs next to VulkanMod. So in the `1.21.11` pack VulkanMod is in `no-shader-mod`, and Sodium and Iris, which can, are in
`shader-mod`. That game draws with OpenGL while shaders are on, and with Vulkan again after they are off and the game was restarted.

Every start sets the file back to no shaders, and closing the game with shaders on asks for them again. So after a crash the next start is
without them. If a mod that the player added needs VulkanMod or refuses Sodium or Iris, the client says so and does not ask for shaders
(`ModSwap`), because Fabric Loader would stop that start. The other way round, if an added mod needs Sodium, the game stays on Sodium after
shaders are off. If the game ever refuses to start because of the shader mods, delete the file.

| Pack | Without shaders | With shaders |
|---|---|---|
| `26.4.1` | Sodium | Sodium and Iris, on Vulkan too |
| `1.21.11` | VulkanMod | Sodium and Iris, on OpenGL |
| `1.21.11-sodium` | Sodium | Sodium and Iris, on OpenGL |

These shader packs come along, and players choose one with a right click on the Shaders tile:

| Shader pack | Licence | Look |
|---|---|---|
| [MakeUp - Ultra Fast](https://modrinth.com/shader/makeup-ultra-fast-shaders), the first one | LGPL | Soft light, big clouds, clear reflections |
| [Mellow](https://modrinth.com/shader/mellow) | MIT | Painted, warm evenings, close to the normal game by day |
| [Glimmer](https://modrinth.com/shader/glimmer-shaders) | MIT | Strong light and bright green-blue water. Nights and the Nether are very dark |

Only add a shader pack here if its licence allows that. Many of the popular ones do not. Players can put any others in the `shaderpacks` folder.
Beryl, a shader mod for VulkanMod with one look of its own, was in the `1.21.11` pack before. The client still works next to it.
Polydium runs Iris on Vulkan on 1.21.11, but its licence (PolyForm Shield) does not allow it in products that compete with Polyfrost's own
client, so it must not go into a pack.
The `.mrpack` files come without shaders, because they cannot set Java options and the shader mod would then load every time.

## Change or update the mods

Edit `mods.json` if needed, then run `python3 pack/build_pack.py update`. It picks the newest stable version of each mod
and adds any mod they need. A mod that only has early versions needs `@alpha` or `@beta` after its name. Commit both files. Make the same change in
`.github/game-test-mods.txt`, so the game tests run next to the same mods. The pack only links to mods on Modrinth, it never contains them.
`build` stops if a line of `lock.json` has a file from anywhere else, or one that would land outside of the folders for mods and shader packs.

Each entry in `mods.json` is one pack. Its name starts with the Minecraft version. `1.21.11` draws with VulkanMod.
`1.21.11-sodium` always draws with Sodium instead, for PCs where Vulkan has trouble.
On a PC that can't start Vulkan, the `1.21.11` pack says so and names the other one (`VulkanModMissingMixin`).

## Try it without publishing

```
./gradlew build
python3 pack/build_pack.py build --private --version 0.1.0 \
  --jar 26.4.1=mc26/build/libs/pneumono-0.1.0+mc26.4.1.jar --jar 1.21.11=mc1.21.11/build/libs/pneumono-0.1.0+mc1.21.11.jar
```

The `.zip` files in `pack/build/release/` have our jar inside. Import one in Prism Launcher. It downloads the other mods when
you click Launch, and it does not update itself.

## Publish a version

1. Raise `version` in `gradle.properties` and get it onto `main`.
2. Play the packs through the [packet test](../packet-test/README.md#before-a-version-goes-out) with the anticheat.
3. On GitHub: **Actions**, **release**, **Run workflow**.

That makes a GitHub release and updates the `pack` branch, which installed copies look at while the game runs. They update at the start
after that, so a player usually gets a new version the second time they click Launch. The [launcher](../launcher/README.md) is part of the
release too. It has its own list of the mods inside, made from the same `lock.json`.
A version can only be published once.

This only works while the repository is public. Installed copies download our jar from its releases and look for updates on its `pack`
branch, without signing in. If it becomes private, those have to move to a public place first (`REPO` in `build_pack.py`). Packs made with
`--private` download nothing from it.

## How updating works

The Prism file has no mods in it. It has [packwiz-installer](https://github.com/packwiz/packwiz-installer) (MIT), which
reads `pack.toml` from the `pack` branch, downloads what changed and checks each file's fingerprint.
Its version is pinned in `build_pack.py`, and it is told not to update itself.

It takes about two seconds even if nothing changed, so Prism does not run it before every start. It runs the small program in
[`../updater`](../updater), which only starts packwiz-installer if there is something to do. And so that no start has to wait
for the internet either, the client looks at `pack.toml` while the game runs and leaves a note for the next start in
`.pneumono/newest-pack.txt`. Without that note, for example because the client crashed, the program looks there itself. If that
fails, the game starts with what is installed, because packwiz-installer would end with an error and Prism would not start it.

A mod of the pack that a player deletes comes back at the next start. One that they switch off in Prism stays off until there is a
new version of that mod.

If a new version of the pack has a newer Fabric Loader, packwiz-installer asks the player before it changes the instance. After **Continue
anyways**, the mods are new and the loader is not. If the game does not start with that, the question comes back at the next start.
Prism 9.3 and newer read the version of the loader before they run the program, so the first start after the change still has the old
one. Raise `fabricloader` in our `fabric.mod.json` only after a version of the pack with that loader is out.

That program also looks after Java's class archive, which makes every start but the first one faster. The Java options name the
archive, so Java opens it before the client can check anything. If the last game that used it ended badly, the program deletes
it before the next start. `ClassArchive.java` says more. Without the archive, Java also does without the small one that it comes
with, because the options name another. That is why the first start takes about 0.06 seconds longer than it did before.

A computer that goes down right after an update can leave files that are empty or full of zeros, and the game would never start
with them. So the program deletes such mods, and such jars that Fabric Loader keeps in `.fabric`, and they are made again.

The Java options in the Prism files are set when someone imports them. The updater cannot change them later.
A `.mrpack` cannot carry Java options at all.
