package com.aboadam.appstore;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Map;

public final class AboAdamMessagingService extends FirebaseMessagingService {
    private static final String CHANNEL="aboadam_push_updates";
    private static final String TAG="AboAdamPush";

    @Override public void onNewToken(String token) {
        super.onNewToken(token);
        Log.i(TAG,"FCM token refreshed; refreshing topic subscription");
        AboAdamApp.subscribeFrom(this);
    }

    @Override public void onMessageReceived(RemoteMessage message) {
        Map<String,String> data=message.getData();
        String appId=data.get("app_id");
        String appName=data.getOrDefault("app_name","تطبيق AboAdam");
        String version=data.getOrDefault("version","إصدار جديد");
        android.content.SharedPreferences diagnostics=getSharedPreferences("push_diagnostics",MODE_PRIVATE);
        diagnostics.edit().putLong("last_message_at",System.currentTimeMillis())
                .putString("last_app_id",appId==null?"":appId)
                .putString("last_app_name",appName).putString("last_version",version)
                .putString("last_status","received").apply();
        Log.i(TAG,"FCM message received: app_id="+appId+", version="+version);
        if(appId==null||appId.isEmpty()){recordStatus("ignored_missing_app_id");return;}
        if(!getSharedPreferences("store_ui",MODE_PRIVATE).getBoolean("update_alerts_enabled",true)){
            recordStatus("blocked_by_store_setting");return;
        }
        String packageName=data.getOrDefault("package_name","");
        if(packageName.isEmpty())packageName=findPackageName(appId);
        if(packageName.isEmpty()){recordStatus("ignored_missing_package");return;}
        String oldVersion="غير مثبت";
        try{
            PackageInfo installed;
            if(Build.VERSION.SDK_INT>=33)installed=getPackageManager().getPackageInfo(packageName,PackageManager.PackageInfoFlags.of(0));
            else installed=getPackageManager().getPackageInfo(packageName,0);
            oldVersion=installed.versionName==null?"غير معروف":installed.versionName;
        }catch(Exception notInstalled){recordStatus("ignored_app_not_installed");return;}

        createChannel();
        if(!NotificationManagerCompat.from(this).areNotificationsEnabled()){
            recordStatus("blocked_android_notifications_disabled");return;
        }
        if(Build.VERSION.SDK_INT>=26){
            NotificationManager manager=getSystemService(NotificationManager.class);
            NotificationChannel channel=manager==null?null:manager.getNotificationChannel(CHANNEL);
            if(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE){
                recordStatus("blocked_update_channel_disabled");return;
            }
        }
        int id=70000+(appId.hashCode()&0x3fff);
        Intent open=new Intent(this,MainActivity.class).putExtra("update_app_id",appId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPage=PendingIntent.getActivity(this,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent update=new Intent(this,DownloadActionActivity.class)
                .setAction(DownloadActionActivity.ACTION_CHECK_UPDATE)
                .putExtra("app_id",appId)
                .putExtra("notification_id",id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent startUpdate=PendingIntent.getActivity(this,id+1,update,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder n=new NotificationCompat.Builder(this,CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(appName)
                .setContentText("القديم: "+oldVersion+"  •  الجديد: "+version)
                .setContentIntent(openPage).setAutoCancel(true).setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .addAction(0,"تحديث",startUpdate)
                .addAction(0,"فتح",openPage);
        try{
            NotificationManagerCompat.from(this).notify(id,n.build());
            recordStatus("notification_posted");
            Log.i(TAG,"Update notification posted for "+appId);
        }catch(SecurityException error){
            recordStatus("blocked_notification_security_exception");
            Log.e(TAG,"Unable to post update notification",error);
        }
    }

    private void recordStatus(String status){
        getSharedPreferences("push_diagnostics",MODE_PRIVATE).edit()
                .putString("last_status",status).apply();
        Log.i(TAG,"Push handling status: "+status);
    }

    private String findPackageName(String appId){
        try(InputStream in=getAssets().open("apps.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[4096];int count;while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
            JSONArray apps=new JSONObject(out.toString("UTF-8")).getJSONArray("apps");
            for(int i=0;i<apps.length();i++){
                JSONObject app=apps.optJSONObject(i);
                if(app!=null&&appId.equals(app.optString("id")))return app.optString("packageName","");
            }
        }catch(Exception ignored){}
        return "";
    }

    private void createChannel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationManager manager=getSystemService(NotificationManager.class);
            if(manager.getNotificationChannel(CHANNEL)==null)
                manager.createNotificationChannel(new NotificationChannel(CHANNEL,"تحديثات AboAdam",NotificationManager.IMPORTANCE_DEFAULT));
        }
    }
}
