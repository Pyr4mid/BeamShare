package com.beamshare.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Three steps: pick the real files or apps to share, pick how to connect, then
 * run the server. The picks are what the browser sees.
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMS = 77;
    private static final int REQ_PICK = 101;
    private static final int REQ_APPS = 102;

    private View step1;
    private View step2;
    private View step3;

    private LinearLayout cardImage;
    private LinearLayout cardMusic;
    private LinearLayout cardVideo;
    private LinearLayout cardFiles;
    private LinearLayout cardApps;
    private LinearLayout cardWifi;
    private LinearLayout cardHotspot;

    private TextView appsCount;
    private TextView tvPicks;
    private TextView tvPicksRun;
    private Button btnClearPicks;

    private TextView tvStatus;
    private TextView tvUrl;
    private TextView tvHint2;
    private TextView tvAlt;
    private TextView tvStorage;
    private TextView tvSharing;

    private ImageView ivQr;
    private Button next1;
    private Button next2;
    private Button back2;
    private Button btnToggle;
    private Button btnCopy;
    private Button btnChange;
    private TextView checkWifi;
    private TextView checkHotspot;
    private TextView stepPill1;
    private TextView stepPill2;
    private TextView stepPill3;
    private View hotspotIntro;
    private View runBlock;
    private Button btnHotspotReady;
    private Button btnBackFromHotspot;
    private int mode;
    private boolean hotspotReady;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private String shownQr = "";
    private boolean starting = false;
    private int step = 1;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (step == 3) {
                update();
                handler.postDelayed(this, 1200);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        step1 = findViewById(R.id.step1);
        step2 = findViewById(R.id.step2);
        step3 = findViewById(R.id.step3);

        cardImage = (LinearLayout) findViewById(R.id.cardImage);
        cardMusic = (LinearLayout) findViewById(R.id.cardMusic);
        cardVideo = (LinearLayout) findViewById(R.id.cardVideo);
        cardFiles = (LinearLayout) findViewById(R.id.cardFiles);
        cardApps = (LinearLayout) findViewById(R.id.cardApps);
        cardWifi = (LinearLayout) findViewById(R.id.cardWifi);
        cardHotspot = (LinearLayout) findViewById(R.id.cardHotspot);

        appsCount = (TextView) findViewById(R.id.appsCount);
        tvPicks = (TextView) findViewById(R.id.tvPicks);
        tvPicksRun = (TextView) findViewById(R.id.tvPicksRun);
        btnClearPicks = (Button) findViewById(R.id.btnClearPicks);

        tvStatus = (TextView) findViewById(R.id.tvStatus);
        tvUrl = (TextView) findViewById(R.id.tvUrl);
        tvHint2 = (TextView) findViewById(R.id.tvHint2);
        tvAlt = (TextView) findViewById(R.id.tvAlt);
        tvStorage = (TextView) findViewById(R.id.tvStorage);
        tvSharing = (TextView) findViewById(R.id.tvSharing);

        ivQr = (ImageView) findViewById(R.id.ivQr);
        next1 = (Button) findViewById(R.id.next1);
        next2 = (Button) findViewById(R.id.next2);
        back2 = (Button) findViewById(R.id.back2);
        btnToggle = (Button) findViewById(R.id.btnToggle);
        btnCopy = (Button) findViewById(R.id.btnCopy);
        btnChange = (Button) findViewById(R.id.btnChange);
        checkWifi = (TextView) findViewById(R.id.checkWifi);
        checkHotspot = (TextView) findViewById(R.id.checkHotspot);
        stepPill1 = (TextView) findViewById(R.id.stepPill1);
        stepPill2 = (TextView) findViewById(R.id.stepPill2);
        stepPill3 = (TextView) findViewById(R.id.stepPill3);
        hotspotIntro = findViewById(R.id.hotspotIntro);
        runBlock = findViewById(R.id.runBlock);
        btnHotspotReady = (Button) findViewById(R.id.btnHotspotReady);
        btnBackFromHotspot = (Button) findViewById(R.id.btnBackFromHotspot);

        prefs = getSharedPreferences("beamshare", MODE_PRIVATE);
        mode = prefs.getInt("mode", 1);
        renderMode();

        cardVideo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPicker("video/*");
            }
        });
        cardMusic.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPicker("audio/*");
            }
        });
        cardFiles.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPicker("*/*");
            }
        });
        cardImage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPicker("image/*");
            }
        });
        cardApps.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, AppsActivity.class), REQ_APPS);
            }
        });
        btnClearPicks.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Picks.clear(MainActivity.this);
                refreshPicks();
            }
        });

        cardWifi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setMode(mode == 1 ? 0 : 1);
            }
        });
        cardHotspot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setMode(mode == 2 ? 0 : 2);
            }
        });
        btnHotspotReady.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hotspotReady = true;
                update();
            }
        });
        btnBackFromHotspot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showStep(2);
            }
        });

        next1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Picks.load(MainActivity.this).isEmpty()) {
                    Toast.makeText(MainActivity.this, R.string.pick_one, Toast.LENGTH_SHORT).show();
                    return;
                }
                showStep(2);
            }
        });
        back2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showStep(1);
            }
        });
        next2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mode == 0) {
                    Toast.makeText(MainActivity.this, R.string.mode_pick_one, Toast.LENGTH_SHORT).show();
                    return;
                }
                hotspotReady = false;
                askPermissionsThenStart();
                showStep(3);
            }
        });
        btnChange.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showStep(1);
            }
        });
        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopServer();
                showStep(1);
            }
        });
        btnCopy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String url = currentUrl();
                if (url == null) {
                    Toast.makeText(MainActivity.this, R.string.no_address, Toast.LENGTH_SHORT).show();
                    return;
                }
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("BeamShare", url));
                    Toast.makeText(MainActivity.this, R.string.copied, Toast.LENGTH_SHORT).show();
                }
            }
        });

        refreshPicks();
        showStep(1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPicks();
        handler.removeCallbacks(tick);
        if (step == 3) {
            handler.post(tick);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    public void onBackPressed() {
        if (step == 3) {
            stopServer();
            showStep(1);
        } else if (step == 2) {
            showStep(1);
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------------ picking

    private void openPicker(String mime) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (ActivityNotFoundException e) {
            Intent g = new Intent(Intent.ACTION_GET_CONTENT);
            g.addCategory(Intent.CATEGORY_OPENABLE);
            g.setType(mime);
            g.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                startActivityForResult(g, REQ_PICK);
            } catch (ActivityNotFoundException e2) {
                Toast.makeText(this, "مفيش تطبيق على الموبايل بيفتح الملفات", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        if (requestCode == REQ_APPS) {
            ArrayList<String> picked = data.getStringArrayListExtra(AppsActivity.EXTRA_SELECTED);
            if (picked != null && !picked.isEmpty()) {
                Picks.addApps(this, picked);
                Toast.makeText(this, getString(R.string.apps_added, picked.size()), Toast.LENGTH_SHORT).show();
            }
            refreshPicks();
            return;
        }
        if (requestCode == REQ_PICK) {
            List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    uris.add(clip.getItemAt(i).getUri());
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            int added = Picks.addUris(this, uris);
            if (added == 0 && !uris.isEmpty()) {
                Toast.makeText(this, "الملفات دي كانت مختارة قبل كده", Toast.LENGTH_SHORT).show();
            }
            refreshPicks();
        }
    }

    private void refreshPicks() {
        List<Picks.Item> items = Picks.load(this);
        ServerState.cats = Picks.catsCsv(items);

        int apps = 0;
        for (Picks.Item it : items) {
            if (it.cat().equals("app")) {
                apps++;
            }
        }
        appsCount.setText(apps > 0 ? String.valueOf(apps) : "");

        if (items.isEmpty()) {
            tvPicks.setText(R.string.picks_empty);
            btnClearPicks.setVisibility(View.GONE);
            tvPicksRun.setText(R.string.picks_empty);
            return;
        }
        btnClearPicks.setVisibility(View.VISIBLE);
        String summary = summary(items);
        tvPicks.setText(summary);
        tvPicksRun.setText(summary);
    }

    private String summary(List<Picks.Item> items) {
        StringBuilder sb = new StringBuilder(getString(R.string.picks_count, items.size()));
        sb.append("\n");
        int shown = 0;
        for (Picks.Item it : items) {
            if (shown >= 8) {
                sb.append(getString(R.string.picks_more, items.size() - 8));
                break;
            }
            if (shown > 0) {
                sb.append("\n");
            }
            sb.append("• ").append(it.name);
            shown++;
        }
        return sb.toString();
    }

    // ------------------------------------------------------------- steps

    private void setMode(int m) {
        mode = m;
        prefs.edit().putInt("mode", m).apply();
        shownQr = "";
        renderMode();
    }

    private void renderMode() {
        cardWifi.setSelected(mode == 1);
        cardHotspot.setSelected(mode == 2);
        checkWifi.setVisibility(mode == 1 ? View.VISIBLE : View.INVISIBLE);
        checkHotspot.setVisibility(mode == 2 ? View.VISIBLE : View.INVISIBLE);
    }

    private void updatePills(int n) {
        stepPill1.setSelected(n == 1);
        stepPill2.setSelected(n == 2);
        stepPill3.setSelected(n == 3);
        stepPill1.setTextColor(getResources().getColor(n == 1 ? R.color.accent : R.color.muted));
        stepPill2.setTextColor(getResources().getColor(n == 2 ? R.color.accent : R.color.muted));
        stepPill3.setTextColor(getResources().getColor(n == 3 ? R.color.accent : R.color.muted));
    }

    private boolean hotspotIfacePresent() {
        for (NetUtils.Addr a : NetUtils.ipv4()) {
            if (NetUtils.isHotspotIface(a.iface)) {
                return true;
            }
        }
        return false;
    }

    private void showStep(int n) {
        step = n;
        updatePills(n);
        step1.setVisibility(n == 1 ? View.VISIBLE : View.GONE);
        step2.setVisibility(n == 2 ? View.VISIBLE : View.GONE);
        step3.setVisibility(n == 3 ? View.VISIBLE : View.GONE);
        handler.removeCallbacks(tick);
        if (n == 3) {
            update();
            handler.postDelayed(tick, 1200);
        }
    }

    private String sharingText() {
        List<Picks.Item> items = Picks.load(this);
        int v = 0;
        int im = 0;
        int mu = 0;
        int ap = 0;
        int fi = 0;
        for (Picks.Item it : items) {
            String c = it.cat();
            if ("video".equals(c)) {
                v++;
            } else if ("image".equals(c)) {
                im++;
            } else if ("music".equals(c)) {
                mu++;
            } else if ("app".equals(c)) {
                ap++;
            } else {
                fi++;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (v > 0) {
            sb.append(v).append(" فيديو");
        }
        if (im > 0) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(im).append(" صورة");
        }
        if (mu > 0) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(mu).append(" أغنية");
        }
        if (ap > 0) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(ap).append(" تطبيق");
        }
        if (fi > 0) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(fi).append(" ملف");
        }
        return sb.toString();
    }

    // ----------------------------------------------------------- actions

    private void askPermissionsThenStart() {
        if (Build.VERSION.SDK_INT < 23) {
            startServer();
            return;
        }
        List<String> missing = new ArrayList<>();
        for (String p : wantedPermissions()) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                missing.add(p);
            }
        }
        if (missing.isEmpty()) {
            startServer();
        } else {
            requestPermissions(missing.toArray(new String[0]), REQ_PERMS);
        }
    }

    private List<String> wantedPermissions() {
        List<String> perms = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (Build.VERSION.SDK_INT <= 28) {
            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        return perms;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMS) {
            startServer();
        }
    }

    private void startServer() {
        starting = true;
        ServerState.error = null;
        ServerState.cats = Picks.catsCsv(Picks.load(this));
        Intent i = new Intent(this, ServerService.class);
        i.setAction(ServerService.ACTION_START);
        i.putExtra(ServerService.EXTRA_CATS, ServerState.cats);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                starting = false;
                if (step == 3) {
                    update();
                }
            }
        }, 900);
    }

    private void stopServer() {
        starting = false;
        Intent i = new Intent(this, ServerService.class);
        i.setAction(ServerService.ACTION_STOP);
        startService(i);
    }

    // ------------------------------------------------------------ render

    private boolean hotspotMode() {
        return mode == 2;
    }

    private String currentUrl() {
        List<NetUtils.Addr> addrs = NetUtils.ipv4();
        String ip = NetUtils.pick(addrs, hotspotMode());
        return ServerState.url(ip);
    }

    private void update() {
        boolean needHotspot = mode == 2 && !hotspotReady && !hotspotIfacePresent();
        hotspotIntro.setVisibility(needHotspot ? View.VISIBLE : View.GONE);
        runBlock.setVisibility(needHotspot ? View.GONE : View.VISIBLE);
        if (needHotspot) {
            return;
        }
        boolean running = ServerState.running;
        List<NetUtils.Addr> addrs = NetUtils.ipv4();
        String ip = NetUtils.pick(addrs, hotspotMode());
        String url = ServerState.url(ip);

        if (running) {
            tvStatus.setText("● " + getString(R.string.status_running));
            tvStatus.setTextColor(getResources().getColor(R.color.accent));
        } else if (starting) {
            tvStatus.setText("● ...");
            tvStatus.setTextColor(getResources().getColor(R.color.muted));
        } else if (ServerState.error != null) {
            tvStatus.setText("● " + ServerState.error);
            tvStatus.setTextColor(getResources().getColor(R.color.danger));
        } else {
            tvStatus.setText("● " + getString(R.string.status_stopped));
            tvStatus.setTextColor(getResources().getColor(R.color.muted));
        }

        if (url != null) {
            tvUrl.setText(url);
            tvHint2.setVisibility(View.GONE);
        } else {
            tvUrl.setText("—");
            tvHint2.setText(getString(R.string.no_address) + "\n" + getString(R.string.no_address_hint));
            tvHint2.setVisibility(View.VISIBLE);
        }

        String all = NetUtils.describe(addrs);
        tvAlt.setText(all.isEmpty() ? "" : "عناوين الجهاز: " + all);
        tvSharing.setText(getString(R.string.sharing, sharingText()));
        tvStorage.setText(getString(R.string.storage, freeSpaceText()));

        if (running && url != null) {
            if (!url.equals(shownQr)) {
                shownQr = url;
                makeQr(url);
            }
        } else {
            shownQr = "";
        }
    }

    private String freeSpaceText() {
        try {
            StatFs st = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            return Http.humanSize(st.getAvailableBytes());
        } catch (Exception e) {
            return "?";
        }
    }

    private void makeQr(final String text) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = qrBitmap(text);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (bmp != null) {
                            ivQr.setImageBitmap(bmp);
                        }
                    }
                });
            }
        }).start();
    }

    private Bitmap qrBitmap(String text) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 1);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512, hints);
            int w = matrix.getWidth();
            int h = matrix.getHeight();
            int[] pixels = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    pixels[y * w + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pixels, 0, w, 0, 0, w, h);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }
}
