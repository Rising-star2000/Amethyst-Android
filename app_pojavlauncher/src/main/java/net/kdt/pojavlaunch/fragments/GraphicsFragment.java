package net.kdt.pojavlaunch.fragments;

import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.mediatek.AccentThemeManager;
import net.kdt.pojavlaunch.mediatek.GpuDetector;
import net.kdt.pojavlaunch.mediatek.GpuInfo;
import net.kdt.pojavlaunch.mediatek.PerformanceManager;
import net.kdt.pojavlaunch.mediatek.RenderingBackendManager;
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceRendererSettingsFragment;
import net.kdt.pojavlaunch.shaders.ShaderManager;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Hardware-aware GPU Inspector, Rendering Backend Selector, MediaTek Performance Presets,
 * thermal-aware advisory, and fine-tune mobile graphics settings screen.
 */
public class GraphicsFragment extends Fragment {
    public static final String TAG = "GraphicsFragment";

    private static final int[] FPS_VALUES = {30, 60, 90, 120, 260};
    private static final String[] FPS_LABELS = {"30 FPS", "60 FPS", "90 FPS", "120 FPS", "Unlimited"};
    private static final String[] PARTICLE_LABELS = {"All", "Decreased", "Minimal"};
    private static final String[] MIPMAP_LABELS = {"0 (Off / Fastest)", "1", "2", "3", "4 (Best)"};
    private static final String[] SHADER_Q_VALUES = {"off", "low", "medium", "high"};
    private static final String[] SHADER_Q_LABELS = {"Off", "Low", "Medium", "High"};

    private TextView mGpuTitle, mGpuBody, mThermalBanner, mPresetDesc;
    private LinearLayout mBackendsContainer;
    private CheckBox mAngleCheckbox;
    private Button mPresetPerfBtn, mPresetBalancedBtn, mPresetVisualBtn;

    private TextView mResLabel, mRdLabel, mEdLabel, mRamLabel;
    private SeekBar mResSeek, mRdSeek, mEdSeek, mRamSeek;
    private Spinner mFpsSpinner, mParticlesSpinner, mMipmapSpinner, mShaderQSpinner;
    private Switch mVsyncSwitch, mSustainedSwitch;

    private GpuInfo mGpuInfo;
    private List<RenderingBackendManager.BackendOption> mBackendOptions;
    private String mSelectedRendererId;
    private PerformanceManager.GraphicsSettings mWorkingSettings;

