package com.momo.tvapkinstaller;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/** APK 存储目录与文件名处理工具。 */
public class Storage {

    private static File apkDir = null;

    private Storage() {
    }

    /**
     * Android 7+：安装走 content://，APK 放应用私有外部目录即可（免存储权限）。
     * Android 6 以下：安装只认 file://（AOSP 4.4 安装器明确拒绝 content:// scheme）。
     * 很多老电视根本没有外部存储（如海信 VIDAA 4.4.2 无挂载点），所以统一放内部私有目录，
     * 但文件必须是全局可读的（makeWorldReadable），目录链须对其他应用可穿越——
     * 应用数据目录默认 drwxr-x--x（others=--x 可穿越），安装器即可读取，与当贝市场做法一致。
     */
    public static synchronized File apkDir(Context ctx) {
        if (apkDir != null) {
            return apkDir;
        }
        File dir;
        if (Build.VERSION.SDK_INT >= 24) {
            File d = null;
            try {
                File ext = ctx.getExternalFilesDir(null);
                if (ext != null) {
                    d = new File(ext, "apks");
                    if (!d.exists()) {
                        d.mkdirs();
                    }
                    if (!d.isDirectory() || !d.canWrite()) {
                        d = null;
                    }
                }
            } catch (Throwable t) {
                d = null;
            }
            if (d == null) {
                d = new File(ctx.getFilesDir(), "apks");
                if (!d.exists()) {
                    d.mkdirs();
                }
            }
            dir = d;
        } else {
            dir = new File(ctx.getFilesDir(), "apks");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            ensureDirTraversable(ctx);
        }
        apkDir = dir;
        return dir;
    }

    /** Android 6-：把 /data/data/<pkg>/files/apks 整条目录链加上 others 可执行位。 */
    private static void ensureDirTraversable(Context ctx) {
        try {
            File pkg = ctx.getFilesDir().getParentFile();
            if (pkg != null) {
                pkg.setExecutable(true, false);
            }
            ctx.getFilesDir().setExecutable(true, false);
            File dir = new File(ctx.getFilesDir(), "apks");
            if (dir.isDirectory()) {
                dir.setExecutable(true, false);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Android 6-：安装前把 APK 文件设为全局可读（等价 MODE_WORLD_READABLE）。 */
    public static void makeWorldReadable(File f) {
        if (Build.VERSION.SDK_INT >= 24) {
            return;
        }
        try {
            f.setReadable(true, false);
        } catch (Throwable ignored) {
        }
    }

    public static File[] listApks(Context ctx) {
        File[] fs = apkDir(ctx).listFiles();
        if (fs == null) {
            return new File[0];
        }
        Arrays.sort(fs, new Comparator<File>() {
            public int compare(File a, File b) {
                long d = b.lastModified() - a.lastModified();
                return d < 0 ? -1 : (d > 0 ? 1 : 0);
            }
        });
        return fs;
    }

    /**
     * 按上传时保存的文件名定位 APK；文件名必须与清洗后完全一致且位于 APK 目录内，
     * 防止通过 ../ 等路径访问或删除其他文件。找不到返回 null。
     */
    public static File resolveApk(Context ctx, String name) {
        if (name == null) {
            return null;
        }
        String safe = sanitizeName(name);
        if (safe == null || !safe.equals(name)) {
            return null;
        }
        File dir = apkDir(ctx);
        File f = new File(dir, safe);
        try {
            String cp = f.getCanonicalPath();
            if (!cp.startsWith(dir.getCanonicalPath() + File.separator)) {
                return null;
            }
        } catch (Exception e) {
            return null;
        }
        return f.isFile() ? f : null;
    }

    /** 去掉路径部分与非法字符，必须以 .apk 结尾；不合法返回 null。 */
    public static String sanitizeName(String name) {
        if (name == null) {
            return null;
        }
        name = name.trim();
        int i = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (i >= 0) {
            name = name.substring(i + 1);
        }
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < name.length(); k++) {
            char c = name.charAt(k);
            if (c >= 32 && c != '"' && c != '\'' && c != '\\' && c != '?'
                    && c != '*' && c != ':' && c != '<' && c != '>' && c != '|') {
                sb.append(c);
            }
        }
        name = sb.toString().trim();
        if (name.length() == 0) {
            return null;
        }
        if (!name.toLowerCase(Locale.US).endsWith(".apk")) {
            return null;
        }
        if (name.equals(".apk")) {
            return null;
        }
        return name;
    }

    public static File uniqueTarget(Context ctx, String name) {
        File dir = apkDir(ctx);
        File f = new File(dir, name);
        if (!f.exists()) {
            return f;
        }
        String base = name.substring(0, name.length() - 4);
        for (int i = 1; i < 1000; i++) {
            f = new File(dir, base + "(" + i + ").apk");
            if (!f.exists()) {
                return f;
            }
        }
        return new File(dir, base + "_" + System.currentTimeMillis() + ".apk");
    }

    public static String sizeText(long bytes) {
        if (bytes >= 1073741824L) {
            return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
        }
        if (bytes >= 1048576L) {
            return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
        }
        if (bytes >= 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return bytes + " B";
    }

    public static String timeText(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(ms));
    }
}
