"""Do mobs get where they are going as fast with PathWeaver as without it? A tick is also short when mobs stand still.

    python tools/chase_check.py build/26.4.1/libs/pathweaver-0.10.0.jar C:/some/scratch/folder [pairs per server]

Starts clean servers side by side. On each, five kinds of hunters start at one end of their own lane, and their prey
stands at the other end. PathWeaver is off and on in turn, with fresh mobs every round. Once a second it counts who
has arrived. It prints the mean time to arrive, with a hunter that never does counted as the whole round.

Rabbits and cows with nothing to hunt stroll in a pen next to that. Hunters ask for a new route all the time, which
hides a route that is broken from its first step. Strollers ask once and then follow it.
"""
import concurrent.futures
import json
import math
import os
import re
import shutil
import statistics
import sys
import time

import server_check

ROUND, HUNTERS, LENGTH, Y = 18, 12, 16, -59
# hunter: (prey, how far away it stands, where a wall is to walk around, water, extra data)
LANES = {"zombie": ("villager", 16, 9, False, ""), "drowned": ("villager", 9, 6, True, ""),
         "spider": ("iron_golem", 16, None, False, ""), "wolf": ("sheep", 16, None, False, ""),
         "rabbit": ("wolf", 16, None, False, ",RabbitType:99")}
STROLLERS, PEN = ["rabbit", "cow"], 70
SERVERS = ["26.1.2", "26.4.1"] * 3


def build():
    yield from ["forceload add 0 0 95 31", "time set midnight", "gamerule spawn_mobs false", "gamerule advance_time false",
                "gamerule max_entity_cramming 0", "gamerule mob_griefing false", "difficulty normal"]
    for i, (_, _, wall, water, _) in enumerate(LANES.values()):
        x = 1 + 11 * i
        yield f"fill {x} {Y} 1 {x + 10} {Y + 4} {LENGTH + 4} stone hollow"
        yield f"fill {x + 1} {Y + 1} 2 {x + 9} {Y + 4} {LENGTH + 3} {'water' if water else 'air'}"
        if wall:  # A fence: hunters only start when they see their prey.
            yield f"fill {x + 1} {Y + 1} {wall} {x + 7} {Y + 1} {wall} oak_fence"
    yield f"fill {PEN} {Y} 1 {PEN + 24} {Y + 4} 25 stone hollow"
    yield f"fill {PEN + 1} {Y + 1} 2 {PEN + 23} {Y + 4} 24 air"


def fresh_mobs():
    yield "kill @e[type=!player]"
    for i, (hunter, (prey, far, _, _, extra)) in enumerate(LANES.items()):
        x = 6 + 11 * i
        yield (f"summon {prey} {x} {Y + 1} {far + 1} {{NoAI:1b,PersistenceRequired:1b,active_effects:"
               '[{id:"minecraft:resistance",amplifier:4,duration:99999},{id:"minecraft:water_breathing",duration:99999}]}')
        for n in range(HUNTERS):
            yield (f"summon {hunter} {x - 3 + n % 6} {Y + 1} {2 + n // 6} {{Tags:[h],PersistenceRequired:1b{extra},"
                   'attributes:[{id:"minecraft:follow_range",base:40}]}')
    for n in range(2 * HUNTERS):
        x, z = pen_place(n)
        yield f'summon {STROLLERS[n % 2]} {x} {Y + 1} {z} {{Tags:[s],PersistenceRequired:1b,CustomName:"stroller{n}"}}'


