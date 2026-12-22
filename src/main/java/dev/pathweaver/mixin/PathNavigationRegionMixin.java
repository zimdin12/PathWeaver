package dev.pathweaver.mixin;

import dev.pathweaver.search.SearchWorker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathNavigationRegion.class)
abstract class PathNavigationRegionMixin {
    /**
     * Asking a chunk for a block entity can remove one from the chunk's live map. Workers are told there is
     * none, which makes an open shulker box or a moving piston count as its plain block for that search.
     */
    @Inject(method = "getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;",
        at = @At("HEAD"), cancellable = true)
    private void pathweaver$noBlockEntitiesForWorkers(BlockPos pos, CallbackInfoReturnable<BlockEntity> cir) {
        if (SearchWorker.isSearching()) cir.setReturnValue(null);
    }
}
