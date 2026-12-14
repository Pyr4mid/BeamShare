package com.beamshare.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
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
 * Three steps: what to share, how to connect, then the running server.
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMS = 77;

    private View step1;
    private View step2;
    private View step3;

    private LinearLayout cardApp;
    private LinearLayout cardMusic;
    private LinearLayout cardVideo;
    private LinearLayout cardFiles;
    private LinearLayout cardWifi;
    private LinearLayout cardHotspot;

    private TextView checkApp;
    private TextView checkMusic;
    private TextView checkVideo;
    private TextView checkFiles;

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
    private RadioGroup rgMode;
    private RadioButton rbWifi;
    private RadioButton rbHotspot;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private String shownQr = "";
    private boolean starting = false;
    private int step = 1;

    private boolean selApp;
    private boolean selMusic;
    private boolean selVideo;
    private boolean selFiles;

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

        cardApp = (LinearLayout) findViewById(R.id.cardApp);
        cardMusic = (LinearLayout) findViewById(R.id.cardMusic);
        cardVideo = (LinearLayout) findViewById(R.id.cardVideo);
        cardFiles = (LinearLayout) findViewById(R.id.cardFiles);
        cardWifi = (LinearLayout) findViewById(R.id.cardWifi);
        cardHotspot = (LinearLayout) findViewById(R.id.cardHotspot);

        checkApp = (TextView) findViewById(R.id.checkApp);
        checkMusic = (TextView) findViewById(R.id.checkMusic);
        checkVideo = (TextView) findViewById(R.id.checkVideo);
        checkFiles = (TextView) findViewById(R.id.checkFiles);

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
        rgMode = (RadioGroup) findViewById(R.id.rgMode);
        rbWifi = (RadioButton) findViewById(R.id.rbWifi);
        rbHotspot = (RadioButton) findViewById(R.id.rbHotspot);

        prefs = getSharedPreferences("beamshare", MODE_PRIVATE);
        selApp = prefs.getBoolean("cat_app", false);
        selMusic = prefs.getBoolean("cat_music", false);
        selVideo = prefs.getBoolean("cat_video", false);
        selFiles = prefs.getBoolean("cat_files", true);
        if (!selApp && !selMusic && !selVideo && !selFiles) {
            selFiles = true;
        }
        if (prefs.getBoolean("hotspot", false)) {
            rbHotspot.setChecked(true);
        } else {
            rbWifi.setChecked(true);
        }
        renderSelection();
        ServerState.cats = catsString();

        bindCategory(cardApp, checkApp, 0);
        bindCategory(cardMusic, checkMusic, 1);
        bindCategory(cardVideo, checkVideo, 2);
        bindCategory(cardFiles, checkFiles, 3);

        cardWifi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rbWifi.setChecked(true);
                prefs.edit().putBoolean("hotspot", false).apply();
                shownQr = "";
            }
        });
        cardHotspot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rbHotspot.setChecked(true);
                prefs.edit().putBoolean("hotspot", true).apply();
                shownQr = "";
            }
        });
        rgMode.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                prefs.edit().putBoolean("hotspot", checkedId == R.id.rbHotspot).apply();
                shownQr = "";
            }
        });

        next1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (catsString().isEmpty()) {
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

        showStep(1);
    }

    @Override
    protected void onResume() {
        super.onResume();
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

    // ------------------------------------------------------------- steps

    private void showStep(int n) {
        step = n;
        step1.setVisibility(n == 1 ? View.VISIBLE : View.GONE);
        step2.setVisibility(n == 2 ? View.VISIBLE : View.GONE);
        step3.setVisibility(n == 3 ? View.VISIBLE : View.GONE);
        handler.removeCallbacks(tick);
        if (n == 3) {
            update();
            handler.postDelayed(tick, 1200);
        }
    }

    private void bindCategory(final LinearLayout card, final TextView check, final int which) {
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean now;
                switch (which) {
                    case 0:
                        selApp = !selApp;
                        now = selApp;
                        break;
                    case 1:
                        selMusic = !selMusic;
                        now = selMusic;
                        break;
                    case 2:
                        selVideo = !selVideo;
                        now = selVideo;
                        break;
                    default:
                        selFiles = !selFiles;
                        now = selFiles;
                        break;
                }
                card.setSelected(now);
                check.setVisibility(now ? View.VISIBLE : View.INVISIBLE);
                saveCats();
            }
        });
    }

    private void renderSelection() {
        cardApp.setSelected(selApp);
        cardMusic.setSelected(selMusic);
        cardVideo.setSelected(selVideo);
        cardFiles.setSelected(selFiles);
        checkApp.setVisibility(selApp ? View.VISIBLE : View.INVISIBLE);
        checkMusic.setVisibility(selMusic ? View.VISIBLE : View.INVISIBLE);
        checkVideo.setVisibility(selVideo ? View.VISIBLE : View.INVISIBLE);
        checkFiles.setVisibility(selFiles ? View.VISIBLE : View.INVISIBLE);
    }

    private void saveCats() {
        prefs.edit()
                .putBoolean("cat_app", selApp)
                .putBoolean("cat_music", selMusic)
                .putBoolean("cat_video", selVideo)
                .putBoolean("cat_files", selFiles)
                .apply();
        ServerState.cats = catsString();
    }

    private String catsString() {
        StringBuilder sb = new StringBuilder();
        if (selApp) {
            sb.append("app");
        }
        if (selMusic) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append("music");
        }
        if (selVideo) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append("video");
        }
        if (selFiles) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append("files");
        }
        return sb.toString();
    }

    private String sharingText() {
        StringBuilder sb = new StringBuilder();
        if (selApp) {
            sb.append(getString(R.string.cat_app));
        }
        if (selMusic) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(getString(R.string.cat_music));
        }
        if (selVideo) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(getString(R.string.cat_video));
        }
        if (selFiles) {
            if (sb.length() > 0) {
                sb.append("، ");
            }
            sb.append(getString(R.string.cat_files));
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
            perms.add(Manifest.permission.READ_MEDIA_AUDIO);
            perms.add(Manifest.permission.READ_MEDIA_VIDEO);
            perms.add(Manifest.permission.READ_MEDIA_IMAGES);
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
        ServerState.cats = catsString();
        Intent i = new Intent(this, ServerService.class);
        i.setAction(ServerService.ACTION_START);
        i.putExtra(ServerService.EXTRA_CATS, catsString());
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
        return rbHotspot.isChecked();
    }

    private String currentUrl() {
        List<NetUtils.Addr> addrs = NetUtils.ipv4();
        String ip = NetUtils.pick(addrs, hotspotMode());
        return ServerState.url(ip);
    }

    private void update() {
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
