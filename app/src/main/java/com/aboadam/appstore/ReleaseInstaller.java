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

    private static boolean canCompareVersions(JSONObject release,PackageInfo installed){
        if(releaseVersionCode(release)>=0)return true;
        if(release.optBoolean("_store_manifest_expected",false))return false;
        String remote=firstReleaseVersionLine(release);
        if(remote.isEmpty())remote=release.optString("tag_name","");
        if(remote.isEmpty())remote=release.optString("name","");
        return versionParts(remote)!=null&&installed.versionName!=null&&versionParts(installed.versionName)!=null;
    }

    static boolean isNewerRelease(JSONObject release,PackageInfo installed){
        long publishedCode=releaseVersionCode(release);
        if(publishedCode>=0)return publishedCode>installed.versionCode;
        String current=installed.versionName==null?"":installed.versionName;
        String remoteText=firstReleaseVersionLine(release);
        if(remoteText.isEmpty())remoteText=release.optString("tag_name","");
        if(remoteText.isEmpty())remoteText=release.optString("name","");
        int[] remote=versionParts(remoteText);
        int[] local=versionParts(current);
        return remote!=null&&local!=null&&compareVersions(remote,local)>0;
    }
    private static void loadReleaseManifest(JSONObject release){
        JSONArray assets=release.optJSONArray("assets");if(assets==null)return;
        for(int i=0;i<assets.length();i++){
            JSONObject asset=assets.optJSONObject(i);if(asset==null)continue;
            String name=asset.optString("name","").toLowerCase(Locale.ROOT);
            if(!name.endsWith("update.json"))continue;
            String url=asset.optString("browser_download_url","");
            if(!url.startsWith("https://github.com/"))continue;
            try{release.put("_store_manifest_expected",true);}catch(Exception ignored){}
            try{
                JSONObject manifest=getJson(url);
                if(manifest.optInt("schema",0)<1)continue;
                release.put("_store_version_code",manifest.optLong("versionCode",-1));
                release.put("_store_package_name",manifest.optString("packageName",""));
                release.put("_store_signer_sha256",manifest.optString("signerSha256",""));
                JSONObject manifestAssets=manifest.optJSONObject("assets");
                JSONArray releaseAssets=release.optJSONArray("assets");
                if(manifestAssets!=null&&releaseAssets!=null){
                    java.util.Iterator<String> keys=manifestAssets.keys();
                    while(keys.hasNext()){
                        JSONObject item=manifestAssets.optJSONObject(keys.next());if(item==null)continue;
                        String apkName=item.optString("name","");
                        String hash=item.optString("sha256","");
                        if(apkName.isEmpty()||hash.isEmpty())continue;
                        for(int j=0;j<releaseAssets.length();j++){
                            JSONObject releaseAsset=releaseAssets.optJSONObject(j);
                            if(releaseAsset!=null&&apkName.equals(releaseAsset.optString("name",""))){
                                releaseAsset.put("digest","sha256:"+hash);break;
                            }
                        }
                    }
                }
            }catch(Exception ignored){}
            break;
        }
    }

    private static long releaseVersionCode(JSONObject release){
        long manifestCode=release.optLong("_store_version_code",-1);
        if(manifestCode>=0)return manifestCode;
        String body=release.optString("body","");
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)version\\s*[_ ]?code\\s*[:=]\\s*(\\d+)").matcher(body);
        if(m.find())try{return Long.parseLong(m.group(1));}catch(Exception ignored){}
        String tag=release.optString("tag_name","");
        m=java.util.regex.Pattern.compile("(?i)(?:^|[-_])(?:cast|receiver)?[-_]?build[-_](\\d+)$").matcher(tag);
        if(m.find())try{return Long.parseLong(m.group(1));}catch(Exception ignored){}
        return -1;
    }
    private static int compareVersions(int[] a,int[] b){
        for(int i=0;i<Math.max(a.length,b.length);i++){int x=i<a.length?a[i]:0,y=i<b.length?b[i]:0;if(x!=y)return x>y?1:-1;}
        return 0;
    }
    private static int[] versionParts(String value){
        if(value==null)return null;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(?:\\.(\\d+))?").matcher(value);
        if(!m.find())return null;int[] out=new int[4];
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
                    PackageInfo installed=installedInfo(activity.getPackageManager(),app.optString("packageName",""));
                    String tag=release.optString("tag_name","إصدار متاح");
                    if(installed!=null&&!canCompareVersions(release,installed)){
                        report.append("! ").append(app.optString("name")).append(" • بيانات رقم الإصدار غير كافية للمقارنة\\n");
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
                String manifestPackage=release.optString("_store_package_name","");
                if(!manifestPackage.isEmpty()&&!pkg.equals(manifestPackage))
                    throw new IOException("معرّف التطبيق في ملف التحديث لا يطابق الكتالوج: "+manifestPackage);
                PackageInfo installed=installedInfo(activity.getPackageManager(),pkg);
                if(installed!=null&&!canCompareVersions(release,installed))
                    throw new IOException("لا يمكن مقارنة الإصدار المنشور بالإصدار المثبّت؛ بيانات رقم الإصدار غير مكتملة.");
                if(installed!=null&&!isNewerRelease(release,installed)){
                    MAIN.post(()->toast(activity,"التطبيق مثبت بالفعل على أحدث إصدار. لن يتم تنزيل نسخة مساوية أو أقدم."));
                    return;
                }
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
                        .setPositiveButton("تنزيل", (d,w)->startDownload(activity,app,asset,url,release.optString("_store_signer_sha256","")))
                        .show();
                });
            }catch(Exception e){String msg=e.getMessage()==null?"تعذر فحص الإصدار":e.getMessage();MAIN.post(()->toast(activity,msg));}
        });
    }

    private static void startDownload(Activity activity,JSONObject app,JSONObject asset,String url,String signerSha256){
        try{
            Intent i=new Intent(activity,DownloadService.class);i.setAction(DownloadService.ACTION_START);
            i.putExtra("url",url);i.putExtra("repository",app.optString("repository"));
            i.putExtra("package",app.optString("packageName"));i.putExtra("name",app.optString("name"));
            i.putExtra("size",asset.optLong("size",-1));i.putExtra("digest",asset.optString("digest",""));
            i.putExtra("signer_sha256",signerSha256);
            if(Build.VERSION.SDK_INT>=26)activity.startForegroundService(i);else activity.startService(i);
            toast(activity,"بدأ التنزيل. تابع تقدمه من إشعار أندرويد.");
        }catch(Exception e){toast(activity,"تعذر بدء التنزيل: "+e.getMessage());}
    }

    static String displayReleaseVersion(JSONObject release){
        String label=firstReleaseVersionLine(release);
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
            JSONObject best=null;String bestDate="";
            for(int i=0;i<releases.length();i++){
                JSONObject candidate=releases.optJSONObject(i);
                if(candidate==null||candidate.optBoolean("draft",false)||candidate.optBoolean("prerelease",false)
                        ||isDevelopmentRelease(candidate)||findApk(candidate)==null)continue;
                String date=candidate.optString("published_at","");
                // Select the newest stable published release first. Do not compare build codes
                // from one release with semantic version names from another release.
                if(best==null||date.compareTo(bestDate)>0){best=candidate;bestDate=date;}
            }
            if(best==null)throw new IOException("لا يوجد إصدار مستقر يحتوي على APK متوافق مع معمارية هذا الجهاز.");
            loadReleaseManifest(best);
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
