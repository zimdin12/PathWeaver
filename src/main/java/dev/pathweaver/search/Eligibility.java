package dev.pathweaver.search;

import java.lang.reflect.Method;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.SwimNodeEvaluator;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** Which mobs can be searched for on a worker. */
public final class Eligibility {
    /** A mod's navigation with a createPath of its own may expect a finished route from vanilla's. */
    private static final ClassValue<Boolean> CHANGES_ROUTES = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (type.getName().startsWith("net.minecraft.")) return false;
            Method[] methods;
            try {
                methods = type.getDeclaredMethods();
            } catch (LinkageError unreadable) {
                return true; // it mentions a class from a mod that is not installed
            }
            for (Method method : methods) {
                if (Path.class.isAssignableFrom(method.getReturnType()) && method.getName().equals("createPath")) return true;
            }
            return get(type.getSuperclass());
        }
    };

    private Eligibility() { }

    static boolean changesRoutes(Class<?> navigation) {
        return CHANGES_ROUTES.get(navigation);
    }

    /** Why this kind of navigation stays on the server thread, or null when it does not have to. */
    public static String reasonToStay(PathNavigation navigation, NodeEvaluator evaluator, PathFinder finder) {
        if (changesRoutes(navigation.getClass())) return "uses a mod's navigation that changes routes itself";
        if (evaluator == null) return "does not use a block-by-block search";
        if (finder == null || finder.getClass() != PathFinder.class) return "has its own path finder";
        Class<?> type = evaluator.getClass();
        // Every vanilla evaluator is one of these two or extends one.
        if (!(evaluator instanceof WalkNodeEvaluator) && !(evaluator instanceof SwimNodeEvaluator)) {
            return "uses a mod's own movement rules";
        }
        return EvaluatorCloner.canCopy(type) ? null : "uses a mod's movement rules that cannot be copied";
    }
}
