package dev.pathweaver.mixin;

import dev.pathweaver.async.PathWeaverThread;
import dev.pathweaver.gate.CertifiedLandProviders;
import dev.pathweaver.gate.FabricLandPathRegistryLatch;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;

/**
 * Keeps workers out of Fabric's live path-type provider map, wherever Fabric keeps it.
 *
 * <p>Up to December 2026 the map lived in {@code LandPathTypeRegistry}; since then it lives in
 * {@code LandPathTypeRegistryImpl} and the API class only forwards. Both are named here and exactly
 * one of them holds the {@code Map.get}, so {@code require} is 0: a class that only forwards is not
 * an error. Whether the hook landed at all is checked by running a lookup on a worker when the server
 * starts ({@link FabricLandPathRegistryLatch#workerLookupIsIsolated}). If Fabric moves the map again,
 * pathfinding stays on the server thread instead of taking the server down.
 */
@Pseudo
@Mixin(targets = {
    "net.fabricmc.fabric.api.registry.LandPathTypeRegistry",
    "net.fabricmc.fabric.impl.content.registry.LandPathTypeRegistryImpl"
})
abstract class LandPathTypeLookupMixin {
    /**
     * Keep a worker out of the live provider map, without costing the server thread anything.
     *
     * <p>{@code getPathTypeProvider} is reached once per node from Fabric's node-type hook, in every
     * search on every thread. It used to carry a cancellable {@code @Inject} at HEAD, and a cancellable
     * inject allocates a {@code CallbackInfoReturnable} on every call, on every thread, including the
     * server thread's own synchronous searches that this hook has nothing to say about. Profiled in a
     * 317-mod client, that and the ThreadLocal read it made came to 10-30% of all synchronous search
     * time. Fabric's body is a single {@code PATH_TYPES.get(block)}, so the decision now sits on that
     * one call: a static redirect, no allocation, and a non-worker thread does exactly what Fabric does.
     */
    @Redirect(
        method = "getPathTypeProvider(Lnet/minecraft/world/level/block/Block;)Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$PathTypeProvider;",
        at = @At(value = "INVOKE",
            target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"),
        require = 0)
    private static Object pathweaver$keepWorkerOutOfLiveProviderMap(Map<?, ?> liveProviders, Object block) {
        // isWorker(), not searchRunsOffThread(): provider lookups happen in getPathType during the
        // search itself, never in the prologue the main thread runs on a worker's behalf. The
        // prologue only builds a PathfindingContext, which resolves no path types. If that ever
        // changes, this needs the destination-based check for the same reason the cache isolation
        // did -- a main-thread lookup would reach the live provider map on a worker's behalf.
        if (!PathWeaverThread.isWorker()) return liveProviders.get(block);
        FabricLandPathRegistryLatch.recordWorkerProviderLookupBypass();
        // Serve the frozen answer for certified blocks. Returning null here would mean "no rule
        // exists", which is the wrong answer once a mod has registered one, and is exactly how a
        // mob would be routed over a block the mod marked dangerous.
        return block instanceof Block b && CertifiedLandProviders.isCertified(b)
            ? CertifiedLandProviders.frozenProvider()
            : null;
    }
}
