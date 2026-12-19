package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.mods.ModInfo;
import net.kdt.pojavlaunch.mods.ModManager;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ModManagerTest {
    @Test
    public void testMcVersionCompatibilityRanges() {
        assertTrue(ModManager.isMcVersionCompatible(">=1.21 <1.21.5", "1.21.4"));
        assertFalse(ModManager.isMcVersionCompatible(">=1.21 <1.21.5", "1.21.5"));
        assertTrue(ModManager.isMcVersionCompatible("[1.21,1.22)", "1.21.4"));
        assertFalse(ModManager.isMcVersionCompatible("[1.20,1.21)", "1.21.1"));
        assertTrue(ModManager.isMcVersionCompatible("~1.21.1", "1.21.4"));
        assertTrue(ModManager.isMcVersionCompatible("1.21.x", "1.21.4"));
        assertFalse(ModManager.isMcVersionCompatible("1.20.4", "1.21.4"));
    }

    @Test
    public void testAnalyzeCompatibilityDetectsMissingDepsAndMismatch() {
        ModInfo mod = new ModInfo();
        mod.modId = "examplemod";
        mod.name = "Example Mod";
        mod.enabled = true;
        mod.mcVersionRange = ">=1.21";
        mod.requiredDeps.put("fabric-api", "*");

        ModManager.analyzeCompatibility(Arrays.asList(mod), "1.20.4");
        assertTrue(mod.mcIncompatible);
        assertEquals(1, mod.missingDeps.size());
        assertEquals("fabric-api", mod.missingDeps.get(0));

        // Now add fabric-api and switch MC version to 1.21.4
        ModInfo fapi = new ModInfo();
        fapi.modId = "fabric-api";
        fapi.name = "Fabric API";
        fapi.enabled = true;

        ModManager.analyzeCompatibility(Arrays.asList(mod, fapi), "1.21.4");
        assertFalse(mod.mcIncompatible);
        assertTrue(mod.missingDeps.isEmpty());
    }
}
