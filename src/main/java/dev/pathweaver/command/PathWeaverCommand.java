package dev.pathweaver.command;

import com.mojang.brigadier.CommandDispatcher;
import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.config.ConfigFile;
import dev.pathweaver.config.PathWeaverConfig;
import dev.pathweaver.search.Eligibility;
import dev.pathweaver.search.Outcome;
import dev.pathweaver.search.SearchableNavigation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/** {@code /pathweaver status}, {@code mobs} and {@code reload}. */
public final class PathWeaverCommand {
    private PathWeaverCommand() { }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Commands' own constant for this moved to another class in 26.4.
        Predicate<CommandSourceStack> operators = Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));
        dispatcher.register(Commands.literal("pathweaver")
            .then(Commands.literal("status").executes(context -> say(context.getSource(), status())))
            .then(Commands.literal("mobs").requires(operators)
                .executes(context -> say(context.getSource(), mobs(context.getSource().getLevel()))))
            .then(Commands.literal("reload").requires(operators)
                .executes(context -> say(context.getSource(), reload()))));
    }

    private static int say(CommandSourceStack source, List<String> lines) {
        for (String line : lines) source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    public static List<String> status() {
        PathWeaverRuntime runtime = PathWeaverRuntime.get();
        List<String> lines = new ArrayList<>();
        lines.add(onOrOff());
        if (!runtime.isRunning()) return lines;
        lines.add("Workers: " + runtime.pool().threads() + ". Searches out now: " + runtime.pool().busy()
            + " of at most " + runtime.pool().limit() + ".");
        if (!runtime.switchedOff().isEmpty()) {
            lines.add("Switched off after repeated errors, until a restart: " + String.join(", ", runtime.switchedOff())
                + ". The log has the error.");
        }
        long ended = 0;
        for (Outcome outcome : Outcome.values()) ended += runtime.ended(outcome);
        lines.add("Searches sent to workers since the world started: " + runtime.started() + ".");
        for (Outcome.Group group : Outcome.Group.values()) {
            for (Outcome outcome : Outcome.values()) {
                long count = runtime.ended(outcome);
                if (outcome.group == group && count > 0) {
                    lines.add(String.format(Locale.ROOT, "  %s %d (%.1f%%): %s", label(group), count,
                        100.0 * count / ended, outcome.description));
                }
            }
        }
        if (runtime.refusedBecauseFull() > 0) {
            lines.add("Searched on the server thread because the workers were full: " + runtime.refusedBecauseFull() + ".");
        }
        if (runtime.setupFailures() > 0) {
            lines.add("Searched on the server thread because the setup failed: " + runtime.setupFailures()
                + ". The log has the first error.");
        }
        return lines;
    }

    private static String onOrOff() {
        if (PathWeaverRuntime.get().isUnknownFabric()) {
            return "PathWeaver is off: it does not know this version of Fabric API. Look for an update.";
        }
        return PathWeaverConfig.get().enabled ? "PathWeaver is on."
            : "PathWeaver is off in its settings. Mobs use normal Minecraft pathfinding.";
    }

    private static String label(Outcome.Group group) {
        return switch (group) {
            case USED -> "used";
            case REDONE -> "searched again on the server thread";
            case DROPPED -> "no longer wanted";
        };
    }

    /** Builds one of every mob to look at its navigation, so it can cause a short hitch. */
    public static List<String> mobs(ServerLevel level) {
        Map<String, List<String>> staying = new TreeMap<>();
        int eligible = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            String reason;
            try {
                if (!(type.create(level, EntitySpawnReason.COMMAND) instanceof Mob mob)) continue;
                reason = mob.getNavigation() instanceof SearchableNavigation navigation
                    ? Eligibility.reasonToStay(mob.getNavigation(), navigation.pathweaver$evaluator(), navigation.pathweaver$finder())
                    : "has no normal navigation";
            } catch (Throwable failure) {
                reason = "could not be created to look at";
            }
            if (reason == null) eligible++;
            else staying.computeIfAbsent(reason, key -> new ArrayList<>()).add(EntityType.getKey(type).toString());
        }
        List<String> lines = new ArrayList<>();
        lines.add(onOrOff());
        lines.add("It can search on workers for " + eligible + " kinds of mob.");
        staying.forEach((reason, names) ->
            lines.add("Stays on the server thread, " + reason + ": " + String.join(", ", names)));
        return lines;
    }

    private static List<String> reload() {
        PathWeaverConfig.use(new ConfigFile().load());
        return List.of("Settings read again. " + onOrOff(),
            "A new number of workers or searches applies after a restart.");
    }
}