def pen_place(n):
    return PEN + 4 + 5 * (n % 5) - 1, 5 + 4 * (n // 5)


def strolled(server):
    """How many strollers of each kind are more than a block from where they began."""
    server.say("execute as @e[tag=s] run data get entity @s Pos")
    time.sleep(1)
    places = {int(n): (float(x), float(z)) for n, x, z in
              re.findall(r"stroller(\d+) has the following entity data: \[([-\d.]+)d, [-\d.]+d, ([-\d.]+)d\]", server.output())}
    if len(places) != 2 * HUNTERS:
        raise RuntimeError(f"found {len(places)} strollers")
    moved = [0, 0]
    for n, place in places.items():
        x, z = pen_place(n)
        moved[n % 2] += math.dist(place, (x + 0.5, z + 0.5)) > 1
    return moved


def arrived(server):
    """How many hunters of each kind are next to their prey."""
    pattern = r"Test passed(?:. Count: (\d+))?|Test failed"
    seen = len(re.findall(pattern, server.output()))
    server.say(*(f"execute if entity @e[type={hunter},tag=h,x={6 + 11 * i},y={Y + 1},z={lane[1] + 1},distance=..4]"
                 for i, (hunter, lane) in enumerate(LANES.items())))
    while len(found := re.findall(pattern, server.output())) < seen + len(LANES):
        time.sleep(0.02)
    return [int(n or 0) for n in found[seen:seen + len(LANES)]]


def play(server, folder, enabled):
    with open(f"{folder}/config/pathweaver.json", "w") as f:
        json.dump({"configVersion": 4, "enabled": enabled}, f)
    server.say("pathweaver reload")
    time.sleep(0.5)
    if re.findall(r"PathWeaver is (on|off)", server.output())[-1] != ("on" if enabled else "off"):
        raise RuntimeError("PathWeaver did not switch")
    searches = lambda: (server.say("pathweaver status"), time.sleep(0.3),
                        int(re.findall(r"since the world started: (\d+)", server.output())[-1]))[2]
    before = searches()
    server.say(*fresh_mobs())
    start = time.time()
    waiting, most = [0.0] * len(LANES), [0] * len(LANES)
    for second in range(1, ROUND + 1):
        time.sleep(max(0, start + second - time.time()))
        # The most so far: a hunter that is pushed back has still been there.
        most = [max(a, b) for a, b in zip(most, arrived(server))]
        waiting = [w + 1 - min(m, HUNTERS) / HUNTERS for w, m in zip(waiting, most)]
    return waiting, most, searches() - before, strolled(server)


def run(number, jar, scratch, pairs):
    game = SERVERS[number]
    folder = f"{scratch}/chase-{number}"
    server_check.install(folder, jar, server_check.CASES[game], 25750 + number)
    os.makedirs(f"{folder}/config", exist_ok=True)
    server = server_check.Server(folder, "chase.log")
    rows = []
    try:
        server.say(*build())
        time.sleep(3)
        for pair in range(pairs):
            order = [True, False] if (pair + number) % 2 else [False, True]
            result = {enabled: play(server, folder, enabled) for enabled in order}
            rows.append((game, result[False], result[True]))
    finally:
        problems = server.stop()
    return rows, problems


def main():
    jar, scratch, pairs = os.path.abspath(sys.argv[1]), sys.argv[2], int((sys.argv[3:] or ["1"])[0])
    with concurrent.futures.ThreadPoolExecutor(len(SERVERS)) as pool:
        results = list(pool.map(lambda n: run(n, jar, scratch, pairs), range(len(SERVERS))))
    rows = [row for r, _ in results for row in r]
    problems = [p for _, wrong in results for p in wrong]
    searches = [sum(row[side][2] for row in rows) for side in (1, 2)]
    print(f"{len(rows)} rounds each, {HUNTERS} hunters of a kind per round. Searches on workers: off {searches[0]}, on {searches[1]}")
    if searches[0] or not searches[1]:
        problems.append("off and on were not what they should be")
    for i, hunter in enumerate(LANES):
        off, on = ([row[side][0][i] for row in rows] for side in (1, 2))
        there = [sum(row[side][1][i] for row in rows) for side in (1, 2)]
        print(f"{hunter:8} arrived off {there[0]:3}, on {there[1]:3} of {HUNTERS * len(rows)}   mean time off "
              f"{statistics.mean(off):5.2f} s, on {statistics.mean(on):5.2f} s   rounds off "
              f"{min(off):.1f}-{max(off):.1f}, on {min(on):.1f}-{max(on):.1f}")
        if there[0] < HUNTERS * len(rows) / 2:
            problems.append(f"{hunter}: too few arrive even without PathWeaver, so this lane shows nothing")
        elif there[1] < 0.9 * there[0] or statistics.mean(on) > 1.15 * statistics.mean(off):
            problems.append(f"{hunter}: slower with PathWeaver")
    for i, kind in enumerate(STROLLERS):
        off, on = (sum(row[side][3][i] for row in rows) for side in (1, 2))
        print(f"strolling {kind}: left their place off {off}, on {on} of {HUNTERS * len(rows)}")
        if off < HUNTERS * len(rows) / 2:
            problems.append(f"{kind}: too few stroll even without PathWeaver, so this shows nothing")
        elif on < 0.75 * off:
            problems.append(f"{kind}: fewer stroll with PathWeaver")
    print("\n".join(["FAILED"] + problems) if problems else "passed")
    sys.exit(bool(problems))


if __name__ == "__main__":
    main()
