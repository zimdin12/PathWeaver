package dev.pathweaver.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Adds the mixins for classes that only some installs have. Naming a missing class would warn in every log. */
public final class OptionalMixins implements IMixinConfigPlugin {
    @Override
    public List<String> getMixins() {
        List<String> present = new ArrayList<>();
        if (exists("net/fabricmc/fabric/impl/content/registry/LandPathTypeRegistryImpl")) {
            present.add("LandPathTypeRegistryImplMixin");
        }
        if (exists("net/caffeinemc/mods/lithium/common/ai/pathing/PathNodeCache")) {
            present.add("LithiumPathNodeCacheMixin");
        }
        return present;
    }

    private static boolean exists(String className) {
        return OptionalMixins.class.getClassLoader().getResource(className + ".class") != null;
    }

    @Override
    public void onLoad(String mixinPackage) { }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> mine, Set<String> others) { }

    @Override
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) { }

    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) { }
}
