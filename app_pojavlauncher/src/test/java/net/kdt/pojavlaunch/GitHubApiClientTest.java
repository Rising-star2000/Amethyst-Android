package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.github.GitHubApiClient;
import net.kdt.pojavlaunch.github.GitHubModels;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GitHubApiClientTest {
    @Test
    public void testParseRepoIdentifier() {
        assertEquals("CaffeineMC/sodium", GitHubApiClient.parseRepoIdentifier("CaffeineMC/sodium"));
        assertEquals("IrisShaders/Iris", GitHubApiClient.parseRepoIdentifier("https://github.com/IrisShaders/Iris"));
        assertEquals("IrisShaders/Iris", GitHubApiClient.parseRepoIdentifier("https://github.com/IrisShaders/Iris/releases/tag/1.7"));
        assertEquals("owner/repo", GitHubApiClient.parseRepoIdentifier("https://github.com/owner/repo.git"));
        assertNull(GitHubApiClient.parseRepoIdentifier("https://evil.example.com/owner/repo"));
        assertNull(GitHubApiClient.parseRepoIdentifier("not a repo"));
    }

    @Test
    public void testClassifyAssetAndTags() {
        assertEquals(GitHubModels.AssetType.MOD_JAR,
                GitHubApiClient.classifyAsset("lithium-fabric-mc1.21.4-0.14.0.jar", ""));
        assertEquals(GitHubModels.AssetType.SHADER_ZIP,
                GitHubApiClient.classifyAsset("BSL_v8.2_shaders.zip", "shader pack"));
        assertEquals(GitHubModels.AssetType.RESOURCE_ZIP,
                GitHubApiClient.classifyAsset("Faithful-32x-resourcepack.zip", "resource pack"));
        assertEquals(GitHubModels.AssetType.OTHER,
                GitHubApiClient.classifyAsset("README.md", ""));

        List<String> tags = GitHubApiClient.extractCompatibilityTags("iris-fabric-1.21.4.jar", "Supports Fabric");
        assertTrue(tags.contains("Fabric"));
        assertTrue(tags.contains("Iris"));
        assertTrue(tags.contains("MC 1.21.4"));
    }

    @Test
    public void testAllowedDownloadUrls() {
        assertTrue(GitHubApiClient.isAllowedDownloadUrl("https://github.com/owner/repo/releases/download/v1/mod.jar"));
        assertTrue(GitHubApiClient.isAllowedDownloadUrl("https://objects.githubusercontent.com/some/asset.zip"));
        assertFalse(GitHubApiClient.isAllowedDownloadUrl("http://github.com/owner/repo/releases/download/v1/mod.jar"));
        assertFalse(GitHubApiClient.isAllowedDownloadUrl("https://example.com/mod.jar"));
    }
}
