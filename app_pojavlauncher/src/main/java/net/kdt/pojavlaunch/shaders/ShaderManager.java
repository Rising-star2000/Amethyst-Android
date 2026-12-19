package net.kdt.pojavlaunch.shaders;

import net.kdt.pojavlaunch.mediatek.GpuInfo;
import net.kdt.pojavlaunch.mediatek.PerformanceManager;
import net.kdt.pojavlaunch.mods.ModManager;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Manages Java Edition shader packs (Iris / OptiFine), honestly detects unsupported
 * desktop shader features on MediaTek Mali GPUs, and updates iris.properties / optionsshaders.txt.
 */
public final class ShaderManager {
    private static final Pattern GLSL_VERSION_PATTERN = Pattern.compile("#version\\s+(\\d{3})");
    private static final Pattern SSBO_IMAGE_PATTERN = Pattern.compile("\\b(imageLoad|imageStore|layout\\s*\\([^)]*std430[^)]*\\)\\s*buffer)\\b");
    private static final Pattern RAY_TRACE_PATTERN = Pattern.compile("\\b(rayQuery\\w*|rayTracing|pathTrac\\w*|RT_ENABLED)\\b", Pattern.CASE_INSENSITIVE);
    private static final int MAX_SHADER_SAMPLES = 48;
    private static final int SAMPLE_BYTES = 2048;

    public static class ShaderModStatus {
        public final boolean irisInstalled;
        public final boolean optifineInstalled;

        public ShaderModStatus(boolean irisInstalled, boolean optifineInstalled) {
            this.irisInstalled = irisInstalled;
            this.optifineInstalled = optifineInstalled;
        }

        public String getSummary() {
            if (irisInstalled && optifineInstalled) {
                return "Both Iris & OptiFine detected (choose one to avoid conflicts).";
            }
            if (irisInstalled) {
                return "Iris Shaders detected — ready for compatible shader packs.";
            }
            if (optifineInstalled) {
                return "OptiFine detected — ready for compatible shader packs.";
            }
            return "No shader loader detected. Install Iris Shaders (recommended on Fabric/NeoForge) or OptiFine.";
        }
    }

    private ShaderManager() {
    }

    public static File getShaderPacksDir(File gameDir) {
        return new File(gameDir, "shaderpacks");
    }

    public static String getActiveShaderPackName(File gameDir) {
        Properties irisProps = readProperties(new File(gameDir, "config/iris.properties"));
        if (!irisProps.isEmpty()) {
            String enabled = irisProps.getProperty("enableShaders", "true");
            if ("false".equalsIgnoreCase(enabled)) {
                return null;
            }
            String pack = irisProps.getProperty("shaderPack", "").trim();
            if (!pack.isEmpty() && !"OFF".equalsIgnoreCase(pack) && !"(internal)".equalsIgnoreCase(pack)) {
                return pack;
            }
            return null;
        }
        Properties ofProps = readProperties(new File(gameDir, "optionsshaders.txt"));
        String pack = ofProps.getProperty("shaderPack", "").trim();
        if (!pack.isEmpty() && !"OFF".equalsIgnoreCase(pack) && !"(internal)".equalsIgnoreCase(pack)) {
            return pack;
        }
        return null;
    }

