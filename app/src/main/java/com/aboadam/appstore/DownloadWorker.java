package com.aboadam.appstore;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.ForegroundInfo;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

public final class DownloadWorker extends Worker {
    private static final String CHANNEL = "app_downloads";
    private final String packageName, repository, appName, url, digest, signer;
    private final long expectedSize;
    private final String stateName;
    private final int notificationId, foregroundNotificationId;
    private volatile long lastSampleTime, lastSampleBytes, speed;

    public DownloadWorker(Context context, WorkerParameters params) {
        super(context, params);
        packageName = getInputData().getString("package");
        repository = getInputData().getString("repository");
        appName = getInputData().getString("name");
        url = getInputData().getString("url");
        digest = getInputData().getString("digest");
        signer = getInputData().getString("signer_sha256");
        expectedSize = getInputData().getLong("size", -1);
        stateName = DownloadTaskIds.stateName(packageName);
        notificationId = DownloadTaskIds.notificationId(packageName);
        foregroundNotificationId = notificationId + 20000;
    }

    public static void enqueue(Context context, Data data) {
        String pkg = data.getString("package");
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(DownloadWorker.class)
                .setInputData(data)
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL,
                        15, java.util.concurrent.TimeUnit.SECONDS)
                .build();
        WorkManager.getInstance(context).enqueueUniqueWork(
                DownloadTaskIds.workName(pkg), ExistingWorkPolicy.KEEP, request);
    }

    @Override public Result doWork() {
        if (packageName == null || repository == null || url == null
                || !url.startsWith("https://github.com/")) return Result.failure();
        createChannel();
        android.content.SharedPreferences state = getApplicationContext()
                .getSharedPreferences(stateName, Context.MODE_PRIVATE);
        state.edit().putString("url", url).putString("repository", repository)
                .putString("package", packageName).putString("name", appName)
                .putLong("size", expectedSize).putString("digest", digest == null ? "" : digest)
                .putString("signer_sha256", signer == null ? "" : signer)
                .putBoolean("verified_ready", false).apply();
        try {
            setForegroundAsync(foreground("جارٍ تجهيز " + safeName(), "في قائمة التنزيلات", true)).get();
            File dir = new File(getApplicationContext().getFilesDir(), "apk");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("تعذر تجهيز مجلد التنزيل.");
            String safe = repository.replaceAll("[^A-Za-z0-9._-]", "_");
            File apk = new File(dir, safe + ".apk");
            File part = new File(dir, safe + ".apk.part");
            long existing = part.isFile() ? part.length() : 0;
            if (expectedSize > 0 && existing >= expectedSize) {
                if (!part.delete()) throw new IOException("تعذر إعادة تهيئة ملف التنزيل.");
                existing = 0;
            }
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(45000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "AboAdam-App-Store");
            if (existing > 0) connection.setRequestProperty("Range", "bytes=" + existing + "-");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                connection.disconnect();
                throw new IOException("خادم التنزيل أعاد HTTP " + code);
            }
            boolean append = existing > 0 && code == 206;
            if (append) {
                String rangeHeader = connection.getHeaderField("Content-Range");
                java.util.regex.Matcher range = java.util.regex.Pattern
                        .compile("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(rangeHeader == null ? "" : rangeHeader.trim());
                boolean validRange = false;
                if (range.matches()) {
                    try {
                        long start = Long.parseLong(range.group(1));
                        long end = Long.parseLong(range.group(2));
                        long declaredTotal = "*".equals(range.group(3)) ? -1 : Long.parseLong(range.group(3));
                        long responseLength = connection.getContentLengthLong();
                        validRange = start == existing && end >= start
                                && (declaredTotal < 0 || end < declaredTotal)
                                && (responseLength < 0 || responseLength == end - start + 1)
                                && (expectedSize <= 0 || declaredTotal < 0 || declaredTotal == expectedSize);
                    } catch (NumberFormatException ignored) { validRange = false; }
                }
                if (!validRange) {
                    connection.disconnect();
                    throw new IOException("بيانات استكمال التنزيل غير متطابقة.");
                }
            } else if (existing > 0) {
                existing = 0;
                if (part.exists()) part.delete();
            }
            long total = expectedSize > 0 ? expectedSize :
                    (connection.getContentLengthLong() > 0 ? existing + connection.getContentLengthLong() : -1);
            lastSampleTime = System.currentTimeMillis();
            lastSampleBytes = existing;
            speed = 0;
            try (InputStream in = connection.getInputStream();
                 RandomAccessFile out = new RandomAccessFile(part, "rw")) {
                if (append) out.seek(existing); else out.setLength(0);
                byte[] buffer = new byte[65536];
                int count;
                long done = existing;
                while ((count = in.read(buffer)) != -1) {
                    if (isStopped()) throw new InterruptedIOException("تم إيقاف التنزيل.");
                    done += count;
                    if (done > 250L * 1024 * 1024) throw new IOException("حجم APK أكبر من الحد المسموح.");
                    out.write(buffer, 0, count);
                    int progress = total > 0 ? (int)Math.min(99, done * 100 / total) : -1;
                    setProgressAsync(new Data.Builder().putLong("downloaded", done)
                            .putLong("total", total).putInt("progress", progress).build());
                    updateProgress(done, total, progress);
                }
            } finally { connection.disconnect(); }

            if (expectedSize > 0 && part.length() != expectedSize)
                throw new IOException("التنزيل غير مكتمل؛ سيُستكمل تلقائيًا.");
            if (digest != null && digest.startsWith("sha256:")
                    && !sha256(part).equalsIgnoreCase(digest.substring(7)))
                throw new SecurityException("فشل التحقق من SHA-256؛ تم رفض الملف.");
            PackageInfo archive = archiveInfo(part);
            if (archive == null || !packageName.equals(archive.packageName))
                throw new SecurityException("ملف APK لا يطابق Package ID المسجل.");
            if (signer != null && !signer.isEmpty() && !matchesSigner(archive, signer))
                throw new SecurityException("بصمة توقيع الناشر لا تطابق البصمة الموثوقة.");
            PackageInfo installed = installedInfo(packageName);
            boolean signatureMismatch = false;
            if (installed != null) {
                signatureMismatch = !sameSigner(installed, archive);
                long downloaded = Build.VERSION.SDK_INT >= 28 ? archive.getLongVersionCode() : archive.versionCode;
                long current = Build.VERSION.SDK_INT >= 28 ? installed.getLongVersionCode() : installed.versionCode;
                if (downloaded <= current) throw new IOException("التطبيق مثبت بالفعل على هذا الإصدار أو إصدار أحدث.");
            }
            if (apk.exists() && !apk.delete()) throw new IOException("تعذر استبدال ملف APK القديم.");
            if (!part.renameTo(apk)) throw new IOException("تعذر حفظ ملف APK بعد التحقق.");
            long version = Build.VERSION.SDK_INT >= 28 ? archive.getLongVersionCode() : archive.versionCode;
            state.edit().putBoolean("verified_ready", true).putString("apk_path", apk.getAbsolutePath())
                    .putLong("expected_version_code", version).apply();
            Intent install = new Intent(getApplicationContext(), DownloadActionActivity.class)
                    .setAction(DownloadActionActivity.ACTION_INSTALL)
                    .putExtra("file", apk.getAbsolutePath()).putExtra("package", packageName)
                    .putExtra("name", appName).putExtra("state_key", stateName)
                    .putExtra("notification_id", notificationId)
                    .putExtra("signature_mismatch", signatureMismatch);
            PendingIntent installPending = PendingIntent.getActivity(getApplicationContext(),
                    notificationId + 1, install, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent delete = new Intent(getApplicationContext(), DownloadActionActivity.class)
                    .setAction(DownloadActionActivity.ACTION_DELETE).putExtra("file", apk.getAbsolutePath())
                    .putExtra("package", packageName).putExtra("state_key", stateName)
                    .putExtra("notification_id", notificationId);
            PendingIntent deletePending = PendingIntent.getActivity(getApplicationContext(),
                    notificationId + 2, delete, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification done = base(safeName() + " — اكتمل التنزيل",
                    "تم التحقق من الملف. اضغط تثبيت للمتابعة.")
                    .setProgress(0, 0, false).setOngoing(false).setAutoCancel(false).clearActions()
                    .addAction(android.R.drawable.ic_menu_view, "تثبيت", installPending)
                    .addAction(android.R.drawable.ic_menu_delete, "حذف", deletePending)
                    .setContentIntent(installPending).build();
            NotificationManagerCompat.from(getApplicationContext()).notify(notificationId, done);
            return Result.success();
        } catch (InterruptedIOException e) {
            return Result.failure();
        } catch (SecurityException e) {
            String message = e.getMessage() == null ? "تم رفض ملف APK لأسباب أمنية." : e.getMessage();
            if (message.contains("SHA-256") && getRunAttemptCount() == 0) {
                File dir = new File(getApplicationContext().getFilesDir(), "apk");
                File part = new File(dir, repository.replaceAll("[^A-Za-z0-9._-]", "_") + ".apk.part");
                if (part.exists()) part.delete();
                return Result.retry();
            }
            postFailure(message, false);
            return Result.failure();
        } catch (Exception e) {
            if (getRunAttemptCount() < 3 && !isStopped()) {
                NotificationManagerCompat.from(getApplicationContext()).notify(foregroundNotificationId,
                        base(safeName(), "مشكلة مؤقتة — ستتم إعادة المحاولة تلقائيًا.")
                                .setProgress(0, 0, true).setOngoing(true).build());
                return Result.retry();
            }
            postFailure(e.getMessage() == null ? "تعذر تنزيل التطبيق." : e.getMessage(), true);
            return Result.failure();
        }
    }

    private ForegroundInfo foreground(String title, String text, boolean indeterminate) {
        Notification n = base(title, text).setOngoing(true)
                .setProgress(100, 0, indeterminate).build();
        if (Build.VERSION.SDK_INT >= 29)
            return new ForegroundInfo(foregroundNotificationId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        return new ForegroundInfo(foregroundNotificationId, n);
    }
    private NotificationCompat.Builder base(String title, String text) {
        Intent cancel = new Intent(getApplicationContext(), DownloadActionActivity.class)
                .setAction(DownloadActionActivity.ACTION_CANCEL_TASK)
                .putExtra("package", packageName).putExtra("state_key", stateName)
                .putExtra("notification_id", notificationId);
        PendingIntent cancelPending = PendingIntent.getActivity(getApplicationContext(),
                notificationId + 4, cancel, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(getApplicationContext(), CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title).setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إلغاء", cancelPending);
    }
    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager)getApplicationContext()
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager.getNotificationChannel(CHANNEL) == null)
                manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                        "تنزيلات المتجر", NotificationManager.IMPORTANCE_HIGH));
        }
    }
    private void updateProgress(long done, long total, int progress) {
        long now = System.currentTimeMillis();
        if (now - lastSampleTime >= 1000) {
            speed = Math.max(0, (done - lastSampleBytes) * 1000 / Math.max(1, now - lastSampleTime));
            lastSampleTime = now; lastSampleBytes = done;
        }
        String detail = total > 0 ? human(done) + " / " + human(total) + " • " + progress + "%"
                : human(done) + " تم تنزيله";
        if (speed > 0) detail += " • " + human(speed) + "/ث";
        NotificationManagerCompat.from(getApplicationContext()).notify(foregroundNotificationId,
                base(safeName(), detail).setProgress(100, Math.max(0, progress), progress < 0)
                        .setOngoing(true).build());
    }
    private void postFailure(String message, boolean retryable) {
        Intent retry = new Intent(getApplicationContext(), DownloadActionActivity.class)
                .setAction(DownloadActionActivity.ACTION_RETRY_TASK)
                .putExtra("package", packageName).putExtra("state_key", stateName)
                .putExtra("notification_id", notificationId);
        PendingIntent pending = PendingIntent.getActivity(getApplicationContext(), notificationId + 3,
                retry, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = base(safeName() + " — تعذر التنزيل", message)
                .setOngoing(false).setAutoCancel(false);
        if (retryable) b.addAction(android.R.drawable.ic_popup_sync, "إعادة المحاولة", pending);
        NotificationManagerCompat.from(getApplicationContext()).notify(notificationId, b.build());
    }
    private String safeName() { return appName == null || appName.isEmpty() ? "تطبيق AboAdam" : appName; }
    private static String human(long n) {
        if (n < 1024) return n + " B";
        if (n < 1048576) return String.format(Locale.US, "%.1f KB", n / 1024d);
        return String.format(Locale.US, "%.1f MB", n / 1048576d);
    }
    private static String sha256(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[32768]; int n; while ((n = in.read(b)) != -1) d.update(b, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte b : d.digest()) s.append(String.format(Locale.ROOT, "%02x", b & 255));
        return s.toString();
    }
    @SuppressWarnings("deprecation") private PackageInfo archiveInfo(File f) {
        PackageManager p = getApplicationContext().getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        return Build.VERSION.SDK_INT >= 33 ? p.getPackageArchiveInfo(f.getAbsolutePath(), PackageManager.PackageInfoFlags.of(flags))
                : p.getPackageArchiveInfo(f.getAbsolutePath(), flags);
    }
    @SuppressWarnings("deprecation") private PackageInfo installedInfo(String pkg) {
        try {
            PackageManager p = getApplicationContext().getPackageManager();
            int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            return Build.VERSION.SDK_INT >= 33 ? p.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags))
                    : p.getPackageInfo(pkg, flags);
        } catch (Exception e) { return null; }
    }
    private boolean sameSigner(PackageInfo a, PackageInfo b) throws Exception {
        android.content.pm.Signature[] x, y;
        if (Build.VERSION.SDK_INT >= 28) {
            if (a.signingInfo == null || b.signingInfo == null) return false;
            x = a.signingInfo.getApkContentsSigners(); y = b.signingInfo.getApkContentsSigners();
        } else { x = a.signatures; y = b.signatures; }
        if (x == null || y == null || x.length != y.length) return false;
        java.util.ArrayList<String> sx = new java.util.ArrayList<>(), sy = new java.util.ArrayList<>();
        for (android.content.pm.Signature s : x) sx.add(sha(s.toByteArray()));
        for (android.content.pm.Signature s : y) sy.add(sha(s.toByteArray()));
        java.util.Collections.sort(sx); java.util.Collections.sort(sy);
        return sx.equals(sy);
    }
    private boolean matchesSigner(PackageInfo apk, String expected) throws Exception {
        android.content.pm.Signature[] signatures;
        if (Build.VERSION.SDK_INT >= 28) {
            if (apk.signingInfo == null) return false;
            signatures = apk.signingInfo.getApkContentsSigners();
        } else signatures = apk.signatures;
        if (signatures == null) return false;
        String pin = expected.replace(":", "").trim();
        for (android.content.pm.Signature s : signatures)
            if (sha(s.toByteArray()).equalsIgnoreCase(pin)) return true;
        return false;
    }
    private static String sha(byte[] bytes) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder s = new StringBuilder();
        for (byte b : d) s.append(String.format(Locale.ROOT, "%02x", b & 255));
        return s.toString();
    }
}