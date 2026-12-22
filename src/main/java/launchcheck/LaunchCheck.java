package launchcheck;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

/** Title screen, a singleplayer world with mobs for a while, back out, and in again. */
public final class LaunchCheck implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        var mod = FabricLoader.getInstance().getModContainer("pathweaver").orElseThrow();
        System.out.println("LAUNCH pathweaver " + mod.getMetadata().getVersion() + " from " + mod.getOrigin().getPaths()
            + ", development " + FabricLoader.getInstance().isDevelopmentEnvironment());
        context.takeScreenshot("title");
        for (int round = 1; round <= 2; round++) {
            try (TestSingleplayerContext world = context.worldBuilder().create()) {
                for (String mob : List.of("zombie", "cow", "villager", "bee", "spider", "rabbit", "wolf")) {
                    for (int i = 0; i < 5; i++) world.getServer().runCommand("summon " + mob + " ~" + (i - 2) + " ~1 ~5");
                }
                context.waitTicks(500);
                world.getServer().runCommand("pathweaver status");
                context.waitTicks(5);
                context.takeScreenshot("world" + round);
            }
            System.out.println("LAUNCH round " + round + " done");
        }
        System.out.println("LAUNCH all done");
    }
}
