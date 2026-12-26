package com.aboadam.appstore;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.Map;
public final class AboAdamMessagingService extends FirebaseMessagingService {
 private static final String CHANNEL="aboadam_push_updates";
 @Override public void onMessageReceived(RemoteMessage message) {
  Map<String,String> data=message.getData();
  String appId=data.get("app_id"); if(appId==null||appId.isEmpty()) return;
  String appName=data.getOrDefault("app_name","تطبيق AboAdam");
  String version=data.getOrDefault("version","إصدار جديد");
  createChannel(); int id=70000+(appId.hashCode()&0x3fff);
  Intent open=new Intent(this,MainActivity.class).putExtra("update_app_id",appId)
   .putExtra("push_version",version)
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  PendingIntent pending=PendingIntent.getActivity(this,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  NotificationCompat.Builder n=new NotificationCompat.Builder(this,CHANNEL)
   .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("تحديث جديد: "+appName)
   .setContentText("الإصدار المتاح: "+version+" — اضغط لفتح صفحة التحديث")
   .setStyle(new NotificationCompat.BigTextStyle().bigText("يتوفر إصدار جديد من "+appName+" ("+version+"). اضغط لفتح المتجر وعرض الإصدار المثبّت والجديد."))
   .setContentIntent(pending).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH);
  try { NotificationManagerCompat.from(this).notify(id,n.build()); } catch(SecurityException ignored) { }
 }
 private void createChannel() {
  if(Build.VERSION.SDK_INT>=26) {
   NotificationManager m=getSystemService(NotificationManager.class);
   if(m.getNotificationChannel(CHANNEL)==null) m.createNotificationChannel(new NotificationChannel(CHANNEL,"تحديثات AboAdam الفورية",NotificationManager.IMPORTANCE_HIGH));
  }
 }
}
