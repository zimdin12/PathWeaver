# What PathWeaver is worth, measured

**On a 219-mod server with 1,500 zombies chasing a player and 300 other mobs, a typical tick was about 6% shorter with PathWeaver on.** Minecraft 26.1.2, PathWeaver 0.10.0, 22 December 2026.

| Run | Mean tick, off | Mean tick, on | Median change | Faster in |
|---|---|---|---|---|
| 1 | 70.5 ms | 63.1 ms | -5.6% | 11 of 13 pairs |
| 2 | 83.5 ms | 72.3 ms | -8.8% | 9 of 13 pairs |
| Both | | | -5.7% | 20 of 26 pairs |

The slowest 5% of ticks were 8.6% shorter in the median pair, and shorter in 22 of 26. Single pairs ranged from 23% faster to 30% slower for the mean tick.

## How

[`tools/bench.py`](../tools/bench.py) runs one server and switches PathWeaver off and on about every 105 ticks, with the same mobs in the same arena. The player jumps to another corner three times per turn, so every zombie needs a new route. Each "on" is compared with the "off" next to it. With PathWeaver off no search went to a worker, with it on about 700 per turn did.

The computer has 32 CPU threads and other programs were using about half of them, more in run 2 than in run 1. That is why single pairs differ so much and why there are 26.

## Why not more

In this arena most of the time goes into moving the mobs and keeping them from walking through each other. In a profile of PathWeaver 0.9 in a similar arena, pathfinding was 6% of the tick. PathWeaver can only take away that share.

Your server may have a larger share, or almost none. [Check it](IS-IT-YOUR-BOTTLENECK.md) before you expect anything.

## Do mobs still do as much?

A tick is also short when mobs stand still, so [`tools/chase_check.py`](../tools/chase_check.py) measures that: 12 hunters of each kind start at one end of a lane, their prey stands at the other end, and rabbits and cows stroll in a pen. 18 rounds with PathWeaver off and 18 with it on, half of them on Minecraft 26.1.2 and half on 26.4.1.

| | Arrived, off | Arrived, on | Mean time, off | Mean time, on |
|---|---|---|---|---|
| Zombie, around a fence | 216 of 216 | 216 of 216 | 6.4 s | 6.4 s |
| Drowned, under water around a fence | 128 of 216 | 130 of 216 | 12.2 s | 12.1 s |
| Spider | 182 of 216 | 183 of 216 | 6.0 s | 6.0 s |
| Wolf | 216 of 216 | 216 of 216 | 3.3 s | 3.3 s |
| Killer rabbit | 216 of 216 | 216 of 216 | 7.4 s | 7.6 s |

A hunter that did not arrive counts as 18 seconds. Of 216 strolling rabbits 166 left their place with PathWeaver off and 169 with it on, of 216 cows 172 and 162. An earlier build in which rabbits could not follow a route fails this test.

## Not measured

The time per tick on other Minecraft versions, small machines, and worlds that players built. Versions before 0.10 were not compared with this one.
