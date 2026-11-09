package com.momo.tvapkinstaller;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 已安装应用列表（含系统应用）；手机浏览器可通过 /app?pkg= 下载对应 APK。 */
public class InstalledActivity extends Activity {

    private static class AppEntry {
        Drawable icon;
        String label;
        String pkg;
        String version;
        boolean system;
        boolean dl;
        long size;
    }

    private final List<AppEntry> apps = new ArrayList<AppEntry>();
    private TextView statusText;
    private final Handler handler = new Handler();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_installed);
        ListView list = (ListView) findViewById(R.id.list_installed);
        statusText = (TextView) findViewById(R.id.installed_status);
        list.setAdapter(new AppsAdapter());
        loadApps(list);
    }

    private void loadApps(final ListView list) {
        new Thread(new Runnable() {
            public void run() {
                final List<AppEntry> result = new ArrayList<AppEntry>();
                PackageManager pm = getPackageManager();
                try {
                    List<ApplicationInfo> infos = pm.getInstalledApplications(0);
                    for (ApplicationInfo ai : infos) {
                        AppEntry e = new AppEntry();
                        e.pkg = ai.packageName;
                        try {
                            e.icon = ai.loadIcon(pm);
                        } catch (Throwable t) {
                            e.icon = null;
                        }
                        try {
                            e.label = String.valueOf(ai.loadLabel(pm));
                        } catch (Throwable t) {
                            e.label = ai.packageName;
                        }
                        if (TextUtils.isEmpty(e.label)) {
                            e.label = ai.packageName;
                        }
                        try {
                            PackageInfo pi = pm.getPackageInfo(ai.packageName, 0);
                            e.version = pi.versionName;
                        } catch (Throwable t) {
                            e.version = null;
                        }
                        e.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                        File apk = new File(ai.sourceDir == null ? "" : ai.sourceDir);
                        e.dl = apk.canRead();
                        e.size = apk.length();
                        result.add(e);
                    }
                } catch (Throwable t) {
                    // ignore, show empty
                }
                final Collator collator = Collator.getInstance(Locale.CHINA);
                Collections.sort(result, new Comparator<AppEntry>() {
                    public int compare(AppEntry a, AppEntry b) {
                        return collator.compare(a.label, b.label);
                    }
                });
                handler.post(new Runnable() {
                    public void run() {
                        apps.clear();
                        apps.addAll(result);
                        statusText.setText(getString(R.string.installed_title)
                                + "（共 " + apps.size() + " 个）");
                        ((BaseAdapter) list.getAdapter()).notifyDataSetChanged();
                    }
                });
            }
        }).start();
    }

    private class AppsAdapter extends BaseAdapter {
        public int getCount() {
            return apps.size();
        }

        public Object getItem(int position) {
            return apps.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public android.view.View getView(int position, android.view.View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_installed, parent, false);
            }
            AppEntry e = apps.get(position);
            android.widget.ImageView icon =
                    (android.widget.ImageView) convertView.findViewById(R.id.iicon);
            TextView name = (TextView) convertView.findViewById(R.id.iname);
            TextView pkg = (TextView) convertView.findViewById(R.id.ipkg);
            TextView tag = (TextView) convertView.findViewById(R.id.itag);
            if (e.icon != null) {
                icon.setImageDrawable(e.icon);
            }
            String n = e.label;
            if (!TextUtils.isEmpty(e.version)) {
                n = n + "  v" + e.version;
            }
            name.setText(n);
            pkg.setText(e.pkg);
            if (!e.dl) {
                tag.setText(getString(R.string.system_no_dl));
                tag.setTextColor(0xFF666666);
            } else if (e.system) {
                tag.setText(getString(R.string.system_app));
                tag.setTextColor(0xFFFFB300);
            } else {
                tag.setText(getString(R.string.can_download));
                tag.setTextColor(0xFF4CAF50);
            }
            return convertView;
        }
    }
}
