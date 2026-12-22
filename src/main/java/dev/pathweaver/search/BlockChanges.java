package dev.pathweaver.search;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * The latest blocks that changed shape, so a route that was still on a worker at the time can be checked
 * against them when it arrives. Server thread only.
 */
public final class BlockChanges {
    /** A search is out for a tick or two. When more than this changes meanwhile, its route counts as changed. */
    static final int REMEMBERED = 256;

    private final Level[] levels = new Level[REMEMBERED];
    private final BlockPos[] positions = new BlockPos[REMEMBERED];
    private long count;

    public void add(Level level, BlockPos pos) {
        int slot = (int) (count++ % REMEMBERED);
        levels[slot] = level;
        positions[slot] = pos.immutable();
    }

    /** Changes added from here on are "since" this moment. */
    public long now() {
        return count;
    }

    /** Whether vanilla would have recomputed this route for a change since then, had the mob been walking it. */
    public boolean affect(Level level, Path route, Vec3 mob, long since) {
        if (count - since > REMEMBERED) return true;
        Node end = route.getEndNode();
        if (end == null) return false;
        // PathNavigation.shouldRecomputePath: as far from the middle of the way as the route is long.
        Vec3 middle = new Vec3((end.x + mob.x) / 2.0, (end.y + mob.y) / 2.0, (end.z + mob.z) / 2.0);
        for (long i = since; i < count; i++) {
            int slot = (int) (i % REMEMBERED);
            if (levels[slot] == level && positions[slot].closerToCenterThan(middle, route.getNodeCount())) return true;
        }
        return false;
    }

    public void clear() {
        Arrays.fill(levels, null);
        Arrays.fill(positions, null);
        count = 0L;
    }
}
