package com.mangi.taotaosign.ui;

/** The View-based settings page follows the same dynamic-color preference as Compose. */
public final class SettingsThemePolicy {
    private SettingsThemePolicy() {}
    public static boolean useDynamic(boolean enabled, int sdk) { return enabled && sdk >= 31; }
}
