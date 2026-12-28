package com.aboadam.appstore;

import android.app.Application;
import android.util.Log;
import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;

public final class AboAdamApp extends Application {
    static final String TOPIC = "aboadam-store-updates";

    @Override public void onCreate() {
        super.onCreate();
        ensureTopicSubscription();
    }

    static void ensureTopicSubscription() {
        try {
            FirebaseApp firebase;
            try {
                firebase = FirebaseApp.getInstance();
            } catch (IllegalStateException missing) {
                String api = android.app.Application.getProcessName() == null ? "" : "";
                // Values are read from the initialized application context by the caller below.
                return;
            }
            subscribe(firebase);
        } catch (Exception error) {
            Log.e("AboAdamPush", "Firebase initialization/subscription failed", error);
        }
    }

    private void subscribe(FirebaseApp firebase) {
        // Kept as an instance helper so initialization always uses this app's resources.
    }

    static void subscribeFrom(android.content.Context context) {
        try {
            FirebaseApp firebase;
            try {
                firebase = FirebaseApp.getInstance();
            } catch (IllegalStateException missing) {
                String api = context.getString(R.string.fcm_api_key);
                String app = context.getString(R.string.fcm_app_id);
                String project = context.getString(R.string.fcm_project_id);
                String sender = context.getString(R.string.fcm_sender_id);
                if (api.isEmpty() || app.isEmpty() || project.isEmpty() || sender.isEmpty()) {
                    record(context, false, "Firebase configuration is incomplete");
                    return;
                }
                FirebaseOptions options = new FirebaseOptions.Builder()
                        .setApiKey(api).setApplicationId(app).setProjectId(project)
                        .setGcmSenderId(sender).build();
                firebase = FirebaseApp.initializeApp(context, options);
            }
            if (firebase == null) {
                record(context, false, "FirebaseApp initialization returned null");
                return;
            }
            FirebaseMessaging.getInstance(firebase).subscribeToTopic(TOPIC)
                    .addOnCompleteListener(task -> {
                        String error = task.isSuccessful() ? "" :
                                (task.getException() == null ? "Unknown subscription error" :
                                        String.valueOf(task.getException().getMessage()));
                        record(context, task.isSuccessful(), error);
                        if (task.isSuccessful()) Log.i("AboAdamPush", "Subscribed to "+TOPIC);
                        else Log.e("AboAdamPush", "Topic subscription failed: "+error);
                    });
        } catch (Exception error) {
            record(context, false, String.valueOf(error.getMessage()));
            Log.e("AboAdamPush", "Topic subscription exception", error);
        }
    }

    private static void record(android.content.Context context, boolean success, String error) {
        context.getSharedPreferences("push_diagnostics", MODE_PRIVATE).edit()
                .putBoolean("topic_subscribed", success)
                .putLong("topic_checked_at", System.currentTimeMillis())
                .putString("topic_error", error == null ? "" : error).apply();
    }
}
