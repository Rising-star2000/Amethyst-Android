package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.mediatek.GpuDetector;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GpuDetectorTest {
    @Test
    public void testParseGlesMajorMinor() {
        assertArrayEquals(new int[]{3, 2}, GpuDetector.parseGlesMajorMinor("OpenGL ES 3.2 v1.r47p0-01eac0"));
        assertArrayEquals(new int[]{3, 0}, GpuDetector.parseGlesMajorMinor("OpenGL ES 3.0 V@0615.0"));
        assertArrayEquals(new int[]{2, 0}, GpuDetector.parseGlesMajorMinor("OpenGL ES 2.0"));
        assertArrayEquals(new int[]{2, 0}, GpuDetector.parseGlesMajorMinor("invalid"));
    }

    @Test
    public void testParseDriverVersion() {
        assertEquals("v1.r47p0-01eac0.abc123",
                GpuDetector.parseDriverVersion("OpenGL ES 3.2 v1.r47p0-01eac0.abc123"));
        assertEquals("V@0615.0",
                GpuDetector.parseDriverVersion("OpenGL ES 3.2 V@0615.0"));
        assertEquals("Unknown", GpuDetector.parseDriverVersion(""));
    }

    @Test
    public void testDecodeVulkanVersion() {
        int vk13 = (1 << 22) | (3 << 12) | 0;
        int vk11 = (1 << 22) | (1 << 12) | 128;
        assertEquals("1.3.0", GpuDetector.decodeVulkanVersion(vk13));
        assertEquals("1.1.128", GpuDetector.decodeVulkanVersion(vk11));
        assertEquals("Unavailable", GpuDetector.decodeVulkanVersion(0));
    }

    @Test
    public void testDetectMediaTek() {
        assertTrue(GpuDetector.detectMediaTek("MT6897", "MediaTek", "mt6897", ""));
        assertTrue(GpuDetector.detectMediaTek("Dimensity 8350 Ultimate", "Mediatek", "", ""));
        assertTrue(GpuDetector.detectMediaTek("", "", "", "Mediatek Helio G99"));
        assertFalse(GpuDetector.detectMediaTek("SM8650", "Qualcomm", "qcom", ""));
    }

    @Test
    public void testClassifyMaliArchitecture() {
        assertEquals("Valhall Gen 4 (MALI-G615)", GpuDetector.classifyMaliArchitecture("Mali-G615 MC6"));
        assertEquals("Valhall Gen 3 (MALI-G610)", GpuDetector.classifyMaliArchitecture("Mali-G610"));
        assertEquals("5th Gen (Immortalis/G925)", GpuDetector.classifyMaliArchitecture("Immortalis-G925"));
        assertEquals("Bifrost (MALI-G52)", GpuDetector.classifyMaliArchitecture("Mali-G52 MC2"));
        assertEquals("Midgard (MALI-T830)", GpuDetector.classifyMaliArchitecture("Mali-T830"));
    }
}
