package dev.pathweaver.search;

import java.util.Arrays;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Remembers, per 16-block section, when a block last changed shape. Server thread only.
 *
 * <p>Sections share slots by hash. A collision makes a route look changed when it is not, which costs one
 * recompute, and never the other way round.
 */
public final class TerrainClock {
    private static final int SLOTS = 1 << 14;

    private final long[] changedAt = new long[SLOTS];
    private long now;

    /** Everything recorded from here on counts as "after" this stamp. */
    public long stamp() {
        return now;
    }

    public void blockChanged(int world, int x, int y, int z) {
        changedAt[slot(world, x, y, z)] = ++now;
    }

    public boolean changedAlong(int world, Path route, long since) {
        for (int i = 0; i < route.getNodeCount(); i++) {
            Node node = route.getNode(i);
            if (changedAt[slot(world, node.x, node.y, node.z)] > since) return true;
        }
        return false;
    }

    public void clear() {
        Arrays.fill(changedAt, 0L);
        now = 0L;
    }

    private static int slot(int world, int x, int y, int z) {
        long section = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
        long mixed = (section ^ world * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        return (int) (mixed >>> 50);
    }
}
