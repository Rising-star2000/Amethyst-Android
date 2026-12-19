package net.kdt.pojavlaunch.mediatek;

import android.content.Context;
import android.content.SharedPreferences;

import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.utils.MCOptionUtils;

import java.io.File;
import java.util.Locale;

/**
 * Manages mobile performance presets (Performance / Balanced / Visual),
 * launcher & Minecraft options.txt synchronization, safe RAM allocation,
 * and read-only thermal-aware recommendations.
 */
public final class PerformanceManager {
    public static final String PREF_KEY_PRESET = "perf_preset_name";
    public static final String PREF_KEY_SHADER_QUALITY = "shader_quality_preset";

    public enum Preset {
        PERFORMANCE("Performance"),
        BALANCED("Balanced"),
        VISUAL("Visual");

        public final String displayName;

        Preset(String displayName) {
            this.displayName = displayName;
        }

        public static Preset fromName(String name) {
            if (name != null) {
                for (Preset p : values()) {
                    if (p.name().equalsIgnoreCase(name) || p.displayName.equalsIgnoreCase(name)) {
                        return p;
                    }
                }
            }
            return BALANCED;
        }
    }

    public static class GraphicsSettings {
        public int resolutionPercent;
        public int maxFps;
        public int renderDistance;
        public int entityDistancePercent;
        public int particles; // 0=All, 1=Decreased, 2=Minimal
        public boolean vsync;
        public int ramMb;
        public int mipmapLevels; // 0..4
        public int graphicsMode; // 0=Fast, 1=Fancy, 2=Fabulous
        public String clouds; // "false", "fast", "true"
        public boolean entityShadows;
        public boolean ao;
        public boolean sustainedPerformance;
        public String shaderQuality; // "off", "low", "medium", "high"
        public String presetName;

        public GraphicsSettings copy() {
            GraphicsSettings c = new GraphicsSettings();
            c.resolutionPercent = resolutionPercent;
            c.maxFps = maxFps;
            c.renderDistance = renderDistance;
            c.entityDistancePercent = entityDistancePercent;
            c.particles = particles;
            c.vsync = vsync;
            c.ramMb = ramMb;
            c.mipmapLevels = mipmapLevels;
            c.graphicsMode = graphicsMode;
            c.clouds = clouds;
            c.entityShadows = entityShadows;
            c.ao = ao;
            c.sustainedPerformance = sustainedPerformance;
            c.shaderQuality = shaderQuality;
            c.presetName = presetName;
            return c;
        }
    }

    public static class ThermalRecommendation {
        public final String severity; // "OK", "CAUTION", "WARNING"
        public final String message;
        public final Preset suggestedPreset;

        public ThermalRecommendation(String severity, String message, Preset suggestedPreset) {
            this.severity = severity;
            this.message = message;
            this.suggestedPreset = suggestedPreset;
        }
    }

    private PerformanceManager() {
    }

    /**
     * Computes a safe RAM allocation in MB for Minecraft JVM heap without starving Android.
     */
    public static int computeSafeRamMb(GpuInfo gpuInfo, Preset preset) {
        int deviceRam = gpuInfo != null ? gpuInfo.totalRamMb : 4096;
        boolean arm64 = gpuInfo == null || gpuInfo.isArm64;

        if (!arm64) {
            if (deviceRam < 1536) return 448;
            return 696;
        }
        if (deviceRam <= 2048) return 768;
        if (deviceRam <= 3072) return 1024;
        if (deviceRam <= 4096) return 1536;

        int maxSafe = Math.min(4096, deviceRam / 2);
        int target;
        switch (preset) {
            case PERFORMANCE:
                target = deviceRam >= 8192 ? 2560 : 2048;
                break;
            case VISUAL:
                target = deviceRam >= 10240 ? 4096 : (deviceRam >= 8192 ? 3584 : 2560);
                break;
            case BALANCED:
            default:
                target = deviceRam >= 8192 ? 3072 : 2048;
                break;
        }
        return clamp(Math.min(target, maxSafe), 512, 4096);
    }

