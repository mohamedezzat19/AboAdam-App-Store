package com.aboadam.appstore;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private final int bg = Color.rgb(15, 17, 22), panel = Color.rgb(27, 30, 38);
    private final int red = Color.rgb(235, 55, 65), white = Color.WHITE, muted = Color.rgb(165, 170, 182);
    private LinearLayout list;
    private JSONArray apps;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(0);
        loadCatalog();
        buildScreen();
    }

    private void loadCatalog() {
        try (InputStream in = getAssets().open("apps.json"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            apps = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8)).getJSONArray("apps");
        } catch (Exception e) { apps = new JSONArray(); }
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(bg);
        TextView brand = text("ABOADAM", 13, red, true); brand.setLetterSpacing(.18f);
        TextView title = text("App Store", 30, white, true);
        TextView subtitle = text("كل تطبيقاتك ومستودعاتك في مكان واحد", 14, muted, false);
        LinearLayout header = new LinearLayout(this); header.setOrientation(1); header.setPadding(dp(22), dp(24), dp(22), dp(18));
        header.addView(brand); header.addView(title); header.addView(subtitle);
        root.addView(header);
        LinearLayout summary = new LinearLayout(this); summary.setPadding(dp(22), 0, dp(22), dp(14));
        summary.addView(text(apps.length() + " مشروع وتطبيق في مكتبتك", 13, muted, false));
        root.addView(summary);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(false);
        list = new LinearLayout(this); list.setOrientation(1); list.setPadding(dp(16), 0, dp(16), dp(24));
        scroll.addView(list); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        renderApps();
    }

    private void renderApps() {
        list.removeAllViews();
        for (int i = 0; i < apps.length(); i++) {
            JSONObject app = apps.optJSONObject(i); if (app == null) continue;
            String name = app.optString("name", "AboAdam App");
            String pkg = app.optString("packageName", "");
            String repo = app.optString("repository", "");
            boolean verified = app.optBoolean("packageVerified", false) && !pkg.isEmpty() && !"null".equals(pkg);
            boolean repositoryOnly = "repository".equals(app.optString("kind", ""));
            PackageInfo info = verified ? packageInfo(pkg) : null;
            boolean installed = info != null;
            LinearLayout card = new LinearLayout(this); card.setGravity(Gravity.CENTER_VERTICAL); card.setOrientation(LinearLayout.HORIZONTAL);
            card.setPadding(dp(14), dp(14), dp(14), dp(14)); card.setBackground(round(panel, 16));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2); cp.bottomMargin = dp(10); list.addView(card, cp);
            TextView icon = text(initials(name), 18, white, true); icon.setGravity(Gravity.CENTER); icon.setBackground(round(red, 13));
            card.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout infoCol = new LinearLayout(this); infoCol.setOrientation(1); infoCol.setPadding(dp(12), 0, dp(8), 0);
            card.addView(infoCol, new LinearLayout.LayoutParams(0, -2, 1));
            infoCol.addView(text(name, 16, white, true));
            String status = installed ? "مثبّت • الإصدار " + info.versionName
                    : (verified ? "تطبيق Android • غير مثبّت" : "مستودع مشروع • عرض على GitHub");
            infoCol.addView(text(status, 12, muted, false));
            TextView action = text(installed ? "فتح" : (verified ? "تثبيت" : "GitHub"), 13, white, true);
            action.setGravity(Gravity.CENTER); action.setPadding(dp(13), dp(9), dp(13), dp(9));
            action.setBackground(round(installed ? Color.rgb(55,61,73) : red, 10));
            card.addView(action);
            if (installed) card.setOnClickListener(v -> launch(pkg));
            else if (verified) action.setOnClickListener(v -> installNotYetAvailable());
            else {
                String url = "https://github.com/mohamedezzat19/" + repo;
                card.setOnClickListener(v -> openRepository(url));
                action.setOnClickListener(v -> openRepository(url));
            }
        }
    }

    private PackageInfo packageInfo(String pkg) {
        try { return getPackageManager().getPackageInfo(pkg, 0); }
        catch (PackageManager.NameNotFoundException e) { return null; }
    }
    private void launch(String pkg) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent != null) startActivity(intent);
    }
    private void openRepository(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception ignored) {}
    }
    private void installNotYetAvailable() {
        android.widget.Toast.makeText(this, "ملف التثبيت سيُتاح بعد ربط إصدارات التطبيق والتحقق من توقيعها.", android.widget.Toast.LENGTH_LONG).show();
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return t;
    }
    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private String initials(String s) { String[] p=s.split(" "); return p.length>1 ? (p[0].substring(0,1)+p[1].substring(0,1)).toUpperCase() : s.substring(0, Math.min(2,s.length())).toUpperCase(); }
    private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
}
