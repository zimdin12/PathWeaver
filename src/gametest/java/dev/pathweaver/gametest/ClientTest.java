package dev.pathweaver.gametest;

import dev.pathweaver.PathWeaverRuntime;
import dev.pathweaver.command.PathWeaverCommand;
import dev.pathweaver.config.PathWeaverConfig;
import dev.pathweaver.config.PathWeaverModMenu;
import dev.pathweaver.search.Outcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import me.shedaniel.clothconfig2.gui.AbstractConfigScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** A real game window: singleplayer twice in a row, and the settings screen. */
public final class ClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        // Twice, because the second world starts with whatever the first one left behind.
        play(context);
        play(context);
        settings(context);
    }

    private static void play(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            for (String mob : List.of("zombie", "cow", "villager", "bee")) {
                for (int i = 0; i < 5; i++) world.getServer().runCommand("summon " + mob + " ~" + i + " ~1 ~4");
            }
            context.waitTicks(200);
            List<String> status = world.getServer().computeOnServer(server -> PathWeaverCommand.status());
            status.forEach(line -> System.out.println("CLIENT " + line));
            PathWeaverRuntime runtime = PathWeaverRuntime.get();
            long used = runtime.ended(Outcome.USED) + runtime.ended(Outcome.HANDED_TO_BRAIN);
            if (used == 0) throw new AssertionError("no route came from a worker");
        }
        if (PathWeaverRuntime.get().isRunning()) throw new AssertionError("workers still run after leaving the world");
    }

    private static void settings(ClientGameTestContext context) {
        PathWeaverConfig changed = new PathWeaverConfig();
        changed.poolThreads = 3;
        PathWeaverConfig.use(changed);
        context.setScreen(() -> new PathWeaverModMenu().getModConfigScreenFactory().create(null));
        context.getInput().setCursorPos(4, 4); // off the list, so that no tooltip covers it
        context.waitTicks(20);
        context.takeScreenshot("settings");
        // The screen's own save, which hands every shown value back and writes the file.
        context.runOnClient(client -> ((AbstractConfigScreen) shown(client)).saveAll(false));
        Path file = FabricLoader.getInstance().getConfigDir().resolve("pathweaver.json");
        try {
            if (!Files.readString(file).contains("\"poolThreads\": 3")) throw new AssertionError("the setting was not saved");
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
        context.setScreen(() -> null);
    }

    /** The current screen is a field in some versions and a method on another object in others. */
    private static Screen shown(net.minecraft.client.Minecraft client) {
        for (Object owner : new Object[] {client, client.gui}) {
            for (var field : owner.getClass().getDeclaredFields()) {
                if (field.getType() != Screen.class) continue;
                try {
                    field.setAccessible(true);
                    if (field.get(owner) instanceof Screen screen) return screen;
                } catch (ReflectiveOperationException unreadable) {
                    throw new AssertionError(unreadable);
                }
            }
        }
        throw new AssertionError("no screen is open");
    }
}
