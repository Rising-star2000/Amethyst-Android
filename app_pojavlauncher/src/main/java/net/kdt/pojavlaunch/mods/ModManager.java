package net.kdt.pojavlaunch.mods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Manages Java Edition mods inside a profile's mods/ folder:
 * metadata parsing (Fabric, Quilt, Forge, NeoForge, legacy mcmod.info),
 * enable/disable toggling, JAR import with ZIP header validation,
 * missing dependency detection, MC version compatibility checks, and config/ editing.
 */
public final class ModManager {
    private static final String DISABLED_SUFFIX = ".disabled";
    private static final Set<String> VIRTUAL_DEPS = new HashSet<String>(Arrays.asList(
            "minecraft", "java", "fabricloader", "forge", "neoforge", "quilt_loader",
            "mixinextras", "fmlcore", "lowcodelanguage", "javafml"
    ));
    private static final Set<String> CONFIG_EXTENSIONS = new HashSet<String>(Arrays.asList(
            ".toml", ".json", ".json5", ".properties", ".cfg", ".txt"
    ));
    private static final Pattern TOML_KV_STRING = Pattern.compile("^\\s*([a-zA-Z0-9_.-]+)\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern TOML_KV_BOOL = Pattern.compile("^\\s*([a-zA-Z0-9_.-]+)\\s*=\\s*(true|false)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SEMVER_PART = Pattern.compile("(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?");

    private ModManager() {
    }

    public static File getModsDir(File gameDir) {
        return new File(gameDir, "mods");
    }

    public static File getConfigDir(File gameDir) {
        return new File(gameDir, "config");
    }

    public static List<ModInfo> listMods(File gameDir, String activeMcVersion) {
        List<ModInfo> mods = new ArrayList<ModInfo>();
        File modsDir = getModsDir(gameDir);
        if (!modsDir.exists() || !modsDir.isDirectory()) {
            return mods;
        }
        File[] files = modsDir.listFiles();
        if (files == null) {
            return mods;
        }
        for (File file : files) {
            if (!file.isFile()) continue;
            String name = file.getName();
            String lower = name.toLowerCase(Locale.US);
            if (lower.endsWith(".jar") || lower.endsWith(".jar" + DISABLED_SUFFIX)) {
                mods.add(parseModJar(file));
            }
        }
        analyzeCompatibility(mods, activeMcVersion);
        Collections.sort(mods, new Comparator<ModInfo>() {
            @Override
            public int compare(ModInfo a, ModInfo b) {
                String na = a.name != null ? a.name : a.fileName;
                String nb = b.name != null ? b.name : b.fileName;
                return na.compareToIgnoreCase(nb);
            }
        });
        return mods;
    }

    public static ModInfo parseModJar(File jarFile) {
        ModInfo info = new ModInfo();
        info.file = jarFile;
        info.fileName = jarFile.getName();
        info.enabled = !info.fileName.toLowerCase(Locale.US).endsWith(DISABLED_SUFFIX);
        String baseName = info.enabled
                ? info.fileName
                : info.fileName.substring(0, info.fileName.length() - DISABLED_SUFFIX.length());
        if (baseName.toLowerCase(Locale.US).endsWith(".jar")) {
            baseName = baseName.substring(0, baseName.length() - 4);
        }
        info.name = baseName;
        info.modId = baseName.toLowerCase(Locale.US);
        info.version = "Unknown";

        ZipFile zip = null;
        try {
            zip = new ZipFile(jarFile);
            if (parseFabricJson(zip, info)) {
                return info;
            }
            if (parseQuiltJson(zip, info)) {
                return info;
            }
            if (parseModsToml(zip, "META-INF/neoforge.mods.toml", ModInfo.ModLoaderType.NEOFORGE, info)) {
                return info;
            }
            if (parseModsToml(zip, "META-INF/mods.toml", ModInfo.ModLoaderType.FORGE, info)) {
                return info;
            }
            parseLegacyMcmodInfo(zip, info);
        } catch (Exception ignored) {
            info.compatibilityMessage = "Unable to read JAR metadata";
        } finally {
            if (zip != null) {
                try {
                    zip.close();
                } catch (IOException ignored) {
                }
            }
        }
        return info;
    }

    private static boolean parseFabricJson(ZipFile zip, ModInfo info) {
        ZipEntry entry = zip.getEntry("fabric.mod.json");
        if (entry == null) return false;
        try {
            String text = readZipEntry(zip, entry);
            JsonObject obj = JsonParser.parseString(text).getAsJsonObject();
            info.loader = ModInfo.ModLoaderType.FABRIC;
            if (obj.has("id") && obj.get("id").isJsonPrimitive()) {
                info.modId = obj.get("id").getAsString();
            }
            if (obj.has("name") && obj.get("name").isJsonPrimitive()) {
                info.name = obj.get("name").getAsString();
            } else {
                info.name = info.modId;
            }
            if (obj.has("version") && obj.get("version").isJsonPrimitive()) {
                info.version = obj.get("version").getAsString();
            }
            if (obj.has("description") && obj.get("description").isJsonPrimitive()) {
                info.description = obj.get("description").getAsString();
            }
            if (obj.has("depends") && obj.get("depends").isJsonObject()) {
                JsonObject deps = obj.getAsJsonObject("depends");
                for (Map.Entry<String, JsonElement> dep : deps.entrySet()) {
                    String depId = dep.getKey();
                    String range = formatJsonConstraint(dep.getValue());
                    if ("minecraft".equalsIgnoreCase(depId)) {
                        info.mcVersionRange = range;
                    } else {
                        info.requiredDeps.put(depId.toLowerCase(Locale.US), range);
                    }
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean parseQuiltJson(ZipFile zip, ModInfo info) {
        ZipEntry entry = zip.getEntry("quilt.mod.json");
        if (entry == null) return false;
        try {
            String text = readZipEntry(zip, entry);
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            info.loader = ModInfo.ModLoaderType.QUILT;
            if (root.has("quilt_loader") && root.get("quilt_loader").isJsonObject()) {
                JsonObject ql = root.getAsJsonObject("quilt_loader");
                if (ql.has("id") && ql.get("id").isJsonPrimitive()) {
                    info.modId = ql.get("id").getAsString();
                }
                if (ql.has("version") && ql.get("version").isJsonPrimitive()) {
                    info.version = ql.get("version").getAsString();
                }
                if (ql.has("metadata") && ql.get("metadata").isJsonObject()) {
                    JsonObject meta = ql.getAsJsonObject("metadata");
                    if (meta.has("name") && meta.get("name").isJsonPrimitive()) {
                        info.name = meta.get("name").getAsString();
                    }
                    if (meta.has("description") && meta.get("description").isJsonPrimitive()) {
                        info.description = meta.get("description").getAsString();
                    }
                }
                if (ql.has("depends") && ql.get("depends").isJsonArray()) {
                    JsonArray deps = ql.getAsJsonArray("depends");
                    for (JsonElement el : deps) {
                        if (!el.isJsonObject()) continue;
                        JsonObject d = el.getAsJsonObject();
                        if (d.has("optional") && d.get("optional").getAsBoolean()) continue;
                        if (d.has("id") && d.get("id").isJsonPrimitive()) {
                            String id = d.get("id").getAsString().toLowerCase(Locale.US);
                            String ver = d.has("versions") ? formatJsonConstraint(d.get("versions")) : "*";
                            if ("minecraft".equals(id)) {
                                info.mcVersionRange = ver;
                            } else {
                                info.requiredDeps.put(id, ver);
                            }
                        }
                    }
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean parseModsToml(ZipFile zip, String path, ModInfo.ModLoaderType loader, ModInfo info) {
        ZipEntry entry = zip.getEntry(path);
        if (entry == null) return false;
        try {
            String text = readZipEntry(zip, entry);
            info.loader = loader;
            String[] lines = text.split("\\r?\\n");
            boolean inModsSection = false;
            boolean gotPrimaryMod = false;
            boolean inDepSection = false;
            String depModId = null;
            String depVersionRange = null;
            boolean depRequired = true;

            for (String rawLine : lines) {
                String line = stripTomlComment(rawLine).trim();
                if (line.isEmpty()) continue;

                if (line.startsWith("[")) {
                    // Flush previous dependency block
                    if (inDepSection && depModId != null && depRequired) {
                        if ("minecraft".equalsIgnoreCase(depModId)) {
                            info.mcVersionRange = depVersionRange;
                        } else {
                            info.requiredDeps.put(depModId.toLowerCase(Locale.US), depVersionRange != null ? depVersionRange : "*");
                        }
                    }
                    inDepSection = line.startsWith("[[dependencies.");
                    inModsSection = line.equals("[[mods]]");
                    if (inModsSection && gotPrimaryMod) {
                        inModsSection = false;
                    }
                    depModId = null;
                    depVersionRange = null;
                    depRequired = true;
                    continue;
                }

                Matcher strMatcher = TOML_KV_STRING.matcher(line);
                if (strMatcher.find()) {
                    String key = strMatcher.group(1);
                    String val = strMatcher.group(2);
                    if (inModsSection) {
                        if ("modId".equals(key)) {
                            info.modId = val;
                            gotPrimaryMod = true;
                        } else if ("displayName".equals(key)) {
                            info.name = val;
                        } else if ("version".equals(key)) {
                            info.version = val;
                        } else if ("description".equals(key)) {
                            info.description = val;
                        }
                    } else if (inDepSection) {
                        if ("modId".equals(key)) {
                            depModId = val;
                        } else if ("versionRange".equals(key)) {
                            depVersionRange = val;
                        } else if ("type".equals(key)) {
                            depRequired = "required".equalsIgnoreCase(val);
                        }
                    }
                    continue;
                }

                if (inDepSection) {
                    Matcher boolMatcher = TOML_KV_BOOL.matcher(line);
                    if (boolMatcher.find() && "mandatory".equals(boolMatcher.group(1))) {
                        depRequired = Boolean.parseBoolean(boolMatcher.group(2));
                    }
                }
            }
            if (inDepSection && depModId != null && depRequired) {
                if ("minecraft".equalsIgnoreCase(depModId)) {
                    info.mcVersionRange = depVersionRange;
                } else {
                    info.requiredDeps.put(depModId.toLowerCase(Locale.US), depVersionRange != null ? depVersionRange : "*");
                }
            }
            if (info.name == null || info.name.isEmpty()) {
                info.name = info.modId;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void parseLegacyMcmodInfo(ZipFile zip, ModInfo info) {
        ZipEntry entry = zip.getEntry("mcmod.info");
        if (entry == null) return;
        try {
            String text = readZipEntry(zip, entry);
            JsonElement parsed = JsonParser.parseString(text);
            JsonArray arr = parsed.isJsonArray() ? parsed.getAsJsonArray() : null;
            if (arr == null && parsed.isJsonObject() && parsed.getAsJsonObject().has("modList")) {
                arr = parsed.getAsJsonObject().getAsJsonArray("modList");
            }
            if (arr != null && arr.size() > 0) {
                JsonObject obj = arr.get(0).getAsJsonObject();
                info.loader = ModInfo.ModLoaderType.FORGE;
                if (obj.has("modid")) info.modId = obj.get("modid").getAsString();
                if (obj.has("name")) info.name = obj.get("name").getAsString();
                if (obj.has("version")) info.version = obj.get("version").getAsString();
                if (obj.has("description")) info.description = obj.get("description").getAsString();
                if (obj.has("mcversion")) info.mcVersionRange = obj.get("mcversion").getAsString();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Checks missing required dependencies and Minecraft version compatibility across the mod list.
     */
    public static void analyzeCompatibility(List<ModInfo> mods, String activeMcVersion) {
        Set<String> presentIds = new HashSet<String>(VIRTUAL_DEPS);
        for (ModInfo m : mods) {
            if (m.enabled && m.modId != null) {
                String id = m.modId.toLowerCase(Locale.US);
                presentIds.add(id);
                if ("fabric-api".equals(id)) presentIds.add("fabric");
                if ("fabric".equals(id)) presentIds.add("fabric-api");
            }
        }

        String normalizedMc = extractBaseMcVersion(activeMcVersion);
        for (ModInfo m : mods) {
            m.missingDeps.clear();
            m.mcIncompatible = false;
            List<String> messages = new ArrayList<String>();

            if (m.enabled) {
                for (Map.Entry<String, String> dep : m.requiredDeps.entrySet()) {
                    String depId = dep.getKey().toLowerCase(Locale.US);
                    if (VIRTUAL_DEPS.contains(depId)) continue;
                    if (!presentIds.contains(depId)) {
                        m.missingDeps.add(depId);
                    }
                }
                if (!m.missingDeps.isEmpty()) {
                    StringBuilder sb = new StringBuilder("Missing dep: ");
                    for (int i = 0; i < m.missingDeps.size(); i++) {
                        if (i > 0) sb.append(", ");
                        sb.append(m.missingDeps.get(i));
                    }
                    messages.add(sb.toString());
                }
            }

            if (normalizedMc != null && m.mcVersionRange != null && !m.mcVersionRange.trim().isEmpty()) {
                if (!isMcVersionCompatible(m.mcVersionRange, normalizedMc)) {
                    m.mcIncompatible = true;
                    messages.add("Requires MC " + m.mcVersionRange + " (profile: " + normalizedMc + ")");
                }
            }

            if (!messages.isEmpty()) {
                StringBuilder joined = new StringBuilder();
                for (int i = 0; i < messages.size(); i++) {
                    if (i > 0) joined.append(" • ");
                    joined.append(messages.get(i));
                }
                m.compatibilityMessage = joined.toString();
            } else {
                m.compatibilityMessage = null;
            }
        }
    }

    public static String extractBaseMcVersion(String versionId) {
        if (versionId == null) return null;
        Matcher m = Pattern.compile("\\b(1\\.\\d+(?:\\.\\d+)?|\\d{2}\\.\\d+(?:\\.\\d+)?)\\b").matcher(versionId);
        return m.find() ? m.group(1) : null;
    }

    /**
     * Evaluates common Fabric/Quilt semver and Forge/NeoForge Maven version range constraints.
     */
    public static boolean isMcVersionCompatible(String constraint, String actualMcVersion) {
        if (constraint == null || constraint.trim().isEmpty() || actualMcVersion == null || actualMcVersion.trim().isEmpty()) {
            return true;
        }
        String c = constraint.trim();
        if ("*".equals(c)) return true;

        int[] actual = parseSemver(actualMcVersion);
        if (actual == null) return true;

        // Maven range e.g. [1.21,1.22) or [1.21.4,)
        if ((c.startsWith("[") || c.startsWith("(")) && (c.endsWith("]") || c.endsWith(")"))) {
            boolean minInclusive = c.startsWith("[");
            boolean maxInclusive = c.endsWith("]");
            String inner = c.substring(1, c.length() - 1);
            String[] parts = inner.split(",", -1);
            if (parts.length == 2) {
                String minStr = parts[0].trim();
                String maxStr = parts[1].trim();
                if (!minStr.isEmpty()) {
                    int[] minV = parseSemver(minStr);
                    if (minV != null) {
                        int cmp = compareSemver(actual, minV);
                        if (minInclusive ? cmp < 0 : cmp <= 0) return false;
                    }
                }
                if (!maxStr.isEmpty()) {
                    int[] maxV = parseSemver(maxStr);
                    if (maxV != null) {
                        int cmp = compareSemver(actual, maxV);
                        if (maxInclusive ? cmp > 0 : cmp >= 0) return false;
                    }
                }
                return true;
            }
        }

        // Fabric space-separated AND clauses, e.g. ">=1.21 <1.21.5"
        if (c.contains(" ")) {
            String[] tokens = c.split("\\s+");
            for (String token : tokens) {
                if (!isSingleSemverClauseMatch(token.trim(), actual)) {
                    return false;
                }
            }
            return true;
        }

        return isSingleSemverClauseMatch(c, actual);
    }

    private static boolean isSingleSemverClauseMatch(String clause, int[] actual) {
        if (clause.isEmpty() || "*".equals(clause)) return true;
        if (clause.startsWith(">=")) {
            int[] target = parseSemver(clause.substring(2));
            return target == null || compareSemver(actual, target) >= 0;
        }
        if (clause.startsWith("<=")) {
            int[] target = parseSemver(clause.substring(2));
            return target == null || compareSemver(actual, target) <= 0;
        }
        if (clause.startsWith(">")) {
            int[] target = parseSemver(clause.substring(1));
            return target == null || compareSemver(actual, target) > 0;
        }
        if (clause.startsWith("<")) {
            int[] target = parseSemver(clause.substring(1));
            return target == null || compareSemver(actual, target) < 0;
        }
        if (clause.startsWith("~")) {
            int[] target = parseSemver(clause.substring(1));
            if (target == null) return true;
            return actual[0] == target[0] && actual[1] == target[1] && compareSemver(actual, target) >= 0;
        }
        if (clause.startsWith("^")) {
            int[] target = parseSemver(clause.substring(1));
            if (target == null) return true;
            return actual[0] == target[0] && compareSemver(actual, target) >= 0;
        }
        if (clause.endsWith(".x") || clause.endsWith(".*")) {
            String prefix = clause.substring(0, clause.length() - 2);
            int[] target = parseSemver(prefix);
            if (target == null) return true;
            return actual[0] == target[0] && actual[1] == target[1];
        }
        int[] exact = parseSemver(clause);
        return exact == null || compareSemver(actual, exact) == 0;
    }

    private static int[] parseSemver(String s) {
        if (s == null) return null;
        Matcher m = SEMVER_PART.matcher(s.trim());
        if (!m.find()) return null;
        int major = Integer.parseInt(m.group(1));
        int minor = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
        int patch = m.group(3) != null ? Integer.parseInt(m.group(3)) : 0;
        return new int[]{major, minor, patch};
    }

    private static int compareSemver(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) return a[i] - b[i];
        }
        return 0;
    }

    public static boolean toggleMod(ModInfo mod) {
        if (mod == null || mod.file == null || !mod.file.exists()) return false;
        File target;
        if (mod.enabled) {
            target = new File(mod.file.getParentFile(), mod.file.getName() + DISABLED_SUFFIX);
        } else {
            String name = mod.file.getName();
            if (name.toLowerCase(Locale.US).endsWith(DISABLED_SUFFIX)) {
                name = name.substring(0, name.length() - DISABLED_SUFFIX.length());
            }
            target = new File(mod.file.getParentFile(), name);
        }
        boolean renamed = mod.file.renameTo(target);
        if (renamed) {
            mod.file = target;
            mod.fileName = target.getName();
            mod.enabled = !mod.enabled;
        }
        return renamed;
    }

    public static boolean deleteMod(ModInfo mod) {
        return mod != null && mod.file != null && mod.file.exists() && mod.file.delete();
    }

    public static File importModStream(InputStream inputStream, String fileName, File gameDir) throws IOException {
        if (fileName == null || !fileName.toLowerCase(Locale.US).endsWith(".jar")) {
            throw new IOException("Only .jar mod files can be imported.");
        }
        String safeName = sanitizeFileName(fileName);
        File modsDir = getModsDir(gameDir);
        if (!modsDir.exists() && !modsDir.mkdirs()) {
            throw new IOException("Unable to create mods directory.");
        }
        File tempFile = new File(modsDir, safeName + ".tmp");
        File destFile = new File(modsDir, safeName);
        copyWithZipValidation(inputStream, tempFile);
        if (destFile.exists()) {
            destFile.delete();
        }
        if (!tempFile.renameTo(destFile)) {
            tempFile.delete();
            throw new IOException("Failed to finalize imported mod file.");
        }
        return destFile;
    }

    public static void copyWithZipValidation(InputStream in, File destTemp) throws IOException {
        BufferedInputStream bis = new BufferedInputStream(in);
        FileOutputStream fos = new FileOutputStream(destTemp);
        try {
            byte[] header = new byte[4];
            int headerRead = bis.read(header);
            if (headerRead < 4 || header[0] != 0x50 || header[1] != 0x4B) {
                throw new IOException("Invalid JAR/ZIP file signature (expected PK header).");
            }
            fos.write(header, 0, headerRead);
            byte[] buf = new byte[16384];
            int read;
            while ((read = bis.read(buf)) != -1) {
                fos.write(buf, 0, read);
            }
            fos.flush();
        } catch (IOException e) {
            try {
                fos.close();
            } catch (IOException ignored) {
            }
            destTemp.delete();
            throw e;
        } finally {
            try {
                fos.close();
            } catch (IOException ignored) {
            }
        }
    }

    public static String sanitizeFileName(String name) {
        String clean = name.replace('\\', '/');
        int slash = clean.lastIndexOf('/');
        if (slash >= 0) clean = clean.substring(slash + 1);
        return clean.replaceAll("[^a-zA-Z0-9._()\\- ]", "_");
    }

    public static List<File> listConfigFiles(File gameDir) {
        List<File> result = new ArrayList<File>();
        File configDir = getConfigDir(gameDir);
        if (!configDir.exists() || !configDir.isDirectory()) return result;
        collectConfigFiles(configDir, result, 0);
        Collections.sort(result, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getAbsolutePath().compareToIgnoreCase(b.getAbsolutePath());
            }
        });
        return result;
    }

    private static void collectConfigFiles(File dir, List<File> out, int depth) {
        if (depth > 2 || out.size() > 150) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                collectConfigFiles(f, out, depth + 1);
            } else if (f.isFile()) {
                String lower = f.getName().toLowerCase(Locale.US);
                for (String ext : CONFIG_EXTENSIONS) {
                    if (lower.endsWith(ext)) {
                        out.add(f);
                        break;
                    }
                }
            }
        }
    }

    public static String readConfigFile(File file) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int read;
            while ((read = fis.read(buf)) != -1) {
                bos.write(buf, 0, read);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            fis.close();
        }
    }

    public static void writeConfigFile(File file, String content) throws IOException {
        FileOutputStream fos = new FileOutputStream(file);
        try {
            fos.write((content != null ? content : "").getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } finally {
            fos.close();
        }
    }

    private static String readZipEntry(ZipFile zip, ZipEntry entry) throws IOException {
        InputStream is = zip.getInputStream(entry);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int read;
            while ((read = is.read(buf)) != -1) {
                bos.write(buf, 0, read);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            is.close();
        }
    }

    private static String formatJsonConstraint(JsonElement el) {
        if (el == null) return "*";
        if (el.isJsonPrimitive()) return el.getAsString();
        if (el.isJsonArray()) {
            StringBuilder sb = new StringBuilder();
            JsonArray arr = el.getAsJsonArray();
            for (int i = 0; i < arr.size(); i++) {
                if (i > 0) sb.append(" | ");
                sb.append(arr.get(i).getAsString());
            }
            return sb.toString();
        }
        return "*";
    }

    private static String stripTomlComment(String line) {
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"' && (i == 0 || line.charAt(i - 1) != '\\')) {
                inQuotes = !inQuotes;
            } else if (ch == '#' && !inQuotes) {
                return line.substring(0, i);
            }
        }
        return line;
    }
}
