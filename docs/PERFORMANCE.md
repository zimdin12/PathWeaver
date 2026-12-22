# What PathWeaver is worth, measured

**On a 219-mod server with 1,500 zombies chasing a player and 300 other mobs, ticks were 5 to 7% shorter with PathWeaver on.** Minecraft 26.1.2, PathWeaver 0.10.0, 22 December 2026.

| Run | Mean tick, off | Mean tick, on | Median change | Faster in |
|---|---|---|---|---|
| 1 | 50.2 ms | 46.4 ms | -6.6% | 10 of 12 pairs |
| 2 | 50.6 ms | 48.5 ms | -5.2% | 12 of 14 pairs |

The slowest 5% of ticks improved by a similar amount (-6.3% and -4.4%), but varied more: faster in 19 of 26 pairs. Single pairs ranged from 23% faster to 8% slower for the mean tick.

## How

[`tools/bench.py`](../tools/bench.py) runs one server and switches PathWeaver off and on every 105 ticks, with the same mobs in the same arena. The player jumps to another corner three times per turn, so every zombie needs a new route. Each "on" is compared with the "off" next to it. PathWeaver off sent no searches to workers, PathWeaver on about 730 per turn.

The computer has 32 CPU threads and was doing other work at the same time, which is why the pairs differ so much and why there are 26 of them.

## Why not more

In this arena most of the time goes into moving the mobs and keeping them from walking through each other. A profile of an older version in the same kind of arena put pathfinding at 6% of the tick. PathWeaver can only take away that share, and it takes nearly all of it.

Your server may have a larger share, or almost none. [Check it](IS-IT-YOUR-BOTTLENECK.md) before you expect anything.

## Not measured

Other Minecraft versions, small machines, and worlds where players built the farms. Versions before 0.10 were not compared with this one.
