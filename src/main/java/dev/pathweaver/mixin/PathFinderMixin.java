package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pathweaver.search.SearchWorker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathFinder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** prepare() and done() change the mob and getStart() reads it, so for a worker the server thread runs all three. */
@Mixin(PathFinder.class)
abstract class PathFinderMixin {
    private static final String FIND_PATH = "findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;";

    @WrapOperation(method = FIND_PATH, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/pathfinder/NodeEvaluator;prepare(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;)V"))
    private void pathweaver$alreadyPrepared(NodeEvaluator evaluator, PathNavigationRegion region, Mob mob,
                                            Operation<Void> vanilla) {
        if (!SearchWorker.isSearching()) vanilla.call(evaluator, region, mob);
    }

    @WrapOperation(method = FIND_PATH, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/pathfinder/NodeEvaluator;getStart()Lnet/minecraft/world/level/pathfinder/Node;"))
    private Node pathweaver$startReadBefore(NodeEvaluator evaluator, Operation<Node> vanilla) {
        return SearchWorker.isSearching() ? SearchWorker.start(evaluator) : vanilla.call(evaluator);
    }

    @WrapOperation(method = FIND_PATH, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/pathfinder/NodeEvaluator;done()V"))
    private void pathweaver$finishedLater(NodeEvaluator evaluator, Operation<Void> vanilla) {
        if (!SearchWorker.isSearching()) vanilla.call(evaluator);
    }
}
