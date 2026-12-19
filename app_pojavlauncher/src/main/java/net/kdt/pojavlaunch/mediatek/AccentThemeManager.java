package net.kdt.pojavlaunch.mediatek;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import net.kdt.pojavlaunch.prefs.LauncherPreferences;

/**
 * Provides customizable dark-mode accent color themes persisted in SharedPreferences.
 */
public final class AccentThemeManager {
    public static final String PREF_KEY_ACCENT = "launcher_accent_color";

    public enum AccentPalette {
        AMETHYST_PURPLE("Amethyst Purple", 0xFF9B5DE5, 0xFF7B3FC5),
        CYBER_CYAN("Cyber Cyan", 0xFF00D4FF, 0xFF009EC2),
        EMERALD("Emerald Green", 0xFF10B981, 0xFF059669),
        MEDIATEK_CRIMSON("MediaTek Crimson", 0xFFEF4444, 0xFFDC2626),
        AMBER_GOLD("Amber Gold", 0xFFF59E0B, 0xFFD97706),
        COBALT_BLUE("Cobalt Blue", 0xFF3B82F6, 0xFF2563EB);

        public final String displayName;
        public final int primaryColor;
        public final int darkColor;

        AccentPalette(String displayName, int primaryColor, int darkColor) {
            this.displayName = displayName;
            this.primaryColor = primaryColor;
            this.darkColor = darkColor;
        }

        public static AccentPalette fromName(String name) {
            if (name != null) {
                for (AccentPalette p : values()) {
                    if (p.name().equalsIgnoreCase(name)) {
                        return p;
                    }
                }
            }
            return CYBER_CYAN;
        }
    }

    private AccentThemeManager() {
    }

    public static AccentPalette getCurrentPalette() {
        if (LauncherPreferences.DEFAULT_PREF == null) {
            return AccentPalette.CYBER_CYAN;
        }
        String saved = LauncherPreferences.DEFAULT_PREF.getString(PREF_KEY_ACCENT, AccentPalette.CYBER_CYAN.name());
        return AccentPalette.fromName(saved);
    }

    public static void setPalette(AccentPalette palette) {
        if (LauncherPreferences.DEFAULT_PREF == null || palette == null) return;
        LauncherPreferences.DEFAULT_PREF.edit()
                .putString(PREF_KEY_ACCENT, palette.name())
                .apply();
    }

    public static int getAccentColor() {
        return getCurrentPalette().primaryColor;
    }

    public static int getAccentDarkColor() {
        return getCurrentPalette().darkColor;
    }

    public static int getAccentSubtleFill() {
        int c = getAccentColor();
        return Color.argb(42, Color.red(c), Color.green(c), Color.blue(c));
    }

    public static void applyAccentRoundedBackground(View view, float cornerRadiusPx, boolean filled) {
        if (view == null) return;
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(cornerRadiusPx);
        if (filled) {
            drawable.setColor(getAccentColor());
        } else {
            drawable.setColor(getAccentSubtleFill());
            drawable.setStroke(2, getAccentColor());
        }
        view.setBackground(drawable);
    }

    public static ColorStateList accentColorStateList() {
        return ColorStateList.valueOf(getAccentColor());
    }
}
