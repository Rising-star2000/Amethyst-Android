package net.kdt.pojavlaunch.github;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.kdt.pojavlaunch.mods.ModManager;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GitHub REST API client for searching Minecraft mods/shaders/resource packs,
 * viewing releases & changelogs, and downloading assets with HTTPS + ZIP magic-byte
 * + SHA-256 verification. Never executes downloaded code.
 */
public final class GitHubApiClient {
    private static final String USER_AGENT = "Amethyst-MediaTek-Launcher";
    private static final int TIMEOUT_MS = 12000;
    private static final Pattern REPO_URL_PATTERN = Pattern.compile(
            "^(?:https?://(?:www\\.)?github\\.com/)?([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\\.git)?(?:/.*)?$"
    );
    private static final Pattern MC_VER_PATTERN = Pattern.compile("\\b(1\\.(?:1[2-9]|2[0-9])(?:\\.\\d+)?|\\d{2}\\.\\d+(?:\\.\\d+)?)\\b");

    public interface ProgressCallback {
        void onProgress(long bytesRead, long totalBytes);
    }

    private GitHubApiClient() {
    }

    /**
     * Parses owner/repo or a full github.com URL into normalized "owner/repo".
     * Returns null if invalid or not a GitHub repo reference.
     */
    public static String parseRepoIdentifier(String input) {
        if (input == null) return null;
        String trimmed = input.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.contains("://") && !trimmed.toLowerCase(Locale.US).contains("github.com/")) {
            return null;
        }
        Matcher m = REPO_URL_PATTERN.matcher(trimmed);
        if (!m.matches()) return null;
        String owner = m.group(1);
        String repo = m.group(2);
        if (owner == null || repo == null || owner.isEmpty() || repo.isEmpty()) return null;
        if (".".equals(owner) || "..".equals(owner) || ".".equals(repo) || "..".equals(repo)) {
            return null;
        }
        return owner + "/" + repo;
    }

    public static List<GitHubModels.GitHubRepo> searchRepositories(String query, String category) throws IOException {
        String q = (query == null || query.trim().isEmpty()) ? "minecraft" : query.trim();
        if (category != null && !category.trim().isEmpty()) {
            String catLower = category.trim().toLowerCase(Locale.US);
            if (!q.toLowerCase(Locale.US).contains(catLower)) {
                q = q + " " + category.trim();
            }
        }
        if (!q.toLowerCase(Locale.US).contains("minecraft")) {
            q = q + " minecraft";
        }
        String encoded = URLEncoder.encode(q, "UTF-8");
        String url = "https://api.github.com/search/repositories?q=" + encoded + "&sort=stars&order=desc&per_page=20";
        String json = httpGetString(url);
        List<GitHubModels.GitHubRepo> results = new ArrayList<GitHubModels.GitHubRepo>();
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (!root.has("items") || !root.get("items").isJsonArray()) return results;
        for (JsonElement el : root.getAsJsonArray("items")) {
            if (!el.isJsonObject()) continue;
            results.add(parseRepoObject(el.getAsJsonObject()));
        }
        return results;
    }

    public static GitHubModels.GitHubRepo fetchRepository(String ownerRepo) throws IOException {
        String normalized = parseRepoIdentifier(ownerRepo);
        if (normalized == null) {
            throw new IOException("Invalid GitHub repository format. Use owner/repo or a https://github.com/owner/repo URL.");
        }
        String json = httpGetString("https://api.github.com/repos/" + normalized);
        return parseRepoObject(JsonParser.parseString(json).getAsJsonObject());
    }

    public static List<GitHubModels.GitHubRelease> fetchReleases(String ownerRepo) throws IOException {
        String normalized = parseRepoIdentifier(ownerRepo);
        if (normalized == null) {
            throw new IOException("Invalid GitHub repository identifier.");
        }
        String json = httpGetString("https://api.github.com/repos/" + normalized + "/releases?per_page=15");
        List<GitHubModels.GitHubRelease> releases = new ArrayList<GitHubModels.GitHubRelease>();
        JsonElement parsed = JsonParser.parseString(json);
        if (!parsed.isJsonArray()) return releases;

        for (JsonElement el : parsed.getAsJsonArray()) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            GitHubModels.GitHubRelease rel = new GitHubModels.GitHubRelease();
            rel.tagName = getString(obj, "tag_name", "unknown");
            rel.name = getString(obj, "name", rel.tagName);
            rel.body = getString(obj, "body", "");
            rel.publishedAt = getString(obj, "published_at", "");
            rel.prerelease = obj.has("prerelease") && obj.get("prerelease").getAsBoolean();

            String contextText = rel.tagName + " " + rel.name + " " + rel.body;
            if (obj.has("assets") && obj.get("assets").isJsonArray()) {
                JsonArray assets = obj.getAsJsonArray("assets");
                for (JsonElement aEl : assets) {
                    if (!aEl.isJsonObject()) continue;
                    JsonObject aObj = aEl.getAsJsonObject();
                    GitHubModels.GitHubAsset asset = new GitHubModels.GitHubAsset();
                    asset.name = getString(aObj, "name", "");
                    asset.downloadUrl = getString(aObj, "browser_download_url", "");
                    asset.sizeBytes = aObj.has("size") ? aObj.get("size").getAsLong() : 0L;
                    asset.contentType = getString(aObj, "content_type", "");
                    asset.assetType = classifyAsset(asset.name, contextText);
                    asset.compatibilityTags = extractCompatibilityTags(asset.name, contextText);
                    rel.assets.add(asset);
                }
            }
            releases.add(rel);
        }
        return releases;
    }

    public static GitHubModels.AssetType classifyAsset(String fileName, String contextText) {
        if (fileName == null) return GitHubModels.AssetType.OTHER;
        String lower = fileName.toLowerCase(Locale.US);
        String ctx = contextText == null ? "" : contextText.toLowerCase(Locale.US);
        if (lower.endsWith(".jar")) {
            return GitHubModels.AssetType.MOD_JAR;
        }
        if (lower.endsWith(".zip")) {
            if (lower.contains("shader") || ctx.contains("shaderpack") || ctx.contains("shader pack")) {
                return GitHubModels.AssetType.SHADER_ZIP;
            }
            if (lower.contains("resource") || lower.contains("texture") || ctx.contains("resourcepack") || ctx.contains("resource pack")) {
                return GitHubModels.AssetType.RESOURCE_ZIP;
            }
            return GitHubModels.AssetType.SHADER_ZIP;
        }
        return GitHubModels.AssetType.OTHER;
    }

    public static List<String> extractCompatibilityTags(String fileName, String releaseNotes) {
        Set<String> tags = new LinkedHashSet<String>();
        String combined = ((fileName == null ? "" : fileName) + " "
                + (releaseNotes == null ? "" : releaseNotes)).toLowerCase(Locale.US);
        if (combined.contains("neoforge")) tags.add("NeoForge");
        if (combined.contains("fabric")) tags.add("Fabric");
        if (combined.contains("quilt")) tags.add("Quilt");
        if (combined.contains("forge") && !combined.contains("neoforge")) tags.add("Forge");
        if (combined.contains("iris")) tags.add("Iris");
        if (combined.contains("optifine")) tags.add("OptiFine");

        String sourceForMc = fileName != null ? fileName : "";
        Matcher m = MC_VER_PATTERN.matcher(sourceForMc);
        int count = 0;
        while (m.find() && count < 3) {
            tags.add("MC " + m.group(1));
            count++;
        }
        if (count == 0 && releaseNotes != null) {
            Matcher mr = MC_VER_PATTERN.matcher(releaseNotes);
            if (mr.find()) {
                tags.add("MC " + mr.group(1));
            }
        }
        return new ArrayList<String>(tags);
    }

    public static boolean isAllowedDownloadUrl(String urlString) {
        if (urlString == null) return false;
        try {
            URL url = new URL(urlString);
            if (!"https".equalsIgnoreCase(url.getProtocol())) return false;
            String host = url.getHost().toLowerCase(Locale.US);
            return host.equals("github.com")
                    || host.equals("objects.githubusercontent.com")
                    || host.endsWith(".githubusercontent.com")
                    || host.equals("api.github.com");
        } catch (Exception e) {
            return false;
        }
    }

    public static GitHubModels.DownloadValidationResult downloadAndValidateAsset(
            GitHubModels.GitHubAsset asset,
            File destDir,
            ProgressCallback callback
    ) throws IOException {
        if (asset == null || !isAllowedDownloadUrl(asset.downloadUrl)) {
            throw new IOException("Blocked download URL: only HTTPS GitHub asset hosts are permitted.");
        }
        if (asset.assetType == GitHubModels.AssetType.OTHER) {
            throw new IOException("Unsupported asset type. Only .jar mods and .zip packs can be imported.");
        }
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw new IOException("Unable to create destination directory: " + destDir.getAbsolutePath());
        }

        String safeName = ModManager.sanitizeFileName(asset.name);
        File tempFile = new File(destDir, safeName + ".download.tmp");
        File finalFile = new File(destDir, safeName);

        HttpURLConnection conn = (HttpURLConnection) new URL(asset.downloadUrl).openConnection();
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS * 2);
        conn.setInstanceFollowRedirects(true);
        conn.connect();

        int code = conn.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK) {
            throw new IOException("GitHub returned HTTP " + code + ": " + conn.getResponseMessage());
        }

        long totalBytes = -1L;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            totalBytes = conn.getContentLengthLong();
        } else {
            totalBytes = conn.getContentLength();
        }
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }

        InputStream in = new BufferedInputStream(conn.getInputStream());
        FileOutputStream fos = new FileOutputStream(tempFile);
        try {
            byte[] header = new byte[4];
            int headerRead = in.read(header);
            if (headerRead < 4 || header[0] != 0x50 || header[1] != 0x4B) {
                throw new IOException("Downloaded file failed JAR/ZIP header validation (not a valid archive).");
            }
            fos.write(header, 0, headerRead);
            digest.update(header, 0, headerRead);

            long bytesRead = headerRead;
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                fos.write(buf, 0, n);
                digest.update(buf, 0, n);
                bytesRead += n;
                if (callback != null) {
                    callback.onProgress(bytesRead, totalBytes);
                }
            }
            fos.flush();
        } catch (IOException e) {
            try {
                fos.close();
            } catch (IOException ignored) {
            }
            tempFile.delete();
            throw e;
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
            }
            try {
                fos.close();
            } catch (IOException ignored) {
            }
            conn.disconnect();
        }

        if (finalFile.exists()) {
            finalFile.delete();
        }
        if (!tempFile.renameTo(finalFile)) {
            tempFile.delete();
            throw new IOException("Failed to move validated download into destination directory.");
        }

        byte[] hashBytes = digest.digest();
        StringBuilder hex = new StringBuilder(hashBytes.length * 2);
        for (byte b : hashBytes) {
            hex.append(String.format(Locale.US, "%02x", b & 0xFF));
        }
        return new GitHubModels.DownloadValidationResult(finalFile, hex.toString(), asset.assetType);
    }

    private static GitHubModels.GitHubRepo parseRepoObject(JsonObject obj) {
        GitHubModels.GitHubRepo repo = new GitHubModels.GitHubRepo();
        repo.fullName = getString(obj, "full_name", "");
        repo.name = getString(obj, "name", "");
        if (obj.has("owner") && obj.get("owner").isJsonObject()) {
            repo.owner = getString(obj.getAsJsonObject("owner"), "login", "");
        }
        repo.description = getString(obj, "description", "No description provided.");
        repo.htmlUrl = getString(obj, "html_url", "");
        repo.stars = obj.has("stargazers_count") ? obj.get("stargazers_count").getAsInt() : 0;
        repo.updatedAt = getString(obj, "updated_at", "");
        if (obj.has("license") && obj.get("license").isJsonObject()) {
            repo.license = getString(obj.getAsJsonObject("license"), "spdx_id", "Unknown");
        } else {
            repo.license = "Unspecified";
        }
        if (obj.has("topics") && obj.get("topics").isJsonArray()) {
            for (JsonElement t : obj.getAsJsonArray("topics")) {
                if (t.isJsonPrimitive()) repo.topics.add(t.getAsString());
            }
        }
        return repo;
    }

    private static String httpGetString(String urlString) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.connect();

        int code = conn.getResponseCode();
        if (code == 403) {
            throw new IOException("GitHub API rate limit reached (HTTP 403). Please try again shortly.");
        }
        if (code != HttpURLConnection.HTTP_OK) {
            throw new IOException("GitHub API returned HTTP " + code + ": " + conn.getResponseMessage());
        }
        InputStream is = conn.getInputStream();
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            is.close();
            conn.disconnect();
        }
    }

    private static String getString(JsonObject obj, String key, String fallback) {
        if (obj.has(key) && !obj.get(key).isJsonNull() && obj.get(key).isJsonPrimitive()) {
            return obj.get(key).getAsString();
        }
        return fallback;
    }
}
