# Packet test

Checks that the client sends servers the same packets as normal Minecraft, so that an optimization cannot get a player
flagged by accident. It starts a real server and a real game on your own machine, plays the same 26 actions through
keyboard and mouse events, records every packet and compares.

It never connects to anyone else's server, and it is not for hiding the client: the client truthfully tells servers
that it runs on Fabric.

## Run it

You need Linux with Python 3.12, Java 25 for the build, `xvfb`, `xdotool`, `x11-utils`, `imagemagick` and, without a
graphics card, `mesa-vulkan-drivers`. `LAB` is any folder outside this repository; the game files that land there belong
to Mojang.

```
python3 setup.py 26.4.1 LAB --mod ../mc26/build/libs/pneumono-*.jar

run() { python3 run.py --mc LAB/mc-26.4.1 --packets LAB/packets-26.4.1.json "$@"; }
run --out LAB/normal-1.jsonl                                           # about 90 seconds each
run --out LAB/normal-2.jsonl
run --out LAB/ours.jsonl --launch LAB/launch-ours-26.4.1.json
python3 compare.py LAB/ours.jsonl LAB/normal-1.jsonl LAB/normal-2.jsonl
```

- `--server LAB/grim-26.4.1.json` puts the [Grim](https://modrinth.com/plugin/grimac) anticheat on the server. Compare
  only recordings made with the same server.
- `--break double-ticks` or `--break late-attack` damages the packets on purpose. The comparison and Grim must
  complain, or they are not testing anything.
- `--more` adds 13 situations that need a bigger world: swimming, a ladder, ice and other special blocks, bridging, being
  hit, a bow, a shield, moving items in a chest, a boat, an elytra with a rocket, the End, and the two ways in which a big
  server moves players from its lobby to a game.
- `--rare` adds 20 situations that come up less often: being blown away by a wind charge, water that flows and bubbles,
  stairs, a low roof, bushes and powder snow, scaffolding, cows and a piston that push the player, a horse, a minecart,
  potion effects, a trident, an ender pearl, a crossbow, a spear, a sign, a bed, the creative inventory and the death screen.
- `--pack` gives the server its own resource pack, as many big servers have. The player accepts it while joining, and gets
  another one later while they walk.
- `--mobs` uses items on 19 kinds of mobs, such as villagers, piglins and allays. The game swings the arm at once if it
  expects the mob to take the item, and it works that out from its own copy of the mob.
- `--toggle` adds 13 situations with the sprint and sneak keys set to Toggle, such as opening the inventory, chatting and
  dying. Normal Minecraft gets them from its options. In our client the sprint toggle of
  `launch-ours-toggle-26.4.1.json` switches the same options on.
- `--always-sprint` holds the sprint key down from before joining until the end, and adds 17 situations for it, such as walls,
  eating, menus, being too hungry and dying. Our client does not press the key. It has to send the same with "Always sprint",
  which `launch-ours-always-26.4.1.json` switches on.
- `--crowd` adds a fight between dropped items, item displays, stained glass and thousands of particles. Without a graphics
  card the game gets slow there and bunches up ticks, so compare it with runs that draw the same way.
- `--duel` adds a fight against a player-like target that runs around the player at the edge of their reach, while the
  player moves and gets hit. From the hits, the comparison works out how late the game shows others. An anticheat on the
  server checks every hit too. With `--break late-targets` the game sees others half a second too late, and both must
  complain.
- `--foe` lets a second player join, who runs normal Minecraft on the cores of the other slot, and adds 12 fights between the
  two: trading hits, moving sideways, jumping, clicking fast, chasing and fleeing, pushing each other, shields and arrows.
- `--zoom` adds looking around while zoomed, which turns the camera in smaller steps than the normal game does.
- `--ping 50` makes the server seem 50 ms away. `--ping 80 --bad-connection` makes that 80 to 160 ms by chance, and lets nothing
  through for up to 0.8 seconds every few seconds.
- `--unfocused` adds 30 seconds with the window in the background, while the server drops the player from 6 blocks up every
  5 seconds.
- `--fps 15` limits the frame rate, and `--freeze 200` stops the game that many milliseconds while walking.
- `--only idle` tests just joining, in about 40 seconds. The game joins as soon as it has started. `--wait 12` gives it 12
  seconds to settle first, as with a player who picks a server from the menu.
- `--again` starts the game, closes it and plays in its second start. Our client then uses what the first one left for it: the
  classes that mods changed, and the archive of all classes that Java made after the game was gone.
- `LP_NO_RAST=1` in front of the command and `--fps 260` leave the picture empty. Without a graphics card, the game then
  makes about 100 frames a second instead of 36.
- `--slot 1` lets a second run go in parallel on its own pair of cores.

To test a whole pack, give `--mod` our jar and the pack's other mods. A run with `--launch LAB/launch-fabric-26.4.1.json` is
normal Minecraft with nothing but Fabric. Add it to the normal ones, because every Fabric client tells servers what it is
while joining.

GitHub makes this comparison for both versions, with the mods of the packs and in the second start of our client, on `main` and
on every pull request that changes the client. That is the "packets" check. The anticheat is left to runs by hand, for the
reasons below.

## Before a version goes out

Play the pack's exact files with the anticheat on the server. This takes about 15 minutes for each version of the game, and as
long again for normal Minecraft with the same options.

```
ours() { run --server LAB/grim-26.4.1.json --launch LAB/launch-ours-26.4.1.json --again "$@"; }
ours --out LAB/ours-1.jsonl --more --pack --duel
ours --out LAB/ours-2.jsonl --rare --mobs
ours --out LAB/ours-3.jsonl --only idle --foe
```

## What is compared

| Check | What would fail it |
|---|---|
| Joining | Different packets or contents while logging in, or while being moved to another server |
| Custom payloads | A mod announcing itself or its channels, except the three channels of AppleSkin (`ALLOWED_CHANNELS`) |
| Packets per action | A missing or extra attack, click, sprint or movement packet |
| Order | Packets in an order the normal game never uses, within an action or a tick |
| Keys and sprinting | Other keys down than in the normal game, or a sprint that starts or stops at another point |
| Teleports | A teleport of the server that gets two answers, or none |
| Packets in one tick | Several movements squeezed into one tick |
| Tick timing | Ticks that run fast, slow or in bursts |
| Mouse turns | Look angles a real mouse could not produce |
| Seeing others | The moving target of `--duel` shown earlier or later than in the normal game |

The normal game never sends exactly the same packets twice, because keys land on different ticks. So several normal
recordings set the limits. A change smaller than that spread is not noticed.

The answer to a teleport is left out of the order and the number of packets in a tick. It leaves when the teleport arrives, so
whether it comes before or after another packet of that tick is chance.

## Reading Grim's flags

`grim-26.4.1.json` prints every single flag. That is far more than server staff see: by default, Grim alerts staff about
timing and movement only after 100 flags within 5 minutes, and has no kick for them. `grim-default-26.4.1.json` keeps the
default settings, so it shows what staff would see. Servers can change these settings.

Normal Minecraft gets `Timer` flags too, mostly in the first seconds after joining, because the game then catches up on
missed ticks all at once. That uses up the leeway of the check, so a few more can follow while the player moves. A server
that freezes for a few seconds causes them as well. On a 4-core machine without a graphics card, this many runs were
flagged:

| | Runs | While joining | Later |
|---|---|---|---|
| Normal Minecraft 26.4.1 | 66 | 12 | 2 |
| Our client 26.4.1 | 74 | 35 | 3 |
| Normal Minecraft 1.21.11 | 83 | 36 | 7 |
| Our client 1.21.11 | 102 | 23 | 5 |

So give normal Minecraft as many runs as the client before blaming a change. Without a graphics card, `--size 160x90` keeps
the frame rate up. More `--ping` gives the check more leeway, so no ping is the strictest case.

On such a machine, most of what stops the game while joining is the software that stands in for a graphics card, drawing its
first pictures. `LP_NO_RAST=1`, `--fps 260` and `--wait 12` leave that out and come closest to a real PC. None of 8 joins
with normal Minecraft was flagged that way. If the client is flagged more often than that, look for a freeze that normal
Minecraft does not have. On 26.4.1 there were two: Lithium fills a table when the first block changes, and Sodium prepares
its shaders at the first picture.

Being blown away by a wind charge, as in `--rare`, gets one `AntiExplosion` and about 12 `Simulation` flags in normal
Minecraft too.

## Not covered

High frame rates on a real graphics card, server plugins, and other anticheats. One of those, Intave 15, was tried by hand on
a Paper server with its default settings, once with each version. It found nothing in the client that it does not also find
in normal Minecraft.
