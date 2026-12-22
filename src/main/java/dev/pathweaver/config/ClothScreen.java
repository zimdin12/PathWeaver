package dev.pathweaver.config;

import dev.pathweaver.PathWeaver;
import java.util.function.Consumer;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The settings screen. Loaded only when Cloth Config is installed. */
final class ClothScreen {
    private static final PathWeaverConfig DEFAULTS = new PathWeaverConfig();

    private final ConfigEntryBuilder entries;
    private final ConfigCategory category;

    private ClothScreen(ConfigBuilder builder) {
        entries = builder.entryBuilder();
        category = builder.getOrCreateCategory(Component.translatable("pathweaver.settings"));
    }

    static Screen build(Screen parent) {
        PathWeaverConfig edited = PathWeaverConfig.get().copy();
        ConfigBuilder builder = ConfigBuilder.create().setParentScreen(parent)
            .setTitle(Component.translatable("pathweaver.settings"))
            .setSavingRunnable(() -> {
                new ConfigFile().save(edited);
                PathWeaverConfig.use(edited);
            });
        ClothScreen screen = new ClothScreen(builder);
        screen.toggle("enabled", edited.enabled, DEFAULTS.enabled, value -> edited.enabled = value);
        screen.toggle("villagerBrains", edited.villagerBrains, DEFAULTS.villagerBrains,
            value -> edited.villagerBrains = value);
        screen.number("repathToleranceBlocks", edited.repathToleranceBlocks, DEFAULTS.repathToleranceBlocks, 0, 64,
            false, value -> edited.repathToleranceBlocks = value);
        screen.number("poolThreads", edited.poolThreads, DEFAULTS.poolThreads, 0, 64, true,
            value -> edited.poolThreads = value);
        screen.number("maxInFlight", edited.maxInFlight, DEFAULTS.maxInFlight, 1, 4096, true,
            value -> edited.maxInFlight = value);
        screen.number("workerFailureLimit", edited.workerFailureLimit, DEFAULTS.workerFailureLimit, 0, 1000, false,
            value -> edited.workerFailureLimit = value);
        return builder.build();
    }

    private void toggle(String name, boolean now, boolean usual, Consumer<Boolean> save) {
        category.addEntry(entries.startBooleanToggle(label(name), now).setDefaultValue(usual)
            .setTooltip(help(name)).setSaveConsumer(save).build());
    }

    private void number(String name, int now, int usual, int least, int most, boolean restart, Consumer<Integer> save) {
        var field = entries.startIntField(label(name), now).setDefaultValue(usual).setMin(least).setMax(most)
            .setTooltip(help(name)).setSaveConsumer(save);
        if (restart) field.requireRestart();
        category.addEntry(field.build());
    }

    private static Component label(String name) {
        return Component.translatable("pathweaver.setting." + name);
    }

    private static Component help(String name) {
        return Component.translatable("pathweaver.setting." + name + ".help");
    }
}
