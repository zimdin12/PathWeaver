package dev.pathweaver.mixin;

import dev.pathweaver.search.SearchWorker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Both of these ask the mob's attributes, which the server thread rebuilds as it reads them. */
@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeEvaluatorMixin {
    @Redirect(method = {
        "getNeighbors([Lnet/minecraft/world/level/pathfinder/Node;Lnet/minecraft/world/level/pathfinder/Node;)I",
        "getMobJumpHeight()D"
    }, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;maxUpStep()F"), require = 2)
    private float pathweaver$stepHeight(Mob mob) {
        return SearchWorker.stepHeight(mob);
    }

    @Redirect(method = "tryFindFirstGroundNodeBelow(III)Lnet/minecraft/world/level/pathfinder/Node;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getMaxFallDistance()I"))
    private int pathweaver$maxFallDistance(Mob mob) {
        return SearchWorker.maxFallDistance(mob);
    }
}
