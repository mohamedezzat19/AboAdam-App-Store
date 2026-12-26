package com.aboadam.appstore;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import androidx.core.app.NotificationManagerCompat;

public final class UpdateNotificationReceiver extends BroadcastReceiver {
    static final String ACTION_DISMISS="com.aboadam.appstore.DISMISS_UPDATE_NOTIFICATION";
    @Override public void onReceive(Context context,Intent intent){
        if(intent==null||!ACTION_DISMISS.equals(intent.getAction()))return;
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra("notification_id",0));
    }
}
