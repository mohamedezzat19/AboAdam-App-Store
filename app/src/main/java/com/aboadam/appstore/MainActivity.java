package com.aboadam.appstore;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private final int white=Color.rgb(246,248,255), muted=Color.rgb(169,181,211);
    private LinearLayout list;
    private JSONArray apps;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(7,13,34));
        getWindow().setNavigationBarColor(Color.rgb(7,13,34));
        loadCatalog(); buildScreen();
    }
    private void loadCatalog() {
        try (InputStream in=getAssets().open("apps.json"); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[4096]; int n; while((n=in.read(b))>0) out.write(b,0,n);
            apps=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8)).getJSONArray("apps");
        } catch(Exception e) { apps=new JSONArray(); }
    }
    private void buildScreen() {
        FrameLayout frame=new FrameLayout(this);
        frame.addView(new StarSky(),new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(false); scroll.setClipToPadding(false);
        LinearLayout content=new LinearLayout(this); content.setOrientation(1); content.setPadding(dp(18),dp(18),dp(18),dp(28));
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(content); frame.addView(scroll); setContentView(frame);

        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark=text("✦",25,Color.rgb(255,211,119),true); mark.setGravity(Gravity.CENTER);
        mark.setBackground(round(Color.argb(35,255,216,140),18)); top.addView(mark,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout brand=new LinearLayout(this); brand.setOrientation(1); brand.setPadding(dp(12),0,0,0);
        brand.addView(text("ABOADAM UNIVERSE",11,Color.rgb(255,205,126),true));
        brand.addView(text("مركز تطبيقاتك",17,white,true)); top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView count=text(apps.length()+" تطبيق",12,white,true); count.setPadding(dp(12),dp(8),dp(12),dp(8));
        count.setBackground(round(Color.argb(55,112,144,210),30)); top.addView(count); content.addView(top);

        LinearLayout hero=new LinearLayout(this); hero.setOrientation(1); hero.setPadding(dp(20),dp(21),dp(20),dp(21));
        hero.setBackground(gradient(new int[]{Color.rgb(37,57,105),Color.rgb(30,39,82),Color.rgb(61,43,102)},22));
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2); hp.topMargin=dp(22); hp.bottomMargin=dp(22); content.addView(hero,hp);
        hero.addView(text("✧  YOUR DIGITAL GALAXY",10,Color.rgb(255,215,150),true));
        TextView title=text("كل عالمك في مكان واحد",25,white,true); title.setPadding(0,dp(8),0,dp(4)); hero.addView(title);
        hero.addView(text("اكتشف تطبيقات AboAdam وافتحها بسهولة",13,Color.rgb(204,215,242),false));
        LinearLayout stats=new LinearLayout(this); stats.setGravity(Gravity.CENTER_VERTICAL); stats.setPadding(0,dp(17),0,0); hero.addView(stats);
        stats.addView(chip("✦  تطبيقاتك",Color.argb(55,255,255,255)));
        TextView ready=text("•  مكتبة واحدة",11,Color.rgb(210,221,249),false); ready.setPadding(dp(12),0,0,0); stats.addView(ready);

        LinearLayout section=new LinearLayout(this); section.setGravity(Gravity.CENTER_VERTICAL); section.setPadding(dp(2),0,dp(2),dp(12));
        TextView sectionTitle=text("مكتبة التطبيقات",19,white,true); section.addView(sectionTitle,new LinearLayout.LayoutParams(0,-2,1));
        section.addView(text("كل التطبيقات",11,Color.rgb(255,211,137),true)); content.addView(section);
        list=new LinearLayout(this); list.setOrientation(1); content.addView(list); renderApps();
        TextView footer=text("MADE FOR YOUR DIGITAL WORLD  ✦",9,Color.argb(170,183,198,229),true);
        footer.setGravity(Gravity.CENTER); footer.setPadding(0,dp(25),0,dp(4)); content.addView(footer);
    }
    private void renderApps() {
        list.removeAllViews();
        for(int i=0;i<apps.length();i+=2) {
            LinearLayout row=new LinearLayout(this); row.setOrientation(0); row.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2); rp.bottomMargin=dp(11); list.addView(row,rp);
            addAppCard(row,apps.optJSONObject(i));
            if(i+1<apps.length()) addAppCard(row,apps.optJSONObject(i+1));
            else { View spacer=new View(this); row.addView(spacer,new LinearLayout.LayoutParams(0,dp(1),1)); }
        }
    }
    private void addAppCard(LinearLayout row,JSONObject app) {
        if(app==null)return;
        String name=app.optString("name","AboAdam App"), pkg=app.optString("packageName","");
        int accent=Color.parseColor(app.optString("color","#8B7CFF"));
        PackageInfo installedInfo=packageInfo(pkg); boolean installed=installedInfo!=null;
        LinearLayout card=new LinearLayout(this); card.setOrientation(1); card.setPadding(dp(13),dp(14),dp(13),dp(13));
        card.setBackground(round(Color.argb(218,15,27,53),19)); card.setElevation(dp(3));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1); cp.setMargins(dp(4),0,dp(4),0); row.addView(card,cp);
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); card.addView(top);
        TextView icon=text(app.optString("icon","✦"),27,white,true); icon.setGravity(Gravity.CENTER);
        icon.setBackground(gradient(new int[]{accent,blend(accent,Color.rgb(31,39,83))},17));
        top.addView(icon,new LinearLayout.LayoutParams(dp(54),dp(54)));
        View gap=new View(this); top.addView(gap,new LinearLayout.LayoutParams(0,1,1));
        top.addView(text("✦",12,accent,true));
        TextView appName=text(name,14,white,true); appName.setMaxLines(2); appName.setMinHeight(dp(42));
        appName.setGravity(Gravity.CENTER_VERTICAL); appName.setPadding(0,dp(11),0,dp(2)); card.addView(appName);
        card.addView(text(installed?"مثبّت على جهازك":"متاح في المكتبة",10,installed?Color.rgb(105,226,190):muted,false));
        TextView action=text(installed?"فتح التطبيق":"تثبيت",12,white,true); action.setGravity(Gravity.CENTER);
        action.setPadding(dp(8),dp(10),dp(8),dp(10));
        action.setBackground(round(installed?Color.argb(55,105,226,190):Color.argb(70,accent),12));
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2); ap.topMargin=dp(12); card.addView(action,ap);
        View.OnClickListener click=v->{if(installed)launch(pkg);else installNotYetAvailable();};
        action.setOnClickListener(click); card.setOnClickListener(click);
    }
    private TextView chip(String s,int color) {
        TextView t=text(s,10,white,true); t.setPadding(dp(11),dp(7),dp(11),dp(7)); t.setBackground(round(color,30)); return t;
    }
    private PackageInfo packageInfo(String pkg) {
        try{return getPackageManager().getPackageInfo(pkg,0);}catch(PackageManager.NameNotFoundException e){return null;}
    }
    private void launch(String pkg) {
        Intent i=getPackageManager().getLaunchIntentForPackage(pkg);
        if(i!=null)startActivity(i);else Toast.makeText(this,"التطبيق لا يوفّر شاشة تشغيل.",Toast.LENGTH_SHORT).show();
    }
    private void installNotYetAvailable() {
        Toast.makeText(this,"سيتم تفعيل التثبيت الآمن بعد ربط ملفات الإصدارات والتحقق من التوقيع.",Toast.LENGTH_LONG).show();
    }
    private TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    private GradientDrawable round(int color,int radius) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private GradientDrawable gradient(int[] colors,int radius) {
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        d.setCornerRadius(dp(radius));d.setStroke(dp(1),Color.argb(38,210,225,255));return d;
    }
    private int blend(int a,int b) {
        return Color.rgb((Color.red(a)+Color.red(b))/2,(Color.green(a)+Color.green(b))/2,(Color.blue(a)+Color.blue(b))/2);
    }
    private int dp(int n){return(int)(n*getResources().getDisplayMetrics().density+.5f);}
    private class StarSky extends View {
        private final Paint p=new Paint(3);
        private final float[][] stars={{.04f,.08f,1.2f},{.15f,.19f,1.7f},{.27f,.06f,1f},{.39f,.14f,1.4f},{.52f,.04f,1f},{.66f,.12f,1.6f},{.78f,.05f,1.1f},{.91f,.17f,1.7f},{.08f,.34f,1f},{.22f,.29f,1.3f},{.36f,.39f,1.6f},{.49f,.31f,1f},{.63f,.37f,1.4f},{.76f,.28f,1f},{.89f,.42f,1.5f},{.12f,.56f,1.2f},{.31f,.63f,1f},{.55f,.58f,1.5f},{.72f,.66f,1.1f},{.94f,.61f,1.3f},{.05f,.79f,1f},{.2f,.88f,1.4f},{.43f,.82f,1f},{.62f,.91f,1.5f},{.82f,.84f,1.2f},{.96f,.94f,1f}};
        StarSky(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float w=getWidth(),h=getHeight();
            p.setShader(new LinearGradient(0,0,w,h,new int[]{Color.rgb(7,14,39),Color.rgb(12,24,55),Color.rgb(22,20,57)},null,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);p.setShader(null);
            p.setShader(new RadialGradient(w*.82f,h*.12f,w*.58f,new int[]{Color.argb(60,91,106,205),Color.TRANSPARENT},null,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);p.setShader(null);
            for(int i=0;i<stars.length;i++){
                float x=stars[i][0]*w,y=stars[i][1]*h,r=stars[i][2]*dp(1);
                p.setColor(i%4==0?Color.rgb(255,218,157):Color.rgb(213,229,255));p.setAlpha(i%3==0?220:145);
                c.drawCircle(x,y,r,p);if(i%7==0){p.setAlpha(75);c.drawCircle(x,y,r*3.2f,p);}
            }
        }
    }
}