package com.aboadam.appstore;
import android.app.Application;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
public final class AboAdamApp extends Application {
 @Override public void onCreate() {
  super.onCreate();
  try {
   String api=getString(R.string.fcm_api_key), app=getString(R.string.fcm_app_id);
   String project=getString(R.string.fcm_project_id), sender=getString(R.string.fcm_sender_id);
   if(api.isEmpty()||app.isEmpty()||project.isEmpty()||sender.isEmpty()) return;
   FirebaseApp firebase;
   try { firebase=FirebaseApp.getInstance(); }
   catch(IllegalStateException missing) {
    FirebaseOptions options=new FirebaseOptions.Builder().setApiKey(api).setApplicationId(app)
      .setProjectId(project).setGcmSenderId(sender).build();
    firebase=FirebaseApp.initializeApp(this,options);
   }
   if(firebase!=null) FirebaseMessaging.getInstance(firebase).subscribeToTopic("aboadam-store-updates");
  } catch(Exception ignored) { }
 }
}
