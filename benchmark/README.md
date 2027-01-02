# Benchmark

Minecraft plays the same scripted test by itself in several setups on your computer, and a table compares them.
You need to own Minecraft. The test starts the game offline and never asks for your account.

## Run it

1. Get the `benchmark` download: open the newest green run of the
   [benchmark workflow](https://github.com/peek-chungus/magma-client/actions/workflows/benchmark.yml)
   and download `benchmark` at the bottom (GitHub asks you to sign in). Unzip it.
2. Close other programs. On a laptop, plug it in.
3. **Windows:** double-click `run-benchmark.bat`. If Windows warns about it, press *More info*, then *Run anyway*.
   **Mac:** open Terminal, type `sh `, drag `run-benchmark.sh` into the window and press Enter.
4. Pick a test, then leave the computer alone until it says it is done. Do not cover or minimize the game window.

The results land in `results/<date>/`: `results.md` is the table, `results.json` has every single run, and the pictures
show that every setup drew the same scene. They name your processor and graphics card, but nothing personal.
Delete the `cache` folder to get the disk space back.

## The setups

| Setup | What is in it |
|---|---|
| Normal Minecraft | Fabric Loader and the benchmark mod, nothing else |
| Normal + Sodium | Plus Sodium |
| Normal + VulkanMod | Plus VulkanMod instead (only 1.21.11, because 26.4.1 already uses Vulkan) |
| Fabulously Optimized | A popular open source pack, as its authors ship it: 16.1.0-alpha.3 on 26.4.1 (they have no finished version for it yet) and 12.3.0 on 1.21.11 |
| Our client's mods without ours | What our packs with Sodium contain: Sodium, Lithium, FerriteCore, EntityCulling, ImmediatelyFast, BadOptimizations, Fabric API |
| Our client | The same mods, plus ours. The gap to the row above is our own work |
| Our client on VulkanMod | Our main 1.21.11 pack: the same as our client, with VulkanMod instead of Sodium (only 1.21.11) |

## What it measures

- **Start the game:** from starting Java to the title screen being usable.
- **Open the Create World screen:** from clicking *Create New World* in the list of worlds to the first frame that shows the
  screen. The test looks at the list for 2 seconds before that. Our client uses them to load what the screen needs and to start
  on the next new world.
- **New world:** from pressing *Create New World* on that screen to the first frame where you can move. Measured three times:
  pressing it right away, after 5 seconds, and after 5 seconds with another seed typed in just before. Our client already
  makes the world while you are in the menus. So its times are how long you still wait after pressing the button, not how
  long it takes to make a world. After a change it has to start over, which is what the third row shows.
  Up to version 1.3.0 of the benchmark mod, the seed was always typed in just before, so do not compare these rows with older results.
- **Saved world:** from opening a world in the list, also after 2 seconds, to the first frame where you can move. Every setup
  opens the same world, made by the very first launch.
- **Chunks loaded when you can move:** a client could look fast by letting you in before the world is there. This shows it.
- **Until the whole view is drawn:** from pressing Create until every chunk in the render distance has arrived and is drawn. Results made
  before version 1.1.0 of the benchmark mod could keep waiting in finished worlds with flowing water, so do not compare this
  row with newer results either.
- **Looking around:** 20 seconds of turning in a loaded world, after 15 seconds to warm up.
- **Flying over new land:** 30 seconds at 30 blocks per second, so the game has to make new chunks. *View loaded* says how
  much of the render distance was there on average. A higher FPS with less of the view loaded is not a win.
- **Busy scene:** 20 seconds in front of 200 animals that walk around, 30 stands in full enchanted armor, 60 dropped items, 174
  chests, signs, banners, heads and pots, and 120 new particles every game tick. It is built high in the air, the same for every
  setup. Everything is in plain sight, because walls would favor setups that skip what is hidden, and ours is one of them. The
  animals walk where they like, so single runs differ a little. It comes after the memory rows, so those are not affected.
- FPS from before version 1.6.0 of the benchmark mod can be a little too low in every setup, because the test itself counted chunks in
  every frame. Do not compare it with newer results.
- **1% low:** the average FPS of the slowest 1% of frames. **Stutter:** a frame that took over 16.7 ms
  (one frame at 60 FPS) and over 2.5 times the middle one. Results made before version 1.1.0 of the benchmark mod count
  every frame over 2.5 times the middle one, even ones too short to see, so do not compare that row with newer results.
- **Memory:** what is still in use after a cleanup, and what the whole process takes from the computer.

## Does it stay smooth for hours?

Choice 6 runs the long play test instead (`--long-play 15`). It squeezes hours of play into 15 equal rounds. Every round opens
the same saved world and measures the same view there, opens every screen, changes the window size, then makes a new world,
flies over new land, dies three times and visits the Nether and the End. Back at the title screen it writes down how much
memory is still in use, and whether an old world is still held in memory. The table compares early rounds with the last ones.
In our client every feature is switched on, so compare frame times within one setup, not between setups.

A world or two kept in memory is normal for Minecraft 1.21.11. A number that grows every round is not.
To find the step that leaks, add `--jvm -Dbenchmark.longPlayProbe=true`: it repeats one kind of step at a time and writes down the
memory after each. `--jvm -Dbenchmark.longPlayServer=host:port` also joins a server, which must be your own and have
`online-mode=false`, four times per round.

## Why it is fair

- Every setup gets the same worlds (seeds 1, 2, 3, 4, 5), settings, window size, camera route, Java and memory limits.
  Settings that are not about the test stay at Minecraft's defaults.
- Java options are the official launcher's, except for our client and its mods without ours on 1.21.11. Those get the ones our packs
  come with, which clean up memory another way (ZGC), so the test shows what players of our packs get. Part of the difference to the
  other setups comes from that. `--same-java` gives everyone the launcher's options instead, as in results that have no line about Java options.
- Windows can run a program on slow processor cores while its window is not in front. The test asks Windows for full speed for
  every setup, and `results.md` says if that worked. The FPS rows also get a warning if the game was not in front.
- Fabulously Optimized keeps its own mods, mod settings and resource packs, but not its video settings. It ships with a render
  distance of 8 and fewer effects, so it would draw a simpler picture than the others. Players who keep its settings get more
  FPS than this test shows. All setups use the same Fabric Loader version, also where the pack names an older one.
- Every launch makes a new world with fresh mod settings. One launch per setup does not count, so nobody pays for filling caches.
  The world it made stays in the list of worlds, because the game skips an empty list.
- All settings except the seed are picked as soon as the Create World screen opens. The screen starts with the seed of the
  round instead of a random one, so every setup makes the same world. A result only counts if that world has the settings
  that were picked.
- The order changes each round, only one game runs at a time, and the table shows the lowest and highest value too.
- Mods and the game are official downloads with fixed versions, and are checked by checksum wherever the publisher gives one.

What it does not tell you: Normal Minecraft here includes Fabric Loader, so its start takes a little longer than without
it. The test is offline singleplayer, so it says nothing about servers, and results only count for the computer they ran on.
A computer without a graphics card draws with the processor, so its FPS means nothing for a real PC.

## For developers

```
cd benchmark/mod && ./gradlew build && cd ..       # needs Java 25
java Bench.java --client 26.4.1=../mc26/build/libs/<jar> --client 1.21.11=../mc1.21.11/build/libs/<jar>
```

Other options: `--versions 26.4.1`, `--setups normal,sodium,vulkanmod,fabulously-optimized,mods,client,client-vulkanmod`, `--rounds 5`,
`--render-distance 12`, `--size 1280x720`, `--load-only` (skips FPS and memory), `--long-play <rounds>`, `--skip-first` (no uncounted launches), `--same-java`, `--jvm <option>`, `--note <text>`,
`--cache <folder>`. Without a graphics card, add `--jvm -Drenderpearl.vulkan.allowcpudevice=true`.
