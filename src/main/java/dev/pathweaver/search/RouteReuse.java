package dev.pathweaver.search;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

/** The "keep the route when the target barely moved" setting. Off unless the user raises it from 0. */
public final class RouteReuse {
    private RouteReuse() { }

    /** The target the current route still serves, or null when it needs a new search. */
    public static BlockPos stillFits(Question question, Path current, int currentReach, int tolerance) {
        if (tolerance <= 0 || current == null || current.isDone() || !current.canReach()
                || current.getEndNode() == null || currentReach != question.reachRange()) {
            return null;
        }
        Node end = current.getEndNode();
        BlockPos best = null;
        for (BlockPos target : question.targets()) {
            boolean near = current.getTarget().distManhattan(target) <= tolerance
                && new BlockPos(end.x, end.y, end.z).distManhattan(target) <= question.reachRange() + tolerance;
            if (near && (best == null || target.distManhattan(current.getTarget()) < best.distManhattan(current.getTarget()))) {
                best = target;
            }
        }
        return best;
    }
}
