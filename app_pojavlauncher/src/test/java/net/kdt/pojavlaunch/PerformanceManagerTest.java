package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.mediatek.GpuInfo;
import net.kdt.pojavlaunch.mediatek.PerformanceManager;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PerformanceManagerTest {
    private GpuInfo makeGt30Pro(int ramMb) {
        return new GpuInfo(
                "ARM", "Mali-G615 MC6", "OpenGL ES 3.2 v1.r47p0", 3, 2,
                "OpenGL ES GLSL ES 3.20", "v1.r47p0",
                Collections.<String>emptySet(),
                true, "1.3.0", 1,
                "Dimensity 8350 Ultimate", "MediaTek", "mt6897",
                Arrays.asList("arm64-v8a"), true,
                true, true, "Valhall Gen 4 (MALI-G615)", false,
                ramMb, 1224, 2720, 144f
        );
    }

    @Test
    public void testPresetsOrderingAndSafety() {
        GpuInfo gpu = makeGt30Pro(12288);
        PerformanceManager.GraphicsSettings perf =
                PerformanceManager.buildPreset(PerformanceManager.Preset.PERFORMANCE, gpu);
        PerformanceManager.GraphicsSettings bal =
                PerformanceManager.buildPreset(PerformanceManager.Preset.BALANCED, gpu);
        PerformanceManager.GraphicsSettings vis =
                PerformanceManager.buildPreset(PerformanceManager.Preset.VISUAL, gpu);

        assertTrue(perf.resolutionPercent < bal.resolutionPercent);
        assertTrue(bal.resolutionPercent < vis.resolutionPercent);
        assertTrue(perf.renderDistance <= bal.renderDistance);
        assertTrue(bal.renderDistance <= vis.renderDistance);
        assertEquals("off", perf.shaderQuality);
        assertTrue(perf.sustainedPerformance);
        assertFalse(vis.sustainedPerformance);
        assertTrue(vis.ramMb <= 4096);
    }

    @Test
    public void testSafeRamClampingOnLowerMemoryDevices() {
        int ram4gb = PerformanceManager.computeSafeRamMb(makeGt30Pro(4096), PerformanceManager.Preset.VISUAL);
        assertTrue(ram4gb <= 2048);

        GpuInfo arm32 = new GpuInfo(
                "ARM", "Mali-G52", "OpenGL ES 3.2", 3, 2, "3.20", "r1",
                Collections.<String>emptySet(), false, "Unavailable", -1,
                "MT6769", "MediaTek", "mt6769",
                Arrays.asList("armeabi-v7a"), false,
                true, true, "Bifrost (MALI-G52)", false,
                3072, 720, 1600, 60f
        );
        assertTrue(PerformanceManager.computeSafeRamMb(arm32, PerformanceManager.Preset.VISUAL) <= 696);
    }

    @Test
    public void testThermalRecommendations() {
        assertEquals("OK", PerformanceManager.getThermalRecommendation(0, 34.0f).severity);
        assertEquals("CAUTION", PerformanceManager.getThermalRecommendation(2, 38.0f).severity);
        assertEquals("WARNING", PerformanceManager.getThermalRecommendation(3, 44.0f).severity);
        assertEquals(PerformanceManager.Preset.PERFORMANCE,
                PerformanceManager.getThermalRecommendation(3, 45.0f).suggestedPreset);
    }
}
