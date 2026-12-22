"""Measure what PathWeaver is worth on a copy of a real modded server.

    python tools/bench.py C:/copy/of/server build/26.4.1/libs/pathweaver-0.10.0.jar [pairs] [scene] [size]

The scenes, with the number of mobs at size 1:
  arena  1500 zombies chase a fake player around walls, with 300 other mobs. Needs Carpet
  city   1900 villagers in 484 houses, a bed and work for each, sent from work to the bells to bed and back
  hall   1000 villagers shut in trading cells, who see free beds they cannot reach
  siege  the city with 1000 villagers at night, and 1000 zombies hunting them
  farm   2000 zombies around caged villagers they can see and never reach

None of the mobs can die. PathWeaver is switched off and on in turn with /pathweaver reload, and each turn gives the time of 100
ticks. Both sides share the same mobs, the same memory and whatever else the computer is doing, and each "on" is
compared with the "off" next to it.

The folder needs launcher.jar (the Fabric server launcher), mods/ with Fabric API, eula.txt, and no
PathWeaver jar. Use a copy: the tool writes server.properties, the PathWeaver settings and a world of its own.
"""
import json
import os
import random
import re
import shutil
import socket
import statistics
import subprocess
import sys
import time

ZOMBIES, OTHERS, WARM_UP = 1500, 300, 30
KINDS = ["villager", "bee", "cow", "sheep", "wolf", "piglin", "spider", "skeleton", "frog", "axolotl", "rabbit",
         "goat", "allay", "cat", "creeper", "iron_golem", "camel", "sniffer", "drowned", "fox"]
FLOOR, STAND = -60, -59
UNDER_TEST = "mods/pathweaver-under-test.jar"
PROPERTIES = """server-port={port}
server-ip=127.0.0.1
online-mode=false
level-name=bench-world
level-type=flat
pause-when-empty-seconds=0
spawn-monsters=false
generate-structures=false
view-distance=8
simulation-distance=8
max-tick-time=-1
difficulty=normal
"""


def arena():
    walls = [-24, -8, 8, 24]
    yield from ["forceload add -48 -48 48 48", "gamerule spawn_mobs false", "gamerule advance_time false",
                "time set midnight", "gamerule mob_drops false", "gamerule max_entity_cramming 0",
                "gamerule mob_griefing false", "kill @e[type=!player]", f"fill -40 {FLOOR} -40 40 {FLOOR} 40 stone"]
    yield from (f"fill {x} {FLOOR} -36 {x} {FLOOR + 3} 36 stone" for x in walls)
    yield from (f"fill {x} {STAND} -2 {x} {FLOOR + 3} 2 air" for x in walls)
    yield from [f"fill 30 {FLOOR} 30 38 {FLOOR} 38 water", "carpet commandPlayer true",
                f"player Bench spawn at 0 {STAND} 0 facing 0 0", "gamemode survival Bench",
                "effect give Bench resistance 9999 255 true", "effect give Bench regeneration 9999 255 true"]


def mobs(size):
    random.seed(7)

    def spot():
        return f"{random.choice([-32, -16, 0, 16, 32]) + random.randint(-5, 5)} {STAND} {random.randint(-34, 28)}"

    for _ in range(int(ZOMBIES * size)):
        yield (f"summon zombie {spot()} {{PersistenceRequired:1b,Invulnerable:1b,"
               'Attributes:[{id:"minecraft:follow_range",base:64}]}')
    for i in range(int(OTHERS * size)):
        yield f"summon {KINDS[i % len(KINDS)]} {spot()} {{PersistenceRequired:1b,Invulnerable:1b}}"


HOUSES, STREET = 22, 9
FLAT_LAND = ["gamerule spawn_mobs false", "gamerule advance_time false", "gamerule mob_drops false",
             "gamerule max_entity_cramming 0", "gamerule mob_griefing false", "time set 2000"]
UNHURT = 'PersistenceRequired:1b,active_effects:[{id:"minecraft:resistance",amplifier:4,duration:999999}]'
WORK = ["composter", "lectern", "smoker", "barrel", "loom", "grindstone"]


def ground(end):
    """The flat world's grass is one block lower than where the scenes stand."""
    for z in range(-16, end, 100):
        yield f"fill -16 {FLOOR} {z} {end} {FLOOR} {min(z + 99, end)} stone"


