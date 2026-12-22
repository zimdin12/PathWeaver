package dev.pathweaver.search;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.world.level.pathfinder.NodeEvaluator;

/**
 * Builds a second evaluator with the same settings, so a worker never shares one with the mob.
 *
 * <p>All or nothing. An evaluator from a mod is copied only when every setting it adds can be carried
 * over. Otherwise the copy would search by different rules, and the mob keeps vanilla's search instead.
 */
public final class EvaluatorCloner {
    /** How to build one class of evaluator. {@code argument} is the field its constructor wants, or null. */
    private record Recipe(Constructor<?> constructor, Field argument, List<Field> settings) { }

    private static final ClassValue<Recipe> RECIPES = new ClassValue<>() {
        @Override
        protected Recipe computeValue(Class<?> type) {
            try {
                return recipeFor(type);
            } catch (Throwable unreadable) {
                // An Error too: a field type from a mod that is not installed fails with NoClassDefFoundError.
                return null;
            }
        }
    };

    private EvaluatorCloner() { }

    public static boolean canCopy(Class<?> type) {
        return RECIPES.get(type) != null;
    }

    static NodeEvaluator copyOf(NodeEvaluator original) throws ReflectiveOperationException {
        Recipe recipe = RECIPES.get(original.getClass());
        NodeEvaluator copy = (NodeEvaluator) (recipe.argument == null
            ? recipe.constructor.newInstance()
            : recipe.constructor.newInstance(recipe.argument.get(original)));
        for (Field setting : recipe.settings) setting.set(copy, setting.get(original));
        copy.setCanPassDoors(original.canPassDoors());
        copy.setCanOpenDoors(original.canOpenDoors());
        copy.setCanFloat(original.canFloat());
        copy.setCanWalkOverFences(original.canWalkOverFences());
        return copy;
    }

    private static Recipe recipeFor(Class<?> type) throws ReflectiveOperationException {
        List<Field> fields = fieldsBelowNodeEvaluator(type);
        Constructor<?> constructor = null;
        Field argument = null;
        for (Constructor<?> candidate : type.getDeclaredConstructors()) {
            if (candidate.getParameterCount() != 1) continue;
            Class<?> wanted = candidate.getParameterTypes()[0];
            List<Field> matches = fields.stream()
                .filter(f -> f.getType() == wanted && Modifier.isFinal(f.getModifiers())).toList();
            if (matches.size() != 1) continue;
            if (constructor != null) return null; // two ways to build it: no telling which one was used
            constructor = candidate;
            argument = matches.getFirst();
        }
        if (constructor == null) constructor = type.getDeclaredConstructor();
        List<Field> settings = new ArrayList<>();
        for (Field field : fields) {
            boolean vanilla = field.getDeclaringClass().getName().startsWith("net.minecraft.");
            if (vanilla || field.equals(argument)) continue; // vanilla's others are per-search scratch space
            boolean plain = field.getType().isPrimitive() || field.getType().isEnum() || field.getType() == String.class;
            if (!plain || Modifier.isFinal(field.getModifiers())) return null;
            field.setAccessible(true);
            settings.add(field);
        }
        constructor.setAccessible(true);
        if (argument != null) argument.setAccessible(true);
        return new Recipe(constructor, argument, settings);
    }

    private static List<Field> fieldsBelowNodeEvaluator(Class<?> type) {
        return Stream.<Class<?>>iterate(type, level -> level != NodeEvaluator.class, Class::getSuperclass)
            .flatMap(level -> Stream.of(level.getDeclaredFields()))
            .filter(field -> !Modifier.isStatic(field.getModifiers())).toList();
    }
}
