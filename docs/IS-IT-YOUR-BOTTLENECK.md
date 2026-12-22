# Is pathfinding your bottleneck?

PathWeaver only helps a server that spends its time looking for mob routes. Many slow servers are slow for another reason. This takes ten minutes and no restart.

1. Install [spark](https://modrinth.com/mod/spark). At your busiest hour, run `/spark profiler start --timeout 300`. An empty server at night tells you nothing.
2. Open the link it gives you and find `tickServer` under the server thread.
3. Under it, find the pathfinding frames, such as `PathNavigation.moveTo` and `PathNavigation.createPath`. They contain each other, so add up only the outermost ones.
4. Read their share of `tickServer`, not of the whole thread. The thread also sleeps, which makes every share of it look small.

| Share of `tickServer` | |
|---|---|
| Under 5% | Not your problem. PathWeaver will not help. |
| 5 to 15% | It can take the edge off lag spikes. Try it and compare. |
| Over 15% | This is what PathWeaver is for. |

The lines between these rows are judgement, not measurement.

You also need a free CPU core. On a machine with two CPU threads there is none, and PathWeaver says so in the log.

If it is something else, the same profile usually shows what: chunk generation, entity collisions in a crowded farm, long hopper lines, or one mod doing too much every tick.

Afterwards, profile again at the same time of day with the same players. `/pathweaver status` shows how many routes came from workers.
