package dev.pathweaver.config;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.pathweaver.PathWeaver;
import net.fabricmc.loader.api.FabricLoader;

public final class PathWeaverModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        // Mod Menu hides the settings button when the factory returns null.
        if (!FabricLoader.getInstance().isModLoaded("cloth-config")) return parent -> null;
        return parent -> {
            try {
                return ClothScreen.build(parent);
            } catch (RuntimeException | LinkageError failure) {
                PathWeaver.LOG.warn("PathWeaver could not open its settings screen. Edit config/pathweaver.json "
                    + "instead.", failure);
                return parent;
            }
        };
    }
}
