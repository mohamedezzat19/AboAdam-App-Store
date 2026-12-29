package com.aboadam.appstore;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;

final class ReleaseInstaller {
    private static final java.util.concurrent.ExecutorService IO=java.util.concurrent.Executors.newFixedThreadPool(4);
    private static final java.util.concurrent.ConcurrentHashMap<String,ReleaseCache> RELEASE_CACHE=new java.util.concurrent.ConcurrentHashMap<>();
    private static final long RELEASE_CACHE_MS=10*60*1000L;
    private static final class ReleaseCache{final JSONObject release;final long time;ReleaseCache(JSONObject r){release=r;time=System.currentTimeMillis();}}
    private static final android.os.Handler MAIN=new android.os.Handler(android.os.Looper.getMainLooper());
    private ReleaseInstaller(){}

    interface StatusCallback {
        void onResult(boolean hasUpdate,String availableVersion,long size);
        void onError(String message);
    }

    static void checkAvailability(Activity activity,JSONObject app,StatusCallback callback){
        String repo=app.optString("repository",""),pkg=app.optString("packageName","");
        IO.execute(()->{
            try{
                if(repo.isEmpty()||pkg.isEmpty())throw new IOException("بيانات التطبيق غير مكتملة.");
                JSONObject release=getLatestReleaseWithApk(repo);
                JSONObject asset=findApk(release);
                if(asset==null)throw new IOException("لا يوجد APK في الإصدار المنشور.");
                requireVerifiedReleaseAsset(release,asset);
                String manifestPackage=release.optString("_store_package_name","");
                if(!manifestPackage.isEmpty()&&!pkg.equals(manifestPackage))
                    throw new IOException("معرّف التطبيق في ملف التحديث لا يطابق الكتالوج: "+manifestPackage);
                PackageInfo installed=installedInfo(activity.getPackageManager(),pkg);
                String available=displayReleaseVersion(release);
                if(installed!=null&&!canCompareVersions(release,installed))
                    throw new IOException("آخر إصدار منشور لا يحتوي رقم إصدار يمكن مقارنته بالإصدار المثبّت. راجع بيانات Release قبل اعتباره تحديثًا أو أحدث إصدار.");
                boolean update=installed==null || isNewerRelease(release,installed);
                MAIN.post(()->{if(!activity.isFinishing())callback.onResult(update,available,asset.optLong("size",0));});
            }catch(Exception e){String msg=e.getMessage()==null?"تعذر فحص الإصدار":e.getMessage();MAIN.post(()->{if(!activity.isFinishing())callback.onError(msg);});}
        });
    }

