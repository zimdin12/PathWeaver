package dev.pathweaver.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.pathweaver.PathWeaver;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

/** Reads and writes config/pathweaver.json, and brings files from older versions up to date. */
public final class ConfigFile {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path path;

    public ConfigFile() {
        this(FabricLoader.getInstance().getConfigDir().resolve("pathweaver.json"));
    }

    ConfigFile(Path path) {
        this.path = path;
    }

    /** What to use now. A file that cannot be read switches the mod off and is left alone for its owner to fix. */
    public PathWeaverConfig load() {
        try {
            if (!Files.exists(path)) {
                PathWeaverConfig fresh = new PathWeaverConfig();
                save(fresh);
                return fresh;
            }
            JsonObject json = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            boolean old = version(json) < PathWeaverConfig.VERSION;
            if (old) migrate(json);
            PathWeaverConfig config = GSON.fromJson(json, PathWeaverConfig.class).copy();
            if (old) {
                keepOldFile();
                save(config);
            }
            return config;
        } catch (IOException | RuntimeException unreadable) { // Gson has a different exception for every mistake
            PathWeaver.LOG.error("PathWeaver could not read {} and stays off. Fix the file or delete it to get the "
                + "defaults back.", path, unreadable);
            PathWeaverConfig off = new PathWeaverConfig();
            off.enabled = false;
            return off;
        }
    }

    private void keepOldFile() {
        try {
            Files.copy(path, path.resolveSibling("pathweaver.json.old"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            PathWeaver.LOG.warn("PathWeaver could not keep a copy of the old settings file.", failure);
        }
    }

    public void save(PathWeaverConfig config) {
        try {
            Files.createDirectories(path.toAbsolutePath().getParent());
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temporary, GSON.toJson(config.copy()));
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            PathWeaver.LOG.warn("PathWeaver could not write {}. The settings are in use now but will be gone after a "
                + "restart.", path, failure);
        }
    }

    private static int version(JsonObject json) {
        return json.has("configVersion") ? json.get("configVersion").getAsInt() : 0;
    }

    /** Files from 0.1 to 0.9. Settings that no longer exist are left behind. */
    private static void migrate(JsonObject json) {
        if (version(json) <= 1 && !json.has("enabled")) {
            json.addProperty("enabled", flag(json, "asyncEnabled", true) && !flag(json, "syncFallbackOnly", false));
        }
        if (flag(json, "enabled", true) && askedForChecking(json)) {
            json.addProperty("enabled", false);
            PathWeaver.LOG.warn("PathWeaver switched itself off. Your settings file had the check for other mods "
                + "switched on (versions 0.3 and 0.4 did that by themselves), and that check no longer exists. If you "
                + "want PathWeaver without it, set \"enabled\": true in config/pathweaver.json. Keep backups of your "
                + "world. Your old settings are in pathweaver.json.old.");
        }
        if (json.has("brainSinkAsync")) json.add("villagerBrains", json.get("brainSinkAsync"));
        // 1 was the default, not a choice, and made mobs stop a block short of a moving target.
        if (json.has("repathToleranceBlocks") && json.get("repathToleranceBlocks").getAsInt() == 1) {
            json.addProperty("repathToleranceBlocks", 0);
        }
        json.addProperty("configVersion", PathWeaverConfig.VERSION);
    }

    /**
     * Whether an old file chose the audited tier, under any of its names. Files from before the tier existed
     * (version 0 and 1) ran with the check on, so having no setting there means the same.
     */
    private static boolean askedForChecking(JsonObject json) {
        JsonElement tier = json.get("compatibilityTier");
        if (tier != null) return !tier.getAsString().equals("UNSAFE") && !tier.getAsString().equals("ALL");
        if (json.has("overrideCompatibilityScan")) return !flag(json, "overrideCompatibilityScan", false);
        return version(json) <= 1;
    }

    private static boolean flag(JsonObject json, String key, boolean missing) {
        return json.has(key) ? json.get(key).getAsBoolean() : missing;
    }
}
