package net.kdt.pojavlaunch.mediatek;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageManager;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLES30;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import net.kdt.pojavlaunch.Tools;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Detects real GPU, OpenGL ES, Vulkan, driver, extensions, SoC, ABI, and
 * thermal status information without modifying or bypassing Android policies.
 */
public final class GpuDetector {
    private static final String TAG = "GpuDetector";
    private static final Pattern GLES_VERSION_PATTERN = Pattern.compile("OpenGL ES(?:\\s*-\\s*[A-Z]+)?\\s+(\\d+)\\.(\\d+)");
    private static final Pattern MALI_DRIVER_PATTERN = Pattern.compile("(v\\d+\\.r\\d+p\\d+(?:-[\\w.]+)?|r\\d+p\\d+(?:-[\\w.]+)?)");

    private static volatile GpuInfo sCachedInfo;

    private GpuDetector() {
    }

    public static class ThermalSnapshot {
        public final int androidThermalStatus;
        public final String statusLabel;
        public final float batteryTempCelsius;

        public ThermalSnapshot(int androidThermalStatus, String statusLabel, float batteryTempCelsius) {
            this.androidThermalStatus = androidThermalStatus;
            this.statusLabel = statusLabel;
            this.batteryTempCelsius = batteryTempCelsius;
        }
    }

    public static synchronized GpuInfo getCached() {
        return sCachedInfo;
    }

    public static synchronized void clearCache() {
        sCachedInfo = null;
    }

