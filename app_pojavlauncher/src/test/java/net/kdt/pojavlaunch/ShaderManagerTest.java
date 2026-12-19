package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.mediatek.GpuInfo;
import net.kdt.pojavlaunch.shaders.ShaderManager;
import net.kdt.pojavlaunch.shaders.ShaderPackInfo;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ShaderManagerTest {
    private GpuInfo makeMali() {
        return new GpuInfo(
                "ARM", "Mali-G615 MC6", "OpenGL ES 3.2", 3, 2, "3.20", "v1.r47p0",
                Collections.<String>emptySet(), true, "1.3.0", 1,
                "Dimensity 8350", "MediaTek", "mt6897",
                Arrays.asList("arm64-v8a"), true,
                true, true, "Valhall Gen 4 (MALI-G615)", false,
                12288, 1224, 2720, 144f
        );
    }

    @Test
    public void testLightweightShaderIsCompatible() {
        ShaderPackInfo info = new ShaderPackInfo();
        ShaderManager.scanShaderSourceForTests("#version 120\nvoid main() {}", info);
        ShaderManager.evaluateWarnings(info, makeMali());
        assertEquals(ShaderPackInfo.CompatibilityStatus.COMPATIBLE, info.compatibility);
        assertTrue(info.warnings.isEmpty());
    }

    @Test
    public void testComputeAndGlsl430WarnOnMali() {
        ShaderPackInfo info = new ShaderPackInfo();
        info.hasComputeShaders = true;
        ShaderManager.scanShaderSourceForTests("#version 430\nlayout(std430) buffer buf {}", info);
        ShaderManager.evaluateWarnings(info, makeMali());
        assertTrue(info.hasSsboOrImages);
        assertEquals(430, info.maxGlslVersion);
        assertEquals(ShaderPackInfo.CompatibilityStatus.UNSUPPORTED_MALI, info.compatibility);
        assertFalse(info.warnings.isEmpty());
    }

    @Test
    public void testRayTracingFlaggedUnsupported() {
        ShaderPackInfo info = new ShaderPackInfo();
        ShaderManager.scanShaderSourceForTests("#version 460\n// pathTracing enabled\n", info);
        ShaderManager.evaluateWarnings(info, makeMali());
        assertTrue(info.hasRayTracing);
        assertEquals(ShaderPackInfo.CompatibilityStatus.UNSUPPORTED_MALI, info.compatibility);
    }
}
