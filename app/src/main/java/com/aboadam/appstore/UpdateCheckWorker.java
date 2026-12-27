package com.aboadam.appstore;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public final class UpdateCheckWorker extends Worker {
    private static final String CHANNEL="app_updates";
    public UpdateCheckWorker(Context context,WorkerParameters params){super(context,params);}
    @Override public Result doWork(){
        Context context=getApplicationContext();
        if(!context.getSharedPreferences("store_ui",Context.MODE_PRIVATE).getBoolean("update_alerts_enabled",true))
            return Result.success();
        try{
            createChannel(context);
            String json=readCatalog(context);
            JSONArray apps=new JSONObject(json).getJSONArray("apps");
            android.content.SharedPreferences prefs=context.getSharedPreferences("update_notifications",Context.MODE_PRIVATE);
            long now=System.currentTimeMillis();
            for(int i=0;i<apps.length();i++){
                if(isStopped())return Result.retry();
                JSONObject app=apps.optJSONObject(i);if(app==null)continue;
                String pkg=app.optString("packageName",""),repo=app.optString("repository",""),id=app.optString("id","");
                if(pkg.isEmpty()||repo.isEmpty()||id.isEmpty())continue;
                PackageInfo installed=ReleaseInstaller.installedInfo(context.getPackageManager(),pkg);
                if(installed==null)continue;
                try{
                    JSONObject release=ReleaseInstaller.getLatestReleaseWithApk(repo);
                    if(ReleaseInstaller.findApk(release)==null||!ReleaseInstaller.isNewerRelease(release,installed))continue;
                    String body=release.optString("body","");
                    java.util.regex.Matcher matcher=java.util.regex.Pattern.compile("(?i)versionCode\\s*[:=]\\s*(\\d+)").matcher(body);
                    String remote=matcher.find()?matcher.group(1):release.optString("tag_name","");
                    String key="last_"+id;
                    String previous=prefs.getString(key,"");
                    long previousTime=prefs.getLong(key+"_time",0);
                    if(remote.equals(previous)&&now-previousTime<24L*60*60*1000)continue;
                    int notificationId=8100+(id.hashCode()&0x3fff);
                    Intent open=new Intent(context,MainActivity.class).putExtra("update_app_id",id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    PendingIntent openPage=PendingIntent.getActivity(context,notificationId,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                    Intent start=new Intent(context,MainActivity.class).putExtra("update_app_id",id).putExtra("start_update_app_id",id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    PendingIntent update=PendingIntent.getActivity(context,notificationId+1,start,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                    NotificationCompat.Builder n=new NotificationCompat.Builder(context,CHANNEL)
                        .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(app.optString("name"))
                        .setContentText("القديم: "+installed.versionName+"  •  الجديد: "+ReleaseInstaller.notificationReleaseVersion(release))
                        .setContentIntent(openPage).setAutoCancel(true).setOnlyAlertOnce(true)
                        .addAction(0,"تحديث",update).addAction(0,"فتح",openPage)
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT);
                    NotificationManagerCompat.from(context).notify(notificationId,n.build());
                    prefs.edit().putString(key,remote).putLong(key+"_time",now).apply();
                }catch(Exception ignored){}
            }
            return Result.success();
        }catch(Exception e){return Result.retry();}
    }
    private static PendingIntent dismissIntent(Context context,int notificationId,int request){
        Intent i=new Intent(context,UpdateNotificationReceiver.class).setAction(UpdateNotificationReceiver.ACTION_DISMISS).putExtra("notification_id",notificationId);
        return PendingIntent.getBroadcast(context,request,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private static void createChannel(Context context){
        if(Build.VERSION.SDK_INT>=26){
            NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
            if(manager.getNotificationChannel(CHANNEL)==null)manager.createNotificationChannel(new NotificationChannel(CHANNEL,"تحديثات التطبيقات",NotificationManager.IMPORTANCE_DEFAULT));
        }
    }
    private static String readCatalog(Context context)throws Exception{
        try(InputStream in=context.getAssets().open("apps.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toString("UTF-8");
        }
    }
}
