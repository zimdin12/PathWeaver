**Lots of mobs, less lag.** Every time a mob wants to go somewhere, Minecraft stops the world for a moment to find it a route. With a crowd of mobs that adds up. PathWeaver finds those routes on spare CPU cores, so the rest of your world keeps moving.

## What you get

With 500 to 10,000 zombies chasing a player on a 219-mod server, ticks were about 4 to 12% shorter in our tests. The more of your server's time goes into mobs finding their way, the more you gain.

[Is pathfinding what slows your server down?](https://github.com/zimdin12/PathWeaver/blob/master/docs/IS-IT-YOUR-BOTTLENECK.md) shows you in ten minutes.

## Mobs stay the same

Mobs take the routes Minecraft would give them. Villagers may set off one tick (1/20 second) later. One known issue: a bee can forget its hive. The next update fixes that.

## Installing

| | |
|---|---|
| **Minecraft** | 26.1.1, 26.1.2, 26.2 and 26.3. Pick the file for your version. |
| **Needs** | Fabric, Fabric API, Java 25 |
| **Where** | On the server, or in your own game for singleplayer. Players who join do not need it. |

Put it in your mods folder and play. There is nothing to set up. It works best with a few CPU cores to spare.

## Works with other mods

It runs next to Lithium and has been used on packs of 200 to 371 mods. Other mods' changes to how mobs find their way run on the extra cores too, and mobs with their own special way of finding routes are left alone.

As with any mod, make a backup before you add it to a world you care about.

## Commands and settings

- `/pathweaver status` shows what it is doing.
- `/pathweaver mobs` lists which mobs it helps with.

Settings are in `config/pathweaver.json`, or in game with Mod Menu and Cloth Config. The defaults are fine for most servers.

Something odd? [Tell us](https://github.com/zimdin12/PathWeaver/issues) and add your log and mod list.

[Source code and full changelog](https://github.com/zimdin12/PathWeaver) - MIT licence
