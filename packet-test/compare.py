"""Compares a client's recorded packets with recordings of normal Minecraft.

    python3 compare.py ours.jsonl vanilla-1.jsonl vanilla-2.jsonl ...

Two runs of the normal game never match packet for packet, because key presses
land on different ticks. So several normal runs set the limits, and anything
outside them is reported. Exit code 1 means a difference was found.
"""
import bisect, collections, json, math, struct, sys

MOVES = {"move_player_pos", "move_player_pos_rot", "move_player_rot", "move_player_status_only"}
# Sent on every tick in a boat, so their number depends on how long the ride was
RIDES = {"move_vehicle", "paddle_boat"}
# Replies to the server or housekeeping: their moment depends on the network, not on the player.
LOOSE = {"keep_alive", "pong", "chunk_batch_received", "ping_request", "client_tick_end"}
# The one exception to "no payload channels", see CONTRIBUTING.md: our packs have AppleSkin, which announces these.
# Any other name, or one of these in any other payload, is still reported.
ALLOWED_CHANNELS = {b"appleskin:saturation", b"appleskin:exhaustion", b"appleskin:natural_regeneration"}
REGISTER = b"\x12minecraft:register"   # its length, then the name of the payload


def load(path):
    lines = [json.loads(l) for l in open(path)]
    return lines[0], lines[1:]


def rotation(e):
    raw = bytes.fromhex(e["data"])
    at = {"move_player_pos_rot": 24, "move_player_rot": 0}.get(e["name"])
    return None if at is None else struct.unpack_from(">ff", raw, at)


def described(e):
    """The packet's name, with the keys it says are down, or the action, such as starting to sprint."""
    raw = bytes.fromhex(e["data"])
    if e["name"] == "player_input": return f"player_input {raw[0]:07b}"
    if e["name"] == "player_command": return f"player_command {raw[-2]}"
    return e["name"]


def contents(e):
    """What a packet outside of play says. Runs that go in parallel use different ports, so the port is left out."""
    if e["name"] != "intention": return e["data"]
    raw = bytes.fromhex(e["data"])
    return (raw[:-3].replace(str(int.from_bytes(raw[-3:-1], "big")).encode(), b"PORT") + raw[-1:]).hex()


def without_allowed(payload):
    """The same payload without the channels our packs may announce. The rest stays as it was, also its order."""
    state, data = payload
    raw = bytes.fromhex(data)
    if state != "play" or not raw.startswith(REGISTER): return payload
    names = raw[len(REGISTER):].split(b"\0")
    return state, (REGISTER + b"\0".join(n for n in names if n not in ALLOWED_CHANNELS)).hex()


def lateness(path, events):
    """How many seconds behind the server the game shows others, from the fight against a moving target.

    A hit says where the player stood and looked, so the target was in that direction on their screen. This looks for
    the delay after which most hits meet the target on its real path.
    """
    step, stood, yaw, clicked, hits = None, None, 0, None, []
    for e in events:
        if "mark" in e: step = e["mark"]
        elif step == "duel" and e["side"] == "serverbound":
            raw, n = bytes.fromhex(e["data"]), e["name"]
            if n in ("attack", "interact"): clicked = e["t"]
            if n in MOVES | {"client_tick_end"}:
                if rotation(e): yaw = math.radians(rotation(e)[0])
                # The game hits before it moves, so a hit belongs to the place in the packet before
                if clicked and stood: hits.append((clicked, *stood, math.sin(yaw), math.cos(yaw)))
                clicked = None
                if "_pos" in n: stood = struct.unpack_from(">d8xd", raw)
    times = [t for t, _, _ in path]
    def met(late):
        count = 0
        for t, x, z, sin, cos in hits:
            _, tx, tz = path[max(0, bisect.bisect(times, t - late) - 1)]
            count += abs((tx - x) * cos + (tz - z) * sin) <= .3 * (abs(cos) + abs(sin))   # half the width of a player
        return count
    counts = {i / 100: met(i / 100) for i in range(150)}
    best = [d for d, c in counts.items() if c >= .97 * max(counts.values())]
    return len(hits), sum(best) / len(best)


