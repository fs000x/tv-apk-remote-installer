package com.momo.tvapkinstaller;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.io.File;

/** 列表条目：一个已上传的 APK 文件及其安装状态。 */
public class ApkItem {

    public final File file;
    public final String displayName;
    public final long size;
    public final long time;
    public final String packageName;
    public final String label;
    public final String versionName;
    public boolean installed;

    public ApkItem(Context ctx, File f) {
        file = f;
        String n = f.getName();
        if (n.toLowerCase().endsWith(".apk")) {
            n = n.substring(0, n.length() - 4);
        }
        displayName = n;
        size = f.length();
        time = f.lastModified();

        String pkg = null;
        String ver = null;
        String lbl = null;
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(f.getAbsolutePath(), 0);
            if (pi != null) {
                pkg = pi.packageName;
                ver = pi.versionName;
                ApplicationInfo ai = pi.applicationInfo;
                if (ai != null) {
                    String l = String.valueOf(ai.loadLabel(pm));
                    if (l != null && l.trim().length() > 0) {
                        lbl = l.trim();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        packageName = pkg;
        versionName = ver;
        label = (lbl == null) ? displayName : lbl;
        if (pkg != null) {
            try {
                ctx.getPackageManager().getPackageInfo(pkg, 0);
                installed = true;
            } catch (Exception e) {
                installed = false;
            }
        }
    }
}
