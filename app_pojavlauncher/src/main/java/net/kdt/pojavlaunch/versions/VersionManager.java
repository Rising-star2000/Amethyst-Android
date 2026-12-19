package net.kdt.pojavlaunch.versions;

import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.multirt.MultiRTUtils;
import net.kdt.pojavlaunch.multirt.Runtime;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.tasks.AsyncMinecraftDownloader;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileReader;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Manages Minecraft Java Edition version metadata resolution, installed versions,
 * required Java runtime detection, mod loader detection, and profile switching.
 */
public final class VersionManager {
    private static final Pattern MC_SEMVER = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");

    private VersionManager() {
    }

    public static JMinecraftVersionList getManifest() {
        return (JMinecraftVersionList) ExtraCore.getValue(ExtraConstants.RELEASE_TABLE);
    }

    public static String getLatestReleaseId() {
        JMinecraftVersionList list = getManifest();
        if (list != null && list.latest != null && list.latest.containsKey("release")) {
            return list.latest.get("release");
        }
        return null;
    }

    public static String getLatestSnapshotId() {
        JMinecraftVersionList list = getManifest();
        if (list != null && list.latest != null && list.latest.containsKey("snapshot")) {
            return list.latest.get("snapshot");
        }
        return null;
    }

    public static Set<String> getInstalledVersionIds() {
        Set<String> installed = new HashSet<String>();
        if (Tools.DIR_HOME_VERSION == null) return installed;
        File versionsDir = new File(Tools.DIR_HOME_VERSION);
        File[] children = versionsDir.listFiles();
        if (children == null) return installed;
        for (File dir : children) {
            if (!dir.isDirectory()) continue;
            File json = new File(dir, dir.getName() + ".json");
            if (json.exists() && json.isFile()) {
                installed.add(dir.getName());
            }
        }
        return installed;
    }

    public static int getRecommendedJavaVersion(String versionId) {
        if (versionId == null || versionId.trim().isEmpty()) {
            return 21;
        }
        String normalized = AsyncMinecraftDownloader.normalizeVersionId(versionId);
        // Prefer official javaVersion metadata from installed version JSON when present
        if (Tools.DIR_HOME_VERSION != null && normalized != null) {
            File jsonFile = new File(Tools.DIR_HOME_VERSION + "/" + normalized + "/" + normalized + ".json");
            if (jsonFile.exists() && jsonFile.isFile()) {
                FileReader reader = null;
                try {
                    reader = new FileReader(jsonFile);
                    JsonObject obj = JsonParser.parseReader(reader).getAsJsonObject();
                    if (obj.has("javaVersion") && obj.get("javaVersion").isJsonObject()) {
                        JsonObject jv = obj.getAsJsonObject("javaVersion");
                        if (jv.has("majorVersion")) {
                            return jv.get("majorVersion").getAsInt();
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (reader != null) {
                        try {
                            reader.close();
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        }
        return inferJavaVersionFromId(normalized != null ? normalized : versionId);
    }

    /**
     * Infers the expected Java major version from a Minecraft version ID when JSON metadata isn't cached yet.
     */
    public static int inferJavaVersionFromId(String versionId) {
        if (versionId == null) return 21;
        String lower = versionId.toLowerCase(Locale.US);
        // Modern snapshot/year-based versioning (e.g. 26.x+)
        Matcher matcher = MC_SEMVER.matcher(lower);
        if (matcher.find()) {
            int major = Integer.parseInt(matcher.group(1));
            int minor = Integer.parseInt(matcher.group(2));
            int patch = matcher.group(3) != null ? Integer.parseInt(matcher.group(3)) : 0;

            if (major >= 26) {
                return 25;
            }
            if (major == 1) {
                if (minor >= 21 || (minor == 20 && patch >= 5)) {
                    return 21;
                }
                if (minor >= 17) {
                    return 17;
                }
                return 8;
            }
        }
        if (lower.startsWith("26w") || lower.startsWith("25w")) {
            return 21;
        }
        if (lower.startsWith("24w") && lower.compareTo("24w14a") >= 0) {
            return 21;
        }
        if (lower.startsWith("22w") || lower.startsWith("23w") || lower.startsWith("21w")) {
            return 17;
        }
        return 8;
    }

    public static boolean hasCompatibleRuntimeInstalled(int requiredJavaMajor) {
        try {
            List<Runtime> runtimes = MultiRTUtils.getInstalledRuntimes();
            for (Runtime rt : runtimes) {
                if (rt.javaVersion >= requiredJavaMajor) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static String detectModLoader(String versionId) {
        if (versionId == null || versionId.trim().isEmpty()) {
            return "Vanilla";
        }
        String lower = versionId.toLowerCase(Locale.US);
        if (lower.contains("neoforge")) return "NeoForge";
        if (lower.contains("fabric")) return "Fabric";
        if (lower.contains("quilt")) return "Quilt";
        if (lower.contains("forge")) return "Forge";
        if (lower.contains("optifine")) return "OptiFine";
        if (lower.contains("lwjgl3ify")) return "LWJGL3ify";
        return "Vanilla";
    }

    public static String createOrSwitchProfileToVersion(String versionId, String profileName) {
        LauncherProfiles.load();
        String targetVersion = (versionId == null || versionId.trim().isEmpty())
                ? MinecraftProfile.LATEST_RELEASE
                : versionId.trim();

        String currentKey = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, "");
        MinecraftProfile existing = LauncherProfiles.mainProfileJson.profiles.get(currentKey);
        if (existing != null && profileName == null) {
            existing.lastVersionId = targetVersion;
            LauncherProfiles.write();
            ExtraCore.setValue(ExtraConstants.REFRESH_VERSION_SPINNER, currentKey);
            return currentKey;
        }

        MinecraftProfile profile = MinecraftProfile.createTemplate();
        profile.name = (profileName == null || profileName.trim().isEmpty()) ? targetVersion : profileName.trim();
        profile.lastVersionId = targetVersion;
        String newKey = LauncherProfiles.getFreeProfileKey();
        LauncherProfiles.mainProfileJson.profiles.put(newKey, profile);
        LauncherProfiles.write();
        LauncherPreferences.DEFAULT_PREF.edit()
                .putString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, newKey)
                .apply();
        ExtraCore.setValue(ExtraConstants.REFRESH_VERSION_SPINNER, newKey);
        return newKey;
    }
}