def summarise(path):
    info, events = load(path)
    out = [e for e in events if e.get("side") == "serverbound"]
    r = {"path": path, "info": info}
    # custom_payload during play, such as a mod announcing its channels
    r["payloads"] = {(e["state"], e["data"]) for e in out if e["name"] == "custom_payload"}
    r["late"] = lateness(info["target"], events) if info.get("target") else None
    r["join"] = {}   # by step, because a server can also send the player to another one later
    r["steps"], r["order"], r["per_tick"] = {}, set(), collections.Counter()
    r["tick_gaps"], r["angles"] = [], []
    r["teleports"] = r["answers"] = 0
    step, tick, last_tick, last_rot, place = "join", [], None, None, False
    for e in events:
        if "mark" in e:
            if not e["mark"].startswith("closed"):
                step, last_rot = e["mark"], None
            continue
        if e["side"] == "clientbound":
            if e["name"] == "player_position":
                last_rot = None; r["teleports"] += 1
            continue
        n = e["name"]
        if e["state"] != "play":
            if n not in ("keep_alive", "pong"):
                r["join"].setdefault(step, []).append((e["state"], n, contents(e)))
            last_tick = None
            continue
        if n == "client_tick_end":
            for a, b in zip(tick, tick[1:]):
                r["order"].add((a, b))
            for k, c in collections.Counter(tick).items():
                r["per_tick"][k] = max(r["per_tick"][k], c)
            moves = sum(k in MOVES for k in tick)
            r["per_tick"]["any movement packet"] = max(r["per_tick"]["any movement packet"], moves)
            if last_tick is not None and step not in ("join", "end"):
                r["tick_gaps"].append(e["t"] - last_tick)
            last_tick, tick = e["t"], []
        elif n == "accept_teleportation":
            # The answer leaves when the teleport arrives, not with the tick, so it says nothing about the order inside one.
            # 1.21.11 only answers with a number, and sends the new place right after it as a move.
            r["answers"] += 1; place = len(e["data"]) <= 10
        elif n not in LOOSE:
            if not (place and n in MOVES): tick.append(n)
            place = False
        c = r["steps"].setdefault(step, collections.Counter())
        c[n] += 1
        rot = rotation(e) if n in MOVES else None
        if rot:
            if last_rot and step in ("look", "walk_look", "turn_swing", "turn_attack", "turn_use"):
                r["angles"] += [abs(rot[0] - last_rot[0]), abs(rot[1] - last_rot[1])]
            last_rot = rot
    # What each step sent, in order, ignoring movement, housekeeping and repeats
    r["flow"] = {}
    step = "join"
    for e in events:
        if "mark" in e:
            step = e["mark"] if not e["mark"].startswith("closed") else step
        elif e["side"] == "serverbound" and e["state"] == "play" and e["name"] not in MOVES | RIDES | LOOSE | {"accept_teleportation"}:
            f = r["flow"].setdefault(step, [])
            if not f or f[-1] != described(e):
                f.append(described(e))
    g = sorted(r["tick_gaps"])
    r["rate"] = len(g) / sum(g) if g else 0
    # Packets of one tick leave together, so bunched-up ticks show as very short gaps.
    r["short"] = sum(x < .025 for x in g) / max(1, len(g))
    r["long"] = sum(x > .1 for x in g) / max(1, len(g))
    return r


STEP = .15 * (.5 * .6 + .2) ** 3 * 8   # degrees per mouse count at the default sensitivity


def off_grid(angles):
    """Share of turns that are not a whole number of mouse counts."""
    a = [x for x in angles if x > .01]
    return sum(abs(x / STEP - round(x / STEP)) > .05 for x in a) / max(1, len(a)), len(a)


