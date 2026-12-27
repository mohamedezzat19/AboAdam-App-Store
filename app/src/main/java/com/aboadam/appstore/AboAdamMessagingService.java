package com.aboadam.appstore;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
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

    @Override public void onMessageReceived(RemoteMessage message) {
        Map<String,String> data=message.getData();
        String appId=data.get("app_id");
        if(appId==null||appId.isEmpty())return;
        if(!getSharedPreferences("store_ui",MODE_PRIVATE).getBoolean("update_alerts_enabled",true))return;
        String appName=data.getOrDefault("app_name","تطبيق AboAdam");
        String version=data.getOrDefault("version","إصدار جديد");
        String packageName=data.getOrDefault("package_name","");
        if(packageName.isEmpty())packageName=findPackageName(appId);
        String oldVersion="غير مثبت";
        if(packageName.isEmpty())return;
        try{
            PackageInfo installed;
            if(Build.VERSION.SDK_INT>=33)installed=getPackageManager().getPackageInfo(packageName,PackageManager.PackageInfoFlags.of(0));
            else installed=getPackageManager().getPackageInfo(packageName,0);
            oldVersion=installed.versionName==null?"غير معروف":installed.versionName;
        }catch(Exception notInstalled){return;}

        createChannel();
        int id=70000+(appId.hashCode()&0x3fff);
        Intent open=new Intent(this,MainActivity.class).putExtra("update_app_id",appId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPage=PendingIntent.getActivity(this,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent update=new Intent(this,MainActivity.class).putExtra("update_app_id",appId).putExtra("start_update_app_id",appId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent startUpdate=PendingIntent.getActivity(this,id+1,update,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder n=new NotificationCompat.Builder(this,CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(appName)
                .setContentText("القديم: "+oldVersion+"  •  الجديد: "+version)
                .setContentIntent(openPage).setAutoCancel(true).setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .addAction(0,"تحديث",startUpdate)
                .addAction(0,"فتح",openPage);
        try{NotificationManagerCompat.from(this).notify(id,n.build());}catch(SecurityException ignored){}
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
