package net.kdt.pojavlaunch.github;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Data models for the GitHub repository, release, and asset browser.
 */
public final class GitHubModels {
    private GitHubModels() {
    }

    public enum AssetType {
        MOD_JAR("Mod JAR"),
        SHADER_ZIP("Shader Pack"),
        RESOURCE_ZIP("Resource Pack"),
        OTHER("Archive / Other");

        public final String label;

        AssetType(String label) {
            this.label = label;
        }
    }

    public static class GitHubRepo {
        public String fullName;
        public String name;
        public String owner;
        public String description;
        public String htmlUrl;
        public int stars;
        public String updatedAt;
        public String license;
        public List<String> topics = new ArrayList<String>();
    }

    public static class GitHubRelease {
        public String tagName;
        public String name;
        public String body;
        public String publishedAt;
        public boolean prerelease;
        public List<GitHubAsset> assets = new ArrayList<GitHubAsset>();
    }

    public static class GitHubAsset {
        public String name;
        public String downloadUrl;
        public long sizeBytes;
        public String contentType;
        public AssetType assetType = AssetType.OTHER;
        public List<String> compatibilityTags = new ArrayList<String>();
    }

    public static class DownloadValidationResult {
        public final File destinationFile;
        public final String sha256Hex;
        public final AssetType detectedType;

        public DownloadValidationResult(File destinationFile, String sha256Hex, AssetType detectedType) {
            this.destinationFile = destinationFile;
            this.sha256Hex = sha256Hex;
            this.detectedType = detectedType;
        }
    }
}