def city():
    """Houses with a door, four beds and four places to work, so that everybody can have one."""
    yield from ["forceload add -16 -16 207 207", *ground(207), *FLAT_LAND]
    for i in range(HOUSES * HOUSES):
        x, z = i % HOUSES * STREET, i // HOUSES * STREET
        yield f"fill {x} {STAND} {z} {x + 6} {STAND + 3} {z + 6} oak_planks"
        yield f"fill {x + 1} {STAND} {z + 1} {x + 5} {STAND + 2} {z + 5} air"
        yield f"setblock {x + 3} {STAND} {z} oak_door[facing=south,half=lower]"
        yield f"setblock {x + 3} {STAND + 1} {z} oak_door[facing=south,half=upper]"
        for bed in (x + 1, x + 5):
            yield f"setblock {bed} {STAND} {z + 4} white_bed[facing=south,part=foot]"
            yield f"setblock {bed} {STAND} {z + 5} white_bed[facing=south,part=head]"
            yield f"setblock {bed} {STAND} {z + 2} white_bed[facing=north,part=foot]"
            yield f"setblock {bed} {STAND} {z + 1} white_bed[facing=north,part=head]"
        for n, place in enumerate([(x + 2, z + 5), (x + 3, z + 5), (x + 4, z + 5), (x + 7, z + 3)]):
            yield f"setblock {place[0]} {STAND} {place[1]} {WORK[(i + n) % len(WORK)]}"
        if i % 12 == 0:
            yield f"setblock {x + 7} {STAND} {z + 7} bell"


def hall():
    """Traders in cells of one block with their work next to them, and free beds behind a wall."""
    yield from ["forceload add -16 -16 111 111", *ground(111), *FLAT_LAND]
    yield f"fill 0 {STAND} 0 96 {STAND + 1} 96 stone"
    for i in range(32 * 32):
        x, z = i % 32 * 3 + 1, i // 32 * 3 + 1
        yield f"fill {x} {STAND} {z} {x} {STAND + 1} {z} air"
        yield f"setblock {x + 1} {STAND} {z} {WORK[i % len(WORK)]}"
    for x in range(0, 96, 3):
        yield f"setblock {x} {STAND} 104 white_bed[facing=south,part=foot]"
        yield f"setblock {x} {STAND} 105 white_bed[facing=south,part=head]"


def traders(count):
    for i in range(count):
        yield f"summon villager {i % 32 * 3 + 1} {STAND} {i // 32 * 3 + 1} {{{UNHURT}}}"


def people(kind, count):
    random.seed(7)
    for _ in range(count):
        x, z = random.randrange(HOUSES) * STREET + 8, random.randrange(HOUSES * STREET)
        yield f"summon {kind} {x} {STAND} {z} {{{UNHURT}}}"


def farm():
    yield from ["forceload add -16 -16 143 143", *ground(143), *FLAT_LAND, "time set midnight"]
    for x in range(8, 128, 16):
        for z in range(8, 128, 16):
            yield f"fill {x - 1} {STAND} {z - 1} {x + 1} {STAND + 2} {z + 1} oak_fence"
            yield f"fill {x} {STAND} {z} {x} {STAND + 1} {z} air"
            yield f"summon villager {x} {STAND} {z} {{NoAI:1b,{UNHURT}}}"


def hunters(count):
    random.seed(7)
    for _ in range(count):
        yield f"summon zombie {random.choice(range(0, 128, 16)) + random.randrange(4)} {STAND} {random.randrange(128)} {{{UNHURT}}}"


def chase(server, number, wait):
    """The player jumps to the next corner three times, so every zombie needs a new route."""
    corners = [(-34, -34), (34, -34), (34, 28), (-34, 28)]
    for jump in range(3):
        x, z = corners[(number + jump) % 4]
        server.say(f"tp Bench {x} {STAND} {z}")
        wait(35)


def day(server, number, wait):
    """Everybody goes to the next place of the day: work, the bells, bed."""
    hours = [2000, 9000, 13000]
    server.say(f"time set {hours[number % 3]}")
    wait(60)
    server.say(f"time set {hours[(number + 1) % 3]}")
    wait(105)


# scene: (the place, its mobs, what happens in a turn, seconds to settle)
SCENES = {
    "arena": (arena, lambda size: mobs(size), chase, WARM_UP),
    "city": (city, lambda size: people("villager", int(1900 * size)), day, 60),
    "hall": (hall, lambda size: traders(int(1000 * size)), lambda server, number, wait: wait(105), 40),
    "siege": (city, lambda size: ["time set midnight", *people("villager", int(1000 * size)), *people("zombie", int(1000 * size))],
              lambda server, number, wait: wait(105), 30),
    "farm": (farm, lambda size: hunters(int(2000 * size)), lambda server, number, wait: wait(105), 20),
}


