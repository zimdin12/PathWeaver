package dev.pathweaver.search;

import dev.pathweaver.mixin.MobAccessor;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Vanilla's own search with everything it takes from the mob copied beforehand. Blocks are read live, from the
 * chunks collected here, so a block that changes during the search may be seen before or after the change.
 */
public final class PreparedSearch implements AsyncSearch.Job {
    private final Mob mob;
    private final Question question;
    private final float visitMultiplier;
    private final PathNavigationRegion region;
    private final NodeEvaluator evaluator;
    private final PathFinder finder;
    private final Map<PathType, Float> costs;
    final Node start;
    final Vec3 position;
    final BlockPos blockPosition;
    final AABB box;
    final float stepHeight;
    final int maxFallDistance;

    /** Server thread. */
    public PreparedSearch(Mob mob, NodeEvaluator original, int maxVisitedNodes, float visitMultiplier,
                          Question question) throws ReflectiveOperationException {
        this.mob = mob;
        this.question = question;
        this.visitMultiplier = visitMultiplier;
        position = mob.position();
        blockPosition = mob.blockPosition();
        box = mob.getBoundingBox();
        stepHeight = mob.maxUpStep();
        maxFallDistance = mob.getMaxFallDistance();
        region = regionAround(mob, question);
        evaluator = EvaluatorCloner.copyOf(original);
        finder = new PathFinder(evaluator, maxVisitedNodes);
        // Between prepare() and done() some evaluators change the mob's own path costs. The worker gets a copy
        // of the changed costs, and the mob gets its own back at once.
        Map<PathType, Float> own = copyOfCosts(mob);
        SearchWorker.preparing(true);
        try {
            evaluator.prepare(region, mob);
            start = evaluator.getStart(); // reads where the mob stands and whether it swims
            costs = copyOfCosts(costSource(mob));
        } finally {
            SearchWorker.preparing(false);
            restoreCosts(mob, own);
        }
    }

    /** The same blocks vanilla's createPath looks at. */
    public static PathNavigationRegion regionAround(Mob mob, Question question) {
        BlockPos center = question.above() ? mob.blockPosition().above() : mob.blockPosition();
        int radius = (int) (question.maxPathLength() + question.radiusOffset());
        return new PathNavigationRegion(mob.level(), center.offset(-radius, -radius, -radius),
            center.offset(radius, radius, radius));
    }

    @Override
    public Path search() {
        SearchWorker worker = (SearchWorker) Thread.currentThread();
        worker.begin(this);
        try {
            return finder.findPath(region, mob, question.targets(), question.maxPathLength(), question.reachRange(),
                visitMultiplier);
        } finally {
            worker.end();
        }
    }

    @Override
    public void release() {
        Map<PathType, Float> own = copyOfCosts(mob);
        try {
            evaluator.done();
        } finally {
            restoreCosts(mob, own);
        }
    }

    @Override
    public Class<?> evaluator() {
        return evaluator.getClass();
    }

    Float cost(Object pathType) {
        return costs.get(pathType);
    }

    /** Whose costs Mob.getPathfindingMalus reads: the vehicle's, when it lends them. */
    private static Mob costSource(Mob mob) {
        return mob.getControlledVehicle() instanceof Mob vehicle && ((MobAccessor) vehicle).pathweaver$lendsPathCosts()
            ? vehicle : mob;
    }

    private static Map<PathType, Float> copyOfCosts(Mob mob) {
        Map<PathType, Float> copy = new EnumMap<>(PathType.class);
        copy.putAll(((MobAccessor) mob).pathweaver$pathCosts());
        return copy;
    }

    private static void restoreCosts(Mob mob, Map<PathType, Float> own) {
        Map<PathType, Float> live = ((MobAccessor) mob).pathweaver$pathCosts();
        if (live.equals(own)) return;
        live.clear();
        live.putAll(own);
    }
}
