package com.beamshare.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.IOException;

import fi.iki.elonen.NanoHTTPD;

/** Keeps the HTTP server alive while the phone screen is off. */
public class ServerService extends Service {

    public static final String ACTION_START = "com.beamshare.app.action.START";
    public static final String ACTION_STOP = "com.beamshare.app.action.STOP";
    public static final String EXTRA_CATS = "cats";

    private static final String CHANNEL_ID = "beamshare_server";
    private static final int NOTIF_ID = 1001;
    private static final int SOCKET_TIMEOUT_MS = 15000;
    private static final int FIRST_PORT = 8080;
    private static final int LAST_PORT = 8090;

    private BeamServer server;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopEverything(true);
            return START_NOT_STICKY;
        }
        startInForeground();
        if (intent != null) {
            String cats = intent.getStringExtra(EXTRA_CATS);
            if (cats != null && !cats.isEmpty()) {
                ServerState.cats = cats;
            }
        }
        startServer();
        return START_NOT_STICKY;
    }

    private void startInForeground() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                        getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        String text = ServerState.running
                ? "شغال على بورت " + ServerState.port
                : getString(R.string.status_stopped);
        b.setContentTitle(getString(R.string.notification_title))
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_notif)
                .setOngoing(true)
                .setContentIntent(pi);
        if (Build.VERSION.SDK_INT >= 21) {
            b.setVisibility(Notification.VISIBILITY_PUBLIC);
        }
        return b.build();
    }

    private void startServer() {
        if (server != null && server.isAlive()) {
            updateNotification();
            return;
        }
        IOException last = null;
        for (int port = FIRST_PORT; port <= LAST_PORT; port++) {
            try {
                BeamServer s = new BeamServer(this, port);
                s.start(SOCKET_TIMEOUT_MS, false);
                server = s;
                ServerState.port = port;
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (server == null) {
            ServerState.running = false;
            ServerState.error = "مش قادر يفتح بورت " + FIRST_PORT + "-" + LAST_PORT
                    + (last == null ? "" : (": " + last.getMessage()));
            updateNotification();
            return;
        }
        ServerState.error = null;
        ServerState.running = true;
        acquireLocks();
        updateNotification();
    }

    private void updateNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildNotification());
            }
        } catch (Exception ignored) {
            // notifications can be blocked; the server keeps running
        }
    }

    @SuppressWarnings("deprecation")
    private void acquireLocks() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BeamShare:server");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire();
            }
        } catch (Exception ignored) {
            // keep going without a wake lock
        }
        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) getApplicationContext()
                        .getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "BeamShare:wifi");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
            }
        } catch (Exception ignored) {
            // keep going without a wifi lock
        }
    }

    private void releaseLocks() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Exception ignored) {
            // ignore
        }
        try {
            if (wifiLock != null && wifiLock.isHeld()) {
                wifiLock.release();
            }
        } catch (Exception ignored) {
            // ignore
        }
    }

    private void stopEverything(boolean stopSelf) {
        if (server != null) {
            try {
                server.stop();
            } catch (Exception ignored) {
                // ignore
            }
            server = null;
        }
        releaseLocks();
        ServerState.running = false;
        ServerState.error = null;
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Exception ignored) {
            // ignore
        }
        if (stopSelf) {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        stopEverything(false);
        super.onDestroy();
    }
}
