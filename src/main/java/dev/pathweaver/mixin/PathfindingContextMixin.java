package dev.pathweaver.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.pathweaver.search.SearchWorker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.pathfinder.PathTypeCache;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PathfindingContext.class)
abstract class PathfindingContextMixin {
    /** The world's cache of block types is one unlocked array, so a worker's search gets its own. */
    @WrapOperation(method = "<init>(Lnet/minecraft/world/level/CollisionGetter;Lnet/minecraft/world/entity/Mob;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getPathTypeCache()Lnet/minecraft/world/level/pathfinder/PathTypeCache;"))
    private PathTypeCache pathweaver$ownCache(ServerLevel level, Operation<PathTypeCache> vanilla) {
        return SearchWorker.isForWorker() ? new PathTypeCache() : vanilla.call(level);
    }
}
