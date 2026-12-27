package com.momo.tvapkinstaller;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.util.Enumeration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** 前台服务：持有上传 HTTP 服务器，界面退出后仍然可接收手机上传。 */
public class ServerService extends Service {

    public interface UiListener {
        void onServerReady(String url);

        void onApkUploaded(String name);

        void onApkDeleted(String name);

        void onInstallRequested(String name);
    }

    private static volatile ServerService instance;

    private volatile UploadServer server;
    private volatile String url;
    private volatile UiListener ui;
    private final Handler main = new Handler(Looper.getMainLooper());

    public static String getUrl() {
        ServerService s = instance;
        return s == null ? null : s.url;
    }

    public static ServerService getInstance() {
        return instance;
    }

    public void setUiListener(UiListener l) {
        ui = l;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        instance = this;
        startForegroundCompat();
        if (server == null) {
            startServer();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        UploadServer s = server;
        server = null;
        if (s != null) {
            try {
                s.stop();
            } catch (Throwable ignored) {
            }
        }
        instance = null;
        super.onDestroy();
    }

    private void startForegroundCompat() {
        Notification n;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("srv", "上传服务",
                    NotificationManager.IMPORTANCE_MIN);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                    .createNotificationChannel(ch);
            n = new Notification.Builder(this, "srv")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText("等待手机上传 APK")
                    .build();
        } else {
            n = new Notification.Builder(this)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText("等待手机上传 APK")
                    .build();
        }
        startForeground(1, n);
    }

    private void startServer() {
        new Thread(new Runnable() {
            public void run() {
                final String ip = pickIp();
                int port = -1;
                for (int p = 8899; p <= 8918; p++) {
                    try {
                        ServerSocket s = new ServerSocket(p);
                        s.close();
                        port = p;
                        break;
                    } catch (IOException ignored) {
                    }
                }
                if (port < 0) {
                    return;
                }
                try {
                    server = new UploadServer(port, ServerService.this, new UploadServer.Listener() {
                        public void onApkUploaded(final String name) {
                            main.post(new Runnable() {
                                public void run() {
                                    UiListener l = ui;
                                    if (l != null) {
                                        l.onApkUploaded(name);
                                    }
                                }
                            });
                        }

                        public void onApkDeleted(final String name) {
                            main.post(new Runnable() {
                                public void run() {
                                    UiListener l = ui;
                                    if (l != null) {
                                        l.onApkDeleted(name);
                                    }
                                }
                            });
                        }

                        public String onInstallRequested(String name) {
                            return requestInstall(name);
                        }
                    });
                } catch (IOException e) {
                    return;
                }
                url = "http://" + ip + ":" + port;
                main.post(new Runnable() {
                    public void run() {
                        UiListener l = ui;
                        if (l != null) {
                            l.onServerReady(url);
                        }
                    }
                });
            }
        }).start();
    }

    /**
     * 手机网页请求安装：切到主线程拉起系统安装界面，并同步等待启动结果，
     * 让网页能立即知道是“已弹出安装界面”还是具体失败原因。
     */
    private String requestInstall(final String name) {
        final File file = Storage.resolveApk(this, name);
        if (file == null) {
            return "文件不存在或已被删除";
        }
        final String[] result = new String[1];
        final CountDownLatch latch = new CountDownLatch(1);
        main.post(new Runnable() {
            public void run() {
                try {
                    result[0] = InstallHelper.install(ServerService.this, file);
                } catch (Throwable t) {
                    result[0] = "启动安装失败: " + t.getClass().getSimpleName();
                } finally {
                    latch.countDown();
                }
            }
        });
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                return "电视响应超时，请重试";
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "请求已中断";
        }
        if (result[0] == null) {
            main.post(new Runnable() {
                public void run() {
                    UiListener l = ui;
                    if (l != null) {
                        l.onInstallRequested(file.getName());
                    }
                }
            });
        }
        return result[0];
    }

    /** 找一个可用的 IPv4 地址，优先有线网卡（电视多为网线）。 */
    static String pickIp() {
        String eth = null;
        String wifi = null;
        String other = null;
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) {
                        continue;
                    }
                } catch (Exception e) {
                    continue;
                }
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a.isLoopbackAddress()) {
                        continue;
                    }
                    String h = a.getHostAddress();
                    if (h == null || h.indexOf(':') >= 0) {
                        continue; // 只要 IPv4
                    }
                    String nm = ni.getName() == null ? "" : ni.getName();
                    if (nm.startsWith("eth")) {
                        if (eth == null) {
                            eth = h;
                        }
                    } else if (nm.startsWith("wlan")) {
                        if (wifi == null) {
                            wifi = h;
                        }
                    } else if (other == null) {
                        other = h;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (eth != null) {
            return eth;
        }
        if (wifi != null) {
            return wifi;
        }
        if (other != null) {
            return other;
        }
        return "127.0.0.1";
    }
}
