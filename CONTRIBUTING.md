# Working on the client

**Where code goes**

- `core/`: plain Java 21, no Minecraft. Anything that can be unit tested goes here, with a test.
- `common/`: features, screens and in-game tests. It is compiled once per version, so use only what both versions have.
- `mc26/` and `mc1.21.11/`: mixins, and the `platform` classes (`Game`, `Draw`, `ClientScreen`) that hide version differences.
  If the versions differ, add a method with the same signature to both `platform` classes. Do not check the version in `common/`.

**Adding a feature**

1. Make a `Module` in its own file, or a `HudItem` for a HUD box, and add one line to `Modules.java`. The menu, search,
   config and HUD editor pick it up by themselves.
2. Turned off, a feature must leave the game exactly as it was. Every mixin checks `on()` first. Baseline mode depends on this.
   `LeftoverTest` checks it for every feature in one scene. If yours needs something there to show, add that to the scene.
   Repairs are not features. Where VulkanMod, Sodium or another mod shows something wrong that normal Minecraft shows right, the
   repair has no switch, because nobody wants the bug back. It only stays out in baseline mode (`PneumonoClient.BASELINE`). Its
   comment says what was wrong.
3. Prefer MixinExtras (`@ModifyReturnValue`, `@WrapOperation`, `@ModifyExpressionValue`) over `@Redirect` and
   `@ModifyConstant`, and never use `@Overwrite`, so other mods keep working. The game does not start when two mods redirect
   the same spot or change the same constant. Prefix injected methods with `pneumono$`.
4. Nothing may allocate, search or format text every frame. Cache it.
5. Add an in-game test class in `common/src/gametest` and list it in the gametest `fabric.mod.json`.

**Files that are already there**

Nothing was released yet. Until the first release, a file or a Java option may get another name without a way over for the old one:
the only packs are private ones for testing, which never update themselves and are imported again. From the first release on, a change
like that has to bring installed copies along, also in Prism's `instance.cfg`, which only the updater can change. Take this part out then.

**Multiplayer**

Do not send packets, register payload channels, change the client brand, skip or merge client ticks, or handle input outside
the tick. Do not add anything that plays for the user or shows what the game hides. There are six exceptions:

- "No fog" is on by default, which the owner of the client decided.
- "Play while loading" (`KeepPlaying`) shows the world behind the loading screen of resource packs and lets the player go on. The owner
  asked for that. That it is on by default, also on servers, is the choice of the Claude session that built it. It must not change
  when a server hears that a pack is loaded.
- There is an auto clicker for farms (`AutoClicker`), which is off by default. The owner decided that too. It only presses the game's
  own attack or use key once in a while. The owner also asked for its random range, a plain setting around the pause that is 0 at
  first. More than that is not allowed: it must not aim, pick targets, copy how people click, or do anything because of an anticheat.
- Freecam (`OwnCamera`) is off by default. The owner asked for it "without restrictions" (2026-12-30), so it also works on servers and
  goes through blocks there. Its description says that many servers do not allow it, and it must never hide from a server or an anticheat.
- The packs have the mod AppleSkin, which announces `appleskin:saturation`, `appleskin:exhaustion` and `appleskin:natural_regeneration`
  to every server, also while the player has it switched off. The owner decided that (2026-12-31). They were told that Hypixel sees it
  too, and that it shows saturation there although the rules do not clearly allow it. The mod only receives on these channels. The packet
  test allows these three names and no others, and a mod that brings more needs its own decision. Saturation and Armor are off
  until the player switches them on in the Mods tab. AppleSkin still announces its three channels while it is off.
- Three PvP mods in the packs tell servers about themselves, only while the player has them switched on in the Mods tab: Marlow's Crystal
  Optimizer sends its version and uses `marlowcrystal:*`, and Consumable Optimizer and Shield Statuses use `walksylib:control`. All are off at
  first. The owner picked these mods and said yes to servers seeing them (2026-12-31). While they are off, a server must hear nothing of
  them. A server that switches one off is obeyed, never worked around.

The client does not switch features off on servers whose rules do not allow them. The owner decided that (2026-12-30) and had the
"Server lock" that did so removed. It does not warn in chat about the rules of servers either. It did until the owner had those lines
removed (2027-01-02). The descriptions in the menu still say which features many servers do not allow.