def main(ours, *normal):
    o, vs = summarise(ours), [summarise(p) for p in normal]
    bad, ok = [], []
    def check(name, problems):
        (bad if problems else ok).append((name, problems))

    check("run finished", [] if o["info"]["finished"] else ["the client stopped or was disconnected"])
    check("same version", [] if all(v["info"]["version"] == o["info"]["version"] for v in vs) else ["versions differ"])
    p = []
    steps = dict.fromkeys(s for v in vs for s in v["steps"])
    for step in steps:
        # A recording that was not asked to play a step has nothing to say about it
        mine, normals = o["join"].get(step, []), [v["join"].get(step, []) for v in vs if step in v["steps"]]
        if mine in normals: continue
        for i in range(max(len(normals[0]), len(mine))):
            a = normals[0][i] if i < len(normals[0]) else None; b = mine[i] if i < len(mine) else None
            if a != b:
                p.append(f"{step}, packet {i}: normal {show(a)}, ours {show(b)}")
    check("joining: packets and contents", p)
    known = set().union(*(v["payloads"] for v in vs))
    check("custom payloads", [f"{s}: {text(d)}" for s, d in sorted(o["payloads"]) if without_allowed((s, d)) not in known])

    p = []
    for step in steps:
        if step in ("join", "end", "duel") or step.startswith("foe_"): continue   # whether a click hits a moving target depends on the moment
        mine, normals = o["steps"].get(step, {}), [v["steps"][step] for v in vs if step in v["steps"]]
        for n in sorted(set(mine).union(*normals)):
            if n in LOOSE | {"accept_teleportation"} or n in MOVES and n != "move_player_pos": continue
            if n in MOVES and step == "late_pack": continue   # the player walks for as long as the loading takes
            # Which kind of movement packet goes out depends on when a frame was drawn, so count them together.
            count = (lambda s: sum(s.get(m, 0) for m in MOVES)) if n in MOVES else (lambda s: s.get(n, 0))
            c = [count(v) for v in normals]
            got = count(mine)
            # Digging swings on every tick, and a dead player asks for a new life on every tick until the server answers
            slack = max(3, .15 * max(c)) if n in MOVES | RIDES or n in ("swing", "punch", "client_command") else 0
            if not min(c) - slack <= got <= max(c) + slack:
                p.append(f"{step}: {"movement" if n in MOVES else n} sent {got} times, normal {min(c)} to {max(c)}")
    check("packets sent per action", p)
    check("packet order per action", [
        f"{s}: ours {f}, normal {vs[0]['flow'].get(s)}" for s, f in o["flow"].items()
        if s not in ("join", "end", "duel") and not s.startswith("foe_") and f not in [v["flow"].get(s) for v in vs]])
    # Only a pair seen reversed in normal play and never this way round is a real order change.
    normal_order = set().union(*(v["order"] for v in vs))
    check("order inside a tick", [f"{a} before {b}, normal game only does the reverse"
                                  for a, b in sorted(o["order"] - normal_order) if (b, a) in normal_order])
    # The last teleport can come too late for its answer to be in the recording
    check("answers to teleports", [] if 0 <= o["teleports"] - o["answers"] <= 1 else [f"{o['answers']} answers to {o['teleports']} teleports"])
    peak = {k: max(v["per_tick"][k] for v in vs) for v in vs for k in v["per_tick"]}
    check("packets in one tick", [f"{k}: {c}, normal at most {peak.get(k, 0)}"
                                  for k, c in o["per_tick"].items() if c > peak.get(k, 0) and k in peak])
    p = []
    # A recording that only joined has too few ticks to say what is usual
    timed = [v for v in vs if 2 * len(v["tick_gaps"]) > max(len(w["tick_gaps"]) for w in vs)]
    if abs(o["rate"] - 20) > max(.3, 2 * max(abs(v["rate"] - 20) for v in timed)):
        p.append(f"{o['rate']:.2f} ticks per second")
    # A busy computer alone bunches up to 6 of 100 ticks. A game that draws only 15 frames a second bunches a quarter of them.
    for k, room in (("short", .05), ("long", .02)):
        lim = max(v[k] for v in timed) * 1.5 + room
        if o[k] > lim: p.append(f"{o[k]:.1%} of ticks came too {'close together' if k == 'short' else 'far apart'}, limit {lim:.1%}")
    check("tick timing", p)
    (mine, n), turns = off_grid(o["angles"]), [off_grid(v["angles"]) for v in vs]
    theirs = max(t for t, _ in turns)
    check("mouse turn steps", [f"{mine:.0%} of {n} turns off the mouse grid, normal {theirs:.0%}"]
          if mine > theirs + .03 or n < 20 <= max(k for _, k in turns) else [])

    fights = [v["late"] for v in vs if v["late"]]
    if fights:
        (hits, late), fewest, usual = o["late"] or (0, 0), min(h for h, _ in fights), [l for _, l in fights]
        p = [] if hits >= fewest / 2 else [f"{hits} hits, normal at least {fewest}"]
        if not min(usual) - .1 <= late <= max(usual) + .1:
            p.append(f"others are shown {late:.2f} s late, normal {min(usual):.2f} to {max(usual):.2f} s")
        check("where a moving target is seen", p)

    if o["info"].get("server", "vanilla") != "vanilla":
        kinds = lambda r: collections.Counter(l.split(" failed ")[1].split(" (")[0] for l in r["info"]["alerts"])
        usual, p = [kinds(v) for v in vs], []
        for k, c in kinds(o).items():
            most = max(u[k] for u in usual)
            if c > most: p.append(f"{k}: {c} alerts, normal game at most {most}")
        check("anticheat alerts", p)

    print(f"{ours}: Minecraft {o['info']['version']}, {o['rate']:.2f} ticks/s, "
          f"{o['short']:.1%} short and {o['long']:.1%} long tick gaps; "
          + "normal: " + ", ".join(f"{v['rate']:.2f}/{v['short']:.1%}/{v['long']:.1%}" for v in vs))
    for n, _ in ok: print(f"  same       {n}")
    for n, ps in bad:
        print(f"  DIFFERENT  {n}")
        for q in ps[:12]: print(f"               {q}")
    return bool(bad)


def text(h): return "".join(chr(b) if 32 <= b < 127 else "." for b in bytes.fromhex(h))
def show(x): return "nothing" if x is None else f"{x[0]}/{x[1]} {text(x[2])[:90]!r}"


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))
