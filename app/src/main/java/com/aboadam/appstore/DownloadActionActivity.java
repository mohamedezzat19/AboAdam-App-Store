package com.aboadam.appstore;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import org.json.JSONObject;
import androidx.core.content.FileProvider;
import java.io.File;

public final class DownloadActionActivity extends Activity {
    static final String ACTION_INSTALL="com.aboadam.appstore.INSTALL_DOWNLOADED";
    static final String ACTION_DELETE="com.aboadam.appstore.DELETE_DOWNLOADED";
    static final String ACTION_CANCEL="com.aboadam.appstore.CANCEL_DOWNLOAD";
    static final String ACTION_RETRY="com.aboadam.appstore.RETRY_DOWNLOAD";
    static final String ACTION_CHECK_UPDATE="com.aboadam.appstore.CHECK_UPDATE_DIRECT";
    static final String ACTION_CANCEL_TASK="com.aboadam.appstore.CANCEL_DOWNLOAD_TASK";
    static final String ACTION_RETRY_TASK="com.aboadam.appstore.RETRY_DOWNLOAD_TASK";
    private String filePath,packageName,appName;
    private boolean signatureMismatch;
    private boolean waitingForInstaller=false;
    private long expectedVersionCode=-1;
    private String stateKey="download_state";
    private int notificationId=DownloadService.NOTIFICATION_ID;
    private android.content.SharedPreferences statePrefs(){return getSharedPreferences(stateKey,MODE_PRIVATE);}
    private int currentNotificationId(){return notificationId;}

