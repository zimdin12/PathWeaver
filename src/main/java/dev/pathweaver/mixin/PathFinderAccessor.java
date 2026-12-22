package dev.pathweaver.mixin;

import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathFinder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PathFinder.class)
public interface PathFinderAccessor {
    @Accessor("maxVisitedNodes")
    int pathweaver$maxVisitedNodes();

    @Accessor("nodeEvaluator")
    NodeEvaluator pathweaver$evaluator();
}
