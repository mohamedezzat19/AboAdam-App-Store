package com.aboadam.appstore;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ReleaseInstaller {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private ReleaseInstaller() {}

    static void checkAll(Activity activity, JSONArray apps) {
        toast(activity, "جاري فحص إصدارات تطبيقات AboAdam...");
        IO.execute(() -> {
            StringBuilder report = new StringBuilder();
            java.util.ArrayList<JSONObject> available = new java.util.ArrayList<>();
            for (int i = 0; i < apps.length(); i++) {
                JSONObject app = apps.optJSONObject(i);
                if (app == null) continue;
                String repo = app.optString("repository", "");
                String name = app.optString("name", repo);
                try {
                    JSONObject release = getJson("https://api.github.com/repos/mohamedezzat19/"
                            + repo + "/releases/latest");
                    JSONArray assets = release.optJSONArray("assets");
                    boolean hasApk = false;
                    if (assets != null) for (int a = 0; a < assets.length(); a++) {
                        JSONObject item = assets.optJSONObject(a);
                        if (item != null && item.optString("name").toLowerCase(Locale.ROOT).endsWith(".apk")) {
                            hasApk = true; break;
                        }
                    }
                    String tag = release.optString("tag_name", "إصدار جديد");
                    report.append(hasApk ? "✓  " : "—  ").append(name).append("  •  ")
                            .append(hasApk ? tag + " (APK متاح)" : "لا يوجد APK مرفق").append("\n");
                    if (hasApk) available.add(app);
                } catch (Exception e) {
                    report.append("!  ").append(name).append("  •  تعذر الفحص").append("\n");
                }
            }
            MAIN.post(() -> {
                if (activity.isFinishing()) return;
                android.widget.TextView summary = new android.widget.TextView(activity);
                summary.setText(report.toString());
                summary.setTextSize(14);
                summary.setTextColor(android.graphics.Color.rgb(40, 50, 70));
                summary.setPadding(28, 20, 28, 12);
                android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
                scroll.addView(summary);
                String[] choices = new String[available.size()];
                for (int i = 0; i < available.size(); i++)
                    choices[i] = available.get(i).optString("name") + " — فحص وتنزيل التحديث";
                android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity)
                        .setTitle("حالة إصدارات تطبيقات AboAdam")
                        .setMessage(report.toString())
                        .setItems(choices, (d, which) -> {
                            JSONObject selected = available.get(which);
                            if (installedInfo(activity.getPackageManager(), selected.optString("packageName")) != null)
                                checkAndInstall(activity, selected);
                            else
                                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(selected.optString("releaseUrl"))));
                        })
                        .setNegativeButton("إغلاق", null)
                        .create();
                dialog.show();
            });
        });
    }

    static void checkAndInstall(Activity activity, JSONObject app) {
        String repository = app.optString("repository", "");
        String expectedPackage = app.optString("packageName", "");
        if (repository.isEmpty() || expectedPackage.isEmpty()) {
            toast(activity, "بيانات التطبيق غير مكتملة.");
            return;
        }
        toast(activity, "جاري فحص آخر إصدار...");
        IO.execute(() -> {
            File apk = null;
            try {
                JSONObject release = getJson("https://api.github.com/repos/mohamedezzat19/"
                        + repository + "/releases/latest");
                JSONArray assets = release.optJSONArray("assets");
                JSONObject asset = null;
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject candidate = assets.optJSONObject(i);
                        if (candidate != null && candidate.optString("name").toLowerCase(Locale.ROOT).endsWith(".apk")) {
                            asset = candidate;
                            break;
                        }
                    }
                }
                if (asset == null) throw new IOException("لا يوجد ملف APK مرفق بآخر إصدار.");
                String downloadUrl = asset.optString("browser_download_url", "");
                if (!downloadUrl.startsWith("https://github.com/")) throw new IOException("رابط التنزيل غير موثوق.");
                File dir = new File(activity.getCacheDir(), "verified-apk");
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("تعذر إنشاء مجلد التنزيل.");
                File partial = new File(dir, safeName(repository) + ".apk.part");
                apk = new File(dir, safeName(repository) + ".apk");
                if (partial.exists() && !partial.delete()) throw new IOException("تعذر تنظيف تنزيل سابق غير مكتمل.");
                if (apk.exists() && !apk.delete()) throw new IOException("تعذر استبدال ملف تحديث سابق.");
                long expectedSize = asset.optLong("size", -1L);
                download(downloadUrl, partial);
                if (expectedSize > 0 && partial.length() != expectedSize)
                    throw new IOException("حجم ملف التحديث لا يطابق بيانات GitHub؛ تم رفضه.");
                String digest = asset.optString("digest", "");
                if (digest.startsWith("sha256:")) {
                    String actual = sha256(partial);
                    if (!actual.equalsIgnoreCase(digest.substring("sha256:".length())))
                        throw new IOException("فشل التحقق من SHA-256 لملف التحديث؛ تم رفضه.");
                }
                if (!partial.renameTo(apk)) throw new IOException("تعذر تجهيز ملف التحديث بعد التحقق.");

                PackageManager pm = activity.getPackageManager();
                PackageInfo archive = archiveInfo(pm, apk.getAbsolutePath());
                if (archive == null || archive.packageName == null || !expectedPackage.equals(archive.packageName))
                    throw new IOException("تم رفض الملف: Package ID لا يطابق سجل المتجر.");
                PackageInfo installed = installedInfo(pm, expectedPackage);
                if (installed != null) {
                    if (archive.versionCode <= installed.versionCode)
                        throw new IOException("لا يوجد تحديث أحدث من الإصدار المثبت.");
                    if (!sameSigner(installed, archive))
                        throw new IOException("تم رفض التحديث: توقيع APK لا يطابق التطبيق المثبت.");
                } else {
                    throw new IOException("التطبيق غير مثبت. افتح صفحة الإصدارات وثبّت النسخة الأولى يدوياً؛ سيتم تفعيل التثبيت الموثق بعد إضافة بصمة توقيع رسمية.");
                }

                File finalApk = apk;
                MAIN.post(() -> {
                    try {
                        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
                            Intent settings = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName()));
                            activity.startActivity(settings);
                            toast(activity, "اسمح بالتثبيت من هذا المصدر ثم اضغط تحديث مرة أخرى.");
                            return;
                        }
                        Uri uri = FileProvider.getUriForFile(activity,
                                activity.getPackageName() + ".files", finalApk);
                        Intent install = new Intent(Intent.ACTION_VIEW);
                        install.setDataAndType(uri, "application/vnd.android.package-archive");
                        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        activity.startActivity(install);
                    } catch (Exception e) {
                        toast(activity, "تعذر فتح مثبت أندرويد: " + e.getMessage());
                    }
                });
            } catch (Exception e) {
                String message = e.getMessage() == null ? "تعذر فحص التحديث." : e.getMessage();
                MAIN.post(() -> toast(activity, message));
                if (apk != null && apk.exists()) apk.delete();
            }
        });
    }

    private static JSONObject getJson(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(12000); c.setReadTimeout(15000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "AboAdam-App-Store");
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            copy(in, out, 2 * 1024 * 1024);
            return new JSONObject(out.toString("UTF-8"));
        } finally { c.disconnect(); }
    }

    private static void download(String address, File target) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "AboAdam-App-Store");
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(target)) {
            copy(in, out, 250L * 1024 * 1024);
        } finally { c.disconnect(); }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32768]; int n;
            while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return hex.toString();
    }

    private static void copy(InputStream in, OutputStream out, long max) throws IOException {
        byte[] buffer = new byte[32768]; long total = 0; int n;
        while ((n = in.read(buffer)) != -1) {
            total += n;
            if (total > max) throw new IOException("حجم الملف أكبر من الحد المسموح.");
            out.write(buffer, 0, n);
        }
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo archiveInfo(PackageManager pm, String path) {
        int flags = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        if (Build.VERSION.SDK_INT >= 33)
            return pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags));
        return pm.getPackageArchiveInfo(path, flags);
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo installedInfo(PackageManager pm, String pkg) {
        try {
            int flags = Build.VERSION.SDK_INT >= 28
                    ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            if (Build.VERSION.SDK_INT >= 33)
                return pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags));
            return pm.getPackageInfo(pkg, flags);
        } catch (PackageManager.NameNotFoundException e) { return null; }
    }

    private static boolean sameSigner(PackageInfo installed, PackageInfo archive) throws Exception {
        if (Build.VERSION.SDK_INT >= 28) {
            if (installed.signingInfo == null || archive.signingInfo == null) return false;
            return Arrays.equals(signers(installed.signingInfo.getApkContentsSigners()),
                    signers(archive.signingInfo.getApkContentsSigners()));
        }
        if (installed.signatures == null || archive.signatures == null) return false;
        return Arrays.equals(signers(installed.signatures), signers(archive.signatures));
    }

    private static String[] signers(android.content.pm.Signature[] signatures) throws Exception {
        String[] result = new String[signatures.length];
        for (int i = 0; i < signatures.length; i++) {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(signatures[i].toByteArray());
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            result[i] = hex.toString();
        }
        Arrays.sort(result);
        return result;
    }

    private static String safeName(String value) { return value.replaceAll("[^A-Za-z0-9._-]", "_"); }
    private static void toast(Activity a, String message) {
        if (!a.isFinishing()) Toast.makeText(a, message, Toast.LENGTH_LONG).show();
    }
}
