package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.mediatek.GpuInfo;
import net.kdt.pojavlaunch.mediatek.RenderingBackendManager;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RenderingBackendManagerTest {
    private GpuInfo makeMaliG615() {
        return new GpuInfo(
                "ARM", "Mali-G615 MC6", "OpenGL ES 3.2 v1.r47p0", 3, 2,
                "OpenGL ES GLSL ES 3.20", "v1.r47p0",
                Collections.<String>emptySet(),
                true, "1.3.0", 1,
                "Dimensity 8350 Ultimate", "MediaTek", "mt6897",
                Arrays.asList("arm64-v8a", "armeabi-v7a"), true,
                true, true, "Valhall Gen 4 (MALI-G615)", false,
                12288, 1224, 2720, 144f
        );
    }

    private GpuInfo makeGles2Only() {
        return new GpuInfo(
                "ARM", "Mali-400", "OpenGL ES 2.0", 2, 0,
                "OpenGL ES GLSL ES 1.00", "r7p0",
                Collections.<String>emptySet(),
                false, "Unavailable", -1,
                "MT6580", "MediaTek", "mt6580",
                Arrays.asList("armeabi-v7a"), false,
                true, true, "Mali (Unknown Gen)", false,
                2048, 720, 1280, 60f
        );
    }

    @Test
    public void testMaliG615RecommendsMobileGluesAndMarksZinkExperimental() {
        Set<String> avail = new HashSet<String>(Arrays.asList(
                RenderingBackendManager.RENDERER_MOBILEGLUES,
                RenderingBackendManager.RENDERER_KOPPER_ZINK
        ));
        List<RenderingBackendManager.BackendOption> options =
                RenderingBackendManager.evaluateBackends(makeMaliG615(), avail, true);

        RenderingBackendManager.BackendOption rec = RenderingBackendManager.getRecommendedBackend(options);
        assertNotNull(rec);
        assertEquals(RenderingBackendManager.RENDERER_MOBILEGLUES, rec.rendererId);
        assertEquals(RenderingBackendManager.CompatibilityTier.RECOMMENDED, rec.tier);
        assertTrue(rec.useAngleAvailable);

        for (RenderingBackendManager.BackendOption opt : options) {
            if (RenderingBackendManager.RENDERER_KOPPER_ZINK.equals(opt.rendererId)) {
                assertEquals(RenderingBackendManager.CompatibilityTier.EXPERIMENTAL, opt.tier);
                assertTrue(opt.available);
            }
            if (RenderingBackendManager.RENDERER_GL4ES.equals(opt.rendererId)) {
                assertEquals(RenderingBackendManager.CompatibilityTier.UNSUPPORTED, opt.tier);
                assertFalse(opt.available);
            }
        }
    }

    @Test
    public void testGles2MarksModernBackendsUnsupported() {
        Set<String> avail = new HashSet<String>(Arrays.asList(
                RenderingBackendManager.RENDERER_MOBILEGLUES,
                RenderingBackendManager.RENDERER_GL4ES
        ));
        List<RenderingBackendManager.BackendOption> options =
                RenderingBackendManager.evaluateBackends(makeGles2Only(), avail, false);

        RenderingBackendManager.BackendOption rec = RenderingBackendManager.getRecommendedBackend(options);
        assertNotNull(rec);
        assertEquals(RenderingBackendManager.RENDERER_GL4ES, rec.rendererId);

        for (RenderingBackendManager.BackendOption opt : options) {
            if (RenderingBackendManager.RENDERER_MOBILEGLUES.equals(opt.rendererId)
                    || RenderingBackendManager.RENDERER_KOPPER_ZINK.equals(opt.rendererId)) {
                assertEquals(RenderingBackendManager.CompatibilityTier.UNSUPPORTED, opt.tier);
                assertFalse(opt.available);
            }
        }
    }
}
