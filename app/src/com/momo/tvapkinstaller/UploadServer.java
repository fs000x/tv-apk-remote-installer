package com.momo.tvapkinstaller;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;

/** 内嵌 HTTP 服务：手机浏览器上传 APK、查看文件列表。 */
public class UploadServer extends NanoHTTPD {

    public interface Listener {
        void onApkUploaded(String fileName);

        void onApkDeleted(String fileName);

        /**
         * 手机网页请求安装 APK。在 HTTP 工作线程调用，实现方需切回主线程拉起系统安装器。
         *
         * @return null 表示已拉起电视端安装界面；否则返回错误提示
         */
        String onInstallRequested(String fileName);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final Context ctx;
    private final Listener listener;
    private final String appVersion;

    public UploadServer(int port, Context ctx, Listener listener) throws IOException {
        super(port);
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
        String v;
        try {
            v = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            v = "1.0";
        }
        this.appVersion = v;
        // NanoHTTPD 默认把请求体写到 java.io.tmpdir，Android 上该目录不可用，重定向到应用缓存目录
        setTempFileManagerFactory(new TempFileManagerFactory() {
            public TempFileManager create() {
                return new CacheTempFileManager();
            }
        });
        start(5000, true);
    }

    @Override
    public Response serve(IHTTPSession session) {
        String uri = session.getUri();
        Method m = session.getMethod();
        if (Method.GET.equals(m) && "/".equals(uri)) {
            return html();
        }
        if (Method.GET.equals(m) && "/list".equals(uri)) {
            return list();
        }
        if (Method.GET.equals(m) && "/installed".equals(uri)) {
            return installed();
        }
        if (Method.GET.equals(m) && "/app".equals(uri)) {
            return serveApp(session);
        }
        if (Method.POST.equals(m) && "/upload".equals(uri)) {
            return upload(session);
        }
        if (Method.POST.equals(m) && "/delete".equals(uri)) {
            return delete(session);
        }
        if (Method.POST.equals(m) && "/install".equals(uri)) {
            return install(session);
        }
        return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain; charset=utf-8",
                "Not Found");
    }

