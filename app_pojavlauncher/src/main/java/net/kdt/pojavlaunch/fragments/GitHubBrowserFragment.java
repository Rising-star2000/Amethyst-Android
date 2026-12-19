package net.kdt.pojavlaunch.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.github.GitHubApiClient;
import net.kdt.pojavlaunch.github.GitHubModels;
import net.kdt.pojavlaunch.mediatek.AccentThemeManager;
import net.kdt.pojavlaunch.mods.ModManager;
import net.kdt.pojavlaunch.resources.ResourcePackManager;
import net.kdt.pojavlaunch.shaders.ShaderManager;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * GitHub repository, release, changelog, and asset browser with direct URL entry,
 * untrusted-repository warning dialogs, and validated JAR/ZIP downloads.
 */
public class GitHubBrowserFragment extends Fragment {
    public static final String TAG = "GitHubBrowserFragment";

    private EditText mSearchInput;
    private TextView mStatusText;
    private TextView mChipMods, mChipShaders, mChipResources, mChipPerf;
    private RecyclerView mRecycler;

    private String mCategory = "mod";
    private final List<GitHubModels.GitHubRepo> mRepos = new ArrayList<GitHubModels.GitHubRepo>();
    private RepoAdapter mAdapter;

    public GitHubBrowserFragment() {
        super(R.layout.fragment_github_browser);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mSearchInput = view.findViewById(R.id.gh_search_input);
        mStatusText = view.findViewById(R.id.gh_status_text);
        mChipMods = view.findViewById(R.id.gh_chip_mods);
        mChipShaders = view.findViewById(R.id.gh_chip_shaders);
        mChipResources = view.findViewById(R.id.gh_chip_resources);
        mChipPerf = view.findViewById(R.id.gh_chip_perf);
        mRecycler = view.findViewById(R.id.gh_recycler);

        Button searchBtn = view.findViewById(R.id.gh_search_btn);
        float radius = getResources().getDisplayMetrics().density * 10f;
        AccentThemeManager.applyAccentRoundedBackground(searchBtn, radius, true);
        searchBtn.setTextColor(0xFF0A0D12);

        searchBtn.setOnClickListener(v -> runSearchOrOpenRepo());
        mChipMods.setOnClickListener(v -> selectCategory("mod", "minecraft fabric mod"));
        mChipShaders.setOnClickListener(v -> selectCategory("shader", "minecraft shader pack"));
        mChipResources.setOnClickListener(v -> selectCategory("resourcepack", "minecraft resource pack"));
        mChipPerf.setOnClickListener(v -> selectCategory("performance", "minecraft optimization mod"));

        mRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new RepoAdapter();
        mRecycler.setAdapter(mAdapter);
        updateCategoryChips();
    }

    private void selectCategory(String cat, String defaultQuery) {
        mCategory = cat;
        updateCategoryChips();
        if (mSearchInput.getText().toString().trim().isEmpty()) {
            mSearchInput.setText(defaultQuery);
        }
        runSearchOrOpenRepo();
    }

    private void updateCategoryChips() {
        styleChip(mChipMods, "mod".equals(mCategory));
        styleChip(mChipShaders, "shader".equals(mCategory));
        styleChip(mChipResources, "resourcepack".equals(mCategory));
        styleChip(mChipPerf, "performance".equals(mCategory));
    }

    private void styleChip(TextView chip, boolean active) {
        float radius = getResources().getDisplayMetrics().density * 10f;
        if (active) {
            AccentThemeManager.applyAccentRoundedBackground(chip, radius, false);
            chip.setTextColor(AccentThemeManager.getAccentColor());
        } else {
            chip.setBackgroundResource(R.drawable.bg_dark_chip);
            chip.setTextColor(getResources().getColor(R.color.secondary_text));
        }
    }

