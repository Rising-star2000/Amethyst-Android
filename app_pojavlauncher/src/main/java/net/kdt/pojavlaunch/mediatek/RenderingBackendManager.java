package net.kdt.pojavlaunch.mediatek;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Evaluates and applies compatible rendering backends (MobileGlues, GL4ES/Krypton,
 * Kopper Zink, Zink, LTW, optional ANGLE) with hardware-aware recommendations.
 * Never enables unsupported backends.
 */
public final class RenderingBackendManager {
    private static final String TAG = "RenderingBackendMgr";

    public static final String RENDERER_MOBILEGLUES = "opengles_mobileglues";
    public static final String RENDERER_GL4ES = "opengles2";
    public static final String RENDERER_KOPPER_ZINK = "opengles3_desktopgl_zink_kopper";
    public static final String RENDERER_ZINK = "vulkan_zink";
    public static final String RENDERER_LTW = "opengles3_ltw";

    public enum CompatibilityTier {
        RECOMMENDED("Recommended"),
        COMPATIBLE("Compatible"),
        EXPERIMENTAL("Experimental"),
        UNSUPPORTED("Unsupported");

        public final String label;

        CompatibilityTier(String label) {
            this.label = label;
        }
    }

    public static class BackendOption {
        public final String rendererId;
        public final String displayName;
        public final String apiStack;
        public final CompatibilityTier tier;
        public final boolean recommendedForDevice;
        public final boolean available;
        public final boolean supportsShaders;
        public final boolean useAngleAvailable;
        public final String notes;

        public BackendOption(
                String rendererId,
                String displayName,
                String apiStack,
                CompatibilityTier tier,
                boolean recommendedForDevice,
                boolean available,
                boolean supportsShaders,
                boolean useAngleAvailable,
                String notes
        ) {
            this.rendererId = rendererId;
            this.displayName = displayName;
            this.apiStack = apiStack;
            this.tier = tier;
            this.recommendedForDevice = recommendedForDevice;
            this.available = available;
            this.supportsShaders = supportsShaders;
            this.useAngleAvailable = useAngleAvailable;
            this.notes = notes;
        }
    }

    private RenderingBackendManager() {
    }

    public static List<BackendOption> evaluateBackends(Context context, GpuInfo gpuInfo) {
        Tools.RenderersList compatible = Tools.getCompatibleRenderers(context);
        Set<String> availableIds = new HashSet<String>(compatible.rendererIds);
        boolean hasAngleLib = new File(Tools.NATIVE_LIB_DIR, "libEGL_angle.so").exists()
                || new File(Tools.NATIVE_LIB_DIR, "libGLESv2_angle.so").exists();
        // Prebuilt angle-release.aar also bundles ANGLE for MobileGlues runtime use
        if (!hasAngleLib) {
            hasAngleLib = context.getApplicationInfo() != null
                    && new File(context.getApplicationInfo().nativeLibraryDir, "libEGL_angle.so").exists();
        }
        return evaluateBackends(gpuInfo, availableIds, hasAngleLib);
    }

