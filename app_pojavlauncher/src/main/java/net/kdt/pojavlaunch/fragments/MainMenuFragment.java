package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.hasNoOnlineProfileDialog;
import static net.kdt.pojavlaunch.Tools.hasOnlineProfile;
import static net.kdt.pojavlaunch.Tools.openPath;
import static net.kdt.pojavlaunch.Tools.shareLog;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import net.kdt.pojavlaunch.LauncherActivity;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.crash.CrashLogManager;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.mediatek.AccentThemeManager;
import net.kdt.pojavlaunch.mediatek.GpuDetector;
import net.kdt.pojavlaunch.mediatek.GpuInfo;
import net.kdt.pojavlaunch.mediatek.PerformanceManager;
import net.kdt.pojavlaunch.mediatek.RenderingBackendManager;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.tasks.AsyncMinecraftDownloader;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;
import net.kdt.pojavlaunch.versions.VersionManager;

import java.io.File;
import java.util.Locale;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private mcVersionSpinner mVersionSpinner;
    private Button mPlayButton;
    private TextView mProfileNameView;
    private TextView mMcVersionView;
    private TextView mLoaderBadgeView;
    private TextView mRamChipView;
    private TextView mRendererChipView;
    private TextView mGpuModelView;
    private TextView mGpuDetailsView;
    private TextView mSocBadgeView;
    private TextView mPresetChipView;
    private TextView mThermalBadgeView;

    public MainMenuFragment() {
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Button mNewsButton = view.findViewById(R.id.news_button);
        Button mDiscordButton = view.findViewById(R.id.discord_button);
        Button mCustomControlButton = view.findViewById(R.id.custom_control_button);
        Button mInstallJarButton = view.findViewById(R.id.install_jar_button);
        Button mShareLogsButton = view.findViewById(R.id.share_logs_button);
        Button mOpenDirectoryButton = view.findViewById(R.id.open_files_button);

        ImageButton mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        mPlayButton = view.findViewById(R.id.play_button);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        mProfileNameView = view.findViewById(R.id.home_profile_name);
        mMcVersionView = view.findViewById(R.id.home_mc_version);
        mLoaderBadgeView = view.findViewById(R.id.home_loader_badge);
        mRamChipView = view.findViewById(R.id.home_ram_chip);
        mRendererChipView = view.findViewById(R.id.home_renderer_chip);
        mGpuModelView = view.findViewById(R.id.home_gpu_model);
        mGpuDetailsView = view.findViewById(R.id.home_gpu_details);
        mSocBadgeView = view.findViewById(R.id.home_soc_badge);
        mPresetChipView = view.findViewById(R.id.home_preset_chip);
        mThermalBadgeView = view.findViewById(R.id.home_thermal_badge);

        View gpuCard = view.findViewById(R.id.home_gpu_card);
        View.OnClickListener openGraphics = v -> {
            if (getActivity() instanceof LauncherActivity) {
                ((LauncherActivity) getActivity()).navigateToSection(LauncherActivity.Section.GRAPHICS);
            }
        };
        if (gpuCard != null) gpuCard.setOnClickListener(openGraphics);
        if (mRamChipView != null) mRamChipView.setOnClickListener(openGraphics);
        if (mRendererChipView != null) mRendererChipView.setOnClickListener(openGraphics);

        if (mLoaderBadgeView != null) {
            mLoaderBadgeView.setOnClickListener(v -> {
                if (getActivity() instanceof LauncherActivity) {
                    ((LauncherActivity) getActivity()).navigateToSection(LauncherActivity.Section.MODS);
                }
            });
        }

        mNewsButton.setOnClickListener(v -> Tools.openURL(requireActivity(), Tools.URL_HOME));
        mDiscordButton.setOnClickListener(v -> Tools.openURL(requireActivity(), getString(R.string.discord_invite)));
        mCustomControlButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));

        if (hasOnlineProfile()) {
            mInstallJarButton.setOnClickListener(v -> runInstallerWithConfirmation(false));
            mInstallJarButton.setOnLongClickListener(v -> {
                runInstallerWithConfirmation(true);
                return true;
            });
        } else {
            mInstallJarButton.setOnClickListener(v -> hasNoOnlineProfileDialog(requireActivity()));
        }

        mEditProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));

        mPlayButton.setOnClickListener(v -> {
            if (Tools.hasMods("sodium") && !(LauncherPreferences.DEFAULT_PREF.getBoolean("sodium_override", false))) {
                AlertDialog sodiumWarningDialog = new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.sodium_warning_title)
                        .setMessage(R.string.sodium_warning_message)
                        .setNeutralButton(R.string.delete_sodium, (d, w) -> {
                            Tools.deleteSodiumMods();
                            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
                        })
                        .create();
                sodiumWarningDialog.show();
            } else {
                ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
            }
        });

        mShareLogsButton.setOnClickListener(v -> showCrashDiagnosticsDialog());
        mShareLogsButton.setOnLongClickListener(v -> {
            shareLog(requireContext());
            return true;
        });

        mOpenDirectoryButton.setOnClickListener(v -> {
            if (Tools.isDemoProfile(v.getContext())) {
                hasNoOnlineProfileDialog(getActivity(), getString(R.string.demo_unsupported), getString(R.string.change_account));
            } else if (!hasOnlineProfile()) {
                hasNoOnlineProfileDialog(requireActivity());
            } else {
                openPath(v.getContext(), getCurrentProfileDirectory(), false);
            }
        });

        mNewsButton.setOnLongClickListener(v -> {
            Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null);
            return true;
        });

        applyAccent();
        refreshDashboard();
    }

    private void showCrashDiagnosticsDialog() {
        CrashLogManager.CrashDiagnosis diagnosis = CrashLogManager.analyzeLatestCrash(getCurrentProfileDirectory());
        new AlertDialog.Builder(requireContext())
                .setTitle("Crash Logs & Diagnostics")
                .setMessage(diagnosis.formatForDialog())
                .setPositiveButton(R.string.main_share_logs, (d, w) -> shareLog(requireContext()))
                .setNegativeButton("Close", null)
                .show();
    }

    private void applyAccent() {
        if (mPlayButton != null && isAdded()) {
            float radius = getResources().getDisplayMetrics().density * 12f;
            AccentThemeManager.applyAccentRoundedBackground(mPlayButton, radius, true);
            mPlayButton.setTextColor(0xFF0A0D12);
        }
    }

    public void refreshDashboard() {
        if (!isAdded() || getContext() == null) return;
        applyAccent();

        LauncherProfiles.load();
        String currentKey = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, null);
        MinecraftProfile profile = (currentKey != null && LauncherProfiles.mainProfileJson != null)
                ? LauncherProfiles.mainProfileJson.profiles.get(currentKey) : null;

        if (profile != null) {
            mProfileNameView.setText(profile.name != null && !profile.name.isEmpty() ? profile.name : "Default");
            String rawVer = profile.lastVersionId != null ? profile.lastVersionId : MinecraftProfile.LATEST_RELEASE;
            String normalized = AsyncMinecraftDownloader.normalizeVersionId(rawVer);
            String verDisplay = (normalized != null && !normalized.equals(rawVer))
                    ? (rawVer + " → " + normalized)
                    : rawVer;
            mMcVersionView.setText("Minecraft Java Edition • " + verDisplay);
            mLoaderBadgeView.setText(VersionManager.detectModLoader(normalized != null ? normalized : rawVer));
            String rendererLabel = RenderingBackendManager.getDisplayNameForId(requireContext(), profile.pojavRendererName);
            if (profile.useANGLE) rendererLabel += " + ANGLE";
            mRendererChipView.setText(rendererLabel);
        } else {
            mProfileNameView.setText("No profile");
            mMcVersionView.setText("Tap Versions or + to create a profile");
            mLoaderBadgeView.setText("Vanilla");
            mRendererChipView.setText("MobileGlues");
        }

        mRamChipView.setText("RAM: " + LauncherPreferences.PREF_RAM_ALLOCATION + " MB");
        String presetName = LauncherPreferences.DEFAULT_PREF.getString(
                PerformanceManager.PREF_KEY_PRESET, PerformanceManager.Preset.BALANCED.displayName);
        mPresetChipView.setText("Preset: " + PerformanceManager.Preset.fromName(presetName).displayName);

        GpuInfo gpu = GpuDetector.detect(requireContext());
        mGpuModelView.setText(gpu.renderer);
        String vkPart = gpu.vulkanSupported ? ("Vulkan " + gpu.vulkanVersionString) : "No Vulkan";
        mGpuDetailsView.setText(String.format(Locale.US, "%s • GLES %d.%d • %s • %s",
                gpu.vendor, gpu.glesMajor, gpu.glesMinor, vkPart, gpu.getPrimaryAbi()));
        mSocBadgeView.setText(gpu.isMediaTek ? ("MediaTek • " + gpu.socModel) : gpu.socModel);

        GpuDetector.ThermalSnapshot thermal = GpuDetector.getThermalStatus(requireContext());
        String thermalText = thermal.statusLabel;
        if (!Float.isNaN(thermal.batteryTempCelsius)) {
            thermalText = String.format(Locale.US, "%s (%.1f°C)", thermal.statusLabel, thermal.batteryTempCelsius);
        }
        mThermalBadgeView.setText(thermalText);
        if (thermal.androidThermalStatus >= 3) {
            mThermalBadgeView.setBackgroundResource(R.drawable.bg_badge_error);
            mThermalBadgeView.setTextColor(getResources().getColor(R.color.status_error));
        } else if (thermal.androidThermalStatus == 2) {
            mThermalBadgeView.setBackgroundResource(R.drawable.bg_badge_warn);
            mThermalBadgeView.setTextColor(getResources().getColor(R.color.status_warn));
        } else {
            mThermalBadgeView.setBackgroundResource(R.drawable.bg_badge_ok);
            mThermalBadgeView.setTextColor(getResources().getColor(R.color.status_ok));
        }
    }

    private File getCurrentProfileDirectory() {
        String currentProfile = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, null);
        if (!Tools.isValidString(currentProfile)) return new File(Tools.DIR_GAME_NEW);
        LauncherProfiles.load();
        MinecraftProfile profileObject = LauncherProfiles.mainProfileJson.profiles.get(currentProfile);
        if (profileObject == null) return new File(Tools.DIR_GAME_NEW);
        return Tools.getGameDirPath(profileObject);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mVersionSpinner != null) mVersionSpinner.reloadProfiles();
        refreshDashboard();
    }

    private void runInstallerWithConfirmation(boolean isCustomArgs) {
        if (ProgressKeeper.getTaskCount() == 0)
            Tools.installMod(requireActivity(), isCustomArgs);
        else
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
    }
}