    void showPreparing(){
        android.widget.FrameLayout root=new android.widget.FrameLayout(this);
        root.setBackgroundColor(android.graphics.Color.argb(190,5,12,32));
        android.widget.LinearLayout content=new android.widget.LinearLayout(this);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        content.setGravity(android.view.Gravity.CENTER);
        android.widget.ProgressBar spinner=new android.widget.ProgressBar(this);
        spinner.setIndeterminate(true);
        if(Build.VERSION.SDK_INT>=21)spinner.setIndeterminateTintList(
                android.content.res.ColorStateList.valueOf(android.graphics.Color.rgb(116,190,255)));
        android.widget.LinearLayout.LayoutParams sp=new android.widget.LinearLayout.LayoutParams(dp(48),dp(48));
        content.addView(spinner,sp);
        android.widget.TextView label=new android.widget.TextView(this);
        label.setText("جارٍ التحقق وتجهيز التحديث…");
        label.setTextColor(android.graphics.Color.WHITE);
        label.setTextSize(14);
        label.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams lp=new android.widget.LinearLayout.LayoutParams(-2,-2);
        lp.topMargin=dp(16);
        content.addView(label,lp);
        root.addView(content,new android.widget.FrameLayout.LayoutParams(-1,-1,android.view.Gravity.CENTER));
        setContentView(root);
    }
    private JSONObject findCatalogApp(String appId){
        if(appId==null||appId.isEmpty())return null;
        try(java.io.InputStream in=getAssets().open("apps.json");java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
            org.json.JSONArray apps=new org.json.JSONObject(out.toString("UTF-8")).getJSONArray("apps");
            for(int x=0;x<apps.length();x++){JSONObject app=apps.optJSONObject(x);if(app!=null&&appId.equals(app.optString("id")))return app;}
        }catch(Exception ignored){}
        return null;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        Intent i=getIntent();String a=i.getAction();
        stateKey=i.getStringExtra("state_key");if(stateKey==null||stateKey.isEmpty())stateKey="download_state";
        notificationId=i.getIntExtra("notification_id",DownloadService.NOTIFICATION_ID);
        if(ACTION_CHECK_UPDATE.equals(a)){
            int alertId=i.getIntExtra("notification_id",0);
            androidx.core.app.NotificationManagerCompat alerts=androidx.core.app.NotificationManagerCompat.from(this);
            if(alertId!=0)alerts.cancel(alertId);
            String appId=i.getStringExtra("app_id");
            if(appId!=null&&!appId.isEmpty())alerts.cancel(8100+(appId.hashCode()&0x3fff));
            JSONObject app=findCatalogApp(appId);
            if(app==null){finish();return;}
            showPreparing();
            ReleaseInstaller.checkAndInstall(this,app);
            return;
        }
        if(ACTION_CANCEL_TASK.equals(a)){
            String pkg=i.getStringExtra("package");
            if(pkg!=null)androidx.work.WorkManager.getInstance(getApplicationContext()).cancelUniqueWork(DownloadTaskIds.workName(pkg));
            androidx.core.app.NotificationManagerCompat.from(this).cancel(currentNotificationId());
            finish();return;
        }
        if(ACTION_RETRY_TASK.equals(a)){
            android.content.SharedPreferences p=statePrefs();
            String pkg=p.getString("package",i.getStringExtra("package"));
            String url=p.getString("url",null),repo=p.getString("repository",null);
            if(pkg!=null&&url!=null&&repo!=null){
                androidx.work.Data data=new androidx.work.Data.Builder().putString("url",url)
                    .putString("repository",repo).putString("package",pkg)
                    .putString("name",p.getString("name","تطبيق AboAdam"))
                    .putLong("size",p.getLong("size",-1)).putString("digest",p.getString("digest",""))
                    .putString("signer_sha256",p.getString("signer_sha256","")).build();
                DownloadWorker.enqueue(getApplicationContext(),data);
            }
            finish();return;
        }
        if(ACTION_CANCEL.equals(a)){
            Intent s=new Intent(this,DownloadService.class);s.setAction(DownloadService.ACTION_CANCEL);startService(s);finish();return;
        }
        if(ACTION_DELETE.equals(a)){
            String path=i.getStringExtra("file");
            if(path!=null){
                File file=new File(path);
                if(file.exists())file.delete();
                android.content.SharedPreferences downloadState=statePrefs();
                android.content.SharedPreferences.Editor edit=downloadState.edit();
                if(path.equals(downloadState.getString("apk_path",""))){
                    edit.putBoolean("verified_ready",false)
                            .remove("apk_path")
                            .remove("expected_version_code");
                }
                edit.apply();
            }
            androidx.core.app.NotificationManagerCompat.from(this).cancel(currentNotificationId());
            finish();return;
        }
        if(ACTION_RETRY.equals(a)){Intent retry=new Intent(this,DownloadService.class);retry.setAction(DownloadService.ACTION_RETRY);if(Build.VERSION.SDK_INT>=26)startForegroundService(retry);else startService(retry);finish();return;}
        filePath=i.getStringExtra("file");packageName=i.getStringExtra("package");appName=i.getStringExtra("name");
        signatureMismatch=i.getBooleanExtra("signature_mismatch",false);
        if(filePath==null){finish();return;}
        if(signatureMismatch)showSignatureMismatchDialog();else install();
    }
    @Override protected void onResume(){super.onResume();if(waitingForInstaller){waitingForInstaller=false;new android.os.Handler(getMainLooper()).postDelayed(()->{if(isInstalledVersion(packageName,expectedVersionCode)){statePrefs().edit().putBoolean("verified_ready",false).apply();androidx.core.app.NotificationManagerCompat.from(this).cancel(currentNotificationId());new File(filePath).delete();}finish();},1200);}}
    private boolean isInstalledVersion(String pkg,long version){try{android.content.pm.PackageInfo p=getPackageManager().getPackageInfo(pkg,0);long installed=Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;return version<0||installed>=version;}catch(Exception e){return false;}}
    private int dp(float value){return (int)(value*getResources().getDisplayMetrics().density+.5f);}
    private android.graphics.drawable.GradientDrawable panel(int color,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private android.widget.TextView actionText(String value,int bg,int fg){
        android.widget.TextView v=new android.widget.TextView(this);v.setText(value);v.setTextColor(fg);v.setTextSize(13);
        v.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);v.setGravity(android.view.Gravity.CENTER);
        v.setPadding(dp(8),dp(11),dp(8),dp(11));v.setBackground(panel(bg,13));return v;
    }
    private void showSignatureMismatchDialog(){
        final android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).create();
        android.widget.LinearLayout root=new android.widget.LinearLayout(this);root.setOrientation(1);
        root.setPadding(dp(18),dp(18),dp(18),dp(16));root.setBackground(panel(android.graphics.Color.rgb(248,249,255),22));
        android.widget.TextView icon=new android.widget.TextView(this);icon.setText("!");icon.setTextSize(26);icon.setTextColor(-1);
        icon.setTypeface(null,android.graphics.Typeface.BOLD);icon.setGravity(android.view.Gravity.CENTER);
        icon.setBackground(panel(android.graphics.Color.rgb(190,75,86),30));
        android.widget.LinearLayout.LayoutParams ip=new android.widget.LinearLayout.LayoutParams(dp(52),dp(52));ip.gravity=android.view.Gravity.CENTER_HORIZONTAL;root.addView(icon,ip);
        android.widget.TextView title=new android.widget.TextView(this);title.setText("توقيع مختلف للتطبيق");title.setTextColor(android.graphics.Color.rgb(35,45,70));
        title.setTextSize(19);title.setTypeface(null,android.graphics.Typeface.BOLD);title.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams tp=new android.widget.LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(12);root.addView(title,tp);
        android.widget.TextView message=new android.widget.TextView(this);
        message.setText("النسخة الجديدة موقّعة بمفتاح مختلف، لذلك لا يمكن تثبيتها كتحديث عادي.\\n\\nإذا حذفت النسخة القديمة فقد تفقد بيانات التطبيق وإعداداته. لن يحدث أي حذف قبل موافقتك، وبعدها سيفتح مثبت Android.");
        message.setTextColor(android.graphics.Color.rgb(77,86,108));message.setTextSize(13);message.setGravity(android.view.Gravity.CENTER);
        message.setLineSpacing(dp(4),1f);android.widget.LinearLayout.LayoutParams mp=new android.widget.LinearLayout.LayoutParams(-1,-2);mp.topMargin=dp(10);root.addView(message,mp);
        android.widget.TextView keep=actionText("الاحتفاظ بالتطبيق القديم",android.graphics.Color.rgb(76,103,173),-1);
        android.widget.TextView remove=actionText("حذف القديم وتثبيت الجديد",android.graphics.Color.rgb(190,75,86),-1);
        android.widget.TextView discard=actionText("حذف ملف APK فقط",android.graphics.Color.rgb(232,235,244),android.graphics.Color.rgb(67,76,99));
        android.widget.LinearLayout.LayoutParams kp=new android.widget.LinearLayout.LayoutParams(-1,-2);kp.topMargin=dp(9);root.addView(keep,kp);
        android.widget.LinearLayout.LayoutParams rp=new android.widget.LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(7);root.addView(remove,rp);
        android.widget.LinearLayout.LayoutParams dp2=new android.widget.LinearLayout.LayoutParams(-1,-2);dp2.topMargin=dp(7);root.addView(discard,dp2);
        keep.setOnClickListener(v->{dialog.dismiss();finish();});remove.setOnClickListener(v->{dialog.dismiss();uninstallOld();});
        discard.setOnClickListener(v->{
            new File(filePath).delete();
            android.content.SharedPreferences downloadState=statePrefs();
            if(filePath.equals(downloadState.getString("apk_path",""))){
                downloadState.edit().putBoolean("verified_ready",false)
                        .remove("apk_path").remove("expected_version_code").apply();
            }
            androidx.core.app.NotificationManagerCompat.from(this).cancel(currentNotificationId());
            dialog.dismiss();finish();
        });
        dialog.setView(root);dialog.setCancelable(true);dialog.setOnCancelListener(d->finish());dialog.show();
        if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels*.90f),-2);}
    }

    private void uninstallOld(){
        try{Intent i=new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+packageName));startActivityForResult(i,44);}
        catch(Exception e){finish();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==44){
            if(!isInstalled(packageName))install();
            else{finish();}
        }
    }
    private boolean isInstalled(String pkg){try{getPackageManager().getPackageInfo(pkg,0);return true;}catch(Exception e){return false;}}
    private void install(){
        try{
            File f=new File(filePath);if(!f.exists())throw new IllegalStateException("ملف APK غير موجود.");
            if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
                finish();return;
            }
            android.content.pm.PackageInfo archive=getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(),0);
            expectedVersionCode=archive==null?-1:(Build.VERSION.SDK_INT>=28?archive.getLongVersionCode():archive.versionCode);
            Uri uri=FileProvider.getUriForFile(this,getPackageName()+".files",f);
            Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(i);
            waitingForInstaller=true;
        }catch(Exception e){finish();}
    }
}
