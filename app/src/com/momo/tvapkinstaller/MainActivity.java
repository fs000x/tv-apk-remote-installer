package com.momo.tvapkinstaller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 主界面：显示二维码与网址，列出已上传 APK，用遥控器安装/打开/删除。 */
public class MainActivity extends Activity implements ServerService.UiListener {

    private TextView urlText;
    private TextView statusText;
    private ImageView qrView;
    private ListView listView;
    private final List<ApkItem> items = new ArrayList<ApkItem>();
    private ApkAdapter adapter;
    private final Handler handler = new Handler();
    private int pollCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);
        TextView title = (TextView) findViewById(R.id.title);
        title.setText(getString(R.string.title) + "  v" + appVersion());
        urlText = (TextView) findViewById(R.id.url);
        statusText = (TextView) findViewById(R.id.status);
        qrView = (ImageView) findViewById(R.id.qr);
        listView = (ListView) findViewById(R.id.list);
        listView.setEmptyView(findViewById(R.id.empty));
        adapter = new ApkAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, android.view.View view, int position, long id) {
                showMenu(items.get(position));
            }
        });
        TextView btnInstalled = (TextView) findViewById(R.id.btn_installed);
        btnInstalled.setOnClickListener(new android.view.View.OnClickListener() {
            public void onClick(android.view.View v) {
                startActivity(new Intent(MainActivity.this, InstalledActivity.class));
            }
        });

        statusText.setText("服务启动中...");
        Intent i = new Intent(this, ServerService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        pollUrl();
        refresh();
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void pollUrl() {
        handler.postDelayed(new Runnable() {
            public void run() {
                // 每轮都先尝试注册监听，避免服务先就绪导致漏注册
                ServerService s = ServerService.getInstance();
                if (s != null) {
                    s.setUiListener(MainActivity.this);
                }
                String url = ServerService.getUrl();
                if (url != null) {
                    onServerReady(url);
                    return;
                }
                pollCount++;
                if (pollCount < 60) {
                    handler.postDelayed(this, 250);
                } else {
                    statusText.setText("启动失败，请重启应用");
                }
            }
        }, 250);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ServerService s = ServerService.getInstance();
        if (s != null) {
            s.setUiListener(this);
        }
        refresh();
    }

    @Override
    protected void onStop() {
        ServerService s = ServerService.getInstance();
        if (s != null) {
            s.setUiListener(null);
        }
        super.onStop();
    }

    @Override
    public void onServerReady(final String url) {
        runOnUiThread(new Runnable() {
            public void run() {
                urlText.setText(url);
                statusText.setText("服务运行中");
                statusText.setTextColor(0xFF4CAF50);
                final int px = 560;
                new Thread(new Runnable() {
                    public void run() {
                        final Bitmap bmp = makeQr(url, px);
                        if (bmp == null) {
                            return;
                        }
                        handler.post(new Runnable() {
                            public void run() {
                                qrView.setImageBitmap(bmp);
                            }
                        });
                    }
                }).start();
            }
        });
    }

    @Override
    public void onApkUploaded(final String name) {
        runOnUiThread(new Runnable() {
            public void run() {
                Toast.makeText(MainActivity.this, "手机上传了: " + name, Toast.LENGTH_LONG).show();
                refresh();
            }
        });
    }

    private void refresh() {
        new Thread(new Runnable() {
            public void run() {
                File[] fs = Storage.listApks(MainActivity.this);
                final List<ApkItem> list = new ArrayList<ApkItem>();
                for (File f : fs) {
                    list.add(new ApkItem(MainActivity.this, f));
                }
                handler.post(new Runnable() {
                    public void run() {
                        items.clear();
                        items.addAll(list);
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        }).start();
    }

    private void showMenu(final ApkItem it) {
        List<String> ops = new ArrayList<String>();
        ops.add("安装");
        if (it.installed && it.packageName != null && hasLauncher(it.packageName)) {
            ops.add("打开");
        }
        ops.add("删除文件");
        ops.add("取消");
        final String[] arr = ops.toArray(new String[ops.size()]);
        String title = it.label;
        if (it.versionName != null) {
            title = title + "  v" + it.versionName;
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(arr, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            install(it);
                        } else if ("打开".equals(arr[which])) {
                            launch(it);
                        } else if ("删除文件".equals(arr[which])) {
                            it.file.delete();
                            refresh();
                        }
                    }
                })
                .show();
    }

    private boolean hasLauncher(String pkg) {
        try {
            return getPackageManager().getLaunchIntentForPackage(pkg) != null;
        } catch (Exception e) {
            return false;
        }
    }

    private void install(ApkItem it) {
        try {
            Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            if (Build.VERSION.SDK_INT >= 24) {
                Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/"
                        + Uri.encode(it.file.getName()));
                i.setDataAndType(uri, "application/vnd.android.package-archive");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                // Android 7 以下（海信 4.4.2）：AOSP 安装器只认 file:// scheme。
                // APK 文件已设为全局可读（Storage.makeWorldReadable），安装器可直接读取
                i.setDataAndType(Uri.fromFile(it.file), "application/vnd.android.package-archive");
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "无法启动安装: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void launch(ApkItem it) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(it.packageName);
            if (i == null) {
                Toast.makeText(this, "该应用没有可打开的入口", Toast.LENGTH_SHORT).show();
                return;
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "打开失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private Bitmap makeQr(String text, int px) {
        try {
            Map<EncodeHintType, Object> hints =
                    new EnumMap<EncodeHintType, Object>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 1);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            BitMatrix mx = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, px, px, hints);
            Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < px; y++) {
                for (int x = 0; x < px; x++) {
                    bmp.setPixel(x, y, mx.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
                }
            }
            return bmp;
        } catch (WriterException e) {
            return null;
        }
    }

    private class ApkAdapter extends BaseAdapter {
        public int getCount() {
            return items.size();
        }

        public Object getItem(int position) {
            return items.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public android.view.View getView(int position, android.view.View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_apk, parent, false);
            }
            ApkItem it = items.get(position);
            TextView name = (TextView) convertView.findViewById(R.id.name);
            TextView pkg = (TextView) convertView.findViewById(R.id.pkg);
            TextView meta = (TextView) convertView.findViewById(R.id.meta);
            TextView state = (TextView) convertView.findViewById(R.id.state);
            String n = it.label;
            if (it.versionName != null) {
                n = n + "  v" + it.versionName;
            }
            name.setText(n);
            pkg.setText(it.packageName != null ? it.packageName : "未知包名");
            meta.setText(Storage.sizeText(it.size) + "  ·  " + Storage.timeText(it.time));
            if (it.installed) {
                state.setText("已安装");
                state.setTextColor(0xFF4CAF50);
            } else {
                state.setText("未安装");
                state.setTextColor(0xFF888888);
            }
            return convertView;
        }
    }
}
