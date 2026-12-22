package dev.pathweaver.mixin;

import dev.pathweaver.search.SearchWorker;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@link OptionalMixins} adds this only when Lithium is installed. */
@Mixin(targets = "net.caffeinemc.mods.lithium.common.ai.pathing.PathNodeCache", remap = false)
abstract class LithiumPathNodeCacheMixin {
    /**
     * Lithium skips a whole chunk section when it holds nothing that slows mobs down, and counts the section's
     * blocks to know. Asking can bring those counts up to date, which only the server thread may do. A worker
     * is told "not safe to skip" and looks at the blocks one by one.
     */
    @Inject(method = "isSectionSafeAsNeighbor(Lnet/minecraft/world/level/chunk/LevelChunkSection;)Z",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void pathweaver$leaveCountsAlone(LevelChunkSection section, CallbackInfoReturnable<Boolean> cir) {
        if (SearchWorker.isSearching()) cir.setReturnValue(false);
    }
}
