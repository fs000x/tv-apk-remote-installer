package com.momo.tvapkinstaller;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.io.File;

/**
 * 启动系统安装器。手机网页点击“安装”、电视遥控器菜单都走这里，
 * 保证 Android 4.4 的 file:// 与 Android 7+ 的 content:// 逻辑一致。
 */
public class InstallHelper {

    private static final String APK_MIME = "application/vnd.android.package-archive";

    private InstallHelper() {
    }

    /**
     * 在电视上弹出系统安装界面。
     *
     * @return null 表示已成功拉起安装界面；否则返回错误提示（可直接展示给用户）
     */
    public static String install(Context ctx, File file) {
        if (file == null || !file.isFile()) {
            return "APK 文件不存在或已被删除";
        }
        // Android 8.0+ 需要用户先授予“安装未知应用”权限，未授予时跳转到对应设置页
        if (Build.VERSION.SDK_INT >= 26) {
            PackageManager pm = ctx.getPackageManager();
            if (!pm.canRequestPackageInstalls()) {
                try {
                    Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + ctx.getPackageName()));
                    s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(s);
                } catch (Throwable ignored) {
                }
                return "请先在电视上允许「" + appLabel(ctx) + "」安装未知来源应用";
            }
        }
        try {
            Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            if (Build.VERSION.SDK_INT >= 24) {
                Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/"
                        + Uri.encode(file.getName()));
                i.setDataAndType(uri, APK_MIME);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                // Android 7 以下（海信 4.4.2）：AOSP 安装器只认 file:// scheme。
                // 上传或从手机触发安装前都确保文件全局可读，安装器可直接读取
                Storage.makeWorldReadable(file);
                i.setDataAndType(Uri.fromFile(file), APK_MIME);
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return null;
        } catch (Exception e) {
            return "无法启动安装: " + e.getMessage();
        }
    }

    private static String appLabel(Context ctx) {
        try {
            CharSequence cs = ctx.getApplicationInfo().loadLabel(ctx.getPackageManager());
            if (cs != null && cs.length() > 0) {
                return cs.toString();
            }
        } catch (Throwable ignored) {
        }
        return "APK安装助手";
    }
}
