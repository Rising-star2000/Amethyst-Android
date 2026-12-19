package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.hasNoOnlineProfileDialog;
import static net.kdt.pojavlaunch.Tools.hasOnlineProfile;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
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
import net.kdt.pojavlaunch.mods.ModInfo;
import net.kdt.pojavlaunch.mods.ModManager;
import net.kdt.pojavlaunch.tasks.AsyncMinecraftDownloader;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages Java mods per profile: Fabric/Forge/NeoForge/Quilt installer shortcuts,
 * JAR import, enable/disable toggle, dependency & version checks, and config/ editing.
 */
public class ModsFragment extends Fragment {
    public static final String TAG = "ModsFragment";

    private TextView mHeaderText, mCompatSummary, mEmptyText;
    private RecyclerView mRecycler;
    private final List<ModInfo> mMods = new ArrayList<ModInfo>();
    private ModAdapter mAdapter;

    private final ActivityResultLauncher<Object> mImportJarLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), this::handleJarImport);

    public ModsFragment() {
        super(R.layout.fragment_mods);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mHeaderText = view.findViewById(R.id.mods_profile_header);
        mCompatSummary = view.findViewById(R.id.mods_compat_summary);
        mEmptyText = view.findViewById(R.id.mods_empty_text);
        mRecycler = view.findViewById(R.id.mods_recycler);

        Button importBtn = view.findViewById(R.id.mods_import_btn);
        float radius = getResources().getDisplayMetrics().density * 10f;
        AccentThemeManager.applyAccentRoundedBackground(importBtn, radius, true);
        importBtn.setTextColor(0xFF0A0D12);

        importBtn.setOnClickListener(v -> mImportJarLauncher.launch(null));
        view.findViewById(R.id.mods_config_btn).setOnClickListener(v -> showConfigFilesDialog());
        view.findViewById(R.id.mods_refresh_btn).setOnClickListener(v -> reloadMods());

        view.findViewById(R.id.mods_install_fabric).setOnClickListener(v -> openLoaderInstaller(FabricInstallFragment.class, FabricInstallFragment.TAG));
        view.findViewById(R.id.mods_install_forge).setOnClickListener(v -> openLoaderInstaller(ForgeInstallFragment.class, ForgeInstallFragment.TAG));
        view.findViewById(R.id.mods_install_neoforge).setOnClickListener(v -> openLoaderInstaller(NeoForgeInstallFragment.class, NeoForgeInstallFragment.TAG));
        view.findViewById(R.id.mods_install_quilt).setOnClickListener(v -> openLoaderInstaller(QuiltInstallFragment.class, QuiltInstallFragment.TAG));

        mRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new ModAdapter();
        mRecycler.setAdapter(mAdapter);
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadMods();
    }

    private void openLoaderInstaller(Class<? extends Fragment> cls, String tag) {
        if (!hasOnlineProfile()) {
            hasNoOnlineProfileDialog(requireActivity());
            return;
        }
        Tools.swapFragment(requireActivity(), cls, tag, null);
    }

    private File getGameDir() {
        LauncherProfiles.load();
        MinecraftProfile p = LauncherProfiles.getCurrentProfile();
        return Tools.getGameDirPath(p);
    }

    private String getActiveMcVersion() {
        LauncherProfiles.load();
        MinecraftProfile p = LauncherProfiles.getCurrentProfile();
        return AsyncMinecraftDownloader.normalizeVersionId(p.lastVersionId);
    }

    private void reloadMods() {
        if (!isAdded()) return;
        LauncherProfiles.load();
        MinecraftProfile profile = LauncherProfiles.getCurrentProfile();
        File gameDir = Tools.getGameDirPath(profile);
        String activeVer = AsyncMinecraftDownloader.normalizeVersionId(profile.lastVersionId);

        mHeaderText.setText((profile.name != null ? profile.name : "Default") + " • MC " + (activeVer != null ? activeVer : "latest"));
        mMods.clear();
        mMods.addAll(ModManager.listMods(gameDir, activeVer));

        int enabledCount = 0;
        int warningCount = 0;
        for (ModInfo m : mMods) {
            if (m.enabled) enabledCount++;
            if (m.hasWarnings()) warningCount++;
        }
        mCompatSummary.setText(enabledCount + " enabled / " + mMods.size() + " total"
                + (warningCount > 0 ? " • " + warningCount + " compatibility warning(s)" : " • No conflicts detected"));
        mEmptyText.setVisibility(mMods.isEmpty() ? View.VISIBLE : View.GONE);
        mAdapter.notifyDataSetChanged();
    }

    private void handleJarImport(Uri uri) {
        if (uri == null || !isAdded()) return;
        try {
            String fileName = Tools.getFileName(requireContext(), uri);
            if (fileName == null || !fileName.toLowerCase().endsWith(".jar")) {
                fileName = "imported_mod.jar";
            }
            InputStream is = requireContext().getContentResolver().openInputStream(uri);
            if (is == null) throw new IOException("Unable to open selected file.");
            try {
                ModManager.importModStream(is, fileName, getGameDir());
            } finally {
                is.close();
            }
            Toast.makeText(requireContext(), "Imported " + fileName, Toast.LENGTH_SHORT).show();
            reloadMods();
        } catch (IOException e) {
            Toast.makeText(requireContext(), "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showConfigFilesDialog() {
        File gameDir = getGameDir();
        final List<File> configs = ModManager.listConfigFiles(gameDir);
        if (configs.isEmpty()) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("Mod Config Files")
                    .setMessage("No configuration files found in " + ModManager.getConfigDir(gameDir).getAbsolutePath())
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        String[] names = new String[configs.size()];
        String root = ModManager.getConfigDir(gameDir).getAbsolutePath();
        for (int i = 0; i < configs.size(); i++) {
            String path = configs.get(i).getAbsolutePath();
            names[i] = path.startsWith(root) ? path.substring(root.length() + 1) : configs.get(i).getName();
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Edit Config File")
                .setItems(names, (d, which) -> openConfigEditor(configs.get(which)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void openConfigEditor(final File file) {
        try {
            String content = ModManager.readConfigFile(file);
            final EditText editText = new EditText(requireContext());
            editText.setText(content);
            editText.setTextSize(12f);
            editText.setPadding(32, 24, 32, 24);
            new AlertDialog.Builder(requireContext())
                    .setTitle(file.getName())
                    .setView(editText)
                    .setPositiveButton(R.string.global_save, (d, w) -> {
                        try {
                            ModManager.writeConfigFile(file, editText.getText().toString());
                            Toast.makeText(requireContext(), "Saved " + file.getName(), Toast.LENGTH_SHORT).show();
                        } catch (IOException e) {
                            Toast.makeText(requireContext(), "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        } catch (IOException e) {
            Toast.makeText(requireContext(), "Could not read config: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private class ModAdapter extends RecyclerView.Adapter<ModAdapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final TextView nameText, loaderBadge, metaText, warningText;
            final Switch enableSwitch;
            final ImageButton deleteBtn;

            VH(View v) {
                super(v);
                nameText = v.findViewById(R.id.mod_name_text);
                loaderBadge = v.findViewById(R.id.mod_loader_badge);
                metaText = v.findViewById(R.id.mod_meta_text);
                warningText = v.findViewById(R.id.mod_warning_text);
                enableSwitch = v.findViewById(R.id.mod_enable_switch);
                deleteBtn = v.findViewById(R.id.mod_delete_btn);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mod_row, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final ModInfo mod = mMods.get(position);
            holder.nameText.setText(mod.name != null ? mod.name : mod.fileName);
            holder.loaderBadge.setText(mod.loader.displayName);
            holder.metaText.setText("v" + mod.version + " • " + mod.fileName);

            holder.enableSwitch.setOnCheckedChangeListener(null);
            holder.enableSwitch.setChecked(mod.enabled);
            holder.enableSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
                if (!ModManager.toggleMod(mod)) {
                    Toast.makeText(requireContext(), "Failed to toggle mod", Toast.LENGTH_SHORT).show();
                }
                reloadMods();
            });

            if (mod.compatibilityMessage != null && !mod.compatibilityMessage.isEmpty()) {
                holder.warningText.setVisibility(View.VISIBLE);
                holder.warningText.setText(mod.compatibilityMessage);
                holder.warningText.setBackgroundResource(mod.mcIncompatible ? R.drawable.bg_badge_error : R.drawable.bg_badge_warn);
                holder.warningText.setTextColor(getResources().getColor(mod.mcIncompatible ? R.color.status_error : R.color.status_warn));
            } else {
                holder.warningText.setVisibility(View.GONE);
            }

            holder.deleteBtn.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                    .setTitle("Remove Mod")
                    .setMessage("Delete " + mod.fileName + " from this profile?")
                    .setPositiveButton(R.string.global_remove, (d, w) -> {
                        ModManager.deleteMod(mod);
                        reloadMods();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show());
        }

        @Override
        public int getItemCount() {
            return mMods.size();
        }
    }
}
