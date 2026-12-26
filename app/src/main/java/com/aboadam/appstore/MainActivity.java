package com.aboadam.appstore;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private final int white=Color.rgb(246,248,255), muted=Color.rgb(166,181,211);
    private JSONArray apps;
    private LinearLayout grid;
    private EditText search;
    private String selectedGroup="all";
    private TextView[] filterViews;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(7,13,34));
        getWindow().setNavigationBarColor(Color.rgb(7,13,34));
        loadCatalog();
        buildScreen();
    }

    private void loadCatalog() {
        try (InputStream in=getAssets().open("apps.json"); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[4096]; int n;
            while((n=in.read(b))>0) out.write(b,0,n);
            apps=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8)).getJSONArray("apps");
        } catch(Exception e) { apps=new JSONArray(); }
    }

    private void buildScreen() {
        FrameLayout frame=new FrameLayout(this);
        frame.addView(new StarSky(),new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(false); scroll.setClipToPadding(false);
        LinearLayout content=new LinearLayout(this);
        content.setOrientation(1);
        content.setPadding(dp(18),dp(16),dp(18),dp(28));
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(content); frame.addView(scroll);
        setContentView(frame);

        LinearLayout toolbar=new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo=text("✦",27,Color.rgb(255,215,139),true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(gradient(new int[]{Color.rgb(92,73,151),Color.rgb(35,48,100)},18));
        toolbar.addView(logo,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout brand=new LinearLayout(this);
        brand.setOrientation(1); brand.setPadding(dp(12),0,0,0);
        brand.addView(text("ABOADAM  •  UNIVERSE",10,Color.rgb(255,207,133),true));
        brand.addView(text("متجر تطبيقاتك",19,white,true));
        toolbar.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView count=text(apps.length()+" تطبيق",12,white,true);
        count.setPadding(dp(12),dp(8),dp(12),dp(8));
        count.setBackground(round(Color.argb(50,132,154,220),30));
        toolbar.addView(count); content.addView(toolbar);

        LinearLayout hero=new LinearLayout(this);
        hero.setOrientation(1); hero.setPadding(dp(20),dp(20),dp(20),dp(20));
        hero.setBackground(gradient(new int[]{Color.rgb(57,69,139),Color.rgb(76,48,119),Color.rgb(31,67,107)},23));
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);
        hp.topMargin=dp(20); hp.bottomMargin=dp(17); content.addView(hero,hp);
        hero.addView(text("✧  اكتشف عالم AboAdam",11,Color.rgb(255,218,156),true));
        TextView headline=text("كل تطبيقاتك… في مكان واحد",24,white,true);
        headline.setPadding(0,dp(9),0,dp(5)); hero.addView(headline);
        hero.addView(text("تصفّح، اعرف التفاصيل، وافتح تطبيقاتك بسهولة.",13,Color.rgb(218,226,250),false));
        LinearLayout heroBottom=new LinearLayout(this);
        heroBottom.setGravity(Gravity.CENTER_VERTICAL); heroBottom.setPadding(0,dp(16),0,0);
        hero.addView(heroBottom);
        TextView badge=chip("✦ فحص تحديثات الكل",Color.argb(55,255,255,255));
        badge.setOnClickListener(v->ReleaseInstaller.checkAll(this,apps));
        heroBottom.addView(badge);
        TextView tagline=text("تصميم واحد • أدوات متعددة",10,Color.rgb(224,224,255),false);
        tagline.setPadding(dp(12),0,0,0); heroBottom.addView(tagline);

        LinearLayout searchWrap=new LinearLayout(this);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPadding(dp(13),0,dp(13),0);
        searchWrap.setBackground(round(Color.argb(215,19,31,59),15));
        TextView searchIcon=text("⌕",25,muted,true);
        searchWrap.addView(searchIcon);
        search=new EditText(this);
        search.setSingleLine(true); search.setTextColor(white); search.setHintTextColor(Color.rgb(135,151,185));
        search.setTextSize(14); search.setHint("ابحث عن تطبيق أو ميزة…");
        search.setBackgroundColor(Color.TRANSPARENT);
        search.setPadding(dp(9),dp(12),dp(8),dp(12));
        searchWrap.addView(search,new LinearLayout.LayoutParams(0,dp(49),1));
        content.addView(searchWrap);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int before,int count){renderApps();}
            public void afterTextChanged(Editable e){}
        });

        HorizontalScrollView filtersScroll=new HorizontalScrollView(this);
        filtersScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filters=new LinearLayout(this);
        filters.setGravity(Gravity.CENTER_VERTICAL); filters.setPadding(0,dp(14),0,dp(17));
        String[] labels={"الكل","وسائط","شبكات","أدوات"};
        String[] groups={"all","media","network","tools"};
        filterViews=new TextView[labels.length];
        for(int i=0;i<labels.length;i++){
            final String group=groups[i];
            TextView f=chip(labels[i],i==0?Color.rgb(91,83,164):Color.argb(65,116,135,183));
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-2,-2);
            fp.setMargins(0,0,dp(8),0); filters.addView(f,fp); filterViews[i]=f;
            f.setOnClickListener(v->{selectedGroup=group;updateFilters();renderApps();});
        }
        filtersScroll.addView(filters); content.addView(filtersScroll);

        LinearLayout section=new LinearLayout(this);
        section.setGravity(Gravity.CENTER_VERTICAL);
        TextView sectionTitle=text("استكشف التطبيقات",19,white,true);
        section.addView(sectionTitle,new LinearLayout.LayoutParams(0,-2,1));
        section.addView(text("مختارة من مشاريعك",10,Color.rgb(255,207,135),true));
        content.addView(section);
        TextView sub=text("اضغط على أي بطاقة لمعرفة المواصفات والمميزات.",11,muted,false);
        sub.setPadding(0,dp(5),0,dp(13)); content.addView(sub);

        grid=new LinearLayout(this); grid.setOrientation(1); content.addView(grid);
        renderApps();
        TextView footer=text("CRAFTED FOR YOUR DIGITAL WORLD  ✦",9,Color.argb(175,190,204,233),true);
        footer.setGravity(Gravity.CENTER); footer.setPadding(0,dp(25),0,dp(5)); content.addView(footer);
    }

    private void updateFilters(){
        String[] groups={"all","media","network","tools"};
        for(int i=0;i<filterViews.length;i++){
            boolean active=groups[i].equals(selectedGroup);
            filterViews[i].setBackground(round(active?Color.rgb(91,83,164):Color.argb(65,116,135,183),30));
            filterViews[i].setTextColor(active?white:muted);
        }
    }

    private void renderApps(){
        if(grid==null)return;
        grid.removeAllViews();
        String q=search==null?"":search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<JSONObject> visible=new ArrayList<>();
        for(int i=0;i<apps.length();i++){
            JSONObject app=apps.optJSONObject(i); if(app==null)continue;
            if(!"all".equals(selectedGroup)&&!selectedGroup.equals(app.optString("group")))continue;
            String hay=(app.optString("name")+" "+app.optString("description")+" "+app.optString("category")+" "+app.optString("packageName")).toLowerCase(Locale.ROOT);
            if(!q.isEmpty()&&!hay.contains(q))continue;
            visible.add(app);
        }
        if(visible.isEmpty()){
            TextView empty=text("مفيش تطبيقات مطابقة للبحث.",13,muted,false);
            empty.setGravity(Gravity.CENTER); empty.setPadding(0,dp(30),0,dp(30)); grid.addView(empty); return;
        }
        for(int i=0;i<visible.size();i+=2){
            LinearLayout row=new LinearLayout(this); row.setOrientation(0); row.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2); rp.bottomMargin=dp(11); grid.addView(row,rp);
            addAppCard(row,visible.get(i));
            if(i+1<visible.size())addAppCard(row,visible.get(i+1));
            else row.addView(new View(this),new LinearLayout.LayoutParams(0,dp(1),1));
        }
    }

    private void addAppCard(LinearLayout row,JSONObject app){
        String name=app.optString("name","AboAdam App");
        String pkg=app.optString("packageName","");
        int accent=Color.parseColor(app.optString("color","#8B7CFF"));
        PackageInfo installedInfo=packageInfo(pkg);
        boolean installed=installedInfo!=null;
        boolean update=installed&&app.has("versionCode")&&installedInfo.versionCode<app.optInt("versionCode");
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(1); card.setPadding(dp(13),dp(13),dp(13),dp(13));
        card.setBackground(round(Color.argb(224,14,26,52),19));
        card.setElevation(dp(3));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);
        cp.setMargins(dp(4),0,dp(4),0); row.addView(card,cp);

        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top);
        FrameLayout iconFrame=new FrameLayout(this);
        iconFrame.setBackground(gradient(new int[]{accent,blend(accent,Color.rgb(27,37,76))},17));
        ImageView icon=new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable actual=installed?installedIcon(pkg):null;
        if(actual!=null){
            icon.setImageDrawable(actual); icon.setPadding(dp(7),dp(7),dp(7),dp(7));
            iconFrame.addView(icon,new FrameLayout.LayoutParams(-1,-1));
        }else{
            int artwork=getResources().getIdentifier(app.optString("icon"),"drawable",getPackageName());
            if(artwork!=0){
                icon.setImageResource(artwork); icon.setPadding(dp(12),dp(12),dp(12),dp(12));
                iconFrame.addView(icon,new FrameLayout.LayoutParams(-1,-1));
            }else{
                TextView glyph=text(app.optString("glyph","✦"),27,white,true);
                glyph.setGravity(Gravity.CENTER); iconFrame.addView(glyph,new FrameLayout.LayoutParams(-1,-1));
            }
        }
        top.addView(iconFrame,new LinearLayout.LayoutParams(dp(55),dp(55)));
        View spacer=new View(this); top.addView(spacer,new LinearLayout.LayoutParams(0,1,1));
        TextView sparkle=text("✦",13,accent,true); top.addView(sparkle);

        TextView title=text(name,14,white,true);
        title.setMaxLines(2); title.setMinHeight(dp(40));
        title.setGravity(Gravity.CENTER_VERTICAL); title.setPadding(0,dp(10),0,dp(2));
        card.addView(title);
        TextView category=text(app.optString("category"),10,muted,false);
        card.addView(category);
        TextView version=text("الإصدار  "+app.optString("version","غير محدد"),10,Color.rgb(193,203,229),false);
        version.setPadding(0,dp(7),0,0); card.addView(version);

        TextView state=text(update?"يتوفر تحديث":(installed?"مثبّت على جهازك":"متاح في المتجر"),10,
                update?Color.rgb(255,194,105):(installed?Color.rgb(105,226,190):Color.rgb(178,191,224)),true);
        state.setPadding(0,dp(5),0,0); card.addView(state);

        TextView action=text(installed?"التفاصيل والتحديث":"عرض التفاصيل",11,white,true);
        action.setGravity(Gravity.CENTER); action.setPadding(dp(6),dp(10),dp(6),dp(10));
        action.setBackground(round((accent & 0x00FFFFFF) | (75 << 24),12));
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2); ap.topMargin=dp(11); card.addView(action,ap);
        View.OnClickListener click=v->showDetails(app,installed,update);
        card.setOnClickListener(click); action.setOnClickListener(click);
    }

    private void showDetails(JSONObject app,boolean installed,boolean update){
        String name=app.optString("name");
        int accent=Color.parseColor(app.optString("color","#8B7CFF"));
        LinearLayout body=new LinearLayout(this); body.setOrientation(1); body.setPadding(dp(19),dp(12),dp(19),dp(8));
        TextView description=text(app.optString("description"),14,Color.rgb(63,71,91),false);
        description.setPadding(0,0,0,dp(12)); body.addView(description);
        addInfo(body,"التصنيف",app.optString("category"));
        addInfo(body,"الإصدار",app.optString("version","غير محدد"));
        addInfo(body,"أقل إصدار أندرويد",app.optString("minAndroid","غير محدد"));
        addInfo(body,"Package ID",app.optString("packageName"));
        addInfo(body,"المستودع",app.optString("repository"));
        TextView features=text("المميزات",14,Color.rgb(43,54,82),true);
        features.setPadding(0,dp(12),0,dp(6)); body.addView(features);
        JSONArray items=app.optJSONArray("features");
        if(items!=null)for(int i=0;i<items.length();i++){
            TextView line=text("✦  "+items.optString(i),12,Color.rgb(77,87,110),false);
            line.setPadding(0,dp(3),0,dp(3)); body.addView(line);
        }
        ScrollView sc=new ScrollView(this); sc.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(name).setView(sc)
                .setNegativeButton("إغلاق",null)
                .setNeutralButton(installed?"فتح التطبيق":"صفحة المشروع", (d,w)->{
                    if(installed)launch(app.optString("packageName"));
                    else openUrl("https://github.com/mohamedezzat19/"+app.optString("repository"));
                })
                .setPositiveButton(installed?"فحص التحديث وتثبيته":"الإصدارات والتثبيت",(d,w)->{
                    if(installed)ReleaseInstaller.checkAndInstall(this,app);
                    else openUrl(app.optString("releaseUrl"));
                }).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accent);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(accent);
        });
        dialog.show();
    }

    private void addInfo(LinearLayout parent,String label,String value){
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l=text(label,11,Color.rgb(112,123,148),false);
        TextView v=text(value,11,Color.rgb(45,55,79),true); v.setGravity(Gravity.END);
        row.addView(l,new LinearLayout.LayoutParams(dp(116),-2));
        row.addView(v,new LinearLayout.LayoutParams(0,-2,1));
        row.setPadding(0,dp(5),0,dp(5)); parent.addView(row);
    }

    private PackageInfo packageInfo(String pkg){
        try{return getPackageManager().getPackageInfo(pkg,0);}
        catch(PackageManager.NameNotFoundException e){return null;}
    }
    private Drawable installedIcon(String pkg){
        try{return getPackageManager().getApplicationIcon(pkg);}catch(Exception e){return null;}
    }
    private void launch(String pkg){
        Intent i=getPackageManager().getLaunchIntentForPackage(pkg);
        if(i!=null)startActivity(i);
        else Toast.makeText(this,"التطبيق لا يوفّر شاشة تشغيل.",Toast.LENGTH_SHORT).show();
    }
    private void openUrl(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(Exception e){Toast.makeText(this,"تعذر فتح الرابط.",Toast.LENGTH_SHORT).show();}
    }
    private TextView chip(String s,int color){
        TextView t=text(s,11,white,true); t.setPadding(dp(13),dp(9),dp(13),dp(9)); t.setBackground(round(color,30)); return t;
    }
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return t;
    }
    private GradientDrawable round(int color,int radius){
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private GradientDrawable gradient(int[] colors,int radius){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        d.setCornerRadius(dp(radius)); d.setStroke(dp(1),Color.argb(38,210,225,255)); return d;
    }
    private int blend(int a,int b){
        return Color.rgb((Color.red(a)+Color.red(b))/2,(Color.green(a)+Color.green(b))/2,(Color.blue(a)+Color.blue(b))/2);
    }
    private int dp(int n){return(int)(n*getResources().getDisplayMetrics().density+.5f);}

    private class StarSky extends View{
        private final Paint p=new Paint(3);
        private final float[][] stars={{.04f,.08f,1.2f},{.15f,.19f,1.7f},{.27f,.06f,1f},{.39f,.14f,1.4f},{.52f,.04f,1f},{.66f,.12f,1.6f},{.78f,.05f,1.1f},{.91f,.17f,1.7f},{.08f,.34f,1f},{.22f,.29f,1.3f},{.36f,.39f,1.6f},{.49f,.31f,1f},{.63f,.37f,1.4f},{.76f,.28f,1f},{.89f,.42f,1.5f},{.12f,.56f,1.2f},{.31f,.63f,1f},{.55f,.58f,1.5f},{.72f,.66f,1.1f},{.94f,.61f,1.3f},{.05f,.79f,1f},{.2f,.88f,1.4f},{.43f,.82f,1f},{.62f,.91f,1.5f},{.82f,.84f,1.2f},{.96f,.94f,1f}};
        StarSky(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c); float w=getWidth(),h=getHeight();
            p.setShader(new LinearGradient(0,0,w,h,new int[]{Color.rgb(7,14,39),Color.rgb(12,24,55),Color.rgb(24,20,58)},null,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p); p.setShader(null);
            p.setShader(new RadialGradient(w*.82f,h*.12f,w*.58f,new int[]{Color.argb(72,91,106,205),Color.TRANSPARENT},null,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p); p.setShader(null);
            for(int i=0;i<stars.length;i++){
                float x=stars[i][0]*w,y=stars[i][1]*h,r=stars[i][2]*dp(1);
                p.setColor(i%4==0?Color.rgb(255,218,157):Color.rgb(213,229,255));
                p.setAlpha(i%3==0?220:145); c.drawCircle(x,y,r,p);
                if(i%7==0){p.setAlpha(75);c.drawCircle(x,y,r*3.2f,p);}
            }
        }
    }
}