    /** POST /delete?name=xxx：删除电视上已上传的 APK 文件。 */
    private Response delete(IHTTPSession session) {
        String name = queryParam(session, "name");
        File f = Storage.resolveApk(ctx, name);
        if (f == null) {
            return err("文件不存在或已被删除");
        }
        String saved = f.getName();
        if (!f.delete() && f.exists()) {
            return err("删除失败，请稍后重试");
        }
        if (listener != null) {
            listener.onApkDeleted(saved);
        }
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8",
                "{\"ok\":true,\"name\":\"" + jsonEscape(saved) + "\"}");
    }

    /** POST /install?name=xxx：让电视直接弹出系统安装界面。 */
    private Response install(IHTTPSession session) {
        String name = queryParam(session, "name");
        File f = Storage.resolveApk(ctx, name);
        if (f == null) {
            return err("文件不存在或已被删除");
        }
        if (listener == null) {
            return err("服务未就绪，请重启电视端应用");
        }
        String error = listener.onInstallRequested(f.getName());
        if (error != null) {
            return err(error);
        }
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8",
                "{\"ok\":true,\"name\":\"" + jsonEscape(f.getName()) + "\"}");
    }

    private Response html() {
        try {
            InputStream in = ctx.getAssets().open("index.html");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            in.close();
            String html = new String(bos.toByteArray(), UTF8);
            // 注入助手自身版本号到页面
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8",
                    html.replace("%%APP_VERSION%%", appVersion));
        } catch (IOException e) {
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain; charset=utf-8",
                    "index.html missing");
        }
    }

    private Response list() {
        File[] fs = Storage.listApks(ctx);
        PackageManager pm = ctx.getPackageManager();
        SimpleDateFormat tf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < fs.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            String label = null;
            String pkg = null;
            String ver = null;
            try {
                PackageInfo pi = pm.getPackageArchiveInfo(fs[i].getAbsolutePath(), 0);
                if (pi != null) {
                    pkg = pi.packageName;
                    ver = pi.versionName;
                    if (pi.applicationInfo != null) {
                        label = String.valueOf(pi.applicationInfo.loadLabel(pm));
                    }
                }
            } catch (Throwable ignored) {
            }
            sb.append("{\"name\":\"").append(jsonEscape(fs[i].getName()))
              .append("\",\"label\":\"").append(jsonEscape(label == null ? "" : label))
              .append("\",\"pkg\":\"").append(jsonEscape(pkg == null ? "" : pkg))
              .append("\",\"version\":\"").append(jsonEscape(ver == null ? "" : ver))
              .append("\",\"size\":\"").append(Storage.sizeText(fs[i].length()))
              .append("\",\"time\":\"").append(tf.format(new Date(fs[i].lastModified())))
              .append("\"}");
        }
        sb.append(']');
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8",
                sb.toString());
    }

    /** GET /installed：所有已安装应用（含系统应用），dl 表示 APK 是否可读可下载。 */
    private Response installed() {
        PackageManager pm = ctx.getPackageManager();
        List<ApplicationInfo> apps;
        try {
            apps = pm.getInstalledApplications(0);
        } catch (Exception e) {
            return err("获取应用列表失败");
        }
        List<ApplicationInfo> sorted = new ArrayList<ApplicationInfo>(apps);
        Collections.sort(sorted, new Comparator<ApplicationInfo>() {
            public int compare(ApplicationInfo a, ApplicationInfo b) {
                return String.valueOf(a.packageName).compareToIgnoreCase(String.valueOf(b.packageName));
            }
        });
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (ApplicationInfo ai : sorted) {
            String label;
            String version = null;
            try {
                label = String.valueOf(ai.loadLabel(pm));
            } catch (Throwable t) {
                label = ai.packageName;
            }
            try {
                PackageInfo pi = pm.getPackageInfo(ai.packageName, 0);
                version = pi.versionName;
            } catch (Throwable ignored) {
            }
            File apk = new File(ai.sourceDir == null ? "" : ai.sourceDir);
            boolean dl = apk.canRead();
            boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append("{\"pkg\":\"").append(jsonEscape(ai.packageName))
              .append("\",\"label\":\"").append(jsonEscape(label))
              .append("\",\"version\":\"").append(jsonEscape(version == null ? "" : version))
              .append("\",\"system\":").append(system)
              .append(",\"dl\":").append(dl)
              .append(",\"size\":\"").append(Storage.sizeText(apk.length()))
              .append("\"}");
        }
        sb.append(']');
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8",
                sb.toString());
    }

    /** GET /app?pkg=xxx：下载已安装应用的 APK 文件。 */
    private Response serveApp(IHTTPSession session) {
        String pkg = queryParam(session, "pkg");
        if (pkg == null || pkg.length() == 0) {
            return err("缺少 pkg 参数");
        }
        PackageManager pm = ctx.getPackageManager();
        ApplicationInfo ai;
        try {
            ai = pm.getApplicationInfo(pkg, 0);
        } catch (Exception e) {
            return err("应用不存在: " + pkg);
        }
        if (ai.sourceDir == null) {
            return err("无法获取 APK 路径");
        }
        final File apk = new File(ai.sourceDir);
        if (!apk.canRead()) {
            return err("该应用的 APK 不可读（系统应用）");
        }
        try {
            String label;
            try {
                label = String.valueOf(ai.loadLabel(pm));
            } catch (Throwable t) {
                label = pkg;
            }
            String version = null;
            try {
                PackageInfo pi = pm.getPackageInfo(pkg, 0);
                version = pi.versionName;
            } catch (Throwable ignored) {
            }
            FileInputStream in = new FileInputStream(apk);
            Response r = newChunkedResponse(Response.Status.OK,
                    "application/vnd.android.package-archive", in);
            // 下载文件名：APP名_包名_版本号.apk
            String name = filenameSafe(label) + "_" + pkg + "_"
                    + (version == null || version.length() == 0 ? "unknown" : filenameSafe(version))
                    + ".apk";
            String encoded;
            try {
                encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20");
            } catch (Exception e) {
                encoded = pkg + "_" + version + ".apk";
            }
            r.addHeader("Content-Disposition", "attachment; filename=\"" + pkg + ".apk\""
                    + "; filename*=UTF-8''" + encoded);
            return r;
        } catch (Exception e) {
            return err("读取 APK 失败");
        }
    }

    /** 文件名片段清洗：去掉文件系统/HTTP 头不允许的字符，限长。 */
    private static String filenameSafe(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < 60; i++) {
            char c = s.charAt(i);
            if (c < 32 || c == '/' || c == '\\' || c == ':' || c == '*' || c == '?'
                    || c == '"' || c == '\'' || c == '<' || c == '>' || c == '|' || c == '%' || c == ';') {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String out = sb.toString().trim();
        while (out.endsWith(".")) {
            out = out.substring(0, out.length() - 1);
        }
        if (out.length() == 0) {
            return "app";
        }
        return out;
    }

    private static String queryParam(IHTTPSession session, String name) {
        String q = session.getQueryParameterString();
        if (q == null || q.length() == 0) {
            return null;
        }
        String[] pairs = q.split("&");
        for (int i = 0; i < pairs.length; i++) {
            int eq = pairs[i].indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String k = pairs[i].substring(0, eq);
            if (k.equals(name)) {
                String v = pairs[i].substring(eq + 1);
                try {
                    return URLDecoder.decode(v, "UTF-8");
                } catch (Exception e) {
                    return v;
                }
            }
        }
        return null;
    }

    private Response upload(IHTTPSession session) {
        try {
            Map<String, String> files = new HashMap<String, String>();
            // NanoHTTPD 解析 multipart 头部默认用 US-ASCII，会把中文文件名解码成乱码；
            // 浏览器发送的文件名字节是 UTF-8，这里在解析前给请求头补上 charset
            Map<String, String> headers = session.getHeaders();
            String ct = headers.get("content-type");
            if (ct != null && ct.toLowerCase(Locale.US).contains("multipart")
                    && !ct.toLowerCase(Locale.US).contains("charset")) {
                headers.put("content-type", ct + "; charset=UTF-8");
            }
            session.parseBody(files);
            // getParms() 返回快照副本，必须在 parseBody 之后调用才能拿到 multipart 里的文件名
            Map<String, String> parms = session.getParms();

            // 兼容 NanoHTTPD 把临时文件路径 / 原始文件名分别放进两个 map 的行为
            String a = files.get("apk");
            String b = parms == null ? null : parms.get("apk");
            String tmp = null;
            String disp = null;
            if (a != null && new File(a).isFile()) {
                tmp = a;
                disp = b;
            } else if (b != null && new File(b).isFile()) {
                tmp = b;
                disp = a;
            } else {
                tmp = (a != null) ? a : b;
            }
            if (tmp == null) {
                return err("没有找到上传的文件");
            }
            String safe = Storage.sanitizeName(disp);
            if (safe == null) {
                safe = "upload_" + System.currentTimeMillis() + ".apk";
            }
            File src = new File(tmp);
            if (!src.isFile()) {
                return err("上传数据无效");
            }
            File dst = Storage.uniqueTarget(ctx, safe);
            copy(src, dst);
            Storage.makeWorldReadable(dst);
            src.delete();
            String saved = dst.getName();
            if (listener != null) {
                listener.onApkUploaded(saved);
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8",
                    "{\"ok\":true,\"name\":\"" + jsonEscape(saved) + "\"}");
        } catch (Exception e) {
            return err("上传失败: " + e.getClass().getSimpleName());
        }
    }

    private static void copy(File src, File dst) throws IOException {
        FileInputStream in = new FileInputStream(src);
        try {
            FileOutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    private static Response err(String msg) {
        return newFixedLengthResponse(Response.Status.BAD_REQUEST, "application/json; charset=utf-8",
                "{\"ok\":false,\"error\":\"" + jsonEscape(msg) + "\"}");
    }

    private static String jsonEscape(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < 32) {
                sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 请求体临时文件写到应用缓存目录（clear() 在每次请求结束后自动清理）。 */
    private class CacheTempFileManager implements TempFileManager {

        private final List<TempFile> created = new ArrayList<TempFile>();

        public TempFile createTempFile(String hint) throws Exception {
            final File f = File.createTempFile("up_", ".tmp", ctx.getCacheDir());
            TempFile tf = new TempFile() {
                public OutputStream open() throws IOException {
                    return new FileOutputStream(f);
                }

                public String getName() {
                    return f.getAbsolutePath();
                }

                public void delete() {
                    f.delete();
                }
            };
            created.add(tf);
            return tf;
        }

        public void clear() {
            for (TempFile tf : created) {
                try {
                    tf.delete();
                } catch (Exception ignored) {
                }
            }
            created.clear();
        }
    }
}
