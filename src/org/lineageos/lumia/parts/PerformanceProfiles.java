/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.lumia.parts;

import android.content.Context;
import android.net.Uri;
import android.os.PowerManager;
import android.os.SystemProperties;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The performance profiles. LineageOS 23.2 has no PerformanceManager, so the
 * choice is stored in the persist.sys.lumia.perf_profile property. The
 * device's perf lock library, loaded by the power HAL, waits on it and sets
 * the CPU limits; the power HAL tells the library about Battery Saver, which
 * uses Power save whatever the choice is. Nothing is written to sysfs here.
 */
final class PerformanceProfiles {

    private static final String TAG = "LumiaParts";

    /* Values of the property: the lineage-sdk numbers of 18.1 */
    static final int PROFILE_POWER_SAVE = 0;
    static final int PROFILE_BALANCED = 1;
    static final int PROFILE_HIGH_PERFORMANCE = 2;
    static final int PROFILE_BIAS_POWER_SAVE = 3;
    static final int PROFILE_BIAS_PERFORMANCE = 4;

    /* Lowest to highest power */
    private static final int[] ORDER = {
        PROFILE_POWER_SAVE,
        PROFILE_BIAS_POWER_SAVE,
        PROFILE_BALANCED,
        PROFILE_BIAS_PERFORMANCE,
        PROFILE_HIGH_PERFORMANCE,
    };

    private static final String PROP_PROFILE = "persist.sys.lumia.perf_profile";
    /* Set by a device tree whose perf lock library applies the profiles */
    private static final String PROP_SUPPORTED = "ro.lumia.perf_profiles";

    /** Notified by set(): a property has no observers. */
    static final Uri SETTING_URI = SummaryProvider.PROFILE_URI;

    private PerformanceProfiles() {}

    /** Profiles of this build, lowest power first. */
    static List<Integer> available(Context context) {
        List<Integer> profiles = new ArrayList<>();
        if (isSupported(context)) {
            for (int id : ORDER) {
                profiles.add(id);
            }
        }
        return profiles;
    }

    static boolean isSupported(Context context) {
        return SystemProperties.getBoolean(PROP_SUPPORTED, false);
    }

    /** The profile chosen by the user (Battery Saver may override it). */
    static int get(Context context) {
        int profile = SystemProperties.getInt(PROP_PROFILE, PROFILE_BALANCED);
        return profile >= PROFILE_POWER_SAVE && profile <= PROFILE_BIAS_PERFORMANCE
                ? profile : PROFILE_BALANCED;
    }

    /**
     * Stores a profile; the perf lock library applies it. Leaving Power save
     * while Battery Saver is on turns Battery Saver off.
     */
    static void set(Context context, int profile) {
        try {
            SystemProperties.set(PROP_PROFILE, Integer.toString(profile));
            if (profile != PROFILE_POWER_SAVE && isForcedByBatterySaver(context)) {
                context.getSystemService(PowerManager.class).setPowerSaveModeEnabled(false);
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "Cannot set performance profile " + profile, e);
        }
        context.getContentResolver().notifyChange(SETTING_URI, null);
        SummaryProvider.notifyChange(context);
    }

    static int next(Context context, int profile) {
        List<Integer> profiles = available(context);
        if (profiles.isEmpty()) {
            return profile;
        }
        int index = profiles.indexOf(profile);
        return profiles.get((index + 1) % profiles.size());
    }

    /** Battery Saver makes the perf lock library use Power save. */
    static boolean isForcedByBatterySaver(Context context) {
        PowerManager pm = context.getSystemService(PowerManager.class);
        return pm != null && pm.isPowerSaveMode();
    }

    /** The profile the system is using now. */
    static int active(Context context) {
        return isForcedByBatterySaver(context) ? PROFILE_POWER_SAVE : get(context);
    }

    static String name(Context context, int profile) {
        switch (profile) {
            case PROFILE_POWER_SAVE:
                return context.getString(R.string.profile_power_save);
            case PROFILE_BIAS_POWER_SAVE:
                return context.getString(R.string.profile_efficiency);
            case PROFILE_BIAS_PERFORMANCE:
                return context.getString(R.string.profile_quick);
            case PROFILE_HIGH_PERFORMANCE:
                return context.getString(R.string.profile_performance);
            default:
                return context.getString(R.string.profile_balanced);
        }
    }

    /** What the profile does on these phones, with the frequencies of this CPU. */
    static String description(Context context, int profile) {
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        switch (profile) {
            case PROFILE_POWER_SAVE:
            case PROFILE_BIAS_POWER_SAVE: {
                String cap = CpuFrequencies.format(locale,
                        CpuFrequencies.forRequest(CpuFrequencies.REQUEST_NONTURBO_MAX));
                if (cap == null) {
                    cap = CpuFrequencies.format(locale, 1000000);
                }
                return context.getString(profile == PROFILE_POWER_SAVE
                        ? R.string.profile_power_save_summary
                        : R.string.profile_efficiency_summary, cap);
            }
            case PROFILE_BIAS_PERFORMANCE: {
                String floor = CpuFrequencies.format(locale,
                        CpuFrequencies.forRequest(CpuFrequencies.REQUEST_NONTURBO_MAX_PLUS_ONE));
                if (floor == null) {
                    floor = CpuFrequencies.format(locale, 1100000);
                }
                return context.getString(R.string.profile_quick_summary, floor);
            }
            case PROFILE_HIGH_PERFORMANCE: {
                String max = CpuFrequencies.format(locale, CpuFrequencies.max());
                return max != null
                        ? context.getString(R.string.profile_performance_summary, max)
                        : context.getString(R.string.profile_performance_summary_no_freq);
            }
            default:
                return context.getString(R.string.profile_balanced_summary);
        }
    }

    /** One line for the Settings entry, the tile and the main page. */
    static String summary(Context context) {
        if (isForcedByBatterySaver(context)) {
            return context.getString(R.string.profile_battery_saver_summary,
                    name(context, PROFILE_POWER_SAVE));
        }
        return name(context, get(context));
    }
}
