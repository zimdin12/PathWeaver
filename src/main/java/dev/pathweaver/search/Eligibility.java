package dev.pathweaver.search;

import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.SwimNodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** Which mobs can be searched for on a worker. */
public final class Eligibility {
    private Eligibility() { }

    /** Why this kind of navigation stays on the server thread, or null when it does not have to. */
    public static String reasonToStay(NodeEvaluator evaluator, PathFinder finder) {
        if (evaluator == null) return "does not use a block-by-block search";
        if (finder == null || finder.getClass() != PathFinder.class) return "has its own path finder";
        Class<?> type = evaluator.getClass();
        // Every vanilla evaluator is one of these two or extends one.
        if (!(evaluator instanceof WalkNodeEvaluator) && !(evaluator instanceof SwimNodeEvaluator)) {
            return "uses a mod's own movement rules";
        }
        return EvaluatorCloner.canCopy(type) ? null : "uses a mod's movement rules that cannot be copied";
    }
}
