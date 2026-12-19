package net.kdt.pojavlaunch.fragments;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Spinner;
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
import net.kdt.pojavlaunch.mediatek.GpuDetector;
import net.kdt.pojavlaunch.mediatek.GpuInfo;
import net.kdt.pojavlaunch.mediatek.PerformanceManager;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.shaders.ShaderManager;
import net.kdt.pojavlaunch.shaders.ShaderPackInfo;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manages Java Edition shader packs (Iris / OptiFine), quality presets,
 * ZIP import validation, and honest MediaTek Mali GPU feature warnings.
 */
public class ShadersFragment extends Fragment {
    public static final String TAG = "ShadersFragment";
    private static final String[] QUALITY_LABELS = {"Off", "Low (Mali Safe)", "Medium", "High (Heavy)"};
    private static final String[] QUALITY_VALUES = {"off", "low", "medium", "high"};

    private TextView mLoaderStatus, mGpuNotice, mEmptyText;
    private Spinner mQualitySpinner;
    private RecyclerView mRecycler;
    private final List<ShaderPackInfo> mPacks = new ArrayList<ShaderPackInfo>();
    private ShaderAdapter mAdapter;
    private boolean mSuppressSpinnerEvent;

    private final ActivityResultLauncher<Object> mImportShaderLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("zip"), this::handleShaderImport);

    public ShadersFragment() {
        super(R.layout.fragment_shaders);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mLoaderStatus = view.findViewById(R.id.shaders_loader_status);
        mGpuNotice = view.findViewById(R.id.shaders_gpu_notice);
        mEmptyText = view.findViewById(R.id.shaders_empty_text);
        mQualitySpinner = view.findViewById(R.id.shaders_quality_spinner);
        mRecycler = view.findViewById(R.id.shaders_recycler);

        Button importBtn = view.findViewById(R.id.shaders_import_btn);
        float radius = getResources().getDisplayMetrics().density * 10f;
        AccentThemeManager.applyAccentRoundedBackground(importBtn, radius, true);
        importBtn.setTextColor(0xFF0A0D12);

        importBtn.setOnClickListener(v -> mImportShaderLauncher.launch(null));
        view.findViewById(R.id.shaders_refresh_btn).setOnClickListener(v -> reloadShaders());
        view.findViewById(R.id.shaders_disable_all_btn).setOnClickListener(v -> {
            try {
                ShaderManager.setActiveShaderPack(getGameDir(), null, false);
                Toast.makeText(requireContext(), "Shaders disabled", Toast.LENGTH_SHORT).show();
                reloadShaders();
            } catch (IOException e) {
                Toast.makeText(requireContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        ArrayAdapter<String> qualityAdapter = new ArrayAdapter<String>(
                requireContext(), R.layout.item_simple_list_1, QUALITY_LABELS);
        mQualitySpinner.setAdapter(qualityAdapter);
        mQualitySpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (mSuppressSpinnerEvent) return;
                try {
                    ShaderManager.applyShaderQualityPreset(getGameDir(), QUALITY_VALUES[position]);
                    Toast.makeText(requireContext(), "Shader quality: " + QUALITY_LABELS[position], Toast.LENGTH_SHORT).show();
                } catch (IOException e) {
                    Toast.makeText(requireContext(), "Failed to save quality: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        mRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new ShaderAdapter();
        mRecycler.setAdapter(mAdapter);
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadShaders();
    }

    private File getGameDir() {
        LauncherProfiles.load();
        MinecraftProfile p = LauncherProfiles.getCurrentProfile();
        return Tools.getGameDirPath(p);
    }

    private void reloadShaders() {
        if (!isAdded()) return;
        LauncherProfiles.load();
        MinecraftProfile p = LauncherProfiles.getCurrentProfile();
        File gameDir = Tools.getGameDirPath(p);
        GpuInfo gpu = GpuDetector.detect(requireContext());

        ShaderManager.ShaderModStatus status = ShaderManager.detectShaderModStatus(gameDir, p.lastVersionId);
        mLoaderStatus.setText(status.getSummary());
        if (gpu.isMali) {
            mGpuNotice.setText("Detected " + gpu.renderer + " (" + gpu.maliArchitecture
                    + "). Not all desktop shaders work on Mali GPUs; prefer lightweight packs and MobileGlues.");
        } else {
            mGpuNotice.setText("Detected " + gpu.renderer
                    + ". Desktop path-tracing or heavy compute shaders may be unsupported on mobile GPUs.");
        }

        String currentQ = LauncherPreferences.DEFAULT_PREF.getString(PerformanceManager.PREF_KEY_SHADER_QUALITY, "off");
        int qIdx = 0;
        for (int i = 0; i < QUALITY_VALUES.length; i++) {
            if (QUALITY_VALUES[i].equalsIgnoreCase(currentQ)) qIdx = i;
        }
        mSuppressSpinnerEvent = true;
        mQualitySpinner.setSelection(qIdx);
        mSuppressSpinnerEvent = false;

        mPacks.clear();
        mPacks.addAll(ShaderManager.listShaderPacks(gameDir, gpu));
        mEmptyText.setVisibility(mPacks.isEmpty() ? View.VISIBLE : View.GONE);
        mAdapter.notifyDataSetChanged();
    }

    private void handleShaderImport(Uri uri) {
        if (uri == null || !isAdded()) return;
        try {
            String fileName = Tools.getFileName(requireContext(), uri);
            if (fileName == null || !fileName.toLowerCase(Locale.US).endsWith(".zip")) {
                fileName = "imported_shader.zip";
            }
            InputStream is = requireContext().getContentResolver().openInputStream(uri);
            if (is == null) throw new IOException("Unable to open selected ZIP.");
            try {
                ShaderManager.importShaderZip(is, fileName, getGameDir());
            } finally {
                is.close();
            }
            Toast.makeText(requireContext(), "Imported shader: " + fileName, Toast.LENGTH_SHORT).show();
            reloadShaders();
        } catch (IOException e) {
            Toast.makeText(requireContext(), "Shader import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private class ShaderAdapter extends RecyclerView.Adapter<ShaderAdapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final TextView nameText, compatBadge, sizeText, warningText;
            final Switch enableSwitch;
            final ImageButton deleteBtn;

            VH(View v) {
                super(v);
                nameText = v.findViewById(R.id.shader_name_text);
                compatBadge = v.findViewById(R.id.shader_compat_badge);
                sizeText = v.findViewById(R.id.shader_size_text);
                warningText = v.findViewById(R.id.shader_warning_text);
                enableSwitch = v.findViewById(R.id.shader_enable_switch);
                deleteBtn = v.findViewById(R.id.shader_delete_btn);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_shader_row, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final ShaderPackInfo pack = mPacks.get(position);
            holder.nameText.setText(pack.name);
            holder.sizeText.setText(String.format(Locale.US, "%.2f MB", pack.sizeBytes / (1024.0 * 1024.0)));
            holder.compatBadge.setText(pack.compatibility.label);
            if (pack.compatibility == ShaderPackInfo.CompatibilityStatus.COMPATIBLE) {
                holder.compatBadge.setBackgroundResource(R.drawable.bg_badge_ok);
                holder.compatBadge.setTextColor(getResources().getColor(R.color.status_ok));
            } else if (pack.compatibility == ShaderPackInfo.CompatibilityStatus.CAUTION_MALI) {
                holder.compatBadge.setBackgroundResource(R.drawable.bg_badge_warn);
                holder.compatBadge.setTextColor(getResources().getColor(R.color.status_warn));
            } else {
                holder.compatBadge.setBackgroundResource(R.drawable.bg_badge_error);
                holder.compatBadge.setTextColor(getResources().getColor(R.color.status_error));
            }

            if (!pack.warnings.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < pack.warnings.size(); i++) {
                    if (i > 0) sb.append("\n");
                    sb.append("• ").append(pack.warnings.get(i));
                }
                holder.warningText.setVisibility(View.VISIBLE);
                holder.warningText.setText(sb.toString());
            } else {
                holder.warningText.setVisibility(View.GONE);
            }

            holder.enableSwitch.setOnCheckedChangeListener(null);
            holder.enableSwitch.setChecked(pack.enabled);
            holder.enableSwitch.setOnCheckedChangeListener((btn, checked) -> {
                try {
                    ShaderManager.setActiveShaderPack(getGameDir(), checked ? pack.name : null, checked);
                    reloadShaders();
                } catch (IOException e) {
                    Toast.makeText(requireContext(), "Failed to update shader: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });

            holder.deleteBtn.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                    .setTitle("Remove Shader Pack")
                    .setMessage("Delete " + pack.name + "?")
                    .setPositiveButton(R.string.global_remove, (d, w) -> {
                        ShaderManager.deleteShaderPack(pack);
                        reloadShaders();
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
