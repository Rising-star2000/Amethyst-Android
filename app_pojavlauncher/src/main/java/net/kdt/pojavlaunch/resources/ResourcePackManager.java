package net.kdt.pojavlaunch.resources;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.kdt.pojavlaunch.mods.ModManager;
import net.kdt.pojavlaunch.utils.MCOptionUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Manages Minecraft resource packs inside resourcepacks/ and keeps enabled packs
 * synchronized with options.txt.
 */
public final class ResourcePackManager {
    private ResourcePackManager() {
    }

    public static File getResourcePacksDir(File gameDir) {
        return new File(gameDir, "resourcepacks");
    }

    public static List<ResourcePackInfo> listResourcePacks(File gameDir) {
        List<ResourcePackInfo> packs = new ArrayList<ResourcePackInfo>();
        File dir = getResourcePacksDir(gameDir);
        if (!dir.exists() || !dir.isDirectory()) return packs;

        Set<String> enabledEntries = readEnabledEntriesFromOptions(gameDir);
        File[] files = dir.listFiles();
        if (files == null) return packs;

        for (File file : files) {
            boolean isZip = file.isFile() && file.getName().toLowerCase(Locale.US).endsWith(".zip");
            boolean isDir = file.isDirectory() && new File(file, "pack.mcmeta").isFile();
            if (!isZip && !isDir) continue;

            ResourcePackInfo info = new ResourcePackInfo();
            info.file = file;
            info.name = file.getName();
            info.sizeBytes = isZip ? file.length() : 0L;
            info.enabled = enabledEntries.contains("\"file/" + info.name + "\"")
                    || enabledEntries.contains("file/" + info.name);
            parseMcMeta(file, info);
            packs.add(info);
        }

        Collections.sort(packs, new Comparator<ResourcePackInfo>() {
            @Override
            public int compare(ResourcePackInfo a, ResourcePackInfo b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return packs;
    }

    private static Set<String> readEnabledEntriesFromOptions(File gameDir) {
        MCOptionUtils.load(gameDir.getAbsolutePath());
        String raw = MCOptionUtils.get("resourcePacks");
        Set<String> set = new LinkedHashSet<String>();
        if (raw == null || raw.trim().isEmpty()) {
            return set;
        }
        String inner = raw.trim();
        if (inner.startsWith("[")) inner = inner.substring(1);
        if (inner.endsWith("]")) inner = inner.substring(0, inner.length() - 1);
        if (inner.trim().isEmpty()) return set;

        String[] parts = inner.split(",");
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) set.add(trimmed);
        }
        return set;
    }

    public static void setPackEnabled(File gameDir, String packName, boolean enabled) {
        MCOptionUtils.load(gameDir.getAbsolutePath());
        Set<String> current = readEnabledEntriesFromOptions(gameDir);
        if (current.isEmpty()) {
            current.add("\"vanilla\"");
        }
        String tokenQuoted = "\"file/" + packName + "\"";
        String tokenPlain = "file/" + packName;
        if (enabled) {
            if (!current.contains(tokenQuoted) && !current.contains(tokenPlain)) {
                current.add(tokenQuoted);
            }
        } else {
            current.remove(tokenQuoted);
            current.remove(tokenPlain);
        }

        StringBuilder sb = new StringBuilder("[");
        int i = 0;
        for (String entry : current) {
            if (i++ > 0) sb.append(",");
            sb.append(entry);
        }
        sb.append("]");
        MCOptionUtils.set("resourcePacks", sb.toString());
        MCOptionUtils.save();
    }

    public static File importResourcePackZip(InputStream inputStream, String fileName, File gameDir) throws IOException {
        if (fileName == null || !fileName.toLowerCase(Locale.US).endsWith(".zip")) {
            throw new IOException("Only .zip resource packs can be imported.");
        }
        File dir = getResourcePacksDir(gameDir);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Unable to create resourcepacks directory.");
        }
        String safeName = ModManager.sanitizeFileName(fileName);
        File temp = new File(dir, safeName + ".tmp");
        File dest = new File(dir, safeName);
        ModManager.copyWithZipValidation(inputStream, temp);
        if (dest.exists()) dest.delete();
        if (!temp.renameTo(dest)) {
            temp.delete();
            throw new IOException("Failed to finalize resource pack import.");
        }
        return dest;
    }

    public static boolean deletePack(File gameDir, ResourcePackInfo info) {
        if (info == null || info.file == null || !info.file.exists()) return false;
        setPackEnabled(gameDir, info.name, false);
        return deleteRecursive(info.file);
    }

    private static boolean deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        return f.delete();
    }

    private static void parseMcMeta(File file, ResourcePackInfo info) {
        String json = null;
        if (file.isFile()) {
            ZipFile zip = null;
            try {
                zip = new ZipFile(file);
                ZipEntry entry = zip.getEntry("pack.mcmeta");
                if (entry != null) {
                    json = readStream(zip.getInputStream(entry));
                }
            } catch (Exception ignored) {
            } finally {
                if (zip != null) {
                    try {
                        zip.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        } else if (file.isDirectory()) {
            File meta = new File(file, "pack.mcmeta");
            if (meta.isFile()) {
                try {
                    json = readStream(new FileInputStream(meta));
                } catch (Exception ignored) {
                }
            }
        }
        if (json == null || json.isEmpty()) {
            info.description = "No pack.mcmeta metadata";
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("pack") && root.get("pack").isJsonObject()) {
                JsonObject pack = root.getAsJsonObject("pack");
                if (pack.has("pack_format") && pack.get("pack_format").isJsonPrimitive()) {
                    info.packFormat = pack.get("pack_format").getAsInt();
                }
                if (pack.has("description")) {
                    JsonElement desc = pack.get("description");
                    info.description = desc.isJsonPrimitive() ? desc.getAsString() : desc.toString();
                }
            }
        } catch (Exception ignored) {
            info.description = "Invalid pack.mcmeta";
        }
    }

    private static String readStream(InputStream is) throws IOException {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            is.close();
        }
    }
}