    /**
     * Builds a pure, deterministic graphics preset tuned for the detected GPU & memory profile.
     */
    public static GraphicsSettings buildPreset(Preset preset, GpuInfo gpuInfo) {
        GraphicsSettings s = new GraphicsSettings();
        int ramMb = gpuInfo != null ? gpuInfo.totalRamMb : 6144;
        float refresh = gpuInfo != null ? gpuInfo.displayRefreshRateHz : 60f;
        boolean highRefresh = refresh >= 115f;
        boolean strongMali = gpuInfo != null && gpuInfo.isMali && gpuInfo.glesMajor >= 3
                && (gpuInfo.maliArchitecture.contains("Valhall Gen 4")
                || gpuInfo.maliArchitecture.contains("Valhall Gen 3")
                || gpuInfo.maliArchitecture.contains("5th Gen"));
        boolean gles3 = gpuInfo == null || gpuInfo.glesMajor >= 3;

        s.presetName = preset.name();
        s.ramMb = computeSafeRamMb(gpuInfo, preset);

        switch (preset) {
            case PERFORMANCE:
                s.resolutionPercent = 70;
                s.maxFps = (highRefresh && strongMali) ? 90 : 60;
                s.renderDistance = ramMb <= 4096 ? 6 : 8;
                s.entityDistancePercent = 75;
                s.particles = 2; // Minimal
                s.vsync = false;
                s.mipmapLevels = 2;
                s.graphicsMode = 0; // Fast
                s.clouds = "false";
                s.entityShadows = false;
                s.ao = false;
                s.sustainedPerformance = true;
                s.shaderQuality = "off";
                break;

            case VISUAL:
                s.resolutionPercent = 100;
                s.maxFps = highRefresh ? 120 : 60;
                s.renderDistance = ramMb <= 6144 ? 12 : 16;
                s.entityDistancePercent = 125;
                s.particles = 0; // All
                s.vsync = true;
                s.mipmapLevels = 4;
                s.graphicsMode = 1; // Fancy
                s.clouds = "true";
                s.entityShadows = true;
                s.ao = true;
                s.sustainedPerformance = false;
                s.shaderQuality = gles3 ? "medium" : "off";
                break;

            case BALANCED:
            default:
                s.resolutionPercent = 85;
                s.maxFps = (highRefresh && strongMali) ? 90 : 60;
                s.renderDistance = ramMb <= 6144 ? 10 : 12;
                s.entityDistancePercent = 100;
                s.particles = 1; // Decreased
                s.vsync = true;
                s.mipmapLevels = 3;
                s.graphicsMode = 1; // Fancy
                s.clouds = "fast";
                s.entityShadows = true;
                s.ao = true;
                s.sustainedPerformance = true;
                s.shaderQuality = gles3 ? "low" : "off";
                break;
        }
        return s;
    }

    public static GraphicsSettings loadCurrentSettings(Context context, File gameDir) {
        SharedPreferences prefs = LauncherPreferences.DEFAULT_PREF;
        GraphicsSettings s = new GraphicsSettings();
        s.resolutionPercent = clamp(prefs.getInt("resolutionRatio", Math.round(LauncherPreferences.PREF_SCALE_FACTOR * 100f)), 25, 100);
        s.ramMb = clamp(prefs.getInt("allocation", LauncherPreferences.PREF_RAM_ALLOCATION), 256, 8192);
        s.vsync = prefs.getBoolean("force_vsync", LauncherPreferences.PREF_FORCE_VSYNC);
        s.sustainedPerformance = prefs.getBoolean("sustainedPerformance", LauncherPreferences.PREF_SUSTAINED_PERFORMANCE);
        s.shaderQuality = prefs.getString(PREF_KEY_SHADER_QUALITY, "off");
        s.presetName = prefs.getString(PREF_KEY_PRESET, Preset.BALANCED.name());

        if (gameDir != null) {
            MCOptionUtils.load(gameDir.getAbsolutePath());
        }
        s.maxFps = parseIntSafe(MCOptionUtils.get("maxFps"), 60);
        s.renderDistance = clamp(parseIntSafe(MCOptionUtils.get("renderDistance"), 10), 2, 32);
        float entityScale = parseFloatSafe(MCOptionUtils.get("entityDistanceScaling"), 1.0f);
        s.entityDistancePercent = clamp(Math.round(entityScale * 100f), 50, 200);
        s.particles = clamp(parseIntSafe(MCOptionUtils.get("particles"), 1), 0, 2);
        s.mipmapLevels = clamp(parseIntSafe(MCOptionUtils.get("mipmapLevels"), 3), 0, 4);
        s.graphicsMode = clamp(parseIntSafe(MCOptionUtils.get("graphicsMode"), 1), 0, 2);
        String clouds = MCOptionUtils.get("renderClouds");
        s.clouds = (clouds == null || clouds.isEmpty()) ? "fast" : clouds;
        String shadows = MCOptionUtils.get("entityShadows");
        s.entityShadows = shadows == null || "true".equalsIgnoreCase(shadows);
        String ao = MCOptionUtils.get("ao");
        s.ao = ao == null || "true".equalsIgnoreCase(ao);
        return s;
    }

