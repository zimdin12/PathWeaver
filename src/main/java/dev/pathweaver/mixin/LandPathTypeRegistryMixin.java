package dev.pathweaver.mixin;

import dev.pathweaver.gate.CertifiedLandProviders;
import dev.pathweaver.gate.FabricLandPathRegistryLatch;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Publishes provider mutation before the live map changes. {@link LandPathTypeLookupMixin} keeps
 * workers out of that map.
 *
 * <p>At HEAD, not at the {@code Map.put}: Fabric API moved the map into an implementation class in
 * December 2026, and an injection that needs the {@code put} in this class crashed every server that
 * updated.
 *
 * <p>A static registration is certified instead of denied: every answer it can give is precomputed
 * here on the main thread and frozen, so the worker reads a table and the mod's code never runs
 * off-thread. That is not a proof of inertness — the signature shows only that the provider is not
 * handed the world, not that its answer is stable — so a certified provider is honoured above the
 * strict tier only. A dynamic registration does receive the world and denies unless an exact audit
 * covers it.
 */
@Mixin(LandPathTypeRegistry.class)
abstract class LandPathTypeRegistryMixin {
    @Inject(
        method = "register(Lnet/minecraft/world/level/block/Block;Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$StaticPathTypeProvider;)V",
        at = @At("HEAD"),
        require = 1,
        expect = 1)
    private static void pathweaver$beforeStaticProviderMutation(
            Block block, LandPathTypeRegistry.StaticPathTypeProvider provider, CallbackInfo ci) {
        // Certification runs before the live map is mutated, so a worker can never observe a block
        // that is registered but not yet frozen. If it cannot be completed the latch still denies,
        // because a partial table would answer some states and silently diverge on the rest.
        if (CertifiedLandProviders.certify(block, provider)) {
            // Certified, not proven inert: the signature shows the provider is not handed the world,
            // which is not the same as showing its answer cannot change. It may close over mutable
            // state, so the frozen table is an assumption about provider semantics and is honoured
            // above the strict tier only. The tier is applied at dispatch, because registration runs
            // before PathWeaver has loaded its config.
            FabricLandPathRegistryLatch.certifiedProviderRegistered();
        } else {
            FabricLandPathRegistryLatch.beforeProviderMutation();
        }
    }

    @Inject(
        method = "registerDynamic(Lnet/minecraft/world/level/block/Block;Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$DynamicPathTypeProvider;)V",
        at = @At("HEAD"),
        require = 1,
        expect = 1)
    private static void pathweaver$beforeDynamicProviderMutation(
            Block block, LandPathTypeRegistry.DynamicPathTypeProvider provider, CallbackInfo ci) {
        // A dynamic provider receives the world, so it normally denies. One exception is carried by an
        // exact audit proving the provider never loads the world or position it is handed, which makes
        // it precomputable like a static one.
        //
        // The tier is deliberately not read here. Mods register blocks from their own initializer,
        // which can run before PathWeaver has loaded its config -- Farmer's Delight does exactly that
        // -- so this would see the fail-closed default and deny whatever the operator had chosen. The
        // audit result is published instead, and the tier decides at dispatch.
        if (CertifiedLandProviders.certifyAuditedDynamic(block, provider)) {
            FabricLandPathRegistryLatch.auditedDynamicProviderRegistered();
            return;
        }
        FabricLandPathRegistryLatch.beforeProviderMutation();
    }
}
