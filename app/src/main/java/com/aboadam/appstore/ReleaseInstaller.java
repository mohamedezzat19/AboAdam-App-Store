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
    private static final java.util.concurrent.ExecutorService IO=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final android.os.Handler MAIN=new android.os.Handler(android.os.Looper.getMainLooper());
    private ReleaseInstaller(){}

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
                    ready.add(app);
                    report.append("✓ ").append(app.optString("name")).append(" • ").append(release.optString("tag_name","إصدار متاح")).append("\n");
                }catch(Exception e){report.append("! ").append(app.optString("name")).append(" • تعذر الفحص\n");}
            }
            MAIN.post(()->{
                if(activity.isFinishing())return;
                String[] names=new String[ready.size()];
                for(int i=0;i<ready.size();i++)names[i]=ready.get(i).optString("name")+" — عرض الإصدار";
                new AlertDialog.Builder(activity).setTitle("تحديثات AboAdam")
                    .setMessage(report.length()==0?"لم يتم العثور على تطبيقات.":report.toString())
                    .setItems(names,(d,w)->checkAndInstall(activity,ready.get(w)))
                    .setNegativeButton("إغلاق",null).show();
            });
        });
    }

    static void checkAndInstall(Activity activity,JSONObject app){
        String repo=app.optString("repository",""),pkg=app.optString("packageName","");
        if(repo.isEmpty()||pkg.isEmpty()){toast(activity,"بيانات التطبيق غير مكتملة.");return;}
        toast(activity,"جاري جلب معلومات الإصدار...");
        IO.execute(()->{
            try{
                JSONObject release=getLatestReleaseWithApk(repo);
                JSONObject asset=findApk(release);
                if(asset==null)throw new IOException("لا يوجد APK مرفق بآخر إصدار.");
                String url=asset.optString("browser_download_url","");
                if(!url.startsWith("https://github.com/"))throw new IOException("رابط APK غير موثوق.");
                PackageInfo installed=installedInfo(activity.getPackageManager(),pkg);
                String installedVersion=installed==null?"غير مثبت":installed.versionName+" ("+installed.versionCode+")";
                String available=release.optString("name",release.optString("tag_name","إصدار متاح"));
                String tag=release.optString("tag_name","");
                MAIN.post(()->{
                    if(activity.isFinishing())return;
                    String message="الإصدار المثبّت: "+installedVersion+"\nالإصدار المتاح: "+available+
                        (tag.isEmpty()?"":" • "+tag)+"\nحجم التنزيل: "+human(asset.optLong("size",0))+
                        "\n\nسيتم التحقق من هوية التطبيق وتوقيعه قبل فتح مثبت أندرويد.";
                    new AlertDialog.Builder(activity).setTitle(app.optString("name","تحديث التطبيق"))
                        .setMessage(message).setNegativeButton("لاحقًا",null)
                        .setPositiveButton("تنزيل", (d,w)->startDownload(activity,app,asset,url))
                        .show();
                });
            }catch(Exception e){String msg=e.getMessage()==null?"تعذر فحص الإصدار":e.getMessage();MAIN.post(()->toast(activity,msg));}
        });
    }

    private static void startDownload(Activity activity,JSONObject app,JSONObject asset,String url){
        try{
            Intent i=new Intent(activity,DownloadService.class);i.setAction(DownloadService.ACTION_START);
            i.putExtra("url",url);i.putExtra("repository",app.optString("repository"));
            i.putExtra("package",app.optString("packageName"));i.putExtra("name",app.optString("name"));
            i.putExtra("size",asset.optLong("size",-1));i.putExtra("digest",asset.optString("digest",""));
            if(Build.VERSION.SDK_INT>=26)activity.startForegroundService(i);else activity.startService(i);
            toast(activity,"بدأ التنزيل. تابع تقدمه من إشعار أندرويد.");
        }catch(Exception e){toast(activity,"تعذر بدء التنزيل: "+e.getMessage());}
    }

    private static JSONObject getLatestReleaseWithApk(String repository)throws Exception{
        String endpoint="https://api.github.com/repos/mohamedezzat19/"+repository+"/releases?per_page=10";
        HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();
        c.setConnectTimeout(12000);c.setReadTimeout(15000);
        c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","AboAdam-App-Store");
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("استجابة GitHub كبيرة جدًا.");out.write(b,0,n);}
            JSONArray releases=new JSONArray(out.toString("UTF-8"));
            for(int i=0;i<releases.length();i++){JSONObject release=releases.optJSONObject(i);if(release!=null&&findApk(release)!=null)return release;}
            throw new IOException("لا يوجد إصدار منشور أو تجريبي يحتوي على APK.");
        }finally{c.disconnect();}
    }
    private static JSONObject findApk(JSONObject release){
        JSONArray assets=release.optJSONArray("assets");if(assets==null)return null;
        for(int i=0;i<assets.length();i++){JSONObject a=assets.optJSONObject(i);
            if(a!=null&&a.optString("name").toLowerCase(Locale.ROOT).endsWith(".apk"))return a;}
        return null;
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
    @SuppressWarnings("deprecation") private static PackageInfo installedInfo(PackageManager pm,String pkg){
        try{int f=0;if(Build.VERSION.SDK_INT>=28)f=PackageManager.GET_SIGNING_CERTIFICATES;
            if(Build.VERSION.SDK_INT>=33)return pm.getPackageInfo(pkg,PackageManager.PackageInfoFlags.of(f));
            return pm.getPackageInfo(pkg,f);
        }catch(Exception e){return null;}
    }
    private static String human(long b){if(b<=0)return "غير محدد";if(b<1048576)return (b/1024)+" KB";return String.format(Locale.US,"%.1f MB",b/1048576d);}
    private static void toast(Activity a,String m){if(!a.isFinishing())Toast.makeText(a,m,Toast.LENGTH_LONG).show();}
}
