# What PathWeaver is worth, measured

**It depends on what the mobs do: about 30% off a busy city's tick, about 6% off a zombie crowd's, nothing in a trading hall.** Minecraft 26.1.2, PathWeaver 0.10.0, 22 December 2026.

## Cities and farms

Each row is a clean server with Fabric API and Lithium, and two or three of them ran at the same time. The change is the median of all off/on pairs.

| Scene | Mean tick, off | Mean tick, on | Median change | Range | Faster in |
|---|---|---|---|---|---|
| City, 1,900 villagers, run 1 | 96.6 ms | 62.6 ms | -35.5% | -52% to -16% | 9 of 9 |
| City, run 2 | 116.8 ms | 80.3 ms | -29.9% | -36% to 0% | 6 of 6 |
| City under attack, 1,000 villagers and 1,000 zombies | 70.6 ms | 50.5 ms | -28.4% | -37% to -16% | 9 of 9 |
| Farm, 2,000 zombies around prey they cannot reach | 21.9 ms | 20.0 ms | -4.3% | -13% to +4% | 8 of 9 |
| Trading hall, 1,000 villagers in cells | 28.6 ms | 28.3 ms | +1.4% | -18% to +15% | 3 of 9 |

The city has 484 houses with a door, four beds and four places to work each. In every turn its villagers are sent from work to the bells, to bed or back to work. In run 2, 1,858 of the 1,900 had a bed when the measurement began.

In a profile of the same city with 1,140 villagers, route searches took 41% of the server thread's time with PathWeaver off and 11% with it on. Most of them start when a door opens or closes: Minecraft then has every mob whose route passes nearby look for it again. The 11% that is left are those searches that start while another mob is being ticked, which PathWeaver leaves alone.

Villagers get to bed as before. Of 600 sent to bed, 487 slept after 300 ticks with PathWeaver off and 481 with it on, and 597 and 599 after 600 ticks (averages of four rounds each). Early on they are a few ticks behind: 302 against 280 after 200 ticks.

**What it does not help with:** villagers who can see free beds or work they cannot reach. A test city whose houses nobody could get into took 230 ms per tick with 950 villagers, against 26 ms with doors that work. Those searches stay on the server thread. Give villagers a way in, or remove the beds.

## A zombie crowd on a big modpack

**On a 219-mod server with 1,500 zombies chasing a player and 300 other mobs, a typical tick was about 6% shorter with PathWeaver on.** Minecraft 26.1.2, PathWeaver 0.10.0, 22 December 2026.

| Run | Mean tick, off | Mean tick, on | Median change | Faster in |
|---|---|---|---|---|
| 1 | 70.5 ms | 63.1 ms | -5.6% | 11 of 13 pairs |
| 2 | 83.5 ms | 72.3 ms | -8.8% | 9 of 13 pairs |
| Both | | | -5.7% | 20 of 26 pairs |

The slowest 5% of ticks were 8.6% shorter in the median pair, and shorter in 22 of 26. Single pairs ranged from 23% faster to 30% slower for the mean tick.

## How

[`tools/bench.py`](../tools/bench.py) measured all of these (`arena`, `city`, `siege`, `farm` and `hall`). It runs one server and switches PathWeaver off and on about every 105 ticks, with the same mobs in the same arena. The player jumps to another corner three times per turn, so every zombie needs a new route. Each "on" is compared with the "off" next to it. With PathWeaver off no search went to a worker, with it on about 700 per turn did.

The computer has 32 CPU threads and other programs were using about half of them, more in run 2 than in run 1. That is why single pairs differ so much and why there are 26.

## Why the crowd gains less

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
