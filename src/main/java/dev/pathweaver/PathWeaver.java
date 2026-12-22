package dev.pathweaver;

import dev.pathweaver.command.PathWeaverCommand;
import dev.pathweaver.config.ConfigFile;
import dev.pathweaver.config.PathWeaverConfig;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PathWeaver implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("pathweaver");

    @Override
    public void onInitialize() {
        PathWeaverConfig.use(new ConfigFile().load());
        PathWeaverRuntime runtime = PathWeaverRuntime.get();
        ServerLifecycleEvents.SERVER_STARTING.register(runtime::onServerStarting);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> runtime.onServerStopping());
        ServerTickEvents.START_SERVER_TICK.register(server -> runtime.deliverFinished());
        ServerTickEvents.END_SERVER_TICK.register(server -> runtime.deliverFinished());
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
            PathWeaverCommand.register(dispatcher));
    }
}
