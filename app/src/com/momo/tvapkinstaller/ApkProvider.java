package com.momo.tvapkinstaller;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * 只读提供已上传 APK 的 ContentProvider，供 Android 7.0+ 的系统安装器
 * 通过 content:// URI 读取（file:// 自 7.0 起被禁止跨应用暴露）。
 */
public class ApkProvider extends ContentProvider {

    public static final String AUTHORITY = "com.momo.tvapkinstaller.apks";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (TextUtils.isEmpty(name)) {
            throw new FileNotFoundException("empty name");
        }
        String safe = Storage.sanitizeName(name);
        if (safe == null || !safe.equals(name)) {
            throw new FileNotFoundException("bad name: " + name);
        }
        File dir = Storage.apkDir(getContext());
        File f = new File(dir, safe);
        try {
            String cp = f.getCanonicalPath();
            if (!cp.startsWith(dir.getCanonicalPath() + File.separator)) {
                throw new FileNotFoundException("outside dir");
            }
        } catch (IOException e) {
            throw new FileNotFoundException("canonical failed");
        }
        if (!f.isFile()) {
            throw new FileNotFoundException("not found: " + safe);
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
