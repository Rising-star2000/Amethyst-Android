package net.kdt.pojavlaunch.mediatek;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Immutable snapshot of the device's GPU, graphics APIs, SoC, architecture,
 * memory, and display capabilities.
 */
public class GpuInfo {
    public final String vendor;
    public final String renderer;
    public final String glesVersionString;
    public final int glesMajor;
    public final int glesMinor;
    public final String glslVersion;
    public final String driverVersion;
    public final Set<String> extensions;

    public final boolean vulkanSupported;
    public final String vulkanVersionString;
    public final int vulkanHardwareLevel;

    public final String socModel;
    public final String socManufacturer;
    public final String hardware;
    public final List<String> supportedAbis;
    public final boolean isArm64;

    public final boolean isMediaTek;
    public final boolean isMali;
    public final String maliArchitecture;
    public final boolean isAdreno;

    public final int totalRamMb;
    public final int displayWidth;
    public final int displayHeight;
    public final float displayRefreshRateHz;

    public GpuInfo(
            String vendor,
            String renderer,
            String glesVersionString,
            int glesMajor,
            int glesMinor,
            String glslVersion,
            String driverVersion,
            Set<String> extensions,
            boolean vulkanSupported,
            String vulkanVersionString,
            int vulkanHardwareLevel,
            String socModel,
            String socManufacturer,
            String hardware,
            List<String> supportedAbis,
            boolean isArm64,
            boolean isMediaTek,
            boolean isMali,
            String maliArchitecture,
            boolean isAdreno,
            int totalRamMb,
            int displayWidth,
            int displayHeight,
            float displayRefreshRateHz
    ) {
        this.vendor = nonNull(vendor, "Unknown");
        this.renderer = nonNull(renderer, "Unknown");
        this.glesVersionString = nonNull(glesVersionString, "Unknown");
        this.glesMajor = glesMajor;
        this.glesMinor = glesMinor;
        this.glslVersion = nonNull(glslVersion, "Unknown");
        this.driverVersion = nonNull(driverVersion, "Unknown");
        this.extensions = extensions == null
                ? Collections.<String>emptySet()
                : Collections.unmodifiableSet(extensions);

        this.vulkanSupported = vulkanSupported;
        this.vulkanVersionString = nonNull(vulkanVersionString, "Unavailable");
        this.vulkanHardwareLevel = vulkanHardwareLevel;

        this.socModel = nonNull(socModel, "Unknown");
        this.socManufacturer = nonNull(socManufacturer, "Unknown");
        this.hardware = nonNull(hardware, "Unknown");
        this.supportedAbis = supportedAbis == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(supportedAbis);
        this.isArm64 = isArm64;

        this.isMediaTek = isMediaTek;
        this.isMali = isMali;
        this.maliArchitecture = nonNull(maliArchitecture, "N/A");
        this.isAdreno = isAdreno;

        this.totalRamMb = totalRamMb;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        this.displayRefreshRateHz = displayRefreshRateHz;
    }

    private static String nonNull(String value, String fallback) {
        return (value == null || value.trim().isEmpty()) ? fallback : value.trim();
    }

    public boolean hasExtension(String extensionName) {
        return extensionName != null && extensions.contains(extensionName);
    }

    public boolean supportsComputeShaders() {
        return glesMajor > 3 || (glesMajor == 3 && glesMinor >= 1);
    }

    public boolean supportsGeometryShaders() {
        return hasExtension("GL_EXT_geometry_shader")
                || hasExtension("GL_OES_geometry_shader")
                || (glesMajor > 3 || (glesMajor == 3 && glesMinor >= 2));
    }

    public boolean supportsBufferStorage() {
        return hasExtension("GL_EXT_buffer_storage");
    }

    public String getPrimaryAbi() {
        return supportedAbis.isEmpty() ? "unknown" : supportedAbis.get(0);
    }

    public String getSummaryLine() {
        String gles = glesMajor + "." + glesMinor;
        String vk = vulkanSupported ? ("Vulkan " + vulkanVersionString) : "No Vulkan";
        return String.format(Locale.US, "%s (%s) • GLES %s • %s", renderer, vendor, gles, vk);
    }
}