    /**
     * Pure evaluation overload for unit testing across GPU profiles.
     */
    public static List<BackendOption> evaluateBackends(
            GpuInfo gpuInfo,
            Set<String> availableRendererIds,
            boolean hasAngleLib
    ) {
        Set<String> avail = availableRendererIds == null
                ? Collections.<String>emptySet()
                : availableRendererIds;
        List<BackendOption> options = new ArrayList<BackendOption>();

        boolean hasGles3 = gpuInfo.glesMajor >= 3;
        boolean hasVulkan = gpuInfo.vulkanSupported;
        boolean isMali = gpuInfo.isMali;
        boolean isAdreno = gpuInfo.isAdreno;

        // 1. MobileGlues (OpenGL 4.x -> GLES 3.x)
        boolean mgAvailable = avail.contains(RENDERER_MOBILEGLUES) && hasGles3;
        CompatibilityTier mgTier;
        boolean mgRec = false;
        String mgNotes;
        if (!hasGles3) {
            mgTier = CompatibilityTier.UNSUPPORTED;
            mgNotes = "Requires OpenGL ES 3.0+. This GPU only reports GLES " + gpuInfo.glesMajor + ".";
        } else if (!avail.contains(RENDERER_MOBILEGLUES)) {
            mgTier = CompatibilityTier.UNSUPPORTED;
            mgNotes = "MobileGlues native library is not bundled in this build.";
        } else if (isMali) {
            mgTier = CompatibilityTier.RECOMMENDED;
            mgRec = true;
            mgNotes = "Best stability and FPS on MediaTek Mali (" + gpuInfo.maliArchitecture
                    + "). Supports modern Minecraft 1.17+ and compatible Iris/OptiFine shader packs.";
        } else if (isAdreno) {
            mgTier = CompatibilityTier.RECOMMENDED;
            mgRec = true;
            mgNotes = "Recommended primary backend for modern Minecraft and shaders on Adreno GPUs.";
        } else {
            mgTier = CompatibilityTier.RECOMMENDED;
            mgRec = true;
            mgNotes = "Primary OpenGL ES 3 translation layer for modern Minecraft versions.";
        }
        options.add(new BackendOption(
                RENDERER_MOBILEGLUES,
                "MobileGlues (OpenGL ES 3)",
                "OpenGL 4.x → OpenGL ES 3.2",
                mgTier,
                mgRec,
                mgAvailable,
                mgAvailable,
                mgAvailable && hasAngleLib,
                mgNotes
        ));

        // 2. GL4ES / Krypton Wrapper
        boolean gl4esAvailable = avail.contains(RENDERER_GL4ES);
        CompatibilityTier gl4esTier;
        boolean gl4esRec = false;
        String gl4esNotes;
        if (!gl4esAvailable) {
            gl4esTier = CompatibilityTier.UNSUPPORTED;
            gl4esNotes = "Krypton Wrapper / GL4ES library (libng_gl4es.so) is not bundled in this build.";
        } else if (!hasGles3) {
            gl4esTier = CompatibilityTier.RECOMMENDED;
            gl4esRec = true;
            gl4esNotes = "Recommended fallback for OpenGL ES 2 devices. Best for vanilla and older versions.";
        } else {
            gl4esTier = CompatibilityTier.COMPATIBLE;
            gl4esNotes = "Fast GL4ES translation for vanilla and older Minecraft releases. Limited modern shader support.";
        }
        options.add(new BackendOption(
                RENDERER_GL4ES,
                "GL4ES / Krypton Wrapper",
                "Desktop OpenGL → OpenGL ES 2/3",
                gl4esTier,
                gl4esRec,
                gl4esAvailable,
                false,
                gl4esAvailable && hasAngleLib,
                gl4esNotes
        ));

        // 3. Kopper Zink (Vulkan)
        boolean kopperAvailable = avail.contains(RENDERER_KOPPER_ZINK) && hasVulkan;
        CompatibilityTier kopperTier;
        String kopperNotes;
        if (!hasVulkan) {
            kopperTier = CompatibilityTier.UNSUPPORTED;
            kopperNotes = "Device does not advertise Vulkan hardware support.";
        } else if (!avail.contains(RENDERER_KOPPER_ZINK)) {
            kopperTier = CompatibilityTier.UNSUPPORTED;
            kopperNotes = "Kopper Zink runtime is not bundled in this build.";
        } else if (isAdreno) {
            kopperTier = CompatibilityTier.COMPATIBLE;
            kopperNotes = "Uses Turnip Vulkan driver on Adreno for strong OpenGL 4.6 compatibility.";
        } else if (isMali) {
            kopperTier = CompatibilityTier.EXPERIMENTAL;
            kopperNotes = "Uses system Mali Vulkan " + gpuInfo.vulkanVersionString
                    + " driver (no Turnip on Mali). Test carefully; shader bugs or crashes may occur.";
        } else {
            kopperTier = CompatibilityTier.EXPERIMENTAL;
            kopperNotes = "Runs OpenGL 4.6 over system Vulkan " + gpuInfo.vulkanVersionString
                    + ". Stability depends on OEM driver quality.";
        }
        options.add(new BackendOption(
                RENDERER_KOPPER_ZINK,
                "Kopper Zink (Vulkan)",
                "OpenGL 4.6 → Mesa Zink → Vulkan",
                kopperTier,
                false,
                kopperAvailable,
                kopperAvailable,
                false,
                kopperNotes
        ));

        // 4. Legacy OSMesa Zink
        boolean zinkAvailable = avail.contains(RENDERER_ZINK) && hasVulkan;
        String zinkNotes;
        CompatibilityTier zinkTier;
        if (!hasVulkan) {
            zinkTier = CompatibilityTier.UNSUPPORTED;
            zinkNotes = "Requires Vulkan hardware support.";
        } else if (!avail.contains(RENDERER_ZINK)) {
            zinkTier = CompatibilityTier.UNSUPPORTED;
            zinkNotes = "Legacy libOSMesa.so Zink binary is not bundled in this build (replaced by Kopper Zink).";
        } else {
            zinkTier = CompatibilityTier.EXPERIMENTAL;
            zinkNotes = "Legacy OSMesa Zink backend. Slower than MobileGlues and Kopper Zink.";
        }
        options.add(new BackendOption(
                RENDERER_ZINK,
                "Zink Legacy (OSMesa)",
                "OpenGL → OSMesa Zink → Vulkan",
                zinkTier,
                false,
                zinkAvailable,
                zinkAvailable,
                false,
                zinkNotes
        ));

        // 5. LTW
        boolean ltwAvailable = avail.contains(RENDERER_LTW) && hasGles3;
        CompatibilityTier ltwTier;
        String ltwNotes;
        if (!hasGles3) {
            ltwTier = CompatibilityTier.UNSUPPORTED;
            ltwNotes = "Requires OpenGL ES 3.0+.";
        } else if (!avail.contains(RENDERER_LTW)) {
            ltwTier = CompatibilityTier.UNSUPPORTED;
            ltwNotes = "Optional LTW library (libltw.so) is not bundled in this build.";
        } else {
            ltwTier = CompatibilityTier.COMPATIBLE;
            ltwNotes = "OpenGL ES 3 backend for Minecraft 1.17+.";
        }
        options.add(new BackendOption(
                RENDERER_LTW,
                "LTW (OpenGL ES 3)",
                "OpenGL 3.2+ → OpenGL ES 3",
                ltwTier,
                false,
                ltwAvailable,
                false,
                false,
                ltwNotes
        ));

        return options;
    }