**Before the title screen**

`common/.../client/start` moves work to other threads while the game starts. Two threads that load or set up the same classes
in another order can wait for each other forever, so there are two rules. Other threads only load game classes that no mod
changes, and only link them (which can load any other class) if Mixin has nothing to do in this start, see
`KeptClasses.complete()`. And what the main thread hands over may only run once everything it shares with the rest of the game is ready.
`tools/start_classes.py` makes the class lists for both. Its first lines say when and how to run it again.

When the player closes the game, `KeptClasses` has Mixin change every class that mods change and keeps the results. The next
start uses them instead of Mixin, unless a mod, the game or Java is not the same any more or the last game crashed. To try
that, run the in-game tests and then the same command with `-PstartTest=again`. `-Dpneumono.keepClasses=false` turns it off,
for example to look for the cause of a problem with a mixin.

Java makes a class for every lambda when the game first gets to it, 11000 in a start. `KeptLambdas` writes the ones of the game down
as ordinary classes, several lambdas in each, and `KeptClasses` keeps them with the rest. Their names end in `$$P` and a number, so
that is what a stack trace can show now. `-Dpneumono.keepLambdas=false` leaves them all to Java.

`JarsAhead` makes a list of what is in which jar, because Fabric Loader would look through a hundred of them for each class. It runs
before Mixin gets ready, so it can't use Mixin, the game or the libraries of the game. `-Dpneumono.jarsAhead=false` turns it off.

After the game, `ArchiveMaker` runs for about ten seconds as a program of its own. It has Java put all classes that the game used,
with the changes of mods, into one file, `.pneumono/classes.jsa`, from which Java takes them in the next start. That only
happens if the Java options name the file, as the ones in our Prism packs do. Java checks by itself that a class is still the
same, so nobody ever gets an old one. `.pneumono/classes.log` has what Java said while it made the file.

**Other threads, once the game runs**

`Preload` and `BackgroundJobs` do slow work before it is needed. The same can happen there: if two classes need each other to get
set up, and two threads each start with another one, the game stops for good. So other threads may load game classes, but let
the main thread use a class first if the game uses it too. Never load parts of Mixin there. Always give a new thread a priority,
because it gets the one of the thread that makes it, and the render thread has the highest.

Work that can wait should ask `Frames.calm()` before it starts, also work for another thread. Right after a freeze, and while a
server moves the player to another world, a second freeze makes the game catch up on many ticks at once. The server sees that.

**Before a pull request**

```
./gradlew build
./gradlew :mc26:runClientGameTest
./gradlew :mc1.21.11:runClientGameTest
```

Run the in-game tests again next to Sodium with `-PextraMods=/folder/of/jars`, and once with `-Pbaseline`, which checks
that nothing of the client acts in baseline mode. Look at the screenshots in `build/run/clientGameTest/screenshots`: a passing
test does not prove it looks right. Do not claim a speed-up without a measurement and how it was made.

**What GitHub checks**

A round of all in-game tests takes eight machines, and GitHub gives us twenty for everything. So a pull request first gets the
two setups that most people play, 26.4.1 with Sodium and 1.21.11 with VulkanMod. Add the label `all-tests` for all eight, for
example if the change is about shaders or normal Minecraft's own renderer. The label stays for later commits.

Nothing is merged before all eight "play ..." checks are green on its last commit. If several pull requests are merged as one,
the one that puts them together needs the label. Afterwards, main plays again only if it is not exactly what passed.

**Finding bugs that nobody thought of**

`-Probot=1,2,3` lets a robot play instead of the normal tests: random keys, clicks, settings, window sizes, worlds and
servers. It checks that nothing crashes or logs an error, that no key stays stuck, that settings are saved, and that the
game looks the same as before once every feature is off. Each number is always the same game, so a failure can be repeated.
Numbers from 1000 on only use the client's own screens. Numbers from 2000 on make worlds with random settings instead. Numbers
from 3000 on change many blocks while the player flies around, and check that the world looks as if it was drawn from scratch.
On GitHub: Actions > game tests > Run workflow. Turn what it finds into a normal test together with the fix.
