package com.beamshare.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Pick installed apps by name, with their real icons. */
public class AppsActivity extends Activity {

    public static final String EXTRA_SELECTED = "selected";

    private static final class App {
        String pkg;
        String label;
        Drawable icon;
    }

    private final List<App> apps = new ArrayList<>();
    private ListView list;
    private AppAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_apps);

        list = (ListView) findViewById(R.id.appList);
        Button done = (Button) findViewById(R.id.appDone);

        loadApps();

        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);

        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                list.setItemChecked(position, !list.isItemChecked(position));
                adapter.notifyDataSetChanged();
            }
        });

        done.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ArrayList<String> picked = new ArrayList<>();
                for (int i = 0; i < apps.size(); i++) {
                    if (list.isItemChecked(i)) {
                        picked.add(apps.get(i).pkg);
                    }
                }
                Intent data = new Intent();
                data.putStringArrayListExtra(EXTRA_SELECTED, picked);
                setResult(RESULT_OK, data);
                finish();
            }
        });
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> installed;
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            installed = pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0));
        } else {
            installed = pm.getInstalledApplications(0);
        }
        for (ApplicationInfo ai : installed) {
            if (pm.getLaunchIntentForPackage(ai.packageName) == null) {
                continue;
            }
            App a = new App();
            a.pkg = ai.packageName;
            a.label = String.valueOf(ai.loadLabel(pm));
            a.icon = ai.loadIcon(pm);
            apps.add(a);
        }
        Collections.sort(apps, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
    }

    private final class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return apps.size();
        }

        @Override
        public Object getItem(int position) {
            return apps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView;
            if (row == null) {
                row = getLayoutInflater().inflate(R.layout.row_app, parent, false);
            }
            App a = apps.get(position);
            ImageView icon = (ImageView) row.findViewById(R.id.rowIcon);
            TextView label = (TextView) row.findViewById(R.id.rowLabel);
            CheckBox check = (CheckBox) row.findViewById(R.id.rowCheck);
            icon.setImageDrawable(a.icon);
            label.setText(a.label);
            check.setChecked(list.isItemChecked(position));
            return row;
        }
    }
}