    public static void applySettings(Context context, File gameDir, GraphicsSettings s) {
        SharedPreferences.Editor editor = LauncherPreferences.DEFAULT_PREF.edit();
        editor.putInt("resolutionRatio", clamp(s.resolutionPercent, 25, 100));
        editor.putInt("allocation", clamp(s.ramMb, 256, 8192));
        editor.putBoolean("force_vsync", s.vsync);
        editor.putBoolean("vsync_in_zink", s.vsync);
        editor.putBoolean("sustainedPerformance", s.sustainedPerformance);
        editor.putString(PREF_KEY_SHADER_QUALITY, s.shaderQuality != null ? s.shaderQuality : "off");
        if (s.presetName != null) {
            editor.putString(PREF_KEY_PRESET, s.presetName);
        }
        editor.apply();
        LauncherPreferences.loadPreferences(context);

        if (gameDir != null) {
            if (!gameDir.exists()) {
                gameDir.mkdirs();
            }
            MCOptionUtils.load(gameDir.getAbsolutePath());
            MCOptionUtils.set("maxFps", String.valueOf(s.maxFps));
            MCOptionUtils.set("renderDistance", String.valueOf(clamp(s.renderDistance, 2, 32)));
            MCOptionUtils.set("entityDistanceScaling",
                    String.format(Locale.US, "%.2f", clamp(s.entityDistancePercent, 50, 200) / 100.0f));
            MCOptionUtils.set("particles", String.valueOf(clamp(s.particles, 0, 2)));
            MCOptionUtils.set("enableVsync", String.valueOf(s.vsync));
            MCOptionUtils.set("mipmapLevels", String.valueOf(clamp(s.mipmapLevels, 0, 4)));
            MCOptionUtils.set("graphicsMode", String.valueOf(clamp(s.graphicsMode, 0, 2)));
            MCOptionUtils.set("renderClouds", s.clouds != null ? s.clouds : "fast");
            MCOptionUtils.set("entityShadows", String.valueOf(s.entityShadows));
            MCOptionUtils.set("ao", String.valueOf(s.ao));
            MCOptionUtils.save();
        }
    }

    /**
     * Read-only thermal advisory. Never bypasses Android thermal protection.
     */
    public static ThermalRecommendation getThermalRecommendation(int thermalStatus, float batteryTempC) {
        boolean tempValid = !Float.isNaN(batteryTempC) && batteryTempC > 0f;
        if (thermalStatus >= 3 || (tempValid && batteryTempC >= 43.0f)) {
            return new ThermalRecommendation(
                    "WARNING",
                    "High thermal load detected. Switch to the Performance preset, disable shaders, enable Sustained Performance, and allow the device to cool down.",
                    Preset.PERFORMANCE
            );
        }
        if (thermalStatus == 2 || (tempValid && batteryTempC >= 39.5f)) {
            return new ThermalRecommendation(
                    "CAUTION",
                    "Device is warming up. Balanced preset with Sustained Performance and 60 FPS cap is recommended for steady frame pacing.",
                    Preset.BALANCED
            );
        }
        return new ThermalRecommendation(
                "OK",
                "Thermal headroom is healthy. Android thermal protections remain fully active.",
                null
        );
    }

    private static int parseIntSafe(String val, int fallback) {
        if (val == null || val.trim().isEmpty()) return fallback;
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static float parseFloatSafe(String val, float fallback) {
        if (val == null || val.trim().isEmpty()) return fallback;
        try {
            return Float.parseFloat(val.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