    public GraphicsFragment() {
        super(R.layout.fragment_graphics);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mGpuTitle = view.findViewById(R.id.gfx_gpu_title);
        mGpuBody = view.findViewById(R.id.gfx_gpu_info_body);
        mThermalBanner = view.findViewById(R.id.gfx_thermal_banner);
        mBackendsContainer = view.findViewById(R.id.gfx_backends_container);
        mAngleCheckbox = view.findViewById(R.id.gfx_angle_checkbox);
        mPresetPerfBtn = view.findViewById(R.id.preset_perf_btn);
        mPresetBalancedBtn = view.findViewById(R.id.preset_balanced_btn);
        mPresetVisualBtn = view.findViewById(R.id.preset_visual_btn);
        mPresetDesc = view.findViewById(R.id.preset_description_text);

        mResLabel = view.findViewById(R.id.gfx_res_label);
        mRdLabel = view.findViewById(R.id.gfx_rd_label);
        mEdLabel = view.findViewById(R.id.gfx_ed_label);
        mRamLabel = view.findViewById(R.id.gfx_ram_label);
        mResSeek = view.findViewById(R.id.gfx_res_seekbar);
        mRdSeek = view.findViewById(R.id.gfx_rd_seekbar);
        mEdSeek = view.findViewById(R.id.gfx_ed_seekbar);
        mRamSeek = view.findViewById(R.id.gfx_ram_seekbar);
        mFpsSpinner = view.findViewById(R.id.gfx_fps_spinner);
        mParticlesSpinner = view.findViewById(R.id.gfx_particles_spinner);
        mMipmapSpinner = view.findViewById(R.id.gfx_mipmap_spinner);
        mShaderQSpinner = view.findViewById(R.id.gfx_shader_q_spinner);
        mVsyncSwitch = view.findViewById(R.id.gfx_vsync_switch);
        mSustainedSwitch = view.findViewById(R.id.gfx_sustained_switch);

        Button applyRendererBtn = view.findViewById(R.id.gfx_apply_renderer_btn);
        Button applySettingsBtn = view.findViewById(R.id.gfx_apply_settings_btn);
        float radius = getResources().getDisplayMetrics().density * 10f;
        AccentThemeManager.applyAccentRoundedBackground(applyRendererBtn, radius, true);
        applyRendererBtn.setTextColor(0xFF0A0D12);
        AccentThemeManager.applyAccentRoundedBackground(applySettingsBtn, radius, true);
        applySettingsBtn.setTextColor(0xFF0A0D12);

        setupSpinners();
        setupSeekListeners();

        view.findViewById(R.id.gfx_view_ext_btn).setOnClickListener(v -> showExtensionsDialog());
        view.findViewById(R.id.gfx_advanced_mg_btn).setOnClickListener(v ->
                Tools.swapFragment(requireActivity(), LauncherPreferenceRendererSettingsFragment.class, "MG_PREFS", null));

        applyRendererBtn.setOnClickListener(v -> {
            if (mSelectedRendererId == null) {
                Toast.makeText(requireContext(), "Select a compatible rendering backend", Toast.LENGTH_SHORT).show();
                return;
            }
            boolean ok = RenderingBackendManager.applyBackendToCurrentProfile(
                    requireContext(), mSelectedRendererId, mAngleCheckbox.isChecked());
            if (ok) {
                Toast.makeText(requireContext(),
                        "Applied renderer: " + RenderingBackendManager.getDisplayNameForId(requireContext(), mSelectedRendererId),
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(requireContext(), "Refused to enable unsupported backend", Toast.LENGTH_LONG).show();
            }
        });

        mPresetPerfBtn.setOnClickListener(v -> applyPreset(PerformanceManager.Preset.PERFORMANCE));
        mPresetBalancedBtn.setOnClickListener(v -> applyPreset(PerformanceManager.Preset.BALANCED));
        mPresetVisualBtn.setOnClickListener(v -> applyPreset(PerformanceManager.Preset.VISUAL));
        applySettingsBtn.setOnClickListener(v -> saveFineTunedSettings());

        loadAllData();
    }

    private File getGameDir() {
        LauncherProfiles.load();
        return Tools.getGameDirPath(LauncherProfiles.getCurrentProfile());
    }

    private void loadAllData() {
        if (!isAdded()) return;
        mGpuInfo = GpuDetector.detect(requireContext());
        renderGpuInspector();
        renderBackendsList();

        mWorkingSettings = PerformanceManager.loadCurrentSettings(requireContext(), getGameDir());
        bindSettingsToUi(mWorkingSettings);
        highlightPreset(PerformanceManager.Preset.fromName(mWorkingSettings.presetName));
    }

    private void renderGpuInspector() {
        mGpuTitle.setText(mGpuInfo.renderer + " (" + mGpuInfo.vendor + ")");
        StringBuilder sb = new StringBuilder();
        sb.append("SoC: ").append(mGpuInfo.socModel)
                .append(mGpuInfo.isMediaTek ? " [MediaTek]" : "").append("\n");
        if (mGpuInfo.isMali) {
            sb.append("GPU Arch: ").append(mGpuInfo.maliArchitecture).append("\n");
        }
        sb.append("OpenGL ES: ").append(mGpuInfo.glesMajor).append(".").append(mGpuInfo.glesMinor)
                .append("  |  GLSL: ").append(mGpuInfo.glslVersion).append("\n");
        sb.append("Driver: ").append(mGpuInfo.driverVersion).append("\n");
        sb.append("Vulkan: ").append(mGpuInfo.vulkanSupported ? ("Supported (" + mGpuInfo.vulkanVersionString + ")") : "Not supported").append("\n");
        sb.append("ABI: ").append(mGpuInfo.getPrimaryAbi())
                .append(mGpuInfo.isArm64 ? " (ARM64)" : " (32-bit)")
                .append("  |  RAM: ").append(mGpuInfo.totalRamMb).append(" MB\n");
        sb.append("Display: ").append(mGpuInfo.displayWidth).append("×").append(mGpuInfo.displayHeight)
                .append(String.format(Locale.US, " @ %.0f Hz", mGpuInfo.displayRefreshRateHz))
                .append("  |  Extensions: ").append(mGpuInfo.extensions.size());
        mGpuBody.setText(sb.toString());

        GpuDetector.ThermalSnapshot thermal = GpuDetector.getThermalStatus(requireContext());
        PerformanceManager.ThermalRecommendation rec = PerformanceManager.getThermalRecommendation(
                thermal.androidThermalStatus, thermal.batteryTempCelsius);
        String tempStr = Float.isNaN(thermal.batteryTempCelsius)
                ? "" : String.format(Locale.US, " (%.1f°C)", thermal.batteryTempCelsius);
        mThermalBanner.setText("Thermal: " + thermal.statusLabel + tempStr + " — " + rec.message);
        if ("WARNING".equals(rec.severity)) {
            mThermalBanner.setBackgroundResource(R.drawable.bg_badge_error);
            mThermalBanner.setTextColor(getResources().getColor(R.color.status_error));
        } else if ("CAUTION".equals(rec.severity)) {
            mThermalBanner.setBackgroundResource(R.drawable.bg_badge_warn);
            mThermalBanner.setTextColor(getResources().getColor(R.color.status_warn));
        } else {
            mThermalBanner.setBackgroundResource(R.drawable.bg_badge_ok);
            mThermalBanner.setTextColor(getResources().getColor(R.color.status_ok));
        }
    }

    private void renderBackendsList() {
        mBackendsContainer.removeAllViews();
        LauncherProfiles.load();
        MinecraftProfile profile = LauncherProfiles.getCurrentProfile();
        mBackendOptions = RenderingBackendManager.evaluateBackends(requireContext(), mGpuInfo);

        String activeId = profile.pojavRendererName;
        if (activeId == null || activeId.trim().isEmpty()) {
            RenderingBackendManager.BackendOption rec = RenderingBackendManager.getRecommendedBackend(mBackendOptions);
            activeId = rec != null ? rec.rendererId : RenderingBackendManager.RENDERER_MOBILEGLUES;
        }
        mSelectedRendererId = activeId;
        mAngleCheckbox.setChecked(profile.useANGLE);

        for (final RenderingBackendManager.BackendOption opt : mBackendOptions) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundResource(R.drawable.bg_dark_chip);
            int pad = (int) (getResources().getDisplayMetrics().density * 10);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) (getResources().getDisplayMetrics().density * 6);
            row.setLayoutParams(lp);

            LinearLayout header = new LinearLayout(requireContext());
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(android.view.Gravity.CENTER_VERTICAL);

            final RadioButton radio = new RadioButton(requireContext());
            radio.setText(opt.displayName);
            radio.setTextColor(getResources().getColor(opt.available ? R.color.primary_text : R.color.secondary_text));
            radio.setTextSize(13f);
            radio.setEnabled(opt.available);
            radio.setChecked(opt.available && opt.rendererId.equals(mSelectedRendererId));
            radio.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = new TextView(requireContext());
            badge.setText(opt.tier.label);
            badge.setTextSize(10f);
            badge.setPadding(16, 4, 16, 4);
            if (opt.tier == RenderingBackendManager.CompatibilityTier.RECOMMENDED) {
                badge.setBackgroundResource(R.drawable.bg_badge_ok);
                badge.setTextColor(getResources().getColor(R.color.status_ok));
            } else if (opt.tier == RenderingBackendManager.CompatibilityTier.COMPATIBLE) {
                badge.setBackgroundResource(R.drawable.bg_dark_card);
                badge.setTextColor(getResources().getColor(R.color.primary_text));
            } else if (opt.tier == RenderingBackendManager.CompatibilityTier.EXPERIMENTAL) {
                badge.setBackgroundResource(R.drawable.bg_badge_warn);
                badge.setTextColor(getResources().getColor(R.color.status_warn));
            } else {
                badge.setBackgroundResource(R.drawable.bg_badge_error);
                badge.setTextColor(getResources().getColor(R.color.status_error));
            }

            header.addView(radio);
            header.addView(badge);
            row.addView(header);

            TextView meta = new TextView(requireContext());
            meta.setText(opt.apiStack + "\n" + opt.notes);
            meta.setTextColor(getResources().getColor(R.color.secondary_text));
            meta.setTextSize(11f);
            meta.setPadding(pad, 4, 0, 0);
            row.addView(meta);

            if (opt.available) {
                View.OnClickListener select = v -> {
                    mSelectedRendererId = opt.rendererId;
                    mAngleCheckbox.setEnabled(opt.useAngleAvailable);
                    if (!opt.useAngleAvailable) mAngleCheckbox.setChecked(false);
                    updateRadioSelections();
                };
                radio.setOnClickListener(select);
                row.setOnClickListener(select);
            } else {
                row.setAlpha(0.6f);
            }
            row.setTag(opt.rendererId);
            mBackendsContainer.addView(row);
        }
        updateRadioSelections();
    }

    private void updateRadioSelections() {
        for (int i = 0; i < mBackendsContainer.getChildCount(); i++) {
            View child = mBackendsContainer.getChildAt(i);
            if (!(child instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) child;
            if (row.getChildCount() > 0 && row.getChildAt(0) instanceof LinearLayout) {
                LinearLayout header = (LinearLayout) row.getChildAt(0);
                if (header.getChildCount() > 0 && header.getChildAt(0) instanceof RadioButton) {
                    RadioButton rb = (RadioButton) header.getChildAt(0);
                    rb.setChecked(rb.isEnabled() && mSelectedRendererId != null && mSelectedRendererId.equals(row.getTag()));
                }
            }
        }
        if (mBackendOptions != null) {
            for (RenderingBackendManager.BackendOption opt : mBackendOptions) {
                if (opt.rendererId.equals(mSelectedRendererId)) {
                    mAngleCheckbox.setEnabled(opt.useAngleAvailable);
                    if (!opt.useAngleAvailable) mAngleCheckbox.setChecked(false);
                    break;
                }
            }
        }
    }

    private void applyPreset(PerformanceManager.Preset preset) {
        mWorkingSettings = PerformanceManager.buildPreset(preset, mGpuInfo);
        File gameDir = getGameDir();
        PerformanceManager.applySettings(requireContext(), gameDir, mWorkingSettings);
        try {
            ShaderManager.applyShaderQualityPreset(gameDir, mWorkingSettings.shaderQuality);
        } catch (IOException ignored) {
        }
        bindSettingsToUi(mWorkingSettings);
        highlightPreset(preset);
        Toast.makeText(requireContext(), "Applied " + preset.displayName + " preset", Toast.LENGTH_SHORT).show();
    }

    private void highlightPreset(PerformanceManager.Preset active) {
        float radius = getResources().getDisplayMetrics().density * 10f;
        stylePresetButton(mPresetPerfBtn, active == PerformanceManager.Preset.PERFORMANCE, radius);
        stylePresetButton(mPresetBalancedBtn, active == PerformanceManager.Preset.BALANCED, radius);
        stylePresetButton(mPresetVisualBtn, active == PerformanceManager.Preset.VISUAL, radius);
        if (active == PerformanceManager.Preset.PERFORMANCE) {
            mPresetDesc.setText("Performance: 70% resolution, reduced particles/effects, low render distance, shaders off, stable FPS priority.");
        } else if (active == PerformanceManager.Preset.VISUAL) {
            mPresetDesc.setText("Visual: 100% resolution, Fancy graphics, higher render distance, compatible shaders enabled when supported.");
        } else {
            mPresetDesc.setText("Balanced: 85% resolution, moderate effects & distance, Sustained Performance enabled for steady frame pacing.");
        }
    }

    private void stylePresetButton(Button btn, boolean active, float radius) {
        if (active) {
            AccentThemeManager.applyAccentRoundedBackground(btn, radius, false);
            btn.setTextColor(AccentThemeManager.getAccentColor());
        } else {
            btn.setBackgroundResource(R.drawable.bg_dark_chip);
            btn.setTextColor(getResources().getColor(R.color.primary_text));
        }
    }

    private void setupSpinners() {
        mFpsSpinner.setAdapter(new ArrayAdapter<String>(requireContext(), R.layout.item_simple_list_1, FPS_LABELS));
        mParticlesSpinner.setAdapter(new ArrayAdapter<String>(requireContext(), R.layout.item_simple_list_1, PARTICLE_LABELS));
        mMipmapSpinner.setAdapter(new ArrayAdapter<String>(requireContext(), R.layout.item_simple_list_1, MIPMAP_LABELS));
        mShaderQSpinner.setAdapter(new ArrayAdapter<String>(requireContext(), R.layout.item_simple_list_1, SHADER_Q_LABELS));
    }

    private void setupSeekListeners() {
        mResSeek.setOnSeekBarChangeListener(new SimpleSeek(p -> mResLabel.setText("Resolution Scale: " + (50 + p) + "%")));
        mRdSeek.setOnSeekBarChangeListener(new SimpleSeek(p -> mRdLabel.setText("Render Distance: " + (2 + p) + " chunks")));
        mEdSeek.setOnSeekBarChangeListener(new SimpleSeek(p -> mEdLabel.setText("Entity Distance: " + (50 + p) + "%")));
        mRamSeek.setOnSeekBarChangeListener(new SimpleSeek(p -> {
            int mb = 512 + (p / 64) * 64;
            mRamLabel.setText("RAM Allocation: " + mb + " MB");
        }));
    }

    private void bindSettingsToUi(PerformanceManager.GraphicsSettings s) {
        int res = Math.max(50, Math.min(100, s.resolutionPercent));
        mResSeek.setProgress(res - 50);
        mResLabel.setText("Resolution Scale: " + res + "%");

        int rd = Math.max(2, Math.min(24, s.renderDistance));
        mRdSeek.setProgress(rd - 2);
        mRdLabel.setText("Render Distance: " + rd + " chunks");

        int ed = Math.max(50, Math.min(200, s.entityDistancePercent));
        mEdSeek.setProgress(ed - 50);
        mEdLabel.setText("Entity Distance: " + ed + "%");

        int ram = Math.max(512, Math.min(4096, s.ramMb));
        mRamSeek.setProgress(ram - 512);
        mRamLabel.setText("RAM Allocation: " + ram + " MB");

        int fpsIdx = 1;
        for (int i = 0; i < FPS_VALUES.length; i++) {
            if (FPS_VALUES[i] == s.maxFps) fpsIdx = i;
        }
        mFpsSpinner.setSelection(fpsIdx);
        mParticlesSpinner.setSelection(Math.max(0, Math.min(2, s.particles)));
        mMipmapSpinner.setSelection(Math.max(0, Math.min(4, s.mipmapLevels)));

        int sqIdx = 0;
        for (int i = 0; i < SHADER_Q_VALUES.length; i++) {
            if (SHADER_Q_VALUES[i].equalsIgnoreCase(s.shaderQuality)) sqIdx = i;
        }
        mShaderQSpinner.setSelection(sqIdx);
        mVsyncSwitch.setChecked(s.vsync);
        mSustainedSwitch.setChecked(s.sustainedPerformance);
    }

    private void saveFineTunedSettings() {
        PerformanceManager.GraphicsSettings s = mWorkingSettings != null
                ? mWorkingSettings.copy() : new PerformanceManager.GraphicsSettings();
        s.resolutionPercent = 50 + mResSeek.getProgress();
        s.renderDistance = 2 + mRdSeek.getProgress();
        s.entityDistancePercent = 50 + mEdSeek.getProgress();
        s.ramMb = 512 + (mRamSeek.getProgress() / 64) * 64;
        s.maxFps = FPS_VALUES[mFpsSpinner.getSelectedItemPosition()];
        s.particles = mParticlesSpinner.getSelectedItemPosition();
        s.mipmapLevels = mMipmapSpinner.getSelectedItemPosition();
        s.shaderQuality = SHADER_Q_VALUES[mShaderQSpinner.getSelectedItemPosition()];
        s.vsync = mVsyncSwitch.isChecked();
        s.sustainedPerformance = mSustainedSwitch.isChecked();

        File gameDir = getGameDir();
        PerformanceManager.applySettings(requireContext(), gameDir, s);
        try {
            ShaderManager.applyShaderQualityPreset(gameDir, s.shaderQuality);
        } catch (IOException ignored) {
        }
        mWorkingSettings = s;
        Toast.makeText(requireContext(), "Graphics & options.txt settings saved", Toast.LENGTH_SHORT).show();
    }

    private void showExtensionsDialog() {
        List<String> exts = GpuDetector.getSortedExtensions(mGpuInfo);
        String body;
        if (exts.isEmpty()) {
            body = "No OpenGL ES extensions reported.";
        } else {
            StringBuilder sb = new StringBuilder();
            for (String e : exts) {
                sb.append(e).append('\n');
            }
            body = sb.toString();
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("OpenGL ES Extensions (" + exts.size() + ")")
                .setMessage(body)
                .setPositiveButton("Close", null)
                .show();
    }

    private interface IntConsumer {
        void accept(int val);
    }

    private static class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        private final IntConsumer consumer;

        SimpleSeek(IntConsumer consumer) {
            this.consumer = consumer;
        }

        @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            consumer.accept(progress);
        }

        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
