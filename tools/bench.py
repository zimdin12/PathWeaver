"""Compare tick times of PathWeaver jars on a copy of a real modded server.

    python tools/bench.py C:/copy/of/server 3 off old=C:/jars/pathweaver-old.jar new=build/26.4.1/libs/pathweaver-0.10.0.jar

The folder needs launcher.jar (the Fabric server launcher), mods/ with Fabric API and Carpet, eula.txt, and no
PathWeaver jar. Use a copy: the tool writes server.properties and a world of its own.

Each round runs every arm once and starts one arm further along, so no arm always goes first. An arm is a fresh
server with 1500 zombies chasing a fake player around a walled arena, and 300 other mobs. Every run checks which
PathWeaver was loaded. Close other programs, or at least compare the "other programs" column between arms.
"""
import ctypes
import os
import random
import re
import shutil
import statistics
import subprocess
import sys
import time

ZOMBIES, OTHERS, WARM_UP, SAMPLES, GAP = 1500, 300, 15, 8, 6
KINDS = ["villager", "bee", "cow", "sheep", "wolf", "piglin", "spider", "skeleton", "frog", "axolotl", "rabbit",
         "goat", "allay", "cat", "creeper", "iron_golem", "camel", "sniffer", "drowned", "fox"]
FLOOR, STAND = -60, -59
UNDER_TEST = "mods/pathweaver-under-test.jar"


def cpu_seconds(process=None):
    """Windows: seconds of CPU used by one process, or by the whole machine."""
    times = (ctypes.c_ulonglong * 4)()
    at = [ctypes.byref(times, 8 * i) for i in range(4)]
    if process:
        ctypes.windll.kernel32.GetProcessTimes(int(process._handle), *at)
        return (times[2] + times[3]) / 1e7
    ctypes.windll.kernel32.GetSystemTimes(*at[:3])  # idle, kernel including idle, user
    return (times[1] + times[2] - times[0]) / 1e7


def arena():
    walls = [-24, -8, 8, 24]
    yield from ["forceload add -48 -48 48 48", "gamerule spawn_mobs false", "gamerule advance_time false",
                "time set midnight", "gamerule mob_drops false", "gamerule max_entity_cramming 0",
                "kill @e[type=!player]", f"fill -40 {FLOOR} -40 40 {FLOOR} 40 stone"]
    yield from (f"fill {x} {FLOOR} -36 {x} {FLOOR + 3} 36 stone" for x in walls)
    yield from (f"fill {x} {STAND} -2 {x} {FLOOR + 3} 2 air" for x in walls)
    yield from [f"fill 30 {FLOOR} 30 38 {FLOOR} 38 water", "carpet commandPlayer true",
                f"player Bench spawn at 0 {STAND} 0 facing 0 0", "gamemode survival Bench",
                "effect give Bench resistance 9999 255 true", "effect give Bench regeneration 9999 255 true"]


def mobs():
    random.seed(7)
    spot = lambda: f"{random.choice([-32, -16, 0, 16, 32]) + random.randint(-5, 5)} {STAND} {random.randint(-34, 28)}"
    for _ in range(ZOMBIES):
        yield f'summon zombie {spot()} {{PersistenceRequired:1b,Attributes:[{{id:"minecraft:follow_range",base:64}}]}}'
    for i in range(OTHERS):
        yield f"summon {KINDS[i % len(KINDS)]} {spot()}"


def run(folder, name, jar):
    if os.path.exists(f"{folder}/{UNDER_TEST}"):
        os.remove(f"{folder}/{UNDER_TEST}")
    if jar:
        shutil.copy(jar, f"{folder}/{UNDER_TEST}")
    shutil.rmtree(f"{folder}/bench-world", ignore_errors=True)
    with open(f"{folder}/server.properties", "w") as f:
        f.write("server-port=25799\nserver-ip=127.0.0.1\nonline-mode=false\nlevel-name=bench-world\nlevel-type=flat\n"
                "pause-when-empty-seconds=0\nspawn-monsters=false\ngenerate-structures=false\nview-distance=8\n"
                "simulation-distance=8\nmax-tick-time=-1\ndifficulty=normal\n")
    log = f"{folder}/bench-{name}.log"
    java = os.path.join(os.environ["JAVA_HOME"], "bin", "java")
    with open(log, "w") as out:
        server = subprocess.Popen([java, "-Xmx8G", "-jar", "launcher.jar", "nogui"], cwd=folder, text=True,
                                  stdin=subprocess.PIPE, stdout=out, stderr=subprocess.STDOUT)

    def output():
        with open(log, encoding="utf-8", errors="replace") as f:
            return f.read()

    def say(commands):
        server.stdin.write("".join(c + "\n" for c in commands))
        server.stdin.flush()

    try:
        while "Done (" not in output():
            if server.poll() is not None:
                sys.exit(f"{name}: the server did not start, see {log}")
            time.sleep(1)
        say(arena())
        time.sleep(6)
        say(mobs())
        time.sleep(WARM_UP)
        mine, machine, began = cpu_seconds(server), cpu_seconds(), time.time()
        corners = [f"tp Bench {x} {STAND} {z}" for x, z in ((-34, -34), (34, -34), (34, 28), (-34, 28))]
        for i in range(SAMPLES):
            say([corners[i % 4]])
            time.sleep(GAP)
            say(["tick query"])
        cores = lambda seconds: seconds / (time.time() - began)
        used = cores(cpu_seconds(server) - mine)
        others = cores(cpu_seconds() - machine) - used
        time.sleep(1)
        say(["execute if entity @e[type=!player]", "stop"])
        server.wait(120)
    finally:
        if server.poll() is None:
            server.kill()
    text = output()
    loaded = re.findall(r"(?m)^\s*- pathweaver (\S+)", text)
    if bool(loaded) != bool(jar):
        sys.exit(f"{name}: expected {'a' if jar else 'no'} PathWeaver, the server loaded {loaded}")
    mean = [float(ms) for ms in re.findall(r"verage time per tick: ([\d.]+) ?ms", text)]
    p95 = [float(ms) for ms in re.findall(r"P95: ([\d.]+) ?ms", text)]
    alive = re.findall(r"Test passed. Count: (\d+)", text)[-1]
    print(f"{name:8} PathWeaver {loaded[0] if loaded else 'none':8} mobs {alive}  mean {statistics.mean(mean):6.1f} ms  "
          f"slowest 5% {statistics.mean(p95):6.1f} ms  server {used:4.1f} cores  other programs {others:4.1f} cores", flush=True)
    return statistics.mean(mean), statistics.mean(p95)


def main():
    folder, rounds, *arms = sys.argv[1:]
    arms = [(a.partition("=")[0], os.path.abspath(a.partition("=")[2]) if "=" in a else None) for a in arms]
    results = {name: [] for name, _ in arms}
    for i in range(int(rounds)):
        for name, jar in arms[i % len(arms):] + arms[:i % len(arms)]:
            results[name].append(run(os.path.abspath(folder), name, jar))
    for name, values in results.items():
        print(f"{name:8} median of {len(values)} rounds: mean tick {statistics.median(v[0] for v in values):.1f} ms, "
              f"slowest 5% {statistics.median(v[1] for v in values):.1f} ms")


if __name__ == "__main__":
    main()
