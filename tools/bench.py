"""Measure what PathWeaver is worth on a copy of a real modded server.

    python tools/bench.py C:/copy/of/server build/26.4.1/libs/pathweaver-0.10.0.jar [pairs]

One server runs with 1500 zombies chasing a fake player around a walled arena, and 300 other mobs, none of which
can die. PathWeaver is switched off and on in turn with /pathweaver reload, and each turn gives the time of 100
ticks. Both sides share the same mobs, the same memory and whatever else the computer is doing, and each "on" is
compared with the "off" next to it.

The folder needs launcher.jar (the Fabric server launcher), mods/ with Fabric API and Carpet, eula.txt, and no
PathWeaver jar. Use a copy: the tool writes server.properties, the PathWeaver settings and a world of its own.
"""
import json
import os
import random
import re
import shutil
import statistics
import subprocess
import sys
import time

ZOMBIES, OTHERS, WARM_UP = 1500, 300, 30
KINDS = ["villager", "bee", "cow", "sheep", "wolf", "piglin", "spider", "skeleton", "frog", "axolotl", "rabbit",
         "goat", "allay", "cat", "creeper", "iron_golem", "camel", "sniffer", "drowned", "fox"]
FLOOR, STAND = -60, -59
UNDER_TEST = "mods/pathweaver-under-test.jar"
PROPERTIES = """server-port=25799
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


def mobs():
    random.seed(7)

    def spot():
        return f"{random.choice([-32, -16, 0, 16, 32]) + random.randint(-5, 5)} {STAND} {random.randint(-34, 28)}"

    for _ in range(ZOMBIES):
        yield (f"summon zombie {spot()} {{PersistenceRequired:1b,Invulnerable:1b,"
               'Attributes:[{id:"minecraft:follow_range",base:64}]}')
    for i in range(OTHERS):
        yield f"summon {KINDS[i % len(KINDS)]} {spot()} {{PersistenceRequired:1b,Invulnerable:1b}}"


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


def turn(server, folder, number, enabled):
    """The times of 100 ticks with PathWeaver on or off: (mean, slowest 5%, searches on workers)."""
    with open(f"{folder}/config/pathweaver.json", "w") as f:
        json.dump({"configVersion": 4, "enabled": enabled}, f)
    state = server.answer("pathweaver reload", r"Settings read again. PathWeaver is (on|off)")
    if state != ("on" if enabled else "off"):
        sys.exit(f"asked for enabled={enabled}, but PathWeaver is {state}")
    searches = lambda: int(server.answer("pathweaver status", r"since the world started: (\d+)"))
    ticks = lambda: int(server.answer("time query gametime", r"The time is (\d+)"))
    before, begin = searches(), ticks()
    # Every zombie needs a new route when the player jumps to the next corner. Each turn has the same three jumps.
    corners = [(-34, -34), (34, -34), (34, 28), (-34, 28)]
    for jump in range(3):
        x, z = corners[(number + jump) % 4]
        server.say(f"tp Bench {x} {STAND} {z}")
        while ticks() < begin + 35 * (jump + 1):
            time.sleep(0.2)
    p95 = len(re.findall(r"P95: ", server.output()))
    mean = float(server.answer("tick query", r"verage time per tick: ([\d.]+) ?ms"))
    return mean, float(server.wait_for(r"P95: ([\d.]+) ?ms", p95)), searches() - before


def main():
    folder, jar, pairs = os.path.abspath(sys.argv[1]), sys.argv[2], int((sys.argv[3:] or ["12"])[0])
    shutil.copy(jar, f"{folder}/{UNDER_TEST}")
    shutil.rmtree(f"{folder}/bench-world", ignore_errors=True)
    with open(f"{folder}/server.properties", "w") as f:
        f.write(PROPERTIES)
    server = Server(folder)
    rows = []
    try:
        server.wait_for(r"Done \(")
        server.say(*arena())
        time.sleep(6)
        server.say(*mobs())
        time.sleep(WARM_UP)
        for pair in range(pairs):
            # off-on, then on-off, so that a slow drift favours neither side.
            on_first = pair % 2 == 1
            a, b = turn(server, folder, pair, on_first), turn(server, folder, pair, not on_first)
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
