package net.kdt.pojavlaunch.fragments;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.LauncherActivity;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.mediatek.AccentThemeManager;
import net.kdt.pojavlaunch.multirt.MultiRTUtils;
import net.kdt.pojavlaunch.multirt.Runtime;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceJavaFragment;
import net.kdt.pojavlaunch.tasks.AsyncVersionList;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;
import net.kdt.pojavlaunch.versions.VersionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Dedicated Versions browser with automatic latest-release detection, JRE status,
 * filters, search, and one-tap profile switching.
 */
public class VersionsFragment extends Fragment {
    public static final String TAG = "VersionsFragment";

    private enum Filter { ALL, RELEASES, SNAPSHOTS, INSTALLED }

    private static class VersionRow {
        final String id;
        final String type;
        final String releaseDate;
        final boolean installed;
        final int requiredJava;

        VersionRow(String id, String type, String releaseDate, boolean installed, int requiredJava) {
            this.id = id;
            this.type = type;
            this.releaseDate = releaseDate;
            this.installed = installed;
            this.requiredJava = requiredJava;
        }
    }

    private TextView mLatestReleaseView;
    private TextView mLatestSnapshotView;
    private TextView mJreStatusView;
    private Button mUseLatestBtn;
    private EditText mSearchInput;
    private TextView mFilterAll, mFilterReleases, mFilterSnapshots, mFilterInstalled;
    private RecyclerView mRecycler;

    private Filter mCurrentFilter = Filter.RELEASES;
    private String mQuery = "";
    private final List<VersionRow> mAllRows = new ArrayList<VersionRow>();
    private final List<VersionRow> mFilteredRows = new ArrayList<VersionRow>();
    private VersionAdapter mAdapter;

    public VersionsFragment() {
        super(R.layout.fragment_versions);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mLatestReleaseView = view.findViewById(R.id.versions_latest_release);
        mLatestSnapshotView = view.findViewById(R.id.versions_latest_snapshot);
        mJreStatusView = view.findViewById(R.id.versions_jre_status);
        mUseLatestBtn = view.findViewById(R.id.versions_use_latest_btn);
        Button refreshBtn = view.findViewById(R.id.versions_refresh_btn);
        mSearchInput = view.findViewById(R.id.versions_search_input);
        mFilterAll = view.findViewById(R.id.filter_all);
        mFilterReleases = view.findViewById(R.id.filter_releases);
        mFilterSnapshots = view.findViewById(R.id.filter_snapshots);
        mFilterInstalled = view.findViewById(R.id.filter_installed);
        mRecycler = view.findViewById(R.id.versions_recycler);

        float radius = getResources().getDisplayMetrics().density * 10f;
        AccentThemeManager.applyAccentRoundedBackground(mUseLatestBtn, radius, true);
        mUseLatestBtn.setTextColor(0xFF0A0D12);

        mRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new VersionAdapter();
        mRecycler.setAdapter(mAdapter);

        refreshBtn.setOnClickListener(v -> refreshManifest());
        mUseLatestBtn.setOnClickListener(v -> {
            String latest = VersionManager.getLatestReleaseId();
            String target = latest != null ? MinecraftProfile.LATEST_RELEASE : MinecraftProfile.LATEST_RELEASE;
            VersionManager.createOrSwitchProfileToVersion(target, null);
            Toast.makeText(requireContext(),
                    "Profile set to Latest Release" + (latest != null ? " (" + latest + ")" : ""),
                    Toast.LENGTH_SHORT).show();
            if (getActivity() instanceof LauncherActivity) {
                ((LauncherActivity) getActivity()).navigateToSection(LauncherActivity.Section.HOME);
            }
        });

        mJreStatusView.setOnClickListener(v ->
                Tools.swapFragment(requireActivity(), LauncherPreferenceJavaFragment.class, "JAVA_PREFS", null));

        mFilterAll.setOnClickListener(v -> setFilter(Filter.ALL));
        mFilterReleases.setOnClickListener(v -> setFilter(Filter.RELEASES));
        mFilterSnapshots.setOnClickListener(v -> setFilter(Filter.SNAPSHOTS));
        mFilterInstalled.setOnClickListener(v -> setFilter(Filter.INSTALLED));

        mSearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                mQuery = s != null ? s.toString().trim().toLowerCase(Locale.US) : "";
                applyFilter();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        updateFilterChips();
        populateFromManifest();
        if (VersionManager.getManifest() == null) {
            refreshManifest();
        }
    }

    private void refreshManifest() {
        mLatestReleaseView.setText("Latest Release: Syncing Mojang metadata...");
        new AsyncVersionList().getVersionList(versions -> {
            if (versions != null) {
                ExtraCore.setValue(ExtraConstants.RELEASE_TABLE, versions);
            }
            if (getActivity() != null) {
                getActivity().runOnUiThread(this::populateFromManifest);
            }
        }, false);
    }

