package net.kdt.pojavlaunch.prefs.screens;


import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import net.kdt.pojavlaunch.LauncherActivity;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.crash.CrashLogManager;
import net.kdt.pojavlaunch.mediatek.AccentThemeManager;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;

import java.io.File;

/**
 * Preference for the main screen, any sub-screen should inherit this class for consistent behavior,
 * overriding only onCreatePreferences
 */
public class LauncherPreferenceFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        view.setBackgroundColor(getResources().getColor(R.color.background_app));
        super.onViewCreated(view, savedInstanceState);
    }

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        addPreferencesFromResource(R.xml.pref_main);
        setupNotificationRequestPreference();
        setupAppearanceAndDiagnosticsPreferences();
    }

    private void setupAppearanceAndDiagnosticsPreferences() {
        Preference accentPref = findPreference("launcher_accent_color_picker");
        if (accentPref != null) {
            accentPref.setSummary("Current: " + AccentThemeManager.getCurrentPalette().displayName);
            accentPref.setOnPreferenceClickListener(preference -> {
                final AccentThemeManager.AccentPalette[] palettes = AccentThemeManager.AccentPalette.values();
                String[] names = new String[palettes.length];
                int checked = 0;
                AccentThemeManager.AccentPalette current = AccentThemeManager.getCurrentPalette();
                for (int i = 0; i < palettes.length; i++) {
                    names[i] = palettes[i].displayName;
                    if (palettes[i] == current) checked = i;
                }
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.preference_accent_color_title)
                        .setSingleChoiceItems(names, checked, (dialog, which) -> {
                            AccentThemeManager.setPalette(palettes[which]);
                            preference.setSummary("Current: " + palettes[which].displayName);
                            if (getActivity() instanceof LauncherActivity) {
                                ((LauncherActivity) getActivity()).applyAccentTheme();
                            }
                            dialog.dismiss();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                return true;
            });
        }

        Preference crashPref = findPreference("crash_diagnostics_shortcut");
        if (crashPref != null) {
            crashPref.setOnPreferenceClickListener(preference -> {
                File gameDir = null;
                try {
                    LauncherProfiles.load();
                    gameDir = Tools.getGameDirPath(LauncherProfiles.getCurrentProfile());
                } catch (Throwable ignored) {
                    if (Tools.DIR_GAME_NEW != null) gameDir = new File(Tools.DIR_GAME_NEW);
                }
                CrashLogManager.CrashDiagnosis diagnosis = CrashLogManager.analyzeLatestCrash(gameDir);
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.preference_crash_diagnostics_title)
                        .setMessage(diagnosis.formatForDialog())
                        .setPositiveButton(R.string.main_share_logs, (d, w) -> Tools.shareLog(requireContext()))
                        .setNegativeButton("Close", null)
                        .show();
                return true;
            });
        }
    }

    private void setupNotificationRequestPreference() {
        Preference mRequestNotificationPermissionPreference = requirePreference("notification_permission_request");
        Preference mMicrophonePermissionPreference = requirePreference("microphone_permission_request");
        Activity activity = getActivity();
        if(activity instanceof LauncherActivity) {
            LauncherActivity launcherActivity = (LauncherActivity)activity;
            mRequestNotificationPermissionPreference.setVisible(!launcherActivity.checkForNotificationPermission());
            mRequestNotificationPermissionPreference.setOnPreferenceClickListener(preference -> {
                launcherActivity.askForNotificationPermission(()->mRequestNotificationPermissionPreference.setVisible(false));
                return true;
            });
            mMicrophonePermissionPreference.setVisible(!launcherActivity.checkForMicrophonePermission());
            mMicrophonePermissionPreference.setOnPreferenceClickListener(preference -> {
                launcherActivity.askForMicrophonePermission(()->mMicrophonePermissionPreference.setVisible(false));
                return true;
            });
        }else{
            mRequestNotificationPermissionPreference.setVisible(false);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onPause() {
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String s) {
        LauncherPreferences.loadPreferences(getContext());
    }

    protected Preference requirePreference(CharSequence key) {
        Preference preference = findPreference(key);
        if(preference != null) return preference;
        throw new IllegalStateException("Preference "+key+" is null");
    }
    @SuppressWarnings("unchecked")
    protected <T extends Preference> T requirePreference(CharSequence key, Class<T> preferenceClass) {
        Preference preference = requirePreference(key);
        if(preferenceClass.isInstance(preference)) return (T)preference;
        throw new IllegalStateException("Preference "+key+" is not an instance of "+preferenceClass.getSimpleName());
    }
}
