package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pathweaver.search.SearchWorker;
import dev.pathweaver.search.SearchableNavigation;
import java.util.Map;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Mob.class)
abstract class MobMixin {
    @Shadow protected PathNavigation navigation;

    @WrapOperation(method = "serverAiStep()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;tick()V"))
    private void pathweaver$navigation(PathNavigation self, Operation<Void> vanilla) {
        pathweaver$steer(() -> vanilla.call(self));
    }

    @WrapOperation(method = "serverAiStep()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/control/MoveControl;tick()V"))
    @SuppressWarnings("rawtypes") // generic from 26.4 on
    private void pathweaver$moveControl(MoveControl self, Operation<Void> vanilla) {
        pathweaver$steer(() -> vanilla.call(self));
    }

    @WrapOperation(method = "serverAiStep()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/control/LookControl;tick()V"))
    private void pathweaver$lookControl(LookControl self, Operation<Void> vanilla) {
        pathweaver$steer(() -> vanilla.call(self));
    }

    @Unique
    private void pathweaver$steer(Runnable vanilla) {
        SearchableNavigation steering = (SearchableNavigation) navigation;
        steering.pathweaver$steering(true);
        try {
            vanilla.run();
        } finally {
            steering.pathweaver$steering(false);
        }
    }

    /** Workers read the costs copied when the search started. The mob's own may change at any time. */
    @WrapOperation(method = "getPathfindingMalus(Lnet/minecraft/world/level/pathfinder/PathType;)F",
        at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object pathweaver$copiedCost(Map<?, ?> costs, Object pathType, Operation<Object> vanilla) {
        return SearchWorker.isSearching() ? SearchWorker.pathCost(costs, pathType) : vanilla.call(costs, pathType);
    }
}
