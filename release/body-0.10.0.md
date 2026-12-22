**Lots of mobs, less lag.** Every time a mob wants to go somewhere, Minecraft stops the world for a moment to find it a route. In a big city or a horde that adds up. PathWeaver finds those routes on spare CPU cores, so the rest of your world keeps moving.

## What you get

| Our test worlds | Time per tick |
|---|---|
| **City** with 1,900 villagers | **about 30% shorter** |
| **City under attack**, 1,000 villagers and 1,000 zombies | **about 28% shorter** |
| Horde of 1,500 zombies chasing a player, with 219 mods | about 6% shorter |

The more your mobs walk around, the more you gain. Cities gain most: each time a door opens, the villagers nearby look for a new way. Mobs that are shut in or standing still hardly look for routes, so a trading hall runs the same as before.

[How we measured](https://github.com/Zimdin12/PathWeaver/blob/master/docs/PERFORMANCE.md) - [Is pathfinding what slows your server down?](https://github.com/Zimdin12/PathWeaver/blob/master/docs/IS-IT-YOUR-BOTTLENECK.md)

## Mobs stay the same

Same routes, same behavior. Our tests compare the routes with Minecraft's own, block for block, and check that zombies, wolves, spiders and rabbits reach their goal as quickly as without the mod. The only difference is that a mob may set off a moment later, usually one tick (1/20 second).

## Installing

| | |
|---|---|
| **Minecraft** | 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1, one file for all |
| **Needs** | Fabric, Fabric API, Java 25 |
| **Where** | On the server, or in your own game for singleplayer. Players who join do not need it. |

Put it in your mods folder and play. There is nothing to set up. It works best with a few CPU cores to spare.

## Works with other mods

- Made to run next to **Lithium**: Lithium makes each search faster, PathWeaver moves it out of the way. Use both.
- Tested on a server with 219 mods.
- Mobs with their own special way of finding routes are left alone.
- If another mod's code causes an error in a search, that mob gets its route the normal way. If it keeps happening, PathWeaver goes back to normal for that kind of mob and writes the likely cause in the log.

As with any mod, make a backup before you add it to a world you care about.

## Commands and settings

- `/pathweaver status` shows how many routes it has found for you.
- `/pathweaver mobs` lists the mobs it leaves alone, and why.
- `/pathweaver reload` reads the settings again.

Settings are in `config/pathweaver.json`, or in game with Mod Menu and Cloth Config. To compare for yourself, set `enabled` to `false` and run `/pathweaver reload`.

Something odd? [Tell us](https://github.com/Zimdin12/PathWeaver/issues) and add your log and mod list.

[Source code and full changelog](https://github.com/Zimdin12/PathWeaver) - MIT licence
