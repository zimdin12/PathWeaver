package dev.pathweaver.mixin;

import dev.pathweaver.search.SearchWorker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(WalkNodeEvaluator.class)
abstract class WalkNodeEvaluatorMixin {
    // Both of these ask the mob's attributes, which the server thread rebuilds as it reads them.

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

    // Where the mob stands. It walks on while the worker searches, and these are read one after the other.

    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getX()D"))
    private double pathweaver$x(Mob mob) {
        return SearchWorker.position(mob).x;
    }

    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getY()D"))
    private double pathweaver$y(Mob mob) {
        return SearchWorker.position(mob).y;
    }

    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getZ()D"))
    private double pathweaver$z(Mob mob) {
        return SearchWorker.position(mob).z;
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Mob;blockPosition()Lnet/minecraft/core/BlockPos;"))
    private BlockPos pathweaver$blockPosition(Mob mob) {
        return SearchWorker.isSearching() ? BlockPos.containing(SearchWorker.position(mob)) : mob.blockPosition();
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Mob;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private AABB pathweaver$box(Mob mob) {
        return SearchWorker.box(mob);
    }
}
