package androidx.core.os;

import android.os.Build;

/**
 * The two checks of androidx.core's BuildCompat that cronet-embedded 119 calls (org.chromium.base.BuildInfo and
 * ApiCompatibilityUtils), with androidx's meaning, so the cronet APK carries no androidx. Only in that APK.
 */
public final class BuildCompat {
    private BuildCompat() {}

    public static boolean isAtLeastT() {
        return Build.VERSION.SDK_INT >= 33;
    }

    public static boolean isAtLeastU() {
        return Build.VERSION.SDK_INT >= 34;
    }
}
