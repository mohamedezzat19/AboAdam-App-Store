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
import android.os.Build;
import android.provider.Settings;
import androidx.work.*;
import java.util.concurrent.TimeUnit;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private final int white=Color.rgb(246,248,255), muted=Color.rgb(166,181,211);
    private JSONArray apps;
    private LinearLayout grid;
    private EditText search;
    private String selectedGroup="all";
    private String selectedInstallFilter="all";
    private TextView[] filterViews;
    private TextView[] installFilterViews;
    private android.content.SharedPreferences storePrefs;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(7,13,34));
        getWindow().setNavigationBarColor(Color.rgb(7,13,34));
        storePrefs=getSharedPreferences("store_ui",MODE_PRIVATE);
        loadCatalog();
        clearLegacyUpdateNotifications();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},81);
        buildScreen();
        disableLegacyPolling();
        handleUpdateIntent(getIntent());
    }

    @Override protected void onResume(){super.onResume();if(grid!=null)renderApps();}

    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleUpdateIntent(intent);}

    private void handleUpdateIntent(Intent intent){
        if(intent==null)return;
        String id=intent.getStringExtra("update_app_id");if(id==null||id.isEmpty())return;
        boolean startUpdate=id.equals(intent.getStringExtra("start_update_app_id"));
        for(int i=0;i<apps.length();i++){
            JSONObject app=apps.optJSONObject(i);
            if(app!=null&&id.equals(app.optString("id"))){
                new android.os.Handler(getMainLooper()).postDelayed(()->{
                    if(startUpdate)ReleaseInstaller.checkAndInstall(this,app);
                    else showDetails(app,false,false);
                },350);
                break;
            }
        }
        intent.removeExtra("update_app_id");intent.removeExtra("start_update_app_id");
    }

    private void clearLegacyUpdateNotifications(){
        // Remove duplicate alerts created by the retired local polling worker.
        try{
            androidx.core.app.NotificationManagerCompat manager =
                    androidx.core.app.NotificationManagerCompat.from(this);
            if(apps!=null){
                for(int i=0;i<apps.length();i++){
                    JSONObject app=apps.optJSONObject(i);
                    if(app==null)continue;
                    String id=app.optString("id","");
                    if(!id.isEmpty())manager.cancel(8100+(id.hashCode()&0x3fff));
                }
            }
        }catch(Exception ignored){}
    }

    private void disableLegacyPolling(){
        // Release alerts are now delivered by Firebase Cloud Messaging from the Cloudflare push worker.
        // Cancel the former six-hour polling jobs to avoid duplicate notifications and background traffic.
        try{
            androidx.work.WorkManager manager=androidx.work.WorkManager.getInstance(this);
            manager.cancelUniqueWork("aboadam_store_periodic_updates");
            manager.cancelUniqueWork("aboadam_store_initial_updates");
        }catch(Exception ignored){}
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
        toolbar.addView(count);
        TextView settings=text("⚙",23,white,true); settings.setGravity(Gravity.CENTER);
        settings.setBackground(round(Color.argb(55,132,154,220),14));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(44),dp(44)); sp.setMargins(dp(8),0,0,0);
        toolbar.addView(settings,sp); settings.setOnClickListener(v->showSettings());
        content.addView(toolbar);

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

        HorizontalScrollView installScroll=new HorizontalScrollView(this);
        installScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout installFilters=new LinearLayout(this);
        installFilters.setGravity(Gravity.CENTER_VERTICAL);
        installFilters.setPadding(0,0,0,dp(14));
        String[] installLabels={"المثبتة","غير المثبتة","الكل","المخفية"};
        String[] installValues={"installed","not_installed","all","hidden"};
        installFilterViews=new TextView[installLabels.length];
        for(int i=0;i<installLabels.length;i++){
            final String value=installValues[i];
            TextView f=chip(installLabels[i],value.equals(selectedInstallFilter)?Color.rgb(36,157,111):Color.argb(65,116,135,183));
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-2,-2);
            fp.setMargins(0,0,dp(8),0);
            installFilters.addView(f,fp);installFilterViews[i]=f;
            f.setOnClickListener(v->{selectedInstallFilter=value;updateInstallFilters();renderApps();});
        }
        installScroll.addView(installFilters);content.addView(installScroll);
        updateInstallFilters();

        LinearLayout section=new LinearLayout(this);
        section.setGravity(Gravity.CENTER_VERTICAL);
        TextView sectionTitle=text("استكشف التطبيقات",19,white,true);
        section.addView(sectionTitle,new LinearLayout.LayoutParams(0,-2,1));
        section.addView(text("مختارة من مشاريعك",10,Color.rgb(255,207,135),true));
        content.addView(section);
        TextView sub=text("اضغط لعرض التفاصيل • اضغط مطولاً واسحب لترتيب التطبيقات.",11,muted,false);
        sub.setPadding(0,dp(5),0,dp(13)); content.addView(sub);

        grid=new LinearLayout(this); grid.setOrientation(1); grid.setOnDragListener(this::handleAppDrag); content.addView(grid);
        renderApps();
        TextView footer=text("CRAFTED FOR YOUR DIGITAL WORLD  ✦",9,Color.argb(175,190,204,233),true);
        footer.setGravity(Gravity.CENTER); footer.setPadding(0,dp(25),0,dp(5)); content.addView(footer);
    }

    private void showSettings(){
        String version="غير معروف";
        try{PackageInfo p=getPackageManager().getPackageInfo(getPackageName(),0);version=p.versionName+" ("+p.versionCode+")";}catch(Exception ignored){}
        final String storeVersion=version;
        int ink=Color.rgb(35,46,72),soft=Color.rgb(104,116,143);
        AlertDialog dialog=new AlertDialog.Builder(this).create();
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);
        root.setPadding(dp(18),dp(16),dp(18),dp(14));
        root.setBackground(round(Color.rgb(247,249,255),22));
        TextView title=text("إعدادات المتجر",20,ink,true);root.addView(title);
        TextView subtitle=text("تحكم في التنبيهات والتثبيت وتجربة المتجر",12,soft,false);
        LinearLayout.LayoutParams subp=new LinearLayout.LayoutParams(-1,-2);subp.topMargin=dp(4);root.addView(subtitle,subp);
        ScrollView settingsScroll=new ScrollView(this);
        settingsScroll.setFillViewport(false);
        settingsScroll.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams settingsScrollLp=new LinearLayout.LayoutParams(-1,0,1f);
        settingsScrollLp.topMargin=dp(12);
        root.addView(settingsScroll,settingsScrollLp);

        LinearLayout card=new LinearLayout(this);card.setOrientation(1);
        card.setPadding(dp(12),dp(5),dp(12),dp(5));
        card.setBackground(round(Color.WHITE,17));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);
        settingsScroll.addView(card,cp);

        TextView hidden=text("إدارة التطبيقات المخفية",14,ink,true);
        TextView hiddenSub=text("إظهار التطبيقات التي أخفيتها أو إدارتها",11,soft,false);
        addSettingsItem(card,"◉",hidden,hiddenSub,()->{dialog.dismiss();showHiddenApps();});

        TextView scanTitle=text("فحص تحديثات التطبيقات الآن",14,ink,true);
        TextView scanSub=text("ابحث عن أحدث الإصدارات للتطبيقات الموجودة في المتجر",11,soft,false);
        addSettingsItem(card,"↻",scanTitle,scanSub,()->{
            dialog.dismiss();
            ReleaseInstaller.checkAll(this,apps);
        });


        android.widget.Switch updates=new android.widget.Switch(this);
        updates.setText("إشعارات التحديثات");
        updates.setTextColor(ink);updates.setTextSize(14);
        updates.setChecked(storePrefs.getBoolean("update_alerts_enabled",true));
        updates.setOnCheckedChangeListener((button,checked)->storePrefs.edit().putBoolean("update_alerts_enabled",checked).apply());
        LinearLayout toggleRow=new LinearLayout(this);toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(5),dp(12),dp(5),dp(12));
        TextView toggleIcon=text("♢",20,Color.rgb(89,91,166),true);
        toggleRow.addView(toggleIcon,new LinearLayout.LayoutParams(dp(34),-2));
        toggleRow.addView(updates,new LinearLayout.LayoutParams(0,-2,1));
        card.addView(toggleRow);
        TextView updateHint=text("تنبيه مختصر عند صدور إصدار جديد لأي تطبيق مثبت",10,soft,false);
        updateHint.setPadding(dp(39),0,0,dp(9));card.addView(updateHint);
        addSettingsDivider(card);

        TextView pushDiagTitle=text("تشخيص إشعارات المتجر",14,ink,true);
        TextView pushDiagSub=text("اعرف هل الهاتف اشترك في القناة واستقبل آخر رسالة",11,soft,false);
        addSettingsItem(card,"◈",pushDiagTitle,pushDiagSub,()->showPushDiagnostics());

        TextView notificationTitle=text("إعدادات إشعارات Android",14,ink,true);
        TextView notificationSub=text("التحكم في صوت وإظهار إشعارات التحديث والتنزيل",11,soft,false);
        addSettingsItem(card,"♧",notificationTitle,notificationSub,()->{
            Intent i=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());startActivity(i);
        });
        TextView installTitle=text("السماح بتثبيت التطبيقات",14,ink,true);
        TextView installSub=text("إدارة إذن تثبيت ملفات APK من المتجر",11,soft,false);
        addSettingsItem(card,"⬇",installTitle,installSub,()->{
            if(Build.VERSION.SDK_INT>=26)startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
        });

        TextView appSettingsTitle=text("معلومات التطبيق والأذونات",14,ink,true);
        TextView appSettingsSub=text("إدارة البطارية والبيانات والأذونات من إعدادات Android",11,soft,false);
        addSettingsItem(card,"⚙",appSettingsTitle,appSettingsSub,()->{
            Intent i=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()));
            startActivity(i);
        });
        TextView aboutTitle=text("عن AboAdam App Store",14,ink,true);
        TextView aboutSub=text("الإصدار "+version+" • تنزيلات موثوقة ومتابعة التثبيت",11,soft,false);
        addSettingsItem(card,"✦",aboutTitle,aboutSub,()->new AlertDialog.Builder(this)
                .setTitle("AboAdam App Store").setMessage("الإصدار: "+storeVersion+"\n\nيتحقق المتجر من بصمة الناشر وملف التحديث قبل إتاحة تثبيت APK. التنزيلات تدعم الاستكمال في الخلفية.")
                .setPositiveButton("إغلاق",null).show());

        TextView close=text("تم",13,Color.WHITE,true);close.setGravity(Gravity.CENTER);
        close.setBackground(round(Color.rgb(75,83,158),13));
        LinearLayout.LayoutParams closeLp=new LinearLayout.LayoutParams(-1,dp(44));closeLp.topMargin=dp(13);root.addView(close,closeLp);
        close.setOnClickListener(v->dialog.dismiss());
        dialog.setView(root);dialog.show();
        if(dialog.getWindow()!=null){
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int maxHeight=(int)(getResources().getDisplayMetrics().heightPixels*.82f);
            dialog.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels*.92f),maxHeight);
        }
    }

    private void showPushDiagnostics(){
        android.content.SharedPreferences p=getSharedPreferences("push_diagnostics",MODE_PRIVATE);
        boolean checked=p.contains("topic_checked_at");
        boolean subscribed=p.getBoolean("topic_subscribed",false);
        long checkedAt=p.getLong("topic_checked_at",0);
        long receivedAt=p.getLong("last_message_at",0);
        String subscription=checked?(subscribed?"مشترك بنجاح":"فشل الاشتراك"):"لم يتم تأكيد الاشتراك بعد";
        String lastMessage=receivedAt==0?"لم تصل أي رسالة FCM حتى الآن":
                p.getString("last_app_name","تطبيق")+" • "+p.getString("last_version","")+
                "\nوقت الاستقبال: "+new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",java.util.Locale.getDefault()).format(new java.util.Date(receivedAt));
        String status=p.getString("last_status","لا توجد نتيجة");
        String error=p.getString("topic_error","");
        String detail="حالة الاشتراك: "+subscription+
                (checkedAt>0?"\nآخر فحص للاشتراك: "+new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault()).format(new java.util.Date(checkedAt)):"")+
                "\n\nآخر رسالة: "+lastMessage+
                "\n\nنتيجة المعالجة: "+status+
                (error.isEmpty()?"":"\nتفاصيل الخطأ: "+error);
        new AlertDialog.Builder(this).setTitle("تشخيص إشعارات المتجر").setMessage(detail)
                .setPositiveButton("إعادة فحص الاشتراك",(d,w)->AboAdamApp.subscribeFrom(this))
                .setNegativeButton("إغلاق",null).show();
    }

    private void addSettingsItem(LinearLayout parent,String glyph,TextView title,TextView subtitle,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(5),dp(11),dp(5),dp(11));
        TextView icon=text(glyph,20,Color.rgb(89,91,166),true);
        row.addView(icon,new LinearLayout.LayoutParams(dp(34),-2));
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(1);
        labels.addView(title);labels.addView(subtitle);
        row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        TextView arrow=text("‹",24,Color.rgb(130,140,164),true);row.addView(arrow);
        row.setOnClickListener(v->action.run());parent.addView(row);addSettingsDivider(parent);
    }

    private void addSettingsDivider(LinearLayout parent){
        View line=new View(this);line.setBackgroundColor(Color.rgb(235,238,246));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.setMargins(dp(38),0,0,0);parent.addView(line,lp);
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
        int installedCount=0,notInstalledCount=0;
        for(int i=0;i<apps.length();i++){
            JSONObject app=apps.optJSONObject(i); if(app==null)continue;
            String pkg=app.optString("packageName","");
            String minAndroid=app.optString("minAndroid","");
            String repository=app.optString("repository","");
            if(pkg.isEmpty()||repository.isEmpty()||!minAndroid.toLowerCase(Locale.ROOT).startsWith("android"))continue;
            if(!"all".equals(selectedGroup)&&!selectedGroup.equals(app.optString("group")))continue;
            Set<String> hiddenForList=storePrefs.getStringSet("hidden_apps",new HashSet<>());
            boolean isHidden=hiddenForList.contains(app.optString("id"));
            boolean isInstalled=packageInfo(pkg)!=null;
            if(!isHidden){if(isInstalled)installedCount++;else notInstalledCount++;}
            if("hidden".equals(selectedInstallFilter)){if(!isHidden)continue;}
            else if(isHidden)continue;
            if("installed".equals(selectedInstallFilter)&&!isInstalled)continue;
            if("not_installed".equals(selectedInstallFilter)&&isInstalled)continue;
            String hay=(app.optString("name")+" "+app.optString("description")+" "+app.optString("category")+" "+pkg).toLowerCase(Locale.ROOT);
            if(!q.isEmpty()&&!hay.contains(q))continue;
            visible.add(app);
        }
        updateInstallFilterLabels(installedCount,notInstalledCount);
        if(visible.isEmpty()){
            String message="installed".equals(selectedInstallFilter)?"لا توجد تطبيقات مثبتة في هذا التصنيف.":"not_installed".equals(selectedInstallFilter)?"كل تطبيقات هذا التصنيف مثبتة بالفعل.":"hidden".equals(selectedInstallFilter)?"لا توجد تطبيقات مخفية في هذا التصنيف.":"لا توجد تطبيقات مطابقة للبحث.";
            TextView empty=text(message,13,muted,false);
            empty.setGravity(Gravity.CENTER); empty.setPadding(dp(12),dp(30),dp(12),dp(30)); grid.addView(empty); return;
        }
        String order=storePrefs.getString("app_order","");
        if(!order.isEmpty()){
            String[] ids=order.split(",");
            Collections.sort(visible,(a,b)->Integer.compare(orderIndex(ids,a.optString("id")),orderIndex(ids,b.optString("id"))));
        }
        Set<String> hidden=storePrefs.getStringSet("hidden_apps",new HashSet<>());
        for(int i=0;i<visible.size();i++){
            JSONObject app=visible.get(i);
            if(!"hidden".equals(selectedInstallFilter)&&hidden.contains(app.optString("id")))continue;
            LinearLayout itemRow=new LinearLayout(this);itemRow.setOrientation(1);
            itemRow.setTag(app.optString("id"));
            grid.addView(itemRow,new LinearLayout.LayoutParams(-1,-2));
            addAppCard(itemRow,app);
        }
        if(grid.getChildCount()==0){
            TextView empty=text("كل التطبيقات مخفية في هذا القسم. يمكنك إظهارها من الإعدادات.",13,muted,false);
            empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(30),0,dp(30));grid.addView(empty);
        }
    }

    private void updateInstallFilters(){
        if(installFilterViews==null)return;
        String[] values={"installed","not_installed","all","hidden"};
        for(int i=0;i<installFilterViews.length;i++){
            boolean active=values[i].equals(selectedInstallFilter);
            installFilterViews[i].setBackground(round(active?Color.rgb(36,157,111):Color.argb(65,116,135,183),30));
            installFilterViews[i].setTextColor(active?white:muted);
        }
    }

    private void updateInstallFilterLabels(int installed,int notInstalled){
        if(installFilterViews==null)return;
        installFilterViews[0].setText("المثبتة ("+installed+")");
        installFilterViews[1].setText("غير المثبتة ("+notInstalled+")");
        installFilterViews[2].setText("الكل ("+(installed+notInstalled)+")");
        if(installFilterViews.length>3)installFilterViews[3].setText("المخفية ("+storePrefs.getStringSet("hidden_apps",new HashSet<>()).size()+")");
    }

    private int orderIndex(String[] ids,String id){
        for(int i=0;i<ids.length;i++)if(ids[i].equals(id))return i;
        return ids.length+apps.length();
    }

    private boolean handleAppDrag(View target,android.view.DragEvent event){
        if(event.getAction()==android.view.DragEvent.ACTION_DROP){
            String source=event.getClipData()==null?"":event.getClipData().getItemAt(0).getText().toString();
            String destination="";
            if(target==grid){
                float y=event.getY();
                for(int i=0;i<grid.getChildCount();i++){
                    View child=grid.getChildAt(i);
                    if(y>=child.getTop()&&y<=child.getBottom()&&child.getTag() instanceof String){
                        destination=(String)child.getTag();break;
                    }
                }
            }
            if(!source.isEmpty()&&!destination.isEmpty()&&!source.equals(destination)){
                ArrayList<String> ids=new ArrayList<>();
                String saved=storePrefs.getString("app_order","");
                if(!saved.isEmpty())for(String id:saved.split(","))if(!id.isEmpty()&&!ids.contains(id))ids.add(id);
                for(int i=0;i<apps.length();i++){JSONObject a=apps.optJSONObject(i);if(a!=null&&!ids.contains(a.optString("id")))ids.add(a.optString("id"));}
                ids.remove(source);
                int at=ids.indexOf(destination);if(at<0)ids.add(source);else ids.add(at,source);
                storePrefs.edit().putString("app_order",android.text.TextUtils.join(",",ids)).apply();
                renderApps();
            }
        }
        return true;
    }

    private void showHiddenApps(){
        Set<String> hidden=new HashSet<>(storePrefs.getStringSet("hidden_apps",new HashSet<>()));
        if(hidden.isEmpty()){
            new AlertDialog.Builder(this).setTitle("التطبيقات المخفية").setMessage("لا توجد تطبيقات مخفية حاليًا.")
                .setPositiveButton("حسنًا",null).show();return;
        }
        ArrayList<JSONObject> hiddenApps=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
        for(int i=0;i<apps.length();i++){JSONObject a=apps.optJSONObject(i);if(a!=null&&hidden.contains(a.optString("id"))){hiddenApps.add(a);labels.add(a.optString("name"));}}
        new AlertDialog.Builder(this).setTitle("إظهار تطبيق من المتجر")
            .setItems(labels.toArray(new String[0]),(d,w)->{
                hidden.remove(hiddenApps.get(w).optString("id"));
                storePrefs.edit().putStringSet("hidden_apps",hidden).apply();renderApps();
                Toast.makeText(this,"تم إظهار التطبيق في المتجر.",Toast.LENGTH_SHORT).show();
            }).setNegativeButton("إغلاق",null).show();
    }

    private void addAppCard(LinearLayout row,JSONObject app){
        String name=app.optString("name","AboAdam App"),pkg=app.optString("packageName","");
        int accent=Color.parseColor(app.optString("color","#8B7CFF"));
        PackageInfo installedInfo=packageInfo(pkg); boolean installed=installedInfo!=null;
        LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(14),dp(14),dp(14),dp(14));
        card.setBackground(round(Color.argb(235,14,26,52),18));card.setElevation(dp(2));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(0,0,0,dp(12));row.addView(card,cp);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);card.addView(header,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout iconFrame=new FrameLayout(this);iconFrame.setBackground(gradient(new int[]{accent,blend(accent,Color.rgb(27,37,76))},17));
        ImageView icon=new ImageView(this);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable actual=installed?installedIcon(pkg):null;int artwork=getResources().getIdentifier(app.optString("icon"),"drawable",getPackageName());
        if(actual!=null){icon.setImageDrawable(actual);icon.setPadding(dp(3),dp(3),dp(3),dp(3));}
        else if(artwork!=0){icon.setImageResource(artwork);icon.setPadding(dp(3),dp(3),dp(3),dp(3));}
        else{TextView glyph=text(app.optString("glyph","✦"),29,white,true);glyph.setGravity(Gravity.CENTER);iconFrame.addView(glyph,new FrameLayout.LayoutParams(-1,-1));}
        if(actual!=null||artwork!=0)iconFrame.addView(icon,new FrameLayout.LayoutParams(-1,-1));
        header.addView(iconFrame,new LinearLayout.LayoutParams(dp(66),dp(66)));
        LinearLayout info=new LinearLayout(this);info.setOrientation(1);info.setPadding(dp(13),0,dp(4),0);header.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        TextView title=text(name,16,white,true);title.setMaxLines(1);title.setTextDirection(View.TEXT_DIRECTION_LTR);title.setGravity(Gravity.START);info.addView(title);
        TextView category=text(app.optString("category"),11,muted,false);category.setPadding(0,dp(4),0,dp(4));info.addView(category);
        String installedLabel=installed?"الإصدار المثبّت: "+(installedInfo.versionName==null?"غير معروف":installedInfo.versionName)+" ("+installedInfo.versionCode+")":"غير مثبّت";
        TextView state=text(installedLabel,10,installed?Color.rgb(105,226,190):Color.rgb(178,191,224),true);info.addView(state);
        TextView summary=text(app.optString("description"),11,Color.rgb(190,202,226),false);summary.setMaxLines(2);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);summary.setPadding(0,dp(10),0,dp(9));card.addView(summary);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);card.addView(actions,new LinearLayout.LayoutParams(-1,dp(46)));
        TextView primary=text(installed?"فتح":"تثبيت",13,Color.WHITE,true);primary.setGravity(Gravity.CENTER);primary.setBackground(round(accent,12));
        TextView uninstall=text("إلغاء التثبيت",12,Color.WHITE,true);uninstall.setGravity(Gravity.CENTER);uninstall.setBackground(round(Color.rgb(150,55,68),12));
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-1,1);left.setMargins(0,0,dp(6),0);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-1,1);right.setMargins(dp(6),0,0,0);
        actions.addView(primary,left);actions.addView(uninstall,right);uninstall.setVisibility(installed?View.VISIBLE:View.GONE);
        final boolean[] updateAvailable={false};
        primary.setOnClickListener(v->{if(!installed)ReleaseInstaller.checkAndInstall(this,app);else if(updateAvailable[0])ReleaseInstaller.checkAndInstall(this,app);else launch(pkg);});
        ReleaseInstaller.checkAvailability(this,app,new ReleaseInstaller.StatusCallback(){
            public void onResult(boolean hasUpdate,String version,long size){
                updateAvailable[0]=installed&&hasUpdate;
                primary.setText(!installed?"تثبيت":hasUpdate?"تحديث":"فتح");
                primary.setBackground(round(!installed?accent:hasUpdate?Color.rgb(36,157,111):Color.rgb(69,105,177),12));
                state.setText(installed?"الإصدار المثبّت: "+(installedInfo.versionName==null?"غير معروف":installedInfo.versionName)+(hasUpdate?" • إصدار جديد: "+version:" • آخر إصدار: "+version):"آخر إصدار متاح: "+version);
            }
            public void onError(String message){updateAvailable[0]=false;state.setText(installed?"الإصدار المثبّت: "+(installedInfo.versionName==null?"غير معروف":installedInfo.versionName)+" • تعذّر التحقق":"تعذّر جلب معلومات الإصدار");}
        });
        installUninstallLongPress(uninstall,pkg,name);
        card.setOnClickListener(v->showDetails(app,installed,false));
        card.setOnLongClickListener(v->{android.content.ClipData data=android.content.ClipData.newPlainText("app-id",app.optString("id"));
            if(Build.VERSION.SDK_INT>=24)v.startDragAndDrop(data,new View.DragShadowBuilder(v),null,0);else v.startDrag(data,new View.DragShadowBuilder(v),null,0);return true;});
    }

    private void installUninstallLongPress(TextView button,String pkg,String appName){
        button.setOnClickListener(v->Toast.makeText(this,"اضغط مطولًا على زر «إلغاء التثبيت» للمتابعة.",Toast.LENGTH_SHORT).show());
        button.setOnLongClickListener(v->{
            new AlertDialog.Builder(this).setTitle("تأكيد إلغاء التثبيت")
                .setMessage("هل تريد إلغاء تثبيت تطبيق "+appName+"؟ قد يؤدي ذلك إلى حذف بيانات التطبيق من هذا الجهاز.")
                .setNegativeButton("لا، رجوع",null)
                .setPositiveButton("نعم، إلغاء التثبيت",(d,w)->{try{startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+pkg)));}
                    catch(Exception e){Toast.makeText(this,"تعذّر فتح شاشة إلغاء التثبيت.",Toast.LENGTH_SHORT).show();}})
                .show();return true;
        });
    }

    private void showDetails(JSONObject app,boolean ignoredInstalled,boolean ignoredUpdate){
        String name=app.optString("name","تطبيق AboAdam"),pkg=app.optString("packageName","");
        int accent=Color.parseColor(app.optString("color","#8B7CFF"));
        PackageInfo current=packageInfo(pkg);boolean installed=current!=null;
        AlertDialog dialog=new AlertDialog.Builder(this).create();
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);
        body.setPadding(dp(16),dp(14),dp(16),dp(14));
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setBackground(round(Color.rgb(248,250,255),22));

        LinearLayout titleRow=new LinearLayout(this);titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView dialogTitle=text("تفاصيل التطبيق",17,Color.rgb(35,46,72),true);
        titleRow.addView(dialogTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=text("إغلاق  ✕",12,Color.rgb(29,139,103),true);
        close.setPadding(dp(8),dp(6),dp(4),dp(6));titleRow.addView(close);body.addView(titleRow);

        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);header.setPadding(dp(10),dp(9),dp(10),dp(9));
        header.setBackground(round(Color.rgb(235,239,250),17));
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(1);heading.setPadding(0,0,dp(10),0);
        TextView appName=text(name,18,Color.rgb(35,46,72),true);
        appName.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);appName.setGravity(Gravity.START);appName.setMaxLines(1);
        heading.addView(appName);
        TextView category=text(app.optString("category","تطبيق"),11,Color.rgb(105,117,145),false);
        category.setGravity(Gravity.END);category.setPadding(0,dp(3),0,0);heading.addView(category);
        TextView status=text(installed?"مثبّت على هذا الجهاز":"غير مثبّت",11,installed?Color.rgb(29,139,103):Color.rgb(91,105,137),true);
        status.setGravity(Gravity.END);status.setPadding(0,dp(4),0,0);heading.addView(status);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout iconFrame=new FrameLayout(this);
        iconFrame.setBackground(gradient(new int[]{accent,blend(accent,Color.rgb(27,37,76))},18));
        ImageView appIcon=new ImageView(this);appIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable installedDrawable=installedIcon(pkg);int iconRes=getResources().getIdentifier(app.optString("icon"),"drawable",getPackageName());
        if(installedDrawable!=null){appIcon.setImageDrawable(installedDrawable);iconFrame.addView(appIcon,new FrameLayout.LayoutParams(-1,-1));}
        else if(iconRes!=0){appIcon.setImageResource(iconRes);iconFrame.addView(appIcon,new FrameLayout.LayoutParams(-1,-1));}
        else{TextView glyph=text(app.optString("glyph","✦"),34,white,true);glyph.setGravity(Gravity.CENTER);iconFrame.addView(glyph,new FrameLayout.LayoutParams(-1,-1));}
        header.addView(iconFrame,new LinearLayout.LayoutParams(dp(64),dp(64)));body.addView(header);
        LinearLayout.LayoutParams sectionGap=new LinearLayout.LayoutParams(-1,-2);sectionGap.topMargin=dp(8);
        TextView description=text(app.optString("description",""),12,Color.rgb(57,67,91),false);
        description.setMaxLines(2);description.setEllipsize(android.text.TextUtils.TruncateAt.END);
        description.setLineSpacing(dp(1),1f);body.addView(description,sectionGap);

        TextView detailsTitle=text("معلومات التطبيق",13,Color.rgb(37,49,76),true);
        LinearLayout.LayoutParams dt=new LinearLayout.LayoutParams(-1,-2);dt.topMargin=dp(7);body.addView(detailsTitle,dt);
        addInfo(body,"الإصدار المثبّت",current==null?"غير مثبت":((current.versionName==null?"غير معروف":current.versionName)+" ("+current.versionCode+")"));
        LinearLayout availableRow=new LinearLayout(this);availableRow.setGravity(Gravity.CENTER_VERTICAL);
        availableRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView availableLabel=text("الإصدار المتاح",11,Color.rgb(75,87,112),false);
        TextView availableValue=text("جارٍ التحقق…",11,Color.rgb(45,55,79),true);
        availableValue.setTextDirection(View.TEXT_DIRECTION_LTR);availableValue.setGravity(Gravity.START);
        availableRow.addView(availableLabel,new LinearLayout.LayoutParams(dp(112),-2));
        availableRow.addView(availableValue,new LinearLayout.LayoutParams(0,-2,1));
        availableRow.setPadding(0,dp(4),0,dp(4));body.addView(availableRow);
        addInfo(body,"أندرويد الأدنى",app.optString("minAndroid","غير محدد"));
        addInfo(body,"معرّف التطبيق",pkg);
        addInfo(body,"المستودع",app.optString("repository",""));

        JSONArray features=app.optJSONArray("features");
        if(features!=null&&features.length()>0){
            StringBuilder compact=new StringBuilder();
            for(int i=0;i<features.length()&&i<3;i++){if(compact.length()>0)compact.append("  •  ");compact.append(features.optString(i));}
            TextView featureText=text(compact.toString(),11,Color.rgb(66,77,101),false);
            featureText.setMaxLines(2);featureText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams fl=new LinearLayout.LayoutParams(-1,-2);fl.topMargin=dp(7);body.addView(featureText,fl);
        }

        LinearLayout links=new LinearLayout(this);links.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams linksLp=new LinearLayout.LayoutParams(-1,dp(36));linksLp.topMargin=dp(8);
        TextView releases=chip("صفحة الإصدارات",Color.rgb(76,103,173));
        TextView repositoryLink=chip("مستودع GitHub",Color.rgb(79,83,129));
        releases.setGravity(Gravity.CENTER);repositoryLink.setGravity(Gravity.CENTER);
        links.addView(releases,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams rl=new LinearLayout.LayoutParams(0,-1,1);rl.setMargins(dp(7),0,0,0);
        links.addView(repositoryLink,rl);body.addView(links,linksLp);
        releases.setOnClickListener(v->openUrl(app.optString("releaseUrl","")));
        repositoryLink.setOnClickListener(v->openUrl("https://github.com/mohamedezzat19/"+app.optString("repository","")));

        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams actionsLp=new LinearLayout.LayoutParams(-1,dp(44));actionsLp.topMargin=dp(9);
        TextView primary=text(installed?"فتح":"تثبيت",13,Color.WHITE,true);
        primary.setGravity(Gravity.CENTER);primary.setBackground(round(accent,12));
        TextView uninstall=text("إلغاء التثبيت",12,Color.WHITE,true);
        uninstall.setGravity(Gravity.CENTER);uninstall.setBackground(round(Color.rgb(150,55,68),12));
        actions.addView(primary,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams ulp=new LinearLayout.LayoutParams(0,-1,1);ulp.setMargins(dp(7),0,0,0);
        actions.addView(uninstall,ulp);uninstall.setVisibility(installed?View.VISIBLE:View.GONE);
        body.addView(actions,actionsLp);
        final boolean[] updateAvailable={false};
        primary.setOnClickListener(v->{if(!installed)ReleaseInstaller.checkAndInstall(this,app);else if(updateAvailable[0])ReleaseInstaller.checkAndInstall(this,app);else launch(pkg);});
        installUninstallLongPress(uninstall,pkg,name);

        Set<String> hiddenIds=new HashSet<>(storePrefs.getStringSet("hidden_apps",new HashSet<>()));
        boolean currentlyHidden=hiddenIds.contains(app.optString("id"));
        TextView hide=text(currentlyHidden?"إظهار التطبيق في القائمة":"إخفاء التطبيق من القائمة",11,
                currentlyHidden?Color.rgb(25,132,91):Color.rgb(170,72,84),true);
        hide.setGravity(Gravity.CENTER);hide.setBackground(round(currentlyHidden?Color.rgb(226,247,238):Color.rgb(255,235,238),11));
        LinearLayout.LayoutParams hideLp=new LinearLayout.LayoutParams(-1,dp(34));hideLp.topMargin=dp(7);body.addView(hide,hideLp);
        hide.setOnClickListener(v->new AlertDialog.Builder(this).setTitle((currentlyHidden?"إظهار ":"إخفاء ")+name+"؟")
            .setMessage(currentlyHidden?"سيعود التطبيق إلى قائمة التطبيقات الرئيسية.":"سيختفي التطبيق من القائمة الرئيسية، ويمكنك إظهاره لاحقًا من فلتر «المخفية» أو الإعدادات.")
            .setNegativeButton("إلغاء",null).setPositiveButton(currentlyHidden?"إظهار":"إخفاء",(d,w)->{
                Set<String> hidden=new HashSet<>(storePrefs.getStringSet("hidden_apps",new HashSet<>()));
                if(currentlyHidden)hidden.remove(app.optString("id"));else hidden.add(app.optString("id"));
                storePrefs.edit().putStringSet("hidden_apps",hidden).apply();
                dialog.dismiss();if(currentlyHidden)selectedInstallFilter="all";renderApps();
                Toast.makeText(this,currentlyHidden?"تم إظهار التطبيق في القائمة.":"تم إخفاء التطبيق. يمكنك إظهاره لاحقًا.",Toast.LENGTH_SHORT).show();
            }).show());
        close.setOnClickListener(v->dialog.dismiss());

        ReleaseInstaller.checkAvailability(this,app,new ReleaseInstaller.StatusCallback(){
            public void onResult(boolean hasUpdate,String version,long size){
                updateAvailable[0]=installed&&hasUpdate;
                primary.setText(!installed?"تثبيت":hasUpdate?"تحديث":"فتح");
                primary.setBackground(round(!installed?accent:hasUpdate?Color.rgb(36,157,111):Color.rgb(69,105,177),12));
                availableLabel.setText(installed?(hasUpdate?"الإصدار المتاح":"آخر إصدار"):"آخر إصدار متاح");
                String sizeText=size>0?" • "+String.format(Locale.US,"%.1f MB",size/1048576d):"";
                availableValue.setText(version+sizeText);
            }
            public void onError(String message){
                updateAvailable[0]=false;availableLabel.setText("حالة التحقق");
                availableValue.setText(message);availableValue.setMaxLines(2);
                availableValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
        });
        dialog.setView(body);
        dialog.show();
        if(dialog.getWindow()!=null){
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*.88f));
        }
    }

    private void addInfo(LinearLayout parent,String label,String value){
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l=text(label,11,Color.rgb(112,123,148),false);
        TextView v=text(value,11,Color.rgb(45,55,79),true); v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR); v.setGravity(Gravity.START);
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