    private void populateFromManifest() {
        if (!isAdded()) return;
        updateJreStatus();

        String latestRel = VersionManager.getLatestReleaseId();
        String latestSnap = VersionManager.getLatestSnapshotId();
        mLatestReleaseView.setText("Latest Release: " + (latestRel != null ? latestRel : "Offline / Unavailable"));
        mLatestSnapshotView.setText("Latest Snapshot: " + (latestSnap != null ? latestSnap : "Unavailable"));

        mAllRows.clear();
        Set<String> installed = VersionManager.getInstalledVersionIds();
        JMinecraftVersionList manifest = VersionManager.getManifest();
        if (manifest != null && manifest.versions != null) {
            for (JMinecraftVersionList.Version v : manifest.versions) {
                if (v == null || v.id == null) continue;
                String date = (v.releaseTime != null && v.releaseTime.length() >= 10)
                        ? v.releaseTime.substring(0, 10) : "";
                mAllRows.add(new VersionRow(
                        v.id,
                        v.type != null ? v.type : "release",
                        date,
                        installed.contains(v.id),
                        VersionManager.getRecommendedJavaVersion(v.id)
                ));
            }
        }
        // Include locally installed custom/modded versions not listed in Mojang manifest
        for (String localId : installed) {
            boolean found = false;
            for (VersionRow r : mAllRows) {
                if (r.id.equals(localId)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                mAllRows.add(0, new VersionRow(
                        localId,
                        "modded",
                        "Local",
                        true,
                        VersionManager.getRecommendedJavaVersion(localId)
                ));
            }
        }
        applyFilter();
    }

    private void updateJreStatus() {
        try {
            List<Runtime> runtimes = MultiRTUtils.getInstalledRuntimes();
            if (runtimes.isEmpty()) {
                mJreStatusView.setText("JREs: Auto-download");
                return;
            }
            StringBuilder sb = new StringBuilder("JREs: ");
            int count = 0;
            for (Runtime rt : runtimes) {
                if (rt.javaVersion <= 0) continue;
                if (count > 0) sb.append(", ");
                sb.append(rt.javaVersion);
                count++;
                if (count >= 4) break;
            }
            mJreStatusView.setText(count > 0 ? sb.toString() : "JREs: Tap to manage");
        } catch (Throwable ignored) {
            mJreStatusView.setText("JREs: Tap to manage");
        }
    }

    private void setFilter(Filter filter) {
        mCurrentFilter = filter;
        updateFilterChips();
        applyFilter();
    }

    private void updateFilterChips() {
        styleChip(mFilterAll, mCurrentFilter == Filter.ALL);
        styleChip(mFilterReleases, mCurrentFilter == Filter.RELEASES);
        styleChip(mFilterSnapshots, mCurrentFilter == Filter.SNAPSHOTS);
        styleChip(mFilterInstalled, mCurrentFilter == Filter.INSTALLED);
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

    private void applyFilter() {
        mFilteredRows.clear();
        for (VersionRow row : mAllRows) {
            if (mCurrentFilter == Filter.RELEASES && !"release".equalsIgnoreCase(row.type)) continue;
            if (mCurrentFilter == Filter.SNAPSHOTS && !"snapshot".equalsIgnoreCase(row.type)) continue;
            if (mCurrentFilter == Filter.INSTALLED && !row.installed) continue;
            if (!mQuery.isEmpty() && !row.id.toLowerCase(Locale.US).contains(mQuery)) continue;
            mFilteredRows.add(row);
        }
        mAdapter.notifyDataSetChanged();
    }

    private class VersionAdapter extends RecyclerView.Adapter<VersionAdapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final TextView idText, typeBadge, installedBadge, metaText;
            final Button selectBtn;

            VH(View v) {
                super(v);
                idText = v.findViewById(R.id.version_id_text);
                typeBadge = v.findViewById(R.id.version_type_badge);
                installedBadge = v.findViewById(R.id.version_installed_badge);
                metaText = v.findViewById(R.id.version_meta_text);
                selectBtn = v.findViewById(R.id.version_select_btn);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_version_row, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            VersionRow row = mFilteredRows.get(position);
            holder.idText.setText(row.id);
            holder.typeBadge.setText(row.type);
            holder.installedBadge.setVisibility(row.installed ? View.VISIBLE : View.GONE);
            boolean hasJre = VersionManager.hasCompatibleRuntimeInstalled(row.requiredJava);
            String jreNote = "Java " + row.requiredJava + (hasJre ? " (ready)" : " (auto-download)");
            holder.metaText.setText(row.releaseDate.isEmpty() ? jreNote : (jreNote + " • " + row.releaseDate));
            holder.selectBtn.setOnClickListener(v -> {
                VersionManager.createOrSwitchProfileToVersion(row.id, null);
                Toast.makeText(requireContext(), "Active profile set to " + row.id, Toast.LENGTH_SHORT).show();
                if (getActivity() instanceof LauncherActivity) {
                    ((LauncherActivity) getActivity()).navigateToSection(LauncherActivity.Section.HOME);
                }
            });
        }

        @Override
        public int getItemCount() {
            return mFilteredRows.size();
        }
    }
}
