package dev.pathweaver.mixin;

import dev.pathweaver.search.SearchWorker;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.FlyNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FlyNodeEvaluator.class)
abstract class FlyNodeEvaluatorMixin {
    /** Minecraft throws when two threads use one random source. */
    @Redirect(method = "iteratePathfindingStartNodeCandidatePositions(Lnet/minecraft/world/entity/Mob;)Ljava/lang/Iterable;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getRandom()Lnet/minecraft/util/RandomSource;"))
    private RandomSource pathweaver$ownRandom(Mob mob) {
        return SearchWorker.random(mob);
    }
}
