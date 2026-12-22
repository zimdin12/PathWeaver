package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.pathweaver.search.AsyncSearch.Kind;
import dev.pathweaver.search.MobSearches;
import dev.pathweaver.search.SearchableNavigation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Spiders replace moveTo(Entity), so the hooks in {@link PathNavigationMixin} never see their chase. */
@Mixin(WallClimberNavigation.class)
abstract class WallClimberNavigationMixin {
    @WrapOperation(method = "moveTo(Lnet/minecraft/world/entity/Entity;D)Z", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ai/navigation/WallClimberNavigation;createPath(Lnet/minecraft/world/entity/Entity;I)Lnet/minecraft/world/level/pathfinder/Path;"))
    private Path pathweaver$moveToEntity(WallClimberNavigation self, Entity target, int reach, Operation<Path> vanilla,
                                         @Local(argsOnly = true) double speed) {
        SearchableNavigation navigation = (SearchableNavigation) this;
        return navigation.pathweaver$searches().during(Kind.MOVE_TO_ENTITY, speed, navigation.pathweaver$route(),
            () -> vanilla.call(self, target, reach));
    }

    @ModifyReturnValue(method = "moveTo(Lnet/minecraft/world/entity/Entity;D)Z", at = @At("RETURN"))
    private boolean pathweaver$acceptedForLater(boolean moving) {
        MobSearches searches = ((SearchableNavigation) this).pathweaver$searches();
        return searches.wasAnsweredLater() || moving;
    }
}