    public static BackendOption getRecommendedBackend(List<BackendOption> options) {
        if (options == null) return null;
        for (BackendOption opt : options) {
            if (opt.recommendedForDevice && opt.available) {
                return opt;
            }
        }
        for (BackendOption opt : options) {
            if (opt.available && opt.tier != CompatibilityTier.UNSUPPORTED) {
                return opt;
            }
        }
        return null;
    }

    public static String getDisplayNameForId(Context context, String rendererId) {
        if (rendererId == null || rendererId.trim().isEmpty()) {
            return "Default (Auto / MobileGlues)";
        }
        switch (rendererId) {
            case RENDERER_MOBILEGLUES: return "MobileGlues (GLES 3)";
            case RENDERER_GL4ES: return "GL4ES / Krypton Wrapper";
            case RENDERER_KOPPER_ZINK: return "Kopper Zink (Vulkan)";
            case RENDERER_ZINK: return "Zink Legacy (Vulkan)";
            case RENDERER_LTW: return "LTW (GLES 3)";
            default: return rendererId;
        }
    }

    /**
     * Applies the chosen rendering backend to the active profile.
     * Refuses to enable unsupported backends and returns false.
     */
    public static boolean applyBackendToCurrentProfile(Context context, String rendererId, boolean useAngle) {
        GpuInfo gpuInfo = GpuDetector.detect(context);
        List<BackendOption> evaluated = evaluateBackends(context, gpuInfo);
        BackendOption target = null;
        for (BackendOption opt : evaluated) {
            if (opt.rendererId.equals(rendererId)) {
                target = opt;
                break;
            }
        }
        if (target == null || !target.available || target.tier == CompatibilityTier.UNSUPPORTED) {
            Log.w(TAG, "Refusing to enable unsupported renderer: " + rendererId);
            return false;
        }

        LauncherProfiles.load();
        MinecraftProfile profile = LauncherProfiles.getCurrentProfile();
        profile.pojavRendererName = rendererId;
        profile.useANGLE = useAngle && target.useAngleAvailable;
        LauncherProfiles.write();

        // Apply safe Mali defaults for MobileGlues when not customized yet
        if (gpuInfo.isMali && RENDERER_MOBILEGLUES.equals(rendererId)) {
            SharedPreferences prefs = LauncherPreferences.DEFAULT_PREF;
            if (prefs != null) {
                SharedPreferences.Editor editor = prefs.edit();
                if (!prefs.contains("mg_renderer_setting_glsl_cache_size")) {
                    editor.putString("mg_renderer_setting_glsl_cache_size", "128");
                }
                if (!prefs.contains("mg_renderer_setting_errorSetting")) {
                    editor.putString("mg_renderer_setting_errorSetting", "0");
                }
                editor.apply();
            }
            Tools.useANGLE = profile.useANGLE;
            try {
                LauncherPreferences.writeMGRendererSettings();
            } catch (IOException e) {
                Log.w(TAG, "Failed writing MobileGlues config.json", e);
            }
        }
        return true;
    }
}
