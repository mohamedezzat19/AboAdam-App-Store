package com.aboadam.appstore;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import java.io.File;

/**
 * Restores a user-visible path to a download after reboot.
 * It deliberately does not start a foreground service from BOOT_COMPLETED:
 * the user taps the notification to resume, satisfying modern Android FGS
 * background-start restrictions.
 */
public final class DownloadBootReceiver extends BroadcastReceiver {
    private static final String CHANNEL = "app_downloads";

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;

        android.content.SharedPreferences state =
                context.getSharedPreferences("download_state", Context.MODE_PRIVATE);
        String repository = state.getString("repository", null);
        String packageName = state.getString("package", null);
        String appName = state.getString("name", "تطبيق AboAdam");
        boolean verifiedReady = state.getBoolean("verified_ready", false);
        if (repository == null || packageName == null) return;

        File dir = new File(context.getFilesDir(), "apk");
        String safeName = repository.replaceAll("[^A-Za-z0-9._-]", "_");
        File apk = new File(dir, safeName + ".apk");
        File part = new File(dir, safeName + ".apk.part");

        // A verified APK is ready to install; otherwise offer safe resume only
        // when an actual partial file exists.
        boolean ready = verifiedReady && apk.isFile() && apk.length() > 0;
        boolean resumable = !ready && part.isFile() && part.length() > 0;
        if (!ready && !resumable) return;

        if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) return;

        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL, "تنزيلات المتجر", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("استكمال تنزيل التطبيقات وتثبيت الملفات الجاهزة");
            manager.createNotificationChannel(channel);
        }

        Intent action = new Intent(context, DownloadActionActivity.class);
        String title;
        String message;
        String actionLabel;
        if (ready) {
            action.setAction(DownloadActionActivity.ACTION_INSTALL);
            action.putExtra("file", apk.getAbsolutePath());
            action.putExtra("package", packageName);
            action.putExtra("name", appName);
            title = appName + " — التنزيل مكتمل";
            message = "ملف APK محفوظ وجاهز للتثبيت. اضغط للمتابعة.";
            actionLabel = "تثبيت";
        } else {
            action.setAction(DownloadActionActivity.ACTION_RETRY);
            title = appName + " — تنزيل غير مكتمل";
            message = "تم حفظ الجزء الذي نُزّل. اضغط لاستكمال التنزيل من حيث توقف.";
            actionLabel = "استكمال";
        }

        PendingIntent pending = PendingIntent.getActivity(
                context, 7310, action,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(false)
                .setAutoCancel(false)
                .setContentIntent(pending)
                .addAction(android.R.drawable.ic_menu_view, actionLabel, pending);

        NotificationManagerCompat.from(context).notify(DownloadService.NOTIFICATION_ID,
                notification.build());
    }
}
