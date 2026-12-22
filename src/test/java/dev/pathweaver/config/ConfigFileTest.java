package dev.pathweaver.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigFileTest {
    @TempDir Path folder;
    private Path path;

    @BeforeEach
    void setUp() {
        path = folder.resolve("config/pathweaver.json");
    }

    private PathWeaverConfig load(String json) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, json);
        return new ConfigFile(path).load();
    }

    @Test
    void firstStartWritesTheDefaults() throws IOException {
        assertTrue(new ConfigFile(path).load().enabled);
        assertTrue(Files.readString(path).contains("\"enabled\": true"));
    }

    @Test
    void fileFrom09IsBroughtUpToDate() throws IOException {
        PathWeaverConfig config = load("""
            {"enabled": true, "configVersion": 3, "allowModdedMobAsync": true, "compatibilityTier": "UNSAFE",
             "trustedMods": [], "poolThreads": 30, "maxInFlight": 2560, "brainSinkAsync": false,
             "repathToleranceBlocks": 1, "stalenessMoveThreshold": 4.0, "resultCacheMode": "SHADOW"}""");
        assertTrue(config.enabled);
        assertFalse(config.villagerBrains);
        assertEquals(30, config.poolThreads);
        assertEquals(2560, config.maxInFlight);
        assertEquals(0, config.repathToleranceBlocks);
        String written = Files.readString(path);
        assertFalse(written.contains("compatibilityTier"));
        assertTrue(written.contains("\"villagerBrains\": false"));
        assertTrue(written.contains("\"configVersion\": 4"));
        assertTrue(Files.readString(path.resolveSibling("pathweaver.json.old")).contains("\"UNSAFE\""), "a way back");
    }

    @Test
    void repathSettingSomeoneChoseIsKept() throws IOException {
        assertEquals(3, load("{\"enabled\": true, \"configVersion\": 3, \"compatibilityTier\": \"UNSAFE\", "
            + "\"repathToleranceBlocks\": 3}").repathToleranceBlocks);
        assertEquals(1, load("{\"enabled\": true, \"configVersion\": 4, \"repathToleranceBlocks\": 1}").repathToleranceBlocks);
    }

    /** Every way older versions had of saying "only run next to mods that were checked". */
    @Test
    void whoAskedForCheckingIsSwitchedOff() throws IOException {
        assertFalse(load("{\"enabled\": true, \"configVersion\": 3, \"compatibilityTier\": \"AUDITED\"}").enabled);
        assertTrue(Files.readString(path).contains("\"enabled\": false"), "and stays off");
        assertFalse(load("{\"enabled\": true, \"configVersion\": 2, \"compatibilityTier\": \"STRICT\"}").enabled);
        assertFalse(load("{\"enabled\": true, \"configVersion\": 2, \"overrideCompatibilityScan\": false}").enabled);
        assertFalse(load("{\"asyncEnabled\": true}").enabled);
        assertTrue(load("{\"enabled\": true, \"configVersion\": 2, \"compatibilityTier\": \"ALL\"}").enabled);
        assertTrue(load("{\"enabled\": true, \"configVersion\": 2, \"overrideCompatibilityScan\": true}").enabled);
        assertTrue(load("{\"enabled\": true, \"configVersion\": 3}").enabled, "no tier meant the default");
    }

    @Test
    void offStaysOff() throws IOException {
        assertFalse(load("{\"enabled\": false, \"configVersion\": 3, \"compatibilityTier\": \"UNSAFE\"}").enabled);
        assertFalse(load("{\"syncFallbackOnly\": true, \"compatibilityTier\": \"UNSAFE\"}").enabled);
    }

    @Test
    void unreadableFileSwitchesOffAndIsLeftAlone() throws IOException {
        for (String broken : new String[] {"{\"enabled\": tru", "[]", "{\"configVersion\": \"x\"}",
            "{\"configVersion\": 4, \"poolThreads\": \"many\"}", "{\"configVersion\": 4, \"poolThreads\": {}}", "", "{\"configVersion\": null}",
            "{\"configVersion\": 3, \"enabled\": true, \"compatibilityTier\": null}",
            "{\"configVersion\": 3, \"enabled\": null}", "{\"configVersion\": 3, \"compatibilityTier\": {}}",
            "{\"configVersion\": 3, \"compatibilityTier\": \"UNSAFE\", \"repathToleranceBlocks\": null}"}) {
            assertFalse(load(broken).enabled, broken);
            assertEquals(broken, Files.readString(path));
        }
    }

    @Test
    void sillyNumbersAreBroughtIntoRange() throws IOException {
        PathWeaverConfig config = load("{\"configVersion\": 4, \"poolThreads\": -5, \"maxInFlight\": 0, "
            + "\"workerFailureLimit\": 99999}");
        assertEquals(0, config.poolThreads);
        assertEquals(1, config.maxInFlight);
        assertEquals(1000, config.workerFailureLimit);
        assertTrue(config.workerThreads() >= 2);
    }
}
