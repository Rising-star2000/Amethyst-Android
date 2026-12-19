package net.kdt.pojavlaunch.fragments;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension;
import net.kdt.pojavlaunch.mediatek.AccentThemeManager;
import net.kdt.pojavlaunch.resources.ResourcePackInfo;
import net.kdt.pojavlaunch.resources.ResourcePackManager;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manages Minecraft resource packs synchronized with options.txt.
 */
public class ResourcePacksFragment extends Fragment {
    public static final String TAG = "ResourcePacksFragment";

    private TextView mEmptyText;
    private RecyclerView mRecycler;
    private final List<ResourcePackInfo> mPacks = new ArrayList<ResourcePackInfo>();
    private PackAdapter mAdapter;

    private final ActivityResultLauncher<Object> mImportLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("zip"), this::handleImport);

    public ResourcePacksFragment() {
        super(R.layout.fragment_resource_packs);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mEmptyText = view.findViewById(R.id.rp_empty_text);
        mRecycler = view.findViewById(R.id.rp_recycler);

        Button importBtn = view.findViewById(R.id.rp_import_btn);
        float radius = getResources().getDisplayMetrics().density * 10f;
        AccentThemeManager.applyAccentRoundedBackground(importBtn, radius, true);
        importBtn.setTextColor(0xFF0A0D12);

        importBtn.setOnClickListener(v -> mImportLauncher.launch(null));
        view.findViewById(R.id.rp_refresh_btn).setOnClickListener(v -> reloadPacks());

        mRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new PackAdapter();
        mRecycler.setAdapter(mAdapter);
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadPacks();
    }

    private File getGameDir() {
        LauncherProfiles.load();
        return Tools.getGameDirPath(LauncherProfiles.getCurrentProfile());
    }

    private void reloadPacks() {
        if (!isAdded()) return;
        mPacks.clear();
        mPacks.addAll(ResourcePackManager.listResourcePacks(getGameDir()));
        mEmptyText.setVisibility(mPacks.isEmpty() ? View.VISIBLE : View.GONE);
        mAdapter.notifyDataSetChanged();
    }

    private void handleImport(Uri uri) {
        if (uri == null || !isAdded()) return;
        try {
            String fileName = Tools.getFileName(requireContext(), uri);
            if (fileName == null || !fileName.toLowerCase(Locale.US).endsWith(".zip")) {
                fileName = "resource_pack.zip";
            }
            InputStream is = requireContext().getContentResolver().openInputStream(uri);
            if (is == null) throw new IOException("Unable to open ZIP file.");
            try {
                ResourcePackManager.importResourcePackZip(is, fileName, getGameDir());
            } finally {
                is.close();
            }
            Toast.makeText(requireContext(), "Imported " + fileName, Toast.LENGTH_SHORT).show();
            reloadPacks();
        } catch (IOException e) {
            Toast.makeText(requireContext(), "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private class PackAdapter extends RecyclerView.Adapter<PackAdapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final TextView nameText, descText, metaText;
            final Switch enableSwitch;
            final ImageButton deleteBtn;

            VH(View v) {
                super(v);
                nameText = v.findViewById(R.id.rp_name_text);
                descText = v.findViewById(R.id.rp_desc_text);
                metaText = v.findViewById(R.id.rp_meta_text);
                enableSwitch = v.findViewById(R.id.rp_enable_switch);
                deleteBtn = v.findViewById(R.id.rp_delete_btn);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_resource_pack_row, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final ResourcePackInfo pack = mPacks.get(position);
            holder.nameText.setText(pack.name);
            holder.descText.setText(pack.description != null ? pack.description : "");
            String size = pack.sizeBytes > 0
                    ? String.format(Locale.US, " • %.2f MB", pack.sizeBytes / (1024.0 * 1024.0)) : "";
            holder.metaText.setText("Pack format " + pack.packFormat + size);

            holder.enableSwitch.setOnCheckedChangeListener(null);
            holder.enableSwitch.setChecked(pack.enabled);
            holder.enableSwitch.setOnCheckedChangeListener((btn, checked) -> {
                ResourcePackManager.setPackEnabled(getGameDir(), pack.name, checked);
                pack.enabled = checked;
            });

            holder.deleteBtn.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                    .setTitle("Remove Resource Pack")
                    .setMessage("Delete " + pack.name + "?")
                    .setPositiveButton(R.string.global_remove, (d, w) -> {
                        ResourcePackManager.deletePack(getGameDir(), pack);
                        reloadPacks();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show());
        }

        @Override
        public int getItemCount() {
            return mPacks.size();
        }
    }
}
