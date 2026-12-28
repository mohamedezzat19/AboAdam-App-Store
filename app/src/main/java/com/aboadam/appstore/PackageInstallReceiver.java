package com.aboadam.appstore;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Build;
import androidx.core.app.NotificationManagerCompat;
import java.io.File;

/** Clears the completed-download notification only after Android confirms the target package/version. */
public final class PackageInstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getData() == null) return;
        String installedPackage = intent.getData().getSchemeSpecificPart();
        if (installedPackage == null) return;
        android.content.SharedPreferences state =
                context.getSharedPreferences(DownloadTaskIds.stateName(installedPackage), Context.MODE_PRIVATE);
        String expectedPackage = state.getString("package", "");
        if (expectedPackage.isEmpty()) {
            state = context.getSharedPreferences("download_state", Context.MODE_PRIVATE);
            expectedPackage = state.getString("package", "");
        }
        if (!installedPackage.equals(expectedPackage)) return;
        long expected = state.getLong("expected_version_code", -1);
        try {
            PackageInfo info;
            if (Build.VERSION.SDK_INT >= 33) {
                info = context.getPackageManager().getPackageInfo(
                        installedPackage, android.content.pm.PackageManager.PackageInfoFlags.of(0));
            } else {
                info = context.getPackageManager().getPackageInfo(installedPackage, 0);
            }
            long actual = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            if (expected > 0 && actual < expected) return;
            String path = state.getString("apk_path", "");
            if (!path.isEmpty()) new File(path).delete();
            state.edit().putBoolean("verified_ready", false).remove("apk_path")
                    .remove("expected_version_code").apply();
            NotificationManagerCompat.from(context).cancel(DownloadTaskIds.notificationId(installedPackage));
            NotificationManagerCompat.from(context).cancel(DownloadService.NOTIFICATION_ID);
        } catch (Exception ignored) {
            // Keep the verified APK and notification if Android has not exposed the installed package yet.
        }
    }
}
