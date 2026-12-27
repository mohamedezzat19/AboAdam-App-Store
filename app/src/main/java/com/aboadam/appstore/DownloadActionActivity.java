package com.aboadam.appstore;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.File;

public final class DownloadActionActivity extends Activity {
    static final String ACTION_INSTALL="com.aboadam.appstore.INSTALL_DOWNLOADED";
    static final String ACTION_DELETE="com.aboadam.appstore.DELETE_DOWNLOADED";
    static final String ACTION_CANCEL="com.aboadam.appstore.CANCEL_DOWNLOAD";
    static final String ACTION_RETRY="com.aboadam.appstore.RETRY_DOWNLOAD";
    private String filePath,packageName,appName;
    private boolean signatureMismatch;
    private boolean waitingForInstaller=false;
    private long expectedVersionCode=-1;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        Intent i=getIntent();String a=i.getAction();
        if(ACTION_CANCEL.equals(a)){
            Intent s=new Intent(this,DownloadService.class);s.setAction(DownloadService.ACTION_CANCEL);startService(s);finish();return;
        }
        if(ACTION_DELETE.equals(a)){
            String path=i.getStringExtra("file");if(path!=null)new File(path).delete();
            androidx.core.app.NotificationManagerCompat.from(this).cancel(DownloadService.NOTIFICATION_ID);finish();return;
        }
        if(ACTION_RETRY.equals(a)){Intent retry=new Intent(this,DownloadService.class);retry.setAction(DownloadService.ACTION_RETRY);if(Build.VERSION.SDK_INT>=26)startForegroundService(retry);else startService(retry);finish();return;}
        filePath=i.getStringExtra("file");packageName=i.getStringExtra("package");appName=i.getStringExtra("name");
        signatureMismatch=i.getBooleanExtra("signature_mismatch",false);
        if(filePath==null){finish();return;}
        if(signatureMismatch){
            new android.app.AlertDialog.Builder(this).setTitle("اختلاف توقيع التطبيق")
                    .setMessage("توقيع النسخة الجديدة مختلف عن توقيع التطبيق المثبّت. لا يستطيع Android تثبيتها كتحديث عادي.\n\nإذا اخترت حذف التطبيق القديم، قد تفقد بياناته وإعداداته. لن يبدأ الحذف إلا بعد موافقتك، وبعدها سيفتح مثبت Android لتثبيت النسخة الجديدة.")
                    .setNegativeButton("الاحتفاظ بالتطبيق القديم",(d,w)->finish())
                    .setNeutralButton("حذف ملف APK", (d,w)->{new File(filePath).delete();androidx.core.app.NotificationManagerCompat.from(this).cancel(DownloadService.NOTIFICATION_ID);finish();})
                    .setPositiveButton("حذف القديم وتثبيت الجديد",(d,w)->uninstallOld())
                    .setOnCancelListener(d->finish()).show();
        }else install();
    }
    @Override protected void onResume(){super.onResume();if(waitingForInstaller){waitingForInstaller=false;if(isInstalledVersion(packageName,expectedVersionCode)){androidx.core.app.NotificationManagerCompat.from(this).cancel(DownloadService.NOTIFICATION_ID);new File(filePath).delete();Toast.makeText(this,"تم تثبيت "+appName+" بنجاح.",Toast.LENGTH_LONG).show();}else{Toast.makeText(this,"لم يكتمل التثبيت. ملف APK ما زال محفوظًا في الإشعار لتجربة التثبيت مرة أخرى.",Toast.LENGTH_LONG).show();}finish();}}
    private boolean isInstalledVersion(String pkg,long version){try{android.content.pm.PackageInfo p=getPackageManager().getPackageInfo(pkg,0);return version<0||p.versionCode>=version;}catch(Exception e){return false;}}
    private void uninstallOld(){
        try{Intent i=new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+packageName));startActivityForResult(i,44);}
        catch(Exception e){Toast.makeText(this,"تعذر فتح شاشة إزالة التطبيق: "+e.getMessage(),Toast.LENGTH_LONG).show();finish();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==44){
            if(!isInstalled(packageName))install();
            else{Toast.makeText(this,"لم تتم إزالة التطبيق القديم؛ لم يتم تثبيت النسخة الجديدة.",Toast.LENGTH_LONG).show();finish();}
        }
    }
    private boolean isInstalled(String pkg){try{getPackageManager().getPackageInfo(pkg,0);return true;}catch(Exception e){return false;}}
    private void install(){
        try{
            File f=new File(filePath);if(!f.exists())throw new IllegalStateException("ملف APK غير موجود.");
            if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
                Toast.makeText(this,"اسمح بالتثبيت من هذا المصدر ثم اضغط تثبيت من الإشعار مرة أخرى.",Toast.LENGTH_LONG).show();finish();return;
            }
            android.content.pm.PackageInfo archive=getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(),0);
            expectedVersionCode=archive==null?-1:archive.versionCode;
            Uri uri=FileProvider.getUriForFile(this,getPackageName()+".files",f);
            Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(i);
            waitingForInstaller=true;
        }catch(Exception e){Toast.makeText(this,"تعذر فتح مثبت أندرويد: "+e.getMessage(),Toast.LENGTH_LONG).show();finish();}
    }
}