class Server:
    def __init__(self, folder):
        self.log = f"{folder}/bench.log"
        java = os.path.join(os.environ["JAVA_HOME"], "bin", "java")
        with open(self.log, "w") as out:
            self.process = subprocess.Popen([java, "-Xmx8G", "-jar", "launcher.jar", "nogui"], cwd=folder, text=True,
                                            stdin=subprocess.PIPE, stdout=out, stderr=subprocess.STDOUT)

    def output(self):
        with open(self.log, encoding="utf-8", errors="replace") as f:
            return f.read()

    def say(self, *commands):
        self.process.stdin.write("".join(c + "\n" for c in commands))
        self.process.stdin.flush()

    def answer(self, command, pattern):
        """Sends a command and waits for a new match of the pattern in the log."""
        seen = len(re.findall(pattern, self.output()))
        self.say(command)
        return self.wait_for(pattern, seen)

    def wait_for(self, pattern, seen=0):
        while True:
            found = re.findall(pattern, self.output())
            if len(found) > seen:
                return found[-1]
            if self.process.poll() is not None:
                sys.exit(f"the server stopped, see {self.log}")
            time.sleep(0.2)


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def settings(folder, enabled):
    os.makedirs(f"{folder}/config", exist_ok=True)
    with open(f"{folder}/config/pathweaver.json", "w") as f:
        json.dump({"configVersion": 4, "enabled": enabled}, f)


def turn(server, folder, number, enabled, play):
    """The times of the last 100 ticks with PathWeaver on or off: (mean, slowest 5%, searches on workers)."""
    settings(folder, enabled)
    state = server.answer("pathweaver reload", r"Settings read again. PathWeaver is (on|off)")
    if state != ("on" if enabled else "off"):
        sys.exit(f"asked for enabled={enabled}, but PathWeaver is {state}")
    searches = lambda: int(server.answer("pathweaver status", r"since the world started: (\d+)"))
    ticks = lambda: int(server.answer("time query gametime", r"time is (\d+)"))
    before = searches()

    def wait(count):
        until = ticks() + count
        while ticks() < until:
            time.sleep(0.2)

    play(server, number, wait)
    p95 = len(re.findall(r"P95: ", server.output()))
    mean = float(server.answer("tick query", r"verage time per tick: ([\d.]+) ?ms"))
    return mean, float(server.wait_for(r"P95: ([\d.]+) ?ms", p95)), searches() - before


def main():
    folder, jar, pairs = os.path.abspath(sys.argv[1]), sys.argv[2], int((sys.argv[3:] or ["12"])[0])
    build, fill, play, settle = SCENES[(sys.argv[4:] or ["arena"])[0]]
    size = float((sys.argv[5:] or ["1"])[0])
    shutil.copy(jar, f"{folder}/{UNDER_TEST}")
    shutil.rmtree(f"{folder}/bench-world", ignore_errors=True)
    with open(f"{folder}/server.properties", "w") as f:
        f.write(PROPERTIES.format(port=free_port()))
    # The number of workers is only read at the start, and a settings file from elsewhere may have changed it.
    settings(folder, True)
    server = Server(folder)
    rows = []
    try:
        server.wait_for(r"Done \(")
        server.say(*build())
        time.sleep(6)
        server.say(*fill(size))
        time.sleep(settle)
        if build is city:
            # A city where nobody can get into a house is a different and far slower place.
            housed = [int(n or 0) for n in (server.answer(f"execute if entity @e[type=villager{with_home}]",
                      r"Test (?:passed(?:. Count: (\d+))?|failed)")
                      for with_home in ('', ',nbt={Brain:{memories:{"minecraft:home":{}}}}'))]
            print(f"{housed[1]} of {housed[0]} villagers have a bed")
            if housed[1] < 0.9 * housed[0]:
                sys.exit("too few villagers moved in, so this would not measure a city")
        for pair in range(pairs):
            # off-on, then on-off, so that a slow drift favours neither side.
            on_first = pair % 2 == 1
            a, b = turn(server, folder, pair, on_first, play), turn(server, folder, pair, not on_first, play)
            on, off = (a, b) if on_first else (b, a)
            rows.append((off, on))
            print(f"pair {pair + 1:2}  off {off[0]:6.1f} ms (slowest 5% {off[1]:6.1f})  on {on[0]:6.1f} ms (slowest 5% "
                  f"{on[1]:6.1f})  {100 * (on[0] / off[0] - 1):+5.1f}%  searches: off {off[2]}, on {on[2]}", flush=True)
        alive = server.answer("execute if entity @e[type=!player]", r"Test passed. Count: (\d+)")
        server.say("stop")
        server.process.wait(120)
    finally:
        if server.process.poll() is None:
            server.process.kill()
            server.process.wait()
        os.remove(f"{folder}/{UNDER_TEST}")
    for title, i in (("mean tick", 0), ("slowest 5%", 1)):
        change = sorted(100 * (on[i] / off[i] - 1) for off, on in rows)
        print(f"{title}: off {statistics.median(o[i] for o, _ in rows):.1f} ms, on "
              f"{statistics.median(n[i] for _, n in rows):.1f} ms, median change {statistics.median(change):+.1f}% "
              f"({change[0]:+.1f}% to {change[-1]:+.1f}%), faster in {sum(c < 0 for c in change)} of {len(rows)} pairs, "
              f"{alive} mobs")


if __name__ == "__main__":
    main()
