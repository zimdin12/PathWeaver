package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pathweaver.config.PathWeaverConfig;
import dev.pathweaver.search.SearchableNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * How villagers, piglins, frogs and other brain-driven mobs walk. Vanilla searches inside tryComputePath and
 * needs the route in the same breath, so the hooks sit just before it: while a worker is searching they return
 * early, the walk target stays in memory, and the brain asks again next tick.
 */
@Mixin(MoveToTargetSink.class)
abstract class MoveToTargetSinkMixin {
    @Unique private static final String PATHWEAVER$TRY = "Lnet/minecraft/world/entity/ai/behavior/MoveToTargetSink;tryComputePath(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/entity/ai/memory/WalkTarget;J)Z";

    @Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;)Z",
        at = @At(value = "INVOKE", target = PATHWEAVER$TRY), cancellable = true)
    private void pathweaver$waitBeforeStarting(ServerLevel level, Mob mob, CallbackInfoReturnable<Boolean> cir,
                                               @Local WalkTarget target) {
        if (pathweaver$shouldWait(mob, target)) cir.setReturnValue(false);
    }

    @Inject(method = "tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;J)V",
        at = @At(value = "INVOKE", target = PATHWEAVER$TRY), cancellable = true)
    private void pathweaver$waitBeforeTurning(ServerLevel level, Mob mob, long time, CallbackInfo ci,
                                              @Local WalkTarget target) {
        if (pathweaver$shouldWait(mob, target)) ci.cancel();
    }

    @Unique
    private static boolean pathweaver$shouldWait(Mob mob, WalkTarget target) {
        PathWeaverConfig config = PathWeaverConfig.get();
        if (!config.enabled || !config.villagerBrains) return false;
        PathNavigation navigation = mob.getNavigation();
        BlockPos asked = target.getTarget().currentBlockPosition();
        return ((SearchableNavigation) navigation).pathweaver$searches()
            .brainShouldWait(asked, () -> navigation.createPath(asked, 0));
    }

    @WrapOperation(method = "tryComputePath(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/entity/ai/memory/WalkTarget;J)Z",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;createPath(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/pathfinder/Path;"))
    private Path pathweaver$useWorkersRoute(PathNavigation navigation, BlockPos target, int reach, Operation<Path> vanilla) {
        Path ready = ((SearchableNavigation) navigation).pathweaver$searches().takeBrainRoute();
        return ready != null ? ready : vanilla.call(navigation, target, reach);
    }
}
