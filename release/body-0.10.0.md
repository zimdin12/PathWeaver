When a mob wants to go somewhere, Minecraft searches for a route on the same thread that runs the rest of the world. With many mobs, those searches cause lag spikes. **PathWeaver runs them on spare CPU threads** and hands the route back, usually before the next game tick.

| | |
|---|---|
| **Runs on** | Fabric, Minecraft 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1. One file for all of them. |
| **Needs** | Java 25, Fabric API, and a CPU core to spare |
| **Install it** | On the server. In singleplayer, in your own game. Players who join do not need it. |

## What it does for you

On a 219-mod server with 1,500 zombies chasing a player and 300 other mobs, **a typical tick was about 6% shorter** with PathWeaver on. That is the median of 26 on/off comparisons, and 20 of them were faster. [Numbers and method](https://github.com/Zimdin12/PathWeaver/blob/master/docs/PERFORMANCE.md).

PathWeaver can only take away the time your server spends on finding routes. If that is a big part, you gain more. If it is almost none, you gain nothing.

It only helps if pathfinding is what slows you down. [How to check with spark](https://github.com/Zimdin12/PathWeaver/blob/master/docs/IS-IT-YOUR-BOTTLENECK.md) takes ten minutes. Chunk generation, hopper lines and crowded animal pens are different problems, and PathWeaver does nothing for them.

## Do mobs behave the same?

They get the routes Minecraft would find. The tests compare both, block for block, in small scenes with every mob PathWeaver handles. A mob usually sets off one tick (1/20 second) later. If its AI needs the route sooner, PathWeaver runs the normal search on the spot.

## Other mods

PathWeaver does not check your other mods. Their changes to pathfinding run on its worker threads too, whether or not they were written for that. So:

- a search that throws an error is done again on the server thread. After three errors in a minute, all mobs that move the same way (all walking mobs, for example) stay there until a restart. The log names the mods it suspects;
- mobs whose mod brings its own path finder or navigation, or movement rules that cannot be copied exactly, are left alone;
- if another mod replaces the same piece of Minecraft code, the game may stop at startup and name both mods.

An error it cannot see is still possible. **Keep backups**, as with any mod that changes how the server runs.

It works with Lithium, which speeds up each search. PathWeaver moves them to another thread.

## Settings and commands

`config/pathweaver.json`, or in game with Mod Menu and Cloth Config. The defaults are fine for most servers.

- `/pathweaver status` shows whether it is on, how many searches it moved, and what became of each.
- `/pathweaver mobs` lists the mobs it leaves alone, and why.
- `/pathweaver reload` reads the settings again.

If something looks wrong, set `enabled` to `false`, run `/pathweaver reload`, and see if it stops. Then please [report it](https://github.com/Zimdin12/PathWeaver/issues) with your log and mod list.

[Source, design and changelog](https://github.com/Zimdin12/PathWeaver) - MIT licence
