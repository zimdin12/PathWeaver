# PathWeaver

A Fabric mod that moves mob pathfinding off Minecraft's server thread.

When a mob wants to go somewhere, Minecraft searches for a route on the same thread that runs the rest of the world. With many mobs those searches cause lag spikes. PathWeaver runs them on spare CPU threads and hands the route back, usually before the next game tick.

Runs on Minecraft 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1, with one file for all of them. It is only needed where the world runs: on the server, or in singleplayer.

## Will it help me?

Most of all in big cities: about 30% shorter ticks in a test city of 1,900 villagers. It helps when pathfinding is what slows your server down and a CPU core is free. [How to check with spark](docs/IS-IT-YOUR-BOTTLENECK.md) takes ten minutes. All our measurements are in [docs/PERFORMANCE.md](docs/PERFORMANCE.md).

## Do mobs behave the same?

They get the routes vanilla would find. The game tests compare both, block for block, in small scenes with every mob PathWeaver handles. Two differences remain:

- A mob usually sets off one tick (1/20 second) later. With busy workers it can be more, up to a second.
- Blocks are read while the world keeps running. If one changes in the middle of a search, the route is looked up again.

If a mob's AI looks for its route before the search is done, PathWeaver runs the normal search on the spot. No mob waits for an answer it needs now.

## Other mods

PathWeaver does not check your other mods. Their pathfinding changes run on its worker threads too, whether or not they were written for that. What it does about it:

- A search that throws an error is done again on the server thread. After three errors in a minute, all mobs that move the same way (all walking mobs, for example) stay there until a restart, and the log names the mods it suspects.
- Mobs whose mod brings its own path finder or navigation, or movement rules that cannot be copied exactly, are left alone.
- If another mod replaces the same piece of Minecraft code, the game may stop at startup and name both mods.
- Some mods' block rules look at the world to decide ("avoid this stove"). A search that meets one goes back to the server thread.

As with any mod, make a backup before you add it to a world you care about.

## Settings

In `config/pathweaver.json`, or in game with Mod Menu and Cloth Config.

| Setting | Default | |
|---|---|---|
| `enabled` | `true` | Off means normal Minecraft pathfinding. |
| `villagerBrains` | `true` | Also search for villagers, piglins and other brain-driven mobs. |
| `repathToleranceBlocks` | `0` | Keep a route when its target moved up to this far. Saves searches, but mobs may stop short. |
| `poolThreads` | `0` | Worker threads. 0 is one per four CPU threads. Needs a restart. |
| `maxInFlight` | `256` | Searches waiting or running at once. Beyond it, mobs search on the server thread. Needs a restart. |
| `workerFailureLimit` | `3` | Errors within a minute before a kind of search is switched off. 0 never does. |

## Commands

- `/pathweaver status` shows whether it is on, how many searches went to workers and what became of each.
- `/pathweaver mobs` lists the mobs that stay on the server thread, and why. For operators; can cause a short hitch.
- `/pathweaver reload` reads the settings file again. For operators.

## Building

Java 25. `./gradlew build` compiles and tests against the newest version, `./gradlew build runGameTest -Pmc=26.3` against another. The jar is the same whichever you pick. [DESIGN.md](DESIGN.md) explains how the mod works. [docs/RELEASING.md](docs/RELEASING.md) explains how to publish it on Modrinth.

MIT licence.