    public static synchronized GpuInfo detect(Context context) {
        if (sCachedInfo != null) {
            return sCachedInfo;
        }

        String vendor = "Unknown";
        String renderer = "Unknown";
        String versionString = "Unknown";
        String glslVersion = "Unknown";
        String driverVersion = "Unknown";
        int glesMajor = 2;
        int glesMinor = 0;
        Set<String> extensions = new HashSet<String>();

        EGLDisplay eglDisplay = EGL14.EGL_NO_DISPLAY;
        EGLSurface surface = EGL14.EGL_NO_SURFACE;
        EGLContext eglContext = EGL14.EGL_NO_CONTEXT;
        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] eglVersion = new int[2];
            if (eglDisplay != EGL14.EGL_NO_DISPLAY
                    && EGL14.eglInitialize(eglDisplay, eglVersion, 0, eglVersion, 1)) {
                int[] configAttribs = new int[]{
                        EGL14.EGL_RED_SIZE, 8,
                        EGL14.EGL_GREEN_SIZE, 8,
                        EGL14.EGL_BLUE_SIZE, 8,
                        EGL14.EGL_ALPHA_SIZE, 8,
                        EGL14.EGL_DEPTH_SIZE, 24,
                        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                        EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                        EGL14.EGL_NONE
                };
                EGLConfig[] configs = new EGLConfig[1];
                int[] numConfigs = new int[]{0};
                if (EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
                        && numConfigs[0] > 0) {
                    int[] pbufferAttribs = new int[]{
                            EGL14.EGL_WIDTH, 16,
                            EGL14.EGL_HEIGHT, 16,
                            EGL14.EGL_NONE
                    };
                    surface = EGL14.eglCreatePbufferSurface(eglDisplay, configs[0], pbufferAttribs, 0);
                    if (surface != null && surface != EGL14.EGL_NO_SURFACE) {
                        int contextVersion = 3;
                        eglContext = tryMakeCurrent(eglDisplay, configs[0], surface, 3);
                        if (eglContext == null) {
                            contextVersion = 2;
                            eglContext = tryMakeCurrent(eglDisplay, configs[0], surface, 2);
                        }
                        if (eglContext != null) {
                            vendor = safeString(GLES20.glGetString(GLES20.GL_VENDOR), vendor);
                            renderer = safeString(GLES20.glGetString(GLES20.GL_RENDERER), renderer);
                            versionString = safeString(GLES20.glGetString(GLES20.GL_VERSION), versionString);
                            glslVersion = safeString(GLES20.glGetString(GLES20.GL_SHADING_LANGUAGE_VERSION), glslVersion);
                            String extRaw = GLES20.glGetString(GLES20.GL_EXTENSIONS);
                            if (extRaw != null && !extRaw.trim().isEmpty()) {
                                String[] parts = extRaw.trim().split("\\s+");
                                for (String part : parts) {
                                    if (!part.isEmpty()) {
                                        extensions.add(part);
                                    }
                                }
                            }
                            if (contextVersion >= 3) {
                                try {
                                    int[] numExt = new int[1];
                                    GLES30.glGetIntegerv(GLES30.GL_NUM_EXTENSIONS, numExt, 0);
                                    for (int i = 0; i < numExt[0] && i < 1024; i++) {
                                        String ext = GLES30.glGetStringi(GLES30.GL_EXTENSIONS, i);
                                        if (ext != null && !ext.isEmpty()) {
                                            extensions.add(ext);
                                        }
                                    }
                                } catch (Throwable ignored) {
                                    // Fallback to GLES20 GL_EXTENSIONS string already read above
                                }
                            }

                            int[] parsedVersion = parseGlesMajorMinor(versionString);
                            glesMajor = Math.min(parsedVersion[0], contextVersion);
                            glesMinor = (glesMajor == parsedVersion[0]) ? parsedVersion[1] : 0;
                            driverVersion = parseDriverVersion(versionString);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to query EGL/GLES device details", t);
        } finally {
            try {
                if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(eglDisplay, eglContext);
                    }
                    if (surface != null && surface != EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroySurface(eglDisplay, surface);
                    }
                    EGL14.eglTerminate(eglDisplay);
                }
            } catch (Throwable ignored) {
            }
        }

        boolean vulkanSupported = false;
        String vulkanVersionString = "Unavailable";
        int vulkanLevel = -1;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && context != null) {
            PackageManager pm = context.getPackageManager();
            FeatureInfo[] features = pm.getSystemAvailableFeatures();
            if (features != null) {
                for (FeatureInfo fi : features) {
                    if (fi == null || fi.name == null) continue;
                    if (PackageManager.FEATURE_VULKAN_HARDWARE_VERSION.equals(fi.name)) {
                        vulkanSupported = true;
                        vulkanVersionString = decodeVulkanVersion(fi.version);
                    } else if (PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL.equals(fi.name)) {
                        vulkanLevel = fi.version;
                    }
                }
            }
            if (!vulkanSupported) {
                vulkanSupported = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
                        && pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL);
            }
        }

        String socModel = "Unknown";
        String socManufacturer = "Unknown";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            socModel = safeString(Build.SOC_MODEL, "Unknown");
            socManufacturer = safeString(Build.SOC_MANUFACTURER, "Unknown");
        }
        String hardware = safeString(Build.HARDWARE, "Unknown");
        String cpuInfo = readCpuInfoHardware();
        if ("Unknown".equals(socModel) && !cpuInfo.isEmpty()) {
            socModel = cpuInfo;
        }

        List<String> abis = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && Build.SUPPORTED_ABIS != null) {
            abis.addAll(Arrays.asList(Build.SUPPORTED_ABIS));
        } else {
            if (Build.CPU_ABI != null) abis.add(Build.CPU_ABI);
            if (Build.CPU_ABI2 != null && !Build.CPU_ABI2.isEmpty()) abis.add(Build.CPU_ABI2);
        }
        boolean isArm64 = false;
        for (String abi : abis) {
            if ("arm64-v8a".equalsIgnoreCase(abi)) {
                isArm64 = true;
                break;
            }
        }

        boolean isMediaTek = detectMediaTek(socModel, socManufacturer, hardware, cpuInfo);
        String rendererLower = renderer.toLowerCase(Locale.US);
        String vendorLower = vendor.toLowerCase(Locale.US);
        boolean isMali = rendererLower.contains("mali") || rendererLower.contains("immortalis");
        String maliArch = isMali ? classifyMaliArchitecture(renderer) : "N/A";
        boolean isAdreno = rendererLower.contains("adreno") && vendorLower.contains("qualcomm");

        int totalRamMb = 0;
        int width = 0;
        int height = 0;
        float refreshRate = 60f;
        if (context != null) {
            try {
                totalRamMb = Tools.getTotalDeviceMemory(context);
            } catch (Throwable ignored) {
            }
            try {
                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    Display display = wm.getDefaultDisplay();
                    if (display != null) {
                        DisplayMetrics dm = new DisplayMetrics();
                        display.getRealMetrics(dm);
                        width = dm.widthPixels;
                        height = dm.heightPixels;
                        refreshRate = display.getRefreshRate();
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        sCachedInfo = new GpuInfo(
                vendor,
                renderer,
                versionString,
                glesMajor,
                glesMinor,
                glslVersion,
                driverVersion,
                extensions,
                vulkanSupported,
                vulkanVersionString,
                vulkanLevel,
                socModel,
                socManufacturer,
                hardware,
                abis,
                isArm64,
                isMediaTek,
                isMali,
                maliArch,
                isAdreno,
                totalRamMb,
                width,
                height,
                refreshRate
        );
        return sCachedInfo;
    }

    private static EGLContext tryMakeCurrent(EGLDisplay display, EGLConfig config, EGLSurface surface, int major) {
        int[] ctxAttribs = new int[]{
                EGL14.EGL_CONTEXT_CLIENT_VERSION, major,
                EGL14.EGL_NONE
        };
        EGLContext ctx = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0);
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
            return null;
        }
        if (!EGL14.eglMakeCurrent(display, surface, surface, ctx)) {
            EGL14.eglDestroyContext(display, ctx);
            return null;
        }
        return ctx;
    }

    private static String safeString(String s, String fallback) {
        return (s == null || s.trim().isEmpty()) ? fallback : s.trim();
    }

    private static String readCpuInfoHardware() {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader("/proc/cpuinfo"));
            String line;
            while ((line = reader.readLine()) != null) {
                String lower = line.toLowerCase(Locale.US);
                if (lower.startsWith("hardware") || lower.startsWith("model name")) {
                    int colon = line.indexOf(':');
                    if (colon >= 0 && colon + 1 < line.length()) {
                        return line.substring(colon + 1).trim();
                    }
                }
            }
        } catch (IOException ignored) {
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }
        return "";
    }

    /**
     * Parses major and minor OpenGL ES version numbers from GL_VERSION string.
     * Example: "OpenGL ES 3.2 v1.r47p0-01eac0" -> [3, 2].
     */
    public static int[] parseGlesMajorMinor(String versionString) {
        if (versionString == null || versionString.trim().isEmpty()) {
            return new int[]{2, 0};
        }
        Matcher matcher = GLES_VERSION_PATTERN.matcher(versionString);
        if (matcher.find()) {
            try {
                int major = Integer.parseInt(matcher.group(1));
                int minor = Integer.parseInt(matcher.group(2));
                return new int[]{major, minor};
            } catch (NumberFormatException ignored) {
            }
        }
        return new int[]{2, 0};
    }

    /**
     * Extracts the GPU driver version token from a GL_VERSION string.
     * Example: "OpenGL ES 3.2 v1.r47p0-01eac0.abcdef" -> "v1.r47p0-01eac0.abcdef".
     */
    public static String parseDriverVersion(String versionString) {
        if (versionString == null || versionString.trim().isEmpty()) {
            return "Unknown";
        }
        String trimmed = versionString.trim();
        Matcher maliMatcher = MALI_DRIVER_PATTERN.matcher(trimmed);
        if (maliMatcher.find()) {
            return maliMatcher.group(1);
        }
        Matcher glesMatcher = GLES_VERSION_PATTERN.matcher(trimmed);
        if (glesMatcher.find()) {
            String remainder = trimmed.substring(glesMatcher.end()).trim();
            if (!remainder.isEmpty()) {
                return remainder;
            }
        }
        return trimmed;
    }

    /**
     * Decodes Android PackageManager FEATURE_VULKAN_HARDWARE_VERSION integer bitfield.
     */
    public static String decodeVulkanVersion(int featureVersion) {
        if (featureVersion <= 0) {
            return "Unavailable";
        }
        int major = featureVersion >> 22;
        int minor = (featureVersion >> 12) & 0x3FF;
        int patch = featureVersion & 0xFFF;
        return major + "." + minor + "." + patch;
    }

    /**
     * Returns true if any device identifier indicates a MediaTek SoC.
     */
    public static boolean detectMediaTek(String socModel, String socManufacturer, String hardware, String cpuInfo) {
        String combined = (nonNullEmpty(socModel) + " "
                + nonNullEmpty(socManufacturer) + " "
                + nonNullEmpty(hardware) + " "
                + nonNullEmpty(cpuInfo)).toLowerCase(Locale.US);
        if (combined.contains("mediatek") || combined.contains("dimensity") || combined.contains("helio")) {
            return true;
        }
        return Pattern.compile("\\bmt\\d{4}[a-z0-9]*\\b").matcher(combined).find();
    }

    /**
     * Classifies ARM Mali / Immortalis GPU architecture generation.
     */
    public static String classifyMaliArchitecture(String renderer) {
        if (renderer == null) return "Unknown";
        String r = renderer.toUpperCase(Locale.US);
        if (r.contains("IMMORTALIS-G925") || r.contains("MALI-G925") || r.contains("MALI-G725")) {
            return "5th Gen (Immortalis/G925)";
        }
        if (r.contains("IMMORTALIS-G720") || r.contains("MALI-G720")) {
            return "5th Gen (Immortalis/G720)";
        }
        if (r.contains("IMMORTALIS-G715") || r.contains("MALI-G715") || r.contains("MALI-G615")) {
            return "Valhall Gen 4 (" + extractMaliModel(r) + ")";
        }
        if (r.contains("MALI-G710") || r.contains("MALI-G610") || r.contains("MALI-G510") || r.contains("MALI-G310")) {
            return "Valhall Gen 3 (" + extractMaliModel(r) + ")";
        }
        if (r.contains("MALI-G78") || r.contains("MALI-G68")) {
            return "Valhall Gen 2 (" + extractMaliModel(r) + ")";
        }
        if (r.contains("MALI-G77") || r.contains("MALI-G57")) {
            return "Valhall Gen 1 (" + extractMaliModel(r) + ")";
        }
        if (r.contains("MALI-G76") || r.contains("MALI-G72") || r.contains("MALI-G52")
                || r.contains("MALI-G51") || r.contains("MALI-G31")) {
            return "Bifrost (" + extractMaliModel(r) + ")";
        }
        if (r.contains("MALI-T")) {
            return "Midgard (" + extractMaliModel(r) + ")";
        }
        if (r.contains("IMMORTALIS")) {
            return "5th Gen / Valhall (Immortalis)";
        }
        if (r.contains("MALI-G")) {
            return "Valhall/Bifrost (" + extractMaliModel(r) + ")";
        }
        return "Mali (Unknown Gen)";
    }

    private static String extractMaliModel(String upperRenderer) {
        Matcher m = Pattern.compile("(?:MALI|IMMORTALIS)-[A-Z0-9]+").matcher(upperRenderer);
        return m.find() ? m.group() : upperRenderer.trim();
    }

    private static String nonNullEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * Reads current read-only Android thermal status and battery temperature.
     * Never alters or bypasses platform thermal throttling.
     */
    public static ThermalSnapshot getThermalStatus(Context context) {
        int thermalStatus = 0; // PowerManager.THERMAL_STATUS_NONE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && context != null) {
            try {
                PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    thermalStatus = pm.getCurrentThermalStatus();
                }
            } catch (Throwable ignored) {
            }
        }

        float batteryTempC = Float.NaN;
        if (context != null) {
            try {
                Intent intent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (intent != null) {
                    int tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                    if (tempTenths != Integer.MIN_VALUE) {
                        batteryTempC = tempTenths / 10.0f;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        return new ThermalSnapshot(thermalStatus, thermalStatusToLabel(thermalStatus), batteryTempC);
    }

    public static String thermalStatusToLabel(int status) {
        switch (status) {
            case 0: return "Nominal";
            case 1: return "Light";
            case 2: return "Moderate";
            case 3: return "Severe";
            case 4: return "Critical";
            case 5: return "Emergency";
            case 6: return "Shutdown";
            default: return "Unknown";
        }
    }

    public static List<String> getSortedExtensions(GpuInfo info) {
        if (info == null || info.extensions.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> list = new ArrayList<String>(info.extensions);
        Collections.sort(list);
        return list;
    }
}
