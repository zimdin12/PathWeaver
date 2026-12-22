package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pathweaver.search.SearchWorker;
import dev.pathweaver.search.SearchableNavigation;
import java.util.Map;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Mob.class)
abstract class MobMixin {
    @WrapOperation(method = "serverAiStep()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;tick()V"))
    private void pathweaver$markNavigationTick(PathNavigation navigation, Operation<Void> vanilla) {
        SearchableNavigation marked = (SearchableNavigation) navigation;
        marked.pathweaver$navigating(true);
        try {
            vanilla.call(navigation);
        } finally {
            marked.pathweaver$navigating(false);
        }
    }

    /** Workers read the costs copied when the search started. The mob's own may change at any time. */
    @WrapOperation(method = "getPathfindingMalus(Lnet/minecraft/world/level/pathfinder/PathType;)F",
        at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object pathweaver$copiedCost(Map<?, ?> costs, Object pathType, Operation<Object> vanilla) {
        return SearchWorker.isSearching() ? SearchWorker.pathCost(costs, pathType) : vanilla.call(costs, pathType);
    }
}