    public static List<ShaderPackInfo> listShaderPacks(File gameDir, GpuInfo gpuInfo) {
        List<ShaderPackInfo> packs = new ArrayList<ShaderPackInfo>();
        File dir = getShaderPacksDir(gameDir);
        if (!dir.exists() || !dir.isDirectory()) return packs;

        String activePack = getActiveShaderPackName(gameDir);
        File[] files = dir.listFiles();
        if (files == null) return packs;

        for (File file : files) {
            if (file.isFile() && file.getName().toLowerCase(Locale.US).endsWith(".zip")) {
                ShaderPackInfo info = analyzeShaderPack(file, gpuInfo);
                info.enabled = activePack != null && activePack.equals(file.getName());
                packs.add(info);
            } else if (file.isDirectory() && new File(file, "shaders").isDirectory()) {
                ShaderPackInfo info = analyzeShaderPack(file, gpuInfo);
                info.enabled = activePack != null && activePack.equals(file.getName());
                packs.add(info);
            }
        }
        Collections.sort(packs, new Comparator<ShaderPackInfo>() {
            @Override
            public int compare(ShaderPackInfo a, ShaderPackInfo b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return packs;
    }

    /**
     * Inspects shader pack archives/directories for features that may be slow or unsupported on Mali GPUs.
     */
    public static ShaderPackInfo analyzeShaderPack(File packFile, GpuInfo gpuInfo) {
        ShaderPackInfo info = new ShaderPackInfo();
        info.file = packFile;
        info.name = packFile.getName();
        info.sizeBytes = packFile.isFile() ? packFile.length() : computeDirSize(packFile);

        boolean sampledValidShader = false;
        int samples = 0;

        if (packFile.isFile() && packFile.getName().toLowerCase(Locale.US).endsWith(".zip")) {
            ZipFile zip = null;
            try {
                zip = new ZipFile(packFile);
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory()) continue;
                    String lower = entry.getName().toLowerCase(Locale.US);
                    if (lower.contains("shaders/")) {
                        sampledValidShader = true;
                    }
                    checkExtensionFlags(lower, info);
                    if (samples < MAX_SHADER_SAMPLES && isShaderSourceFile(lower)) {
                        samples++;
                        scanShaderSnippet(readEntryHead(zip, entry), info);
                    }
                }
            } catch (Exception e) {
                info.warnings.add("Could not inspect ZIP archive cleanly.");
            } finally {
                if (zip != null) {
                    try {
                        zip.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        } else if (packFile.isDirectory()) {
            List<File> shaderFiles = new ArrayList<File>();
            collectFiles(packFile, shaderFiles, 0);
            for (File f : shaderFiles) {
                String lower = f.getName().toLowerCase(Locale.US);
                if (f.getAbsolutePath().toLowerCase(Locale.US).contains("/shaders/")) {
                    sampledValidShader = true;
                }
                checkExtensionFlags(lower, info);
                if (samples < MAX_SHADER_SAMPLES && isShaderSourceFile(lower)) {
                    samples++;
                    scanShaderSnippet(readFileHead(f), info);
                }
            }
        }

        if (!sampledValidShader) {
            info.warnings.add("No shaders/ folder detected inside pack.");
        }
        evaluateWarnings(info, gpuInfo);
        return info;
    }

    public static void scanShaderSourceForTests(String glslSnippet, ShaderPackInfo info) {
        scanShaderSnippet(glslSnippet, info);
    }

    public static void evaluateWarnings(ShaderPackInfo info, GpuInfo gpuInfo) {
        boolean isMali = gpuInfo != null && gpuInfo.isMali;
        boolean gles2Only = gpuInfo != null && gpuInfo.glesMajor < 3;

        if (gles2Only) {
            info.warnings.add("GPU only supports OpenGL ES 2. Modern Java shaders require GLES 3+.");
            info.compatibility = ShaderPackInfo.CompatibilityStatus.UNSUPPORTED_MALI;
            return;
        }
        if (info.hasRayTracing) {
            info.warnings.add("Path-tracing / ray-query features detected — desktop only, typically crashes or stalls on mobile GPUs.");
            info.compatibility = ShaderPackInfo.CompatibilityStatus.UNSUPPORTED_MALI;
            return;
        }
        if (info.hasTessellation) {
            info.warnings.add("Tessellation shaders (.tcs/.tes) detected — limited or unsupported in mobile OpenGL ES translation.");
        }
        if (info.hasGeometryShaders) {
            info.warnings.add("Geometry shaders (.gsh) detected — may render artifacts or cause heavy FPS drops on Mali GPUs.");
        }
        if (info.hasComputeShaders) {
            info.warnings.add("Compute shaders (.csh) detected — requires MobileGlues experimental compute support; disable if screen stays black.");
        }
        if (info.hasSsboOrImages) {
            info.warnings.add("SSBO / imageLoadStore operations detected — test carefully on Mali drivers.");
        }
        if (info.maxGlslVersion >= 430) {
            info.warnings.add("Uses GLSL " + info.maxGlslVersion + " — requires GL 4.3+ translation; compatibility varies on mobile.");
        }

        if (info.hasTessellation || (isMali && info.hasComputeShaders && info.maxGlslVersion >= 430)) {
            info.compatibility = ShaderPackInfo.CompatibilityStatus.UNSUPPORTED_MALI;
        } else if (info.hasComputeShaders || info.hasGeometryShaders || info.hasSsboOrImages || info.maxGlslVersion >= 400) {
            info.compatibility = ShaderPackInfo.CompatibilityStatus.CAUTION_MALI;
        } else {
            info.compatibility = ShaderPackInfo.CompatibilityStatus.COMPATIBLE;
        }
    }

    public static void setActiveShaderPack(File gameDir, String packName, boolean enabled) throws IOException {
        File irisFile = new File(gameDir, "config/iris.properties");
        File parent = irisFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        Map<String, String> irisMap = readOrderedKeyValues(irisFile, '=');
        irisMap.put("enableShaders", enabled && packName != null ? "true" : "false");
        irisMap.put("shaderPack", (enabled && packName != null) ? packName : "");
        writeOrderedKeyValues(irisFile, irisMap, '=');

        File ofFile = new File(gameDir, "optionsshaders.txt");
        Map<String, String> ofMap = readOrderedKeyValues(ofFile, '=');
        ofMap.put("shaderPack", (enabled && packName != null) ? packName : "OFF");
        writeOrderedKeyValues(ofFile, ofMap, '=');
    }

    public static void applyShaderQualityPreset(File gameDir, String quality) throws IOException {
        String q = (quality == null ? "off" : quality.toLowerCase(Locale.US));
        if (LauncherPreferences.DEFAULT_PREF != null) {
            LauncherPreferences.DEFAULT_PREF.edit()
                    .putString(PerformanceManager.PREF_KEY_SHADER_QUALITY, q)
                    .apply();
        }
        File irisFile = new File(gameDir, "config/iris.properties");
        File parent = irisFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        Map<String, String> irisMap = readOrderedKeyValues(irisFile, '=');
        if ("off".equals(q)) {
            irisMap.put("enableShaders", "false");
            irisMap.put("maxShadowRenderDistance", "8");
        } else if ("low".equals(q)) {
            irisMap.put("enableShaders", "true");
            irisMap.put("maxShadowRenderDistance", "8");
        } else if ("medium".equals(q)) {
            irisMap.put("enableShaders", "true");
            irisMap.put("maxShadowRenderDistance", "12");
        } else {
            irisMap.put("enableShaders", "true");
            irisMap.put("maxShadowRenderDistance", "16");
        }
        writeOrderedKeyValues(irisFile, irisMap, '=');
    }

    public static ShaderModStatus detectShaderModStatus(File gameDir, String activeVersionId) {
        boolean iris = false;
        boolean optifine = activeVersionId != null && activeVersionId.toLowerCase(Locale.US).contains("optifine");
        File modsDir = ModManager.getModsDir(gameDir);
        File[] files = modsDir.listFiles();
        if (files != null) {
            for (File f : files) {
                String lower = f.getName().toLowerCase(Locale.US);
                if (!lower.endsWith(".jar")) continue;
                if (lower.contains("iris") || lower.contains("oculus")) {
                    iris = true;
                }
                if (lower.contains("optifine")) {
                    optifine = true;
                }
            }
        }
        return new ShaderModStatus(iris, optifine);
    }

    public static File importShaderZip(InputStream inputStream, String fileName, File gameDir) throws IOException {
        if (fileName == null || !fileName.toLowerCase(Locale.US).endsWith(".zip")) {
            throw new IOException("Only .zip shader packs can be imported.");
        }
        File dir = getShaderPacksDir(gameDir);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Unable to create shaderpacks directory.");
        }
        String safeName = ModManager.sanitizeFileName(fileName);
        File temp = new File(dir, safeName + ".tmp");
        File dest = new File(dir, safeName);
        ModManager.copyWithZipValidation(inputStream, temp);

        boolean hasShadersFolder = false;
        ZipFile zip = null;
        try {
            zip = new ZipFile(temp);
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.getName().toLowerCase(Locale.US).contains("shaders/")) {
                    hasShadersFolder = true;
                    break;
                }
            }
        } catch (IOException e) {
            temp.delete();
            throw new IOException("Corrupt ZIP archive.", e);
        } finally {
            if (zip != null) {
                try {
                    zip.close();
                } catch (IOException ignored) {
                }
            }
        }
        if (!hasShadersFolder) {
            temp.delete();
            throw new IOException("Archive does not contain a shaders/ directory.");
        }
        if (dest.exists()) dest.delete();
        if (!temp.renameTo(dest)) {
            temp.delete();
            throw new IOException("Failed to finalize imported shader pack.");
        }
        return dest;
    }

    public static boolean deleteShaderPack(ShaderPackInfo info) {
        if (info == null || info.file == null || !info.file.exists()) return false;
        return deleteRecursive(info.file);
    }

    private static boolean deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    deleteRecursive(c);
                }
            }
        }
        return f.delete();
    }

    private static void checkExtensionFlags(String lowerName, ShaderPackInfo info) {
        if (lowerName.endsWith(".csh")) info.hasComputeShaders = true;
        if (lowerName.endsWith(".gsh")) info.hasGeometryShaders = true;
        if (lowerName.endsWith(".tcs") || lowerName.endsWith(".tes")) info.hasTessellation = true;
    }

    private static boolean isShaderSourceFile(String lower) {
        return lower.endsWith(".fsh") || lower.endsWith(".vsh") || lower.endsWith(".glsl") || lower.endsWith(".csh");
    }

    private static void scanShaderSnippet(String text, ShaderPackInfo info) {
        if (text == null || text.isEmpty()) return;
        Matcher vm = GLSL_VERSION_PATTERN.matcher(text);
        while (vm.find()) {
            try {
                int v = Integer.parseInt(vm.group(1));
                if (v > info.maxGlslVersion) {
                    info.maxGlslVersion = v;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (SSBO_IMAGE_PATTERN.matcher(text).find()) {
            info.hasSsboOrImages = true;
        }
        if (RAY_TRACE_PATTERN.matcher(text).find()) {
            info.hasRayTracing = true;
        }
    }

    private static String readEntryHead(ZipFile zip, ZipEntry entry) {
        InputStream is = null;
        try {
            is = zip.getInputStream(entry);
            byte[] buf = new byte[SAMPLE_BYTES];
            int n = is.read(buf);
            if (n <= 0) return "";
            return new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String readFileHead(File file) {
        InputStream is = null;
        try {
            is = new BufferedInputStream(new FileInputStream(file));
            byte[] buf = new byte[SAMPLE_BYTES];
            int n = is.read(buf);
            if (n <= 0) return "";
            return new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void collectFiles(File dir, List<File> out, int depth) {
        if (depth > 4 || out.size() > 500) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) collectFiles(f, out, depth + 1);
            else out.add(f);
        }
    }

    private static long computeDirSize(File dir) {
        long size = 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        for (File f : files) {
            if (f.isFile()) size += f.length();
            else if (f.isDirectory()) size += computeDirSize(f);
        }
        return size;
    }

    private static Properties readProperties(File file) {
        Properties props = new Properties();
        if (!file.exists() || !file.isFile()) return props;
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(file);
            props.load(fis);
        } catch (IOException ignored) {
        } finally {
            if (fis != null) {
                try {
                    fis.close();
                } catch (IOException ignored) {
                }
            }
        }
        return props;
    }

    private static Map<String, String> readOrderedKeyValues(File file, char sep) {
        Map<String, String> map = new LinkedHashMap<String, String>();
        if (!file.exists() || !file.isFile()) return map;
        try {
            String text = ModManager.readConfigFile(file);
            String[] lines = text.split("\\r?\\n");
            for (String line : lines) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                int idx = trimmed.indexOf(sep);
                if (idx > 0) {
                    map.put(trimmed.substring(0, idx).trim(), trimmed.substring(idx + 1).trim());
                }
            }
        } catch (IOException ignored) {
        }
        return map;
    }

    private static void writeOrderedKeyValues(File file, Map<String, String> map, char sep) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            sb.append(e.getKey()).append(sep).append(e.getValue()).append('\n');
        }
        FileOutputStream fos = new FileOutputStream(file);
        try {
            fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } finally {
            fos.close();
        }
    }
}
