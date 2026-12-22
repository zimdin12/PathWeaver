package dev.pathweaver.mixin;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LandPathTypeRegistryMixinStructureTest {
    @Test void registryHooksDoNotDependOnWhereFabricKeepsItsMap() throws Exception {
        try (InputStream in = LandPathTypeRegistryMixinStructureTest.class
                .getResourceAsStream("/pathweaver.mixins.json")) {
            assertNotNull(in);
            var json = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                .getAsJsonObject();
            var names = json.getAsJsonArray("mixins").asList().stream().map(e -> e.getAsString()).toList();
            assertTrue(names.containsAll(List.of("LandPathTypeRegistryMixin", "LandPathTypeLookupMixin")), names::toString);
            assertTrue(json.get("required").getAsBoolean());
        }

        ClassNode node = read("LandPathTypeRegistryMixin.class");
        List<String> hooks = new ArrayList<>();
        for (MethodNode method : node.methods) {
            for (AnnotationNode annotation : annotations(method)) {
                if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) continue;
                Object selector = value(annotation, "method");
                Object at = value(annotation, "at");
                boolean cancellable = Boolean.TRUE.equals(value(annotation, "cancellable"));
                int require = (Integer) value(annotation, "require");
                int expect = (Integer) value(annotation, "expect");
                assertEquals(1, require);
                assertEquals(1, expect);
                hooks.add(selector + "|" + atValue(at) + "|" + cancellable);
            }
        }
        // Checked before the full set, so a lookup inject that comes back is named for what it costs
        // rather than reported as one more unexpected hook.
        List<String> lookupInjects = hooks.stream().filter(h -> h.startsWith("[getPathTypeProvider(")).toList();
        assertEquals(List.of(), lookupInjects,
            "the per-node provider lookup is an inject, which allocates a CallbackInfoReturnable on every call");
        assertEquals(Set.of(
            "[register(Lnet/minecraft/world/level/block/Block;Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$StaticPathTypeProvider;)V]|HEAD|false",
            "[registerDynamic(Lnet/minecraft/world/level/block/Block;Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$DynamicPathTypeProvider;)V]|HEAD|false"
        ), Set.copyOf(hooks));

        // The per-node lookup is a redirect on the one Map.get, never a cancellable inject: a
        // cancellable inject allocates a CallbackInfoReturnable per call, on every thread, per node.
        //
        // It names both of Fabric's layouts and requires neither: only one holds the map, and the
        // startup check, not the injector, decides whether the hook landed.
        ClassNode lookup = read("LandPathTypeLookupMixin.class");
        AnnotationNode mixin = lookup.invisibleAnnotations.stream()
            .filter(a -> a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")).findFirst().orElseThrow();
        assertEquals(List.of("net.fabricmc.fabric.api.registry.LandPathTypeRegistry",
            "net.fabricmc.fabric.impl.content.registry.LandPathTypeRegistryImpl"), value(mixin, "targets"));
        List<String> redirects = new ArrayList<>();
        for (MethodNode method : lookup.methods) {
            for (AnnotationNode annotation : annotations(method)) {
                if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Redirect;")) continue;
                assertEquals(0, (Integer) value(annotation, "require"));
                Object atRaw = value(annotation, "at");
                AnnotationNode at = atRaw instanceof List<?> l ? (AnnotationNode) l.get(0) : (AnnotationNode) atRaw;
                redirects.add(value(annotation, "method") + "|" + value(at, "value") + "|" + value(at, "target"));
            }
        }
        assertEquals(List.of(
            "[getPathTypeProvider(Lnet/minecraft/world/level/block/Block;)Lnet/fabricmc/fabric/api/registry/LandPathTypeRegistry$PathTypeProvider;]"
                + "|INVOKE|Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"
        ), redirects, "the per-node provider lookup must be decided on its Map.get, without a cancellable inject");
    }

    private static ClassNode read(String name) throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = LandPathTypeRegistryMixin.class.getResourceAsStream(name)) {
            assertNotNull(in, name);
            new ClassReader(in).accept(node, 0);
        }
        return node;
    }

    private static List<AnnotationNode> annotations(MethodNode method) {
        List<AnnotationNode> result = new ArrayList<>();
        if (method.visibleAnnotations != null) result.addAll(method.visibleAnnotations);
        if (method.invisibleAnnotations != null) result.addAll(method.invisibleAnnotations);
        return result;
    }

    private static Object value(AnnotationNode annotation, String key) {
        if (annotation.values == null) return null;
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (key.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        return null;
    }

    private static String atValue(Object at) {
        assertInstanceOf(List.class, at);
        Object first = ((List<?>) at).get(0);
        assertInstanceOf(AnnotationNode.class, first);
        return (String) value((AnnotationNode) first, "value");
    }
}