    private void runSearchOrOpenRepo() {
        final String raw = mSearchInput.getText().toString().trim();
        if (raw.isEmpty()) {
            Toast.makeText(requireContext(), "Enter a search term or owner/repo URL", Toast.LENGTH_SHORT).show();
            return;
        }
        // Direct GitHub repo URL or owner/repo input
        final String directRepo = (raw.contains("/") && !raw.contains(" "))
                ? GitHubApiClient.parseRepoIdentifier(raw) : null;
        if (directRepo != null) {
            mStatusText.setText("Loading " + directRepo + "...");
            PojavApplication.sExecutorService.execute(() -> {
                try {
                    final GitHubModels.GitHubRepo repo = GitHubApiClient.fetchRepository(directRepo);
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            mRepos.clear();
                            mRepos.add(repo);
                            mAdapter.notifyDataSetChanged();
                            mStatusText.setText("Loaded " + repo.fullName);
                            openReleasesDialog(repo);
                        });
                    }
                } catch (IOException e) {
                    showStatusError("Failed to open repository: " + e.getMessage());
                }
            });
            return;
        }

        mStatusText.setText("Searching GitHub...");
        PojavApplication.sExecutorService.execute(() -> {
            try {
                final List<GitHubModels.GitHubRepo> list = GitHubApiClient.searchRepositories(raw, mCategory);
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        mRepos.clear();
                        mRepos.addAll(list);
                        mAdapter.notifyDataSetChanged();
                        mStatusText.setText(list.size() + " repository result(s). Tap one to view releases.");
                    });
                }
            } catch (IOException e) {
                showStatusError("Search error: " + e.getMessage());
            }
        });
    }

    private void showStatusError(final String msg) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> mStatusText.setText(msg));
        }
    }

    private void openReleasesDialog(final GitHubModels.GitHubRepo repo) {
        mStatusText.setText("Fetching releases for " + repo.fullName + "...");
        PojavApplication.sExecutorService.execute(() -> {
            try {
                final List<GitHubModels.GitHubRelease> releases = GitHubApiClient.fetchReleases(repo.fullName);
                if (getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (!isAdded()) return;
                    if (releases.isEmpty()) {
                        mStatusText.setText("No releases found for " + repo.fullName);
                        new AlertDialog.Builder(requireContext())
                                .setTitle(repo.fullName)
                                .setMessage("No published GitHub releases were found for this repository.")
                                .setPositiveButton(android.R.string.ok, null)
                                .show();
                        return;
                    }
                    mStatusText.setText("Showing " + releases.size() + " release(s) for " + repo.fullName);
                    String[] items = new String[releases.size()];
                    for (int i = 0; i < releases.size(); i++) {
                        GitHubModels.GitHubRelease r = releases.get(i);
                        items[i] = r.tagName + (r.prerelease ? " (pre-release)" : "")
                                + " • " + r.assets.size() + " asset(s)";
                    }
                    new AlertDialog.Builder(requireContext())
                            .setTitle(repo.fullName + " — Releases")
                            .setItems(items, (d, which) -> showReleaseDetails(repo, releases.get(which)))
                            .setNegativeButton("Close", null)
                            .show();
                });
            } catch (IOException e) {
                showStatusError("Failed to fetch releases: " + e.getMessage());
            }
        });
    }

    private void showReleaseDetails(final GitHubModels.GitHubRepo repo, final GitHubModels.GitHubRelease release) {
        String notes = (release.body == null || release.body.trim().isEmpty())
                ? "No changelog notes provided." : release.body.trim();
        if (notes.length() > 1000) notes = notes.substring(0, 1000) + "...";

        final List<GitHubModels.GitHubAsset> supportedAssets = new ArrayList<GitHubModels.GitHubAsset>();
        for (GitHubModels.GitHubAsset a : release.assets) {
            if (a.assetType != GitHubModels.AssetType.OTHER) {
                supportedAssets.add(a);
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(repo.name + " " + release.tagName)
                .setMessage(notes)
                .setNegativeButton("Close", null);

        if (!supportedAssets.isEmpty()) {
            builder.setPositiveButton("Download Asset (" + supportedAssets.size() + ")", (d, w) ->
                    showAssetPicker(repo, supportedAssets));
        }
        builder.show();
    }

    private void showAssetPicker(final GitHubModels.GitHubRepo repo, final List<GitHubModels.GitHubAsset> assets) {
        String[] labels = new String[assets.size()];
        for (int i = 0; i < assets.size(); i++) {
            GitHubModels.GitHubAsset a = assets.get(i);
            String tags = a.compatibilityTags.isEmpty() ? "" : (" [" + joinTags(a.compatibilityTags) + "]");
            labels[i] = a.name + " (" + a.assetType.label + ", "
                    + String.format(Locale.US, "%.2f MB", a.sizeBytes / (1024.0 * 1024.0)) + ")" + tags;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Select Download Asset")
                .setItems(labels, (d, which) -> confirmAndDownload(repo, assets.get(which)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void confirmAndDownload(final GitHubModels.GitHubRepo repo, final GitHubModels.GitHubAsset asset) {
        LauncherProfiles.load();
        final File gameDir = Tools.getGameDirPath(LauncherProfiles.getCurrentProfile());
        final File destDir;
        if (asset.assetType == GitHubModels.AssetType.MOD_JAR) {
            destDir = ModManager.getModsDir(gameDir);
        } else if (asset.assetType == GitHubModels.AssetType.SHADER_ZIP) {
            destDir = ShaderManager.getShaderPacksDir(gameDir);
        } else {
            destDir = ResourcePackManager.getResourcePacksDir(gameDir);
        }

        String warning = "Untrusted Third-Party Repository Warning:\n\n"
                + "Repository: " + repo.fullName + "\n"
                + "File: " + asset.name + " (" + asset.assetType.label + ")\n"
                + "Target Folder: " + destDir.getName() + "/\n\n"
                + "Only download mods, shaders, and packs from authors you trust. "
                + "This launcher validates the archive header and SHA-256 checksum and NEVER automatically executes downloaded code.";

        new AlertDialog.Builder(requireContext())
                .setTitle("Verify Download Source")
                .setMessage(warning)
                .setPositiveButton("Download & Import", (d, w) -> startDownload(asset, destDir))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void startDownload(final GitHubModels.GitHubAsset asset, final File destDir) {
        mStatusText.setText("Downloading " + asset.name + "...");
        PojavApplication.sExecutorService.execute(() -> {
            try {
                final GitHubModels.DownloadValidationResult res = GitHubApiClient.downloadAndValidateAsset(
                        asset,
                        destDir,
                        (read, total) -> {
                            if (getActivity() != null && total > 0) {
                                final int pct = (int) ((read * 100L) / total);
                                getActivity().runOnUiThread(() ->
                                        mStatusText.setText("Downloading " + asset.name + " (" + pct + "%)..."));
                            }
                        }
                );
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        String shortHash = res.sha256Hex.length() >= 12 ? res.sha256Hex.substring(0, 12) : res.sha256Hex;
                        mStatusText.setText("Imported " + res.destinationFile.getName() + " (SHA-256: " + shortHash + "...)");
                        Toast.makeText(requireContext(),
                                "Validated & imported " + res.destinationFile.getName(), Toast.LENGTH_LONG).show();
                    });
                }
            } catch (IOException e) {
                showStatusError("Download blocked/failed: " + e.getMessage());
            }
        });
    }

    private static String joinTags(List<String> tags) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(tags.get(i));
        }
        return sb.toString();
    }

    private class RepoAdapter extends RecyclerView.Adapter<RepoAdapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final TextView name, stars, desc, meta;

            VH(View v) {
                super(v);
                name = v.findViewById(R.id.gh_repo_name);
                stars = v.findViewById(R.id.gh_repo_stars);
                desc = v.findViewById(R.id.gh_repo_desc);
                meta = v.findViewById(R.id.gh_repo_meta);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_github_repo, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final GitHubModels.GitHubRepo repo = mRepos.get(position);
            holder.name.setText(repo.fullName);
            holder.stars.setText("★ " + repo.stars);
            holder.desc.setText(repo.description);
            holder.meta.setText("License: " + repo.license + " • Tap to view releases & changelogs");
            holder.itemView.setOnClickListener(v -> openReleasesDialog(repo));
        }

        @Override
        public int getItemCount() {
            return mRepos.size();
        }
    }
}