    private static String firstReleaseVersionLine(JSONObject release){
        String body=release.optString("body","");
        for(String line:body.split("\\r?\\n")){
            String value=line.trim().replaceAll("^#+\\s*","");
            if(value.isEmpty())continue;
            // A versionCode is an Android build number, not a user-facing version name.
            if(value.matches("(?i)^version\\s*code\\s*[:=].*"))return "";
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)^(?:version|release)\\s*[:=]?\\s*v?(\\d+(?:\\.\\d+){1,3})\\s*$").matcher(value);
            if(m.matches())return m.group(1);
            if(value.matches("(?i)^v?\\d+(?:\\.\\d+){1,3}$"))return value.replaceFirst("(?i)^v","");
            return "";
        }
        return "";
    }

    private static String legacyVersionLabel(JSONObject release){
        String value=firstReleaseVersionLine(release);
        if(value.isEmpty())value=release.optString("tag_name","");
        if(value.isEmpty())value=release.optString("name","");
        return value;
    }

    private static boolean canCompareVersions(JSONObject release,PackageInfo installed){
        if(release.optBoolean("_store_manifest_expected",false))
            return releaseVersionCode(release)>0;
        return versionParts(legacyVersionLabel(release))!=null
                &&installed.versionName!=null&&versionParts(installed.versionName)!=null;
    }

    static boolean isNewerRelease(JSONObject release,PackageInfo installed){
        if(release.optBoolean("_store_manifest_expected",false)){
            long publishedCode=releaseVersionCode(release);
            long installedCode=Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode;
            return publishedCode>0&&publishedCode>installedCode;
        }
        int[] remote=versionParts(legacyVersionLabel(release));
        int[] local=versionParts(installed.versionName==null?"":installed.versionName);
        return remote!=null&&local!=null&&compareVersions(remote,local)>0;
    }

    private static void requireCatalogPackage(JSONObject release,String catalogPackage)throws IOException{
        String manifestPackage=release.optString("_store_package_name","");
        if(!manifestPackage.isEmpty()&&!catalogPackage.equals(manifestPackage))
            throw new IOException("معرّف التطبيق في update.json لا يطابق معرّف التطبيق في المتجر: "+manifestPackage);
    }
    private static void loadReleaseManifest(JSONObject release)throws Exception{
        JSONArray assets=release.optJSONArray("assets");if(assets==null)return;
        for(int i=0;i<assets.length();i++){
            JSONObject manifestAsset=assets.optJSONObject(i);if(manifestAsset==null)continue;
            String name=manifestAsset.optString("name","").toLowerCase(Locale.ROOT);
            if(!name.endsWith("update.json"))continue;
            String url=manifestAsset.optString("browser_download_url","");
            if(!url.startsWith("https://github.com/"))throw new IOException("رابط ملف update.json غير موثوق.");
            release.put("_store_manifest_expected",true);
            final JSONObject manifest;
            try{manifest=getJson(url);}catch(Exception e){throw new IOException("تعذر قراءة update.json؛ أوقفنا التحديث بدل استخدام بيانات غير مؤكدة.",e);}
            long code=manifest.optLong("versionCode",-1);
            String versionName=manifest.optString("versionName","").trim();
            String packageName=manifest.optString("packageName","").trim();
            String signer=manifest.optString("signerSha256","").replace(":","").trim();
            if(manifest.optInt("schema",0)<1||code<=0||packageName.isEmpty()
                    ||versionParts(versionName)==null||!signer.matches("(?i)^[0-9a-f]{64}$"))
                throw new IOException("ملف update.json ناقص أو غير صالح: يلزم schema وversionCode وversionName صالح وpackageName وبصمة توقيع SHA-256 صحيحة.");
            JSONObject manifestAssets=manifest.optJSONObject("assets");
            JSONArray releaseAssets=release.optJSONArray("assets");
            if(manifestAssets==null||releaseAssets==null||manifestAssets.length()==0)
                throw new IOException("ملف update.json لا يحتوي قائمة APK وبصمات SHA-256.");
            int matched=0;
            java.util.Iterator<String> keys=manifestAssets.keys();
            while(keys.hasNext()){
                JSONObject item=manifestAssets.optJSONObject(keys.next());if(item==null)continue;
                String apkName=item.optString("name","").trim();
                String hash=item.optString("sha256","").replace(":","").trim();
                if(apkName.isEmpty()||!hash.matches("(?i)^[0-9a-f]{64}$"))
                    throw new IOException("يوجد APK في update.json دون اسم أو بصمة SHA-256 صالحة.");
                boolean found=false;
                for(int j=0;j<releaseAssets.length();j++){
                    JSONObject releaseAsset=releaseAssets.optJSONObject(j);
                    if(releaseAsset!=null&&apkName.equals(releaseAsset.optString("name",""))){
                        releaseAsset.put("digest","sha256:"+hash.toLowerCase(Locale.ROOT));
                        found=true;matched++;break;
                    }
                }
                if(!found)throw new IOException("ملف update.json يشير إلى APK غير مرفق بنفس Release: "+apkName);
            }
            if(matched==0)throw new IOException("لم يتم العثور على APK مطابق لبصمات update.json.");
            release.put("_store_version_code",code);
            release.put("_store_version_name",versionName);
            release.put("_store_package_name",packageName);
            release.put("_store_signer_sha256",signer.toLowerCase(Locale.ROOT));
            break;
        }
    }

    private static void requireVerifiedReleaseAsset(JSONObject release,JSONObject asset)throws Exception{
        if(release.optBoolean("_store_manifest_expected",false)){
            String digest=asset==null?"":asset.optString("digest","");
            if(!digest.matches("(?i)^sha256:[0-9a-f]{64}$"))
                throw new IOException("ملف APK المختار لا يملك بصمة SHA-256 مطابقة في update.json؛ أوقفنا التنزيل.");
            String signer=release.optString("_store_signer_sha256","");
            if(!signer.matches("(?i)^[0-9a-f]{64}$"))
                throw new IOException("بصمة توقيع التطبيق غير صالحة؛ أوقفنا التثبيت.");
        }
    }

    private static long releaseVersionCode(JSONObject release){
        // Only update.json is authoritative for Android build ordering.
        // Release prose and tag names are never trusted as versionCode.
        return release.optLong("_store_version_code",-1);
    }
    private static int compareVersions(int[] a,int[] b){
        for(int i=0;i<Math.max(a.length,b.length);i++){int x=i<a.length?a[i]:0,y=i<b.length?b[i]:0;if(x!=y)return x>y?1:-1;}
        return 0;
    }
    private static int[] versionParts(String value){
        if(value==null)return null;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)^\\s*v?(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(?:\\.(\\d+))?\\s*$").matcher(value);
        if(!m.matches())return null;int[] out=new int[4];
        try{for(int i=0;i<4;i++)out[i]=m.group(i+1)==null?0:Integer.parseInt(m.group(i+1));return out;}catch(Exception e){return null;}
    }

    static void checkAll(Activity activity,JSONArray apps){
        toast(activity,"جاري فحص تحديثات التطبيقات...");
        IO.execute(()->{
            ArrayList<JSONObject> ready=new ArrayList<>();StringBuilder report=new StringBuilder();
            for(int i=0;i<apps.length();i++){
                JSONObject app=apps.optJSONObject(i);if(app==null)continue;
                String repo=app.optString("repository","");
                try{
                    JSONObject release=getLatestReleaseWithApk(repo);
                    JSONObject asset=findApk(release);
                    if(asset==null){report.append("— ").append(app.optString("name")).append(" • لا يوجد APK\n");continue;}
                    requireVerifiedReleaseAsset(release,asset);
                    requireCatalogPackage(release,app.optString("packageName",""));
                    PackageInfo installed=installedInfo(activity.getPackageManager(),app.optString("packageName",""));
                    String tag=displayReleaseVersion(release);
                    if(installed!=null&&!canCompareVersions(release,installed)){
                        report.append("! ").append(app.optString("name")).append(" • بيانات رقم الإصدار غير كافية للمقارنة\n");
                        continue;
                    }
                    if(installed==null){
                        ready.add(app);
                        report.append("＋ ").append(app.optString("name")).append(" • غير مثبت — متاح للتثبيت (").append(tag).append(")\n");
                    }else if(isNewerRelease(release,installed)){
                        ready.add(app);
                        report.append("↑ ").append(app.optString("name")).append(" • تحديث متاح: ").append(tag).append("\n");
                    }else{
                        report.append("✓ ").append(app.optString("name")).append(" • محدث بالفعل (").append(tag).append(")\n");
                    }
                }catch(Exception e){report.append("! ").append(app.optString("name")).append(" • ").append(e.getMessage()==null?"تعذر الفحص":e.getMessage()).append("\n");}
            }
            MAIN.post(()->{
                if(activity.isFinishing())return;
                showScanResults(activity,ready,report.toString());
            });
        });
    }

    private static void showScanResults(Activity activity,ArrayList<JSONObject> ready,String report){
        final AlertDialog dialog=new AlertDialog.Builder(activity).create();
        android.widget.LinearLayout root=new android.widget.LinearLayout(activity);root.setOrientation(1);
        root.setPadding(dialogDp(activity,18),dialogDp(activity,18),dialogDp(activity,18),dialogDp(activity,16));
        root.setBackground(dialogShape(activity,android.graphics.Color.rgb(248,249,255),22));
        root.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        android.widget.TextView title=dialogLabel(activity,"نتيجة فحص التحديثات",19,android.graphics.Color.rgb(35,45,70),true);
        title.setGravity(android.view.Gravity.CENTER);root.addView(title);
        android.widget.TextView summary=dialogLabel(activity,ready.size()==0?"لا توجد تحديثات أو تثبيتات جديدة":"متاح "+ready.size()+" تطبيق للتحديث أو التثبيت",12,
            ready.size()==0?android.graphics.Color.rgb(75,91,119):android.graphics.Color.rgb(35,143,101),true);
        summary.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams sm=new android.widget.LinearLayout.LayoutParams(-1,-2);sm.topMargin=dialogDp(activity,6);root.addView(summary,sm);
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);scroll.setFillViewport(false);
        android.widget.TextView details=dialogLabel(activity,report.isEmpty()?"لم يتم العثور على بيانات.":report,12,android.graphics.Color.rgb(67,78,101),false);
        details.setPadding(dialogDp(activity,12),dialogDp(activity,12),dialogDp(activity,12),dialogDp(activity,12));
        details.setBackground(dialogShape(activity,android.graphics.Color.rgb(235,239,250),15));
        details.setTextIsSelectable(true);scroll.addView(details);
        android.widget.LinearLayout.LayoutParams sl=new android.widget.LinearLayout.LayoutParams(-1,0,1);sl.topMargin=dialogDp(activity,13);root.addView(scroll,sl);
        if(!ready.isEmpty()){
            android.widget.TextView choose=dialogLabel(activity,"اختر تطبيقًا لبدء التحديث",13,android.graphics.Color.rgb(35,45,70),true);
            android.widget.LinearLayout.LayoutParams cp=new android.widget.LinearLayout.LayoutParams(-1,-2);cp.topMargin=dialogDp(activity,11);root.addView(choose,cp);
            for(JSONObject app:ready){
                String name=app.optString("name","تطبيق");
                android.widget.TextView item=dialogLabel(activity,"تنزيل تحديث  •  "+name,13,android.graphics.Color.WHITE,true);
                item.setGravity(android.view.Gravity.CENTER);item.setPadding(dialogDp(activity,10),dialogDp(activity,11),dialogDp(activity,10),dialogDp(activity,11));
                item.setBackground(dialogShape(activity,android.graphics.Color.rgb(76,103,173),13));
                android.widget.LinearLayout.LayoutParams ip=new android.widget.LinearLayout.LayoutParams(-1,-2);ip.topMargin=dialogDp(activity,7);root.addView(item,ip);
                item.setOnClickListener(v->{item.setEnabled(false);item.setText("جارٍ تجهيز التنزيل • "+name);checkAndInstall(activity,app);});
            }
        }
        android.widget.TextView close=dialogLabel(activity,"إغلاق",13,android.graphics.Color.rgb(70,80,103),true);
        close.setGravity(android.view.Gravity.CENTER);close.setPadding(0,dialogDp(activity,12),0,dialogDp(activity,12));
        close.setBackground(dialogShape(activity,android.graphics.Color.rgb(230,233,243),13));
        android.widget.LinearLayout.LayoutParams cl=new android.widget.LinearLayout.LayoutParams(-1,-2);cl.topMargin=dialogDp(activity,12);root.addView(close,cl);
        close.setOnClickListener(v->{dialog.dismiss();if(activity instanceof DownloadActionActivity)activity.finish();});
        dialog.setView(root);dialog.show();
        if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout((int)(activity.getResources().getDisplayMetrics().widthPixels*.92f),(int)(activity.getResources().getDisplayMetrics().heightPixels*.78f));}
    }

    static void checkAndInstall(Activity activity,JSONObject app){
        String repo=app.optString("repository",""),pkg=app.optString("packageName","");
        boolean directNotificationAction=activity instanceof DownloadActionActivity;
        if(repo.isEmpty()||pkg.isEmpty()){
            if(directNotificationAction)activity.finish();
            else toast(activity,"بيانات التطبيق غير مكتملة.");
            return;
        }
        IO.execute(()->{
            try{
                JSONObject release=getLatestReleaseWithApk(repo);
                JSONObject asset=findApk(release);
                if(asset==null)throw new IOException("لا يوجد APK مرفق بآخر إصدار.");
                requireVerifiedReleaseAsset(release,asset);
                String url=asset.optString("browser_download_url","");
                if(!url.startsWith("https://github.com/"))throw new IOException("رابط APK غير موثوق.");
                String manifestPackage=release.optString("_store_package_name","");
                if(!manifestPackage.isEmpty()&&!pkg.equals(manifestPackage))
                    throw new IOException("معرّف التطبيق في ملف التحديث لا يطابق الكتالوج: "+manifestPackage);
                PackageInfo installed=installedInfo(activity.getPackageManager(),pkg);
                if(installed!=null&&!canCompareVersions(release,installed))
                    throw new IOException("لا يمكن مقارنة الإصدار المنشور بالإصدار المثبّت؛ بيانات رقم الإصدار غير مكتملة.");
                if(installed!=null&&!isNewerRelease(release,installed)){
                    MAIN.post(()->{
                        if(!directNotificationAction)toast(activity,"التطبيق مثبت بالفعل على أحدث إصدار. لن يتم تنزيل نسخة مساوية أو أقدم.");
                        if(directNotificationAction)activity.finish();
                    });
                    return;
                }
                String installedVersion=installed==null?"غير مثبت":installed.versionName+" ("+installed.versionCode+")";
                String available=displayReleaseVersion(release);
                MAIN.post(()->{
                    if(activity.isFinishing())return;
                    if(directNotificationAction){
                        startDownload(activity,app,asset,url,release.optString("_store_signer_sha256",""));
                    }else{
                        showUpdateConfirmation(activity,app.optString("name","تحديث التطبيق"),installedVersion,
                            available,asset.optLong("size",0),()->startDownload(activity,app,asset,url,release.optString("_store_signer_sha256","")));
                    }
                });
            }catch(Exception e){String msg=e.getMessage()==null?"تعذر فحص الإصدار":e.getMessage();MAIN.post(()->{if(!activity.isFinishing())showRetryError(activity,app,msg);});}
        });
    }

    private static void showRetryError(Activity activity,JSONObject app,String message){
        final AlertDialog dialog=new AlertDialog.Builder(activity).create();
        android.widget.LinearLayout root=new android.widget.LinearLayout(activity);root.setOrientation(1);
        root.setPadding(dialogDp(activity,18),dialogDp(activity,18),dialogDp(activity,18),dialogDp(activity,16));
        root.setBackground(dialogShape(activity,android.graphics.Color.rgb(248,249,255),22));
        root.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        android.widget.TextView title=dialogLabel(activity,"تعذر فحص التحديث",18,android.graphics.Color.rgb(165,65,76),true);
        title.setGravity(android.view.Gravity.CENTER);root.addView(title);
        android.widget.TextView detail=dialogLabel(activity,message,13,android.graphics.Color.rgb(67,78,101),false);
        detail.setGravity(android.view.Gravity.CENTER);detail.setTextIsSelectable(true);
        detail.setPadding(0,dialogDp(activity,12),0,dialogDp(activity,14));root.addView(detail);
        android.widget.TextView retry=dialogLabel(activity,"إعادة المحاولة",13,android.graphics.Color.WHITE,true);
        retry.setGravity(android.view.Gravity.CENTER);retry.setPadding(0,dialogDp(activity,12),0,dialogDp(activity,12));
        retry.setBackground(dialogShape(activity,android.graphics.Color.rgb(76,103,173),13));root.addView(retry);
        android.widget.TextView close=dialogLabel(activity,"إغلاق",13,android.graphics.Color.rgb(70,80,103),true);
        close.setGravity(android.view.Gravity.CENTER);close.setPadding(0,dialogDp(activity,11),0,dialogDp(activity,8));
        root.addView(close);
        retry.setOnClickListener(v->{dialog.dismiss();checkAndInstall(activity,app);});
        close.setOnClickListener(v->{dialog.dismiss();if(activity instanceof DownloadActionActivity)activity.finish();});
        dialog.setView(root);dialog.show();
        if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout((int)(activity.getResources().getDisplayMetrics().widthPixels*.90f),-2);}
    }

    private static int dialogDp(Activity a,float value){return (int)(value*a.getResources().getDisplayMetrics().density+.5f);}
    private static android.graphics.drawable.GradientDrawable dialogShape(Activity a,int color,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dialogDp(a,radius));return d;
    }
    private static android.widget.TextView dialogLabel(Activity a,String value,int size,int color,boolean bold){
        android.widget.TextView t=new android.widget.TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);return t;
    }
    private static void showUpdateConfirmation(Activity a,String appName,String installed,String available,long bytes,Runnable download){
        final AlertDialog dialog=new AlertDialog.Builder(a).create();
        android.widget.LinearLayout root=new android.widget.LinearLayout(a);root.setOrientation(1);
        root.setPadding(dialogDp(a,18),dialogDp(a,18),dialogDp(a,18),dialogDp(a,16));
        root.setBackground(dialogShape(a,android.graphics.Color.rgb(248,249,255),22));root.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        android.widget.TextView title=dialogLabel(a,appName,19,android.graphics.Color.rgb(35,45,70),true);title.setGravity(android.view.Gravity.CENTER);
        root.addView(title,new android.widget.LinearLayout.LayoutParams(-1,-2));
        android.widget.TextView subtitle=dialogLabel(a,"تحديث جديد متاح",12,android.graphics.Color.rgb(40,145,105),true);subtitle.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams sp=new android.widget.LinearLayout.LayoutParams(-1,-2);sp.topMargin=dialogDp(a,5);root.addView(subtitle,sp);
        android.widget.LinearLayout versions=new android.widget.LinearLayout(a);versions.setOrientation(1);
        versions.setPadding(dialogDp(a,13),dialogDp(a,10),dialogDp(a,13),dialogDp(a,10));versions.setBackground(dialogShape(a,android.graphics.Color.rgb(235,239,250),15));
        android.widget.TextView old=dialogLabel(a,"الإصدار المثبّت  •  "+installed,12,android.graphics.Color.rgb(80,90,113),false);
        old.setTextDirection(android.view.View.TEXT_DIRECTION_FIRST_STRONG);versions.addView(old);
        android.widget.TextView next=dialogLabel(a,"الإصدار المتاح  •  "+available,13,android.graphics.Color.rgb(39,53,83),true);
        next.setTextDirection(android.view.View.TEXT_DIRECTION_FIRST_STRONG);android.widget.LinearLayout.LayoutParams np=new android.widget.LinearLayout.LayoutParams(-1,-2);np.topMargin=dialogDp(a,8);versions.addView(next,np);
        android.widget.TextView size=dialogLabel(a,"حجم التنزيل  •  "+human(bytes),12,android.graphics.Color.rgb(80,90,113),false);
        android.widget.LinearLayout.LayoutParams zp=new android.widget.LinearLayout.LayoutParams(-1,-2);zp.topMargin=dialogDp(a,8);versions.addView(size,zp);
        android.widget.LinearLayout.LayoutParams vp=new android.widget.LinearLayout.LayoutParams(-1,-2);vp.topMargin=dialogDp(a,14);root.addView(versions,vp);
        android.widget.TextView note=dialogLabel(a,"سيتم التحقق من هوية التطبيق وسلامة التوقيع قبل التثبيت. لن يُحذف التطبيق الحالي تلقائيًا.",11,android.graphics.Color.rgb(83,92,113),false);
        note.setGravity(android.view.Gravity.CENTER);note.setLineSpacing(dialogDp(a,3),1f);
        android.widget.LinearLayout.LayoutParams np2=new android.widget.LinearLayout.LayoutParams(-1,-2);np2.topMargin=dialogDp(a,12);root.addView(note,np2);
        android.widget.LinearLayout buttons=new android.widget.LinearLayout(a);buttons.setOrientation(0);buttons.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
        android.widget.TextView later=dialogLabel(a,"لاحقًا",13,android.graphics.Color.rgb(70,80,103),true);later.setGravity(android.view.Gravity.CENTER);
        later.setPadding(0,dialogDp(a,12),0,dialogDp(a,12));later.setBackground(dialogShape(a,android.graphics.Color.rgb(230,233,243),13));
        android.widget.TextView go=dialogLabel(a,"تنزيل التحديث",13,android.graphics.Color.WHITE,true);go.setGravity(android.view.Gravity.CENTER);
        go.setPadding(0,dialogDp(a,12),0,dialogDp(a,12));go.setBackground(dialogShape(a,android.graphics.Color.rgb(76,103,173),13));
        android.widget.LinearLayout.LayoutParams bp=new android.widget.LinearLayout.LayoutParams(0,-2,1);bp.setMargins(0,dialogDp(a,14),dialogDp(a,6),0);buttons.addView(go,bp);
        android.widget.LinearLayout.LayoutParams lp=new android.widget.LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dialogDp(a,6),dialogDp(a,14),0,0);buttons.addView(later,lp);
        root.addView(buttons);later.setOnClickListener(v->{dialog.dismiss();if(a instanceof DownloadActionActivity)a.finish();});go.setOnClickListener(v->{dialog.dismiss();download.run();});
        dialog.setView(root);dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout((int)(a.getResources().getDisplayMetrics().widthPixels*.90f),-2);}
    }

    private static void startDownload(Activity activity,JSONObject app,JSONObject asset,String url,String signerSha256){
        try{
            String packageName=app.optString("packageName","");
            androidx.work.Data data=new androidx.work.Data.Builder()
                    .putString("url",url)
                    .putString("repository",app.optString("repository"))
                    .putString("package",packageName)
                    .putString("name",app.optString("name"))
                    .putLong("size",asset.optLong("size",-1))
                    .putString("digest",asset.optString("digest",""))
                    .putString("signer_sha256",signerSha256==null?"":signerSha256)
                    .build();
            DownloadWorker.enqueue(activity.getApplicationContext(),data);
            if(!(activity instanceof DownloadActionActivity))
                toast(activity,"تمت إضافة "+app.optString("name","التطبيق")+" إلى قائمة التنزيلات. يمكنك بدء تنزيل تطبيقات أخرى دون إلغاء هذا التنزيل.");
            if(activity instanceof DownloadActionActivity)activity.finish();
        }catch(Exception e){toast(activity,"تعذر إضافة التنزيل: "+e.getMessage());}
    }

    static String notificationReleaseVersion(JSONObject release){
        String label=release.optString("_store_version_name","").trim();
        if(label.isEmpty())label=firstReleaseVersionLine(release);
        if(label.isEmpty())label=release.optString("name",release.optString("tag_name","إصدار متاح"));
        return label;
    }

    static String displayReleaseVersion(JSONObject release){
        String label=release.optString("_store_version_name","").trim();
        if(label.isEmpty())label=firstReleaseVersionLine(release);
        if(label.isEmpty())label=release.optString("name",release.optString("tag_name","إصدار متاح"));
        long code=releaseVersionCode(release);
        return code>=0?label+" • versionCode "+code:label;
    }

    static JSONObject getLatestReleaseWithApk(String repository)throws Exception{
        ReleaseCache cached=RELEASE_CACHE.get(repository);
        if(cached!=null&&System.currentTimeMillis()-cached.time<RELEASE_CACHE_MS)return cached.release;
        String endpoint="https://api.github.com/repos/mohamedezzat19/"+repository+"/releases?per_page=100";
        HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();
        c.setConnectTimeout(12000);c.setReadTimeout(15000);
        c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","AboAdam-App-Store");
        try{
            int status=c.getResponseCode();
            InputStream stream=(status>=200&&status<300)?c.getInputStream():c.getErrorStream();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(stream!=null)try(InputStream in=stream){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("استجابة GitHub كبيرة جدًا.");out.write(b,0,n);}}
            if(status<200||status>=300){
                String detail=out.toString("UTF-8");
                if(status==403||status==429){
                    if(detail.toLowerCase(Locale.ROOT).contains("rate limit"))throw new IOException("وصلنا إلى حد طلبات GitHub المؤقت. أعد المحاولة بعد انتهاء المهلة.");
                    throw new IOException("رفض GitHub طلب الفحص (HTTP "+status+"). "+detail);
                }
                if(status==404)throw new IOException("لا يوجد مستودع أو إصدار منشور لهذا التطبيق.");
                throw new IOException("فشل الاتصال بـ GitHub (HTTP "+status+").");
            }
            JSONArray releases=new JSONArray(out.toString("UTF-8"));
            JSONObject manifestBest=null,legacyBest=null;
            long bestCode=-1;
            int[] bestLegacyVersion=null;
            for(int i=0;i<releases.length();i++){
                JSONObject candidate=releases.optJSONObject(i);
                if(candidate==null||candidate.optBoolean("draft",false)||candidate.optBoolean("prerelease",false)
                        ||isDevelopmentRelease(candidate)||findApk(candidate)==null)continue;
                // Parse every candidate's manifest before ranking. A malformed manifest fails closed.
                loadReleaseManifest(candidate);
                if(candidate.optBoolean("_store_manifest_expected",false)){
                    long code=releaseVersionCode(candidate);
                    if(code<=0)throw new IOException("رقم versionCode في update.json غير صالح.");
                    if(manifestBest==null||code>bestCode){manifestBest=candidate;bestCode=code;}
                }else{
                    int[] version=versionParts(legacyVersionLabel(candidate));
                    if(version!=null&&(legacyBest==null||compareVersions(version,bestLegacyVersion)>0)){
                        legacyBest=candidate;bestLegacyVersion=version;
                    }
                }
            }
            // Once a repository publishes a manifest-backed release, legacy releases are
            // excluded from selection so an old tag/date can never cause a downgrade.
            JSONObject best=manifestBest!=null?manifestBest:legacyBest;
            if(best==null)throw new IOException("لا يوجد إصدار مستقر يمكن التحقق من رقمه ويحتوي على APK متوافق مع هذا الجهاز.");
            RELEASE_CACHE.put(repository,new ReleaseCache(best));return best;
        }finally{c.disconnect();}
    }
    private static boolean isDevelopmentRelease(JSONObject release){
        String identity=(release.optString("tag_name","")+" "+release.optString("name","")).toLowerCase(Locale.ROOT);
        return identity.matches(".*(^|[^a-z])(debug|dev|development|test)([^a-z]|$).*");
    }

    static JSONObject findApk(JSONObject release){
        JSONArray assets=release.optJSONArray("assets");if(assets==null)return null;
        JSONObject generic=null,first=null;
        boolean hasAbiVariants=false;
        for(int i=0;i<assets.length();i++){
            JSONObject a=assets.optJSONObject(i);if(a==null)continue;
            String name=a.optString("name").toLowerCase(Locale.ROOT);
            if(!name.endsWith(".apk")||name.contains("debug")||name.contains("dev-build")||name.contains("test-build"))continue;
            if(first==null)first=a;
            boolean abiVariant=name.contains("arm64-v8a")||name.contains("armeabi-v7a")||name.contains("x86_64")||name.contains("x86");
            if(abiVariant){
                hasAbiVariants=true;
                for(String supported:Build.SUPPORTED_ABIS)if(name.contains(supported.toLowerCase(Locale.ROOT)))return a;
            }else if(generic==null)generic=a;
        }
        if(generic!=null)return generic;
        return hasAbiVariants?null:first;
    }
    private static JSONObject getJson(String address)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(12000);c.setReadTimeout(15000);
        c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","AboAdam-App-Store");
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("استجابة GitHub كبيرة جدًا.");out.write(b,0,n);}
            return new JSONObject(out.toString("UTF-8"));
        }finally{c.disconnect();}
    }
    @SuppressWarnings("deprecation") static PackageInfo installedInfo(PackageManager pm,String pkg){
        try{int f=0;if(Build.VERSION.SDK_INT>=28)f=PackageManager.GET_SIGNING_CERTIFICATES;
            if(Build.VERSION.SDK_INT>=33)return pm.getPackageInfo(pkg,PackageManager.PackageInfoFlags.of(f));
            return pm.getPackageInfo(pkg,f);
        }catch(Exception e){return null;}
    }
    private static String human(long b){if(b<=0)return "غير محدد";if(b<1048576)return (b/1024)+" KB";return String.format(Locale.US,"%.1f MB",b/1048576d);}
    private static void toast(Activity a,String m){if(!a.isFinishing())Toast.makeText(a,m,Toast.LENGTH_LONG).show();}
}
