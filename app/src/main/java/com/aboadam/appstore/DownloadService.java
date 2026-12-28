package com.aboadam.appstore;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Locale;

public final class DownloadService extends Service {
    static final String ACTION_START="com.aboadam.appstore.DOWNLOAD_START";
    static final String ACTION_CANCEL="com.aboadam.appstore.DOWNLOAD_CANCEL";
    static final String ACTION_RETRY="com.aboadam.appstore.DOWNLOAD_RETRY";
    static final String CHANNEL="app_downloads";
    static final int NOTIFICATION_ID=7301;
    private volatile boolean cancelled=false;
    private Thread worker;
    private File apkFile;
    private String appName="تطبيق AboAdam";
    private String packageName="", digest="", expectedSignerSha256="";
    private long expectedSize=-1;
    private String url="", repository="";
    private int lastProgress=-1;
    private long lastSampleTime=0,lastSampleBytes=0,currentSpeed=0;

    @Override public void onCreate(){super.onCreate();createChannel();}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null)return START_NOT_STICKY;
        String action=intent.getAction();
        if(ACTION_CANCEL.equals(action)){cancelled=true;if(worker!=null)worker.interrupt();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return START_NOT_STICKY;}
        if(ACTION_RETRY.equals(action)){
            android.content.SharedPreferences p=getSharedPreferences("download_state",MODE_PRIVATE);
            p.edit().putBoolean("verified_ready",false).apply();
            url=p.getString("url",null);repository=p.getString("repository",null);packageName=p.getString("package",null);
            appName=p.getString("name","تطبيق AboAdam");expectedSize=p.getLong("size",-1);digest=p.getString("digest","");
            expectedSignerSha256=p.getString("signer_sha256","");
            if(url==null||repository==null||packageName==null){stopSelf();return START_NOT_STICKY;}
            File dir=new File(getFilesDir(),"apk");if(!dir.exists())dir.mkdirs();
            apkFile=new File(dir,repository.replaceAll("[^A-Za-z0-9._-]","_")+".apk");
            startForeground(NOTIFICATION_ID,buildNotification("استكمال تنزيل "+appName,0,true,false));
            if(worker==null||!worker.isAlive()){cancelled=false;worker=new Thread(this::downloadAndVerify,"AboAdam-APK-Resume");worker.start();}
            return START_REDELIVER_INTENT;
        }
        if(ACTION_START.equals(action)){
            url=intent.getStringExtra("url"); repository=intent.getStringExtra("repository");
            packageName=intent.getStringExtra("package"); appName=intent.getStringExtra("name");
            expectedSize=intent.getLongExtra("size",-1); digest=intent.getStringExtra("digest");
            expectedSignerSha256=intent.getStringExtra("signer_sha256");if(expectedSignerSha256==null)expectedSignerSha256="";
            if(url==null||!url.startsWith("https://github.com/")||packageName==null||repository==null){stopSelf();return START_NOT_STICKY;}
            getSharedPreferences("download_state",MODE_PRIVATE).edit().putBoolean("verified_ready",false).putInt("automatic_retries",0).putInt("integrity_retries",0).putString("url",url).putString("repository",repository).putString("package",packageName).putString("name",appName).putLong("size",expectedSize).putString("digest",digest).putString("signer_sha256",expectedSignerSha256).apply();
            File dir=new File(getFilesDir(),"apk");
            if(!dir.exists())dir.mkdirs();
            apkFile=new File(dir,repository.replaceAll("[^A-Za-z0-9._-]","_")+".apk");
            startForeground(NOTIFICATION_ID,buildNotification("جارٍ تجهيز التنزيل",0,true,false));
            if(worker==null||!worker.isAlive()){cancelled=false;worker=new Thread(this::downloadAndVerify,"AboAdam-APK-Download");worker.start();}
        }
        return START_REDELIVER_INTENT;
    }
    private void downloadAndVerify(){
        File part=new File(apkFile.getAbsolutePath()+".part");
        try{
            long existing=part.exists()?part.length():0;
            // A complete or oversized partial must not trigger an invalid Range request (often HTTP 416).
            // Restart cleanly; the APK will still pass every integrity and signer check before installation.
            if(expectedSize>0&&existing>=expectedSize){
                if(part.exists()&&!part.delete())throw new IOException("تعذر إعادة تهيئة ملف التنزيل غير المكتمل.");
                existing=0;
            }
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(20000);c.setReadTimeout(45000);c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent","AboAdam-App-Store");
            if(existing>0)c.setRequestProperty("Range","bytes="+existing+"-");
            int code=c.getResponseCode();
            if(code<200||code>=300){c.disconnect();throw new IOException("خادم التنزيل أعاد استجابة غير ناجحة (HTTP "+code+").");}
            boolean append=existing>0&&code==206;
            if(append){
                String contentRange=c.getHeaderField("Content-Range");
                java.util.regex.Matcher range=java.util.regex.Pattern
                        .compile("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$",java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(contentRange==null?"":contentRange.trim());
                boolean validRange=false;
                if(range.matches()){
                    try{
                        long start=Long.parseLong(range.group(1));
                        long end=Long.parseLong(range.group(2));
                        long declaredTotal="*".equals(range.group(3))?-1:Long.parseLong(range.group(3));
                        long responseLength=c.getContentLengthLong();
                        validRange=start==existing&&end>=start
                                &&(declaredTotal<0||end<declaredTotal)
                                &&(responseLength<0||responseLength==end-start+1)
                                &&(expectedSize<=0||declaredTotal<0||declaredTotal==expectedSize);
                    }catch(NumberFormatException ignored){validRange=false;}
                }
                if(!validRange){
                    c.disconnect();
                    throw new IOException("بيانات استكمال التنزيل غير متطابقة؛ احتفظنا بالجزء السابق ولم نلحق به بيانات غير مؤكدة.");
                }
            }else if(existing>0){
                // The server ignored Range and returned a full response: restart cleanly, never append twice.
                existing=0;
                if(part.exists())part.delete();
            }
            long total=expectedSize>0?expectedSize:(c.getContentLengthLong()>0?existing+c.getContentLengthLong():-1);
            try(InputStream in=c.getInputStream();RandomAccessFile out=new RandomAccessFile(part,"rw")){
                if(!append)out.setLength(0);else out.seek(existing);
                byte[] buf=new byte[65536];int n;long done=existing;lastSampleTime=System.currentTimeMillis();lastSampleBytes=done;currentSpeed=0;
                while((n=in.read(buf))!=-1){
                    if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedException("تم إلغاء التنزيل");
                    done+=n;if(done>250L*1024*1024)throw new IOException("حجم APK أكبر من الحد المسموح.");
                    out.write(buf,0,n);
                    int p=total>0?(int)Math.min(99,(done*100)/total):-1;
                    if(p!=lastProgress&&(p<0||p%2==0)){lastProgress=p;updateProgress(done,total,p);}
                }
            }finally{c.disconnect();}
            if(expectedSize>0&&part.length()!=expectedSize)throw new IOException("التنزيل غير مكتمل؛ سيُستكمل عند إعادة المحاولة.");
            if(digest!=null&&digest.startsWith("sha256:")){
                String actual=sha256(part);
                if(!actual.equalsIgnoreCase(digest.substring(7)))throw new IOException("فشل التحقق من SHA-256؛ تم رفض الملف.");
            }
            PackageInfo archive=archiveInfo(part.getAbsolutePath());
            if(archive==null||!packageName.equals(archive.packageName))throw new IOException("ملف APK لا يطابق Package ID المسجل.");
            if(!expectedSignerSha256.isEmpty()&&!matchesSigner(archive,expectedSignerSha256))
                throw new SecurityException("تم رفض ملف APK: بصمة توقيع الناشر لا تطابق البصمة الموثوقة في ملف الإصدار.");
            PackageInfo current=installedInfo(packageName);
            if(current!=null){
                if(!sameSigner(current,archive))throw new SecurityException("تم رفض التحديث: شهادة توقيع APK مختلفة عن التطبيق المثبّت. لم يتم حذف التطبيق أو استبداله.");
                long downloadedVersion=Build.VERSION.SDK_INT>=28?archive.getLongVersionCode():archive.versionCode;\n                long installedVersion=Build.VERSION.SDK_INT>=28?current.getLongVersionCode():current.versionCode;\n                if(downloadedVersion<=installedVersion)throw new IOException("الإصدار المثبّت أحدث أو يساوي ملف APK الذي تم تنزيله.");
            }
            if(apkFile.exists())apkFile.delete();
            if(!part.renameTo(apkFile))throw new IOException("تعذر حفظ ملف APK بعد التحقق.");
            getSharedPreferences("download_state",MODE_PRIVATE).edit().putBoolean("verified_ready",true).putString("apk_path",apkFile.getAbsolutePath()).putLong("expected_version_code",Build.VERSION.SDK_INT>=28?archive.getLongVersionCode():archive.versionCode).putString("package",packageName).putInt("automatic_retries",0).putInt("integrity_retries",0).apply();
            Intent done=new Intent(this,DownloadActionActivity.class);
            done.setAction(DownloadActionActivity.ACTION_INSTALL);
            done.putExtra("file",apkFile.getAbsolutePath());done.putExtra("package",packageName);
            done.putExtra("name",appName);
            done.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent install=PendingIntent.getActivity(this,7302,done,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Intent cancel=new Intent(this,DownloadActionActivity.class);cancel.setAction(DownloadActionActivity.ACTION_DELETE);
            cancel.putExtra("file",apkFile.getAbsolutePath());
            PendingIntent delete=PendingIntent.getActivity(this,7303,cancel,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder b=base(appName+" — اكتمل التنزيل","الملف جاهز. اضغط تثبيت عندما تكون مستعدًا.")
                    .setProgress(0,0,false).setOngoing(true).setAutoCancel(false).setOnlyAlertOnce(false).setDefaults(NotificationCompat.DEFAULT_ALL)
                    .addAction(android.R.drawable.ic_menu_view,"تثبيت",install)
                    .addAction(android.R.drawable.ic_menu_delete,"إلغاء وحذف",delete)
                    .setContentIntent(install);
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID,b.build());
            stopForeground(STOP_FOREGROUND_DETACH);stopSelf();
        }catch(InterruptedException e){if(part.exists())part.delete();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
        catch(SecurityException e){
            String msg=e.getMessage()==null?"تم رفض ملف APK لأسباب أمنية.":e.getMessage();
            // The package ID and optional digest have already been verified. Preserve the complete APK
            // before offering either the signer-mismatch choice or a first-install trust failure.
            File verifiedApk=apkFile;
            if(!verifiedApk.exists()&&part.exists()&&!part.renameTo(verifiedApk))verifiedApk=part;
            Intent remove=new Intent(this,DownloadActionActivity.class);remove.setAction(DownloadActionActivity.ACTION_DELETE);
            remove.putExtra("file",verifiedApk.getAbsolutePath());
            PendingIntent delete=PendingIntent.getActivity(this,7307,remove,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            boolean trustedPinFailure=msg.contains("بصمة توقيع الناشر");
            if(trustedPinFailure||installedInfo(packageName)==null){
                NotificationCompat.Builder b=base(appName+" — تم رفض التثبيت",msg).setOngoing(false).setAutoCancel(false)
                        .addAction(android.R.drawable.ic_menu_delete,"حذف ملف APK",delete);
                NotificationManagerCompat.from(this).notify(NOTIFICATION_ID,b.build());
            }else{
                Intent resolve=new Intent(this,DownloadActionActivity.class);resolve.setAction(DownloadActionActivity.ACTION_INSTALL);
                resolve.putExtra("file",verifiedApk.getAbsolutePath());resolve.putExtra("package",packageName);
                resolve.putExtra("name",appName);resolve.putExtra("signature_mismatch",true);
                PendingIntent decision=PendingIntent.getActivity(this,7306,resolve,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                NotificationCompat.Builder b=base(appName+" — اختلاف في التوقيع",msg).setOngoing(false).setAutoCancel(false)
                        .setContentIntent(decision)
                        .addAction(android.R.drawable.ic_menu_manage,"خيارات التثبيت",decision)
                        .addAction(android.R.drawable.ic_menu_delete,"حذف ملف APK",delete);
                NotificationManagerCompat.from(this).notify(NOTIFICATION_ID,b.build());
            }
            stopForeground(STOP_FOREGROUND_DETACH);stopSelf();
        }
        catch(Exception e){
            String failureMessage=e.getMessage()==null?"":e.getMessage();
            android.content.SharedPreferences state=getSharedPreferences("download_state",MODE_PRIVATE);
            boolean digestMismatch=e instanceof IOException&&failureMessage.contains("فشل التحقق من SHA-256");
            int integrityRetries=state.getInt("integrity_retries",0);
            if(digestMismatch&&integrityRetries<1&&!cancelled){
                // Never offer a digest-mismatched file for installation. Remove it and make one
                // clean fetch attempt in case the transfer was corrupted in transit.
                boolean cleared=!part.exists()||part.delete();
                if(cleared){
                    state.edit().putInt("integrity_retries",integrityRetries+1).putInt("automatic_retries",0).apply();
                    NotificationCompat.Builder waiting=base(appName,"فشل فحص سلامة التنزيل — إعادة التنزيل مرة واحدة")
                            .setOngoing(true).setAutoCancel(false).setProgress(0,0,true);
                    NotificationManagerCompat.from(this).notify(NOTIFICATION_ID,waiting.build());
                    try{Thread.sleep(900L);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
                    if(!cancelled&&!Thread.currentThread().isInterrupted()){downloadAndVerify();return;}
                }
            }
            boolean transientFailure=e instanceof java.net.SocketException
                    ||e instanceof java.io.InterruptedIOException
                    ||e instanceof java.net.UnknownHostException
                    ||e instanceof java.io.EOFException
                    ||(e instanceof IOException
                       &&(failureMessage.contains("التنزيل غير مكتمل")||failureMessage.contains("HTTP 5")||failureMessage.contains("HTTP 429")));
            int retries=state.getInt("automatic_retries",0);
            if(transientFailure&&retries<2&&!cancelled){
                state.edit().putInt("automatic_retries",retries+1).apply();
                NotificationCompat.Builder waiting=base(appName,"مشكلة اتصال مؤقتة — إعادة المحاولة تلقائيًا")
                        .setOngoing(true).setAutoCancel(false).setProgress(0,0,true);
                NotificationManagerCompat.from(this).notify(NOTIFICATION_ID,waiting.build());
                try{Thread.sleep(1200L*(retries+1));}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
                if(!cancelled&&!Thread.currentThread().isInterrupted()){downloadAndVerify();return;}
            }
            state.edit().putInt("automatic_retries",0).putInt("integrity_retries",0).apply();
            Intent retry=new Intent(this,DownloadActionActivity.class);retry.setAction(DownloadActionActivity.ACTION_RETRY);
            PendingIntent pi=PendingIntent.getActivity(this,7304,retry,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder b=base(appName,"تعذر التنزيل. اضغط لإعادة المحاولة.")
                    .setOngoing(false).setAutoCancel(false)
                    .addAction(android.R.drawable.ic_popup_sync,"إعادة المحاولة",pi);
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID,b.build());
            stopForeground(STOP_FOREGROUND_DETACH);stopSelf();
        }
    }
    private void updateProgress(long done,long total,int progress){
        long now=System.currentTimeMillis(),elapsed=now-lastSampleTime;
        if(elapsed>=1000){currentSpeed=Math.max(0,(done-lastSampleBytes)*1000L/elapsed);lastSampleTime=now;lastSampleBytes=done;}
        StringBuilder detail=new StringBuilder();
        if(total>0)detail.append(String.format(Locale.US,"%s / %s • %d%%",human(done),human(total),progress));
        else detail.append(human(done)).append(" تم تنزيله");
        if(currentSpeed>0){
            detail.append(" • ").append(human(currentSpeed)).append("/ث");
            if(total>done){long seconds=(total-done)/currentSpeed;detail.append(" • متبقٍ ").append(duration(seconds));}
        }
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID,buildNotification(appName,progress,true,true,detail.toString()));
    }
    private static String duration(long seconds){
        if(seconds<60)return seconds+" ث";
        if(seconds<3600)return (seconds/60)+" د "+(seconds%60)+" ث";
        return (seconds/3600)+" س "+((seconds%3600)/60)+" د";
    }
    private Notification buildNotification(String title,int p,boolean ongoing,boolean progress){return buildNotification(title,p,ongoing,progress,"");}
    private Notification buildNotification(String title,int p,boolean ongoing,boolean progress,String detail){
        Intent cancel=new Intent(this,DownloadActionActivity.class);cancel.setAction(DownloadActionActivity.ACTION_CANCEL);
        PendingIntent pi=PendingIntent.getActivity(this,7305,cancel,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b=base(title,detail.isEmpty()?"جارٍ تنزيل ملف التحديث":detail)
                .setOngoing(ongoing).setAutoCancel(false);
        if(progress)b.setProgress(100,Math.max(0,p),p<0);
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel,"إلغاء",pi);
        return b.build();
    }
    private NotificationCompat.Builder base(String title,String text){
        return new NotificationCompat.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title).setContentText(text).setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_PROGRESS);
    }
    private void createChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel(CHANNEL,"تنزيلات المتجر",NotificationManager.IMPORTANCE_HIGH);c.setDescription("تقدم تنزيل التطبيقات وإشعارات التثبيت");getSystemService(NotificationManager.class).createNotificationChannel(c);}}
    private static String human(long n){if(n<1024)return n+" B";if(n<1048576)return String.format(Locale.US,"%.1f KB",n/1024d);return String.format(Locale.US,"%.1f MB",n/1048576d);}
    private static String sha256(File f)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte b:d.digest())s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    @SuppressWarnings("deprecation") private PackageInfo archiveInfo(String path){PackageManager p=getPackageManager();int f=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;return Build.VERSION.SDK_INT>=33?p.getPackageArchiveInfo(path,PackageManager.PackageInfoFlags.of(f)):p.getPackageArchiveInfo(path,f);}
    @SuppressWarnings("deprecation") private PackageInfo installedInfo(String pkg){try{PackageManager p=getPackageManager();int f=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;return Build.VERSION.SDK_INT>=33?p.getPackageInfo(pkg,PackageManager.PackageInfoFlags.of(f)):p.getPackageInfo(pkg,f);}catch(Exception e){return null;}}
    private boolean sameSigner(PackageInfo a,PackageInfo b)throws Exception{
        android.content.pm.Signature[] x,y;
        if(Build.VERSION.SDK_INT>=28){if(a.signingInfo==null||b.signingInfo==null)return false;x=a.signingInfo.getApkContentsSigners();y=b.signingInfo.getApkContentsSigners();}
        else{x=a.signatures;y=b.signatures;}
        if(x==null||y==null||x.length!=y.length)return false;
        String[] sx=new String[x.length],sy=new String[y.length];
        for(int i=0;i<x.length;i++){sx[i]=sha(x[i].toByteArray());sy[i]=sha(y[i].toByteArray());}
        java.util.Arrays.sort(sx);java.util.Arrays.sort(sy);return java.util.Arrays.equals(sx,sy);
    }
    private boolean matchesSigner(PackageInfo apk,String expected)throws Exception{
        android.content.pm.Signature[] signatures;
        if(Build.VERSION.SDK_INT>=28){if(apk.signingInfo==null)return false;signatures=apk.signingInfo.getApkContentsSigners();}
        else signatures=apk.signatures;
        if(signatures==null)return false;
        for(android.content.pm.Signature signature:signatures)
            if(sha(signature.toByteArray()).equalsIgnoreCase(expected.replace(":","").trim()))return true;
        return false;
    }
    private String sha(byte[] b)throws Exception{byte[] d=MessageDigest.getInstance("SHA-256").digest(b);StringBuilder s=new StringBuilder();for(byte x:d)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    @Override public IBinder onBind(Intent i){return null;}
}
