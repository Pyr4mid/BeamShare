package com.beamshare.app;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The files and apps the user actually picked on the phone. These are what the
 * server offers for download, and they survive a restart through the persisted
 * URI permissions plus the list stored in shared preferences.
 */
public final class Picks {

    private static final String PREFS = "beamshare_picks";
    private static final String KEY = "items";
    private static final int MAX_ITEMS = 500;

    public static final class Item {
        public String uri = "";
        public String name = "";
        public String mime = "";
        public long size;

        public String cat() {
            return catOf(uri, mime, name);
        }
    }

    private Picks() {
    }

    public static String catOf(String uri, String mime, String name) {
        if (uri != null && uri.startsWith("app:")) {
            return "app";
        }
        String m = mime == null ? "" : mime.toLowerCase(Locale.US);
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        if (m.startsWith("video/") || n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm")) {
            return "video";
        }
        if (m.startsWith("image/")) {
            return "image";
        }
        if (m.startsWith("audio/")) {
            return "music";
        }
        return "files";
    }

    public static List<Item> load(Context ctx) {
        List<Item> out = new ArrayList<>();
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = p.getString(KEY, "");
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Item it = new Item();
                it.uri = o.optString("uri", "");
                it.name = o.optString("name", "");
                it.mime = o.optString("mime", "");
                it.size = o.optLong("size", 0);
                if (!it.uri.isEmpty()) {
                    out.add(it);
                }
            }
        } catch (Exception ignored) {
            // a corrupt list is better treated as empty
        }
        return out;
    }

    public static void save(Context ctx, List<Item> items) {
        JSONArray arr = new JSONArray();
        for (Item it : items) {
            try {
                JSONObject o = new JSONObject();
                o.put("uri", it.uri);
                o.put("name", it.name);
                o.put("mime", it.mime);
                o.put("size", it.size);
                arr.put(o);
            } catch (Exception ignored) {
                // skip a bad row
            }
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY, arr.toString()).apply();
    }

    /** Adds picked document URIs, keeping a read permission that survives a restart. */
    public static int addUris(Context ctx, List<Uri> uris) {
        List<Item> items = load(ctx);
        Set<String> have = new LinkedHashSet<>();
        for (Item it : items) {
            have.add(it.uri);
        }
        int added = 0;
        for (Uri u : uris) {
            if (u == null || items.size() >= MAX_ITEMS) {
                continue;
            }
            try {
                ctx.getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
                // not every provider offers a persistable grant; the uri still works this session
            }
            if (!have.add(u.toString())) {
                continue;
            }
            Item it = new Item();
            it.uri = u.toString();
            fillMeta(ctx, it, u);
            items.add(it);
            added++;
        }
        save(ctx, items);
        return added;
    }

    public static void addApps(Context ctx, List<String> packages) {
        List<Item> items = load(ctx);
        Set<String> have = new LinkedHashSet<>();
        for (Item it : items) {
            have.add(it.uri);
        }
        for (String pkg : packages) {
            if (pkg == null || items.size() >= MAX_ITEMS) {
                continue;
            }
            String uri = "app:" + pkg;
            if (!have.add(uri)) {
                continue;
            }
            Item it = new Item();
            it.uri = uri;
            it.mime = "application/vnd.android.package-archive";
            try {
                android.content.pm.PackageManager pm = ctx.getPackageManager();
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                it.name = String.valueOf(ai.loadLabel(pm)) + ".apk";
                it.size = new File(ai.sourceDir).length();
            } catch (Exception e) {
                it.name = pkg + ".apk";
            }
            items.add(it);
        }
        save(ctx, items);
    }

    public static void remove(Context ctx, String uri) {
        List<Item> items = load(ctx);
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).uri.equals(uri)) {
                items.remove(i);
            }
        }
        save(ctx, items);
    }

    public static void clear(Context ctx) {
        save(ctx, new ArrayList<Item>());
    }

    private static void fillMeta(Context ctx, Item it, Uri u) {
        ContentResolver cr = ctx.getContentResolver();
        Cursor c = null;
        try {
            c = cr.query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int si = c.getColumnIndex(OpenableColumns.SIZE);
                if (ni >= 0) {
                    it.name = c.getString(ni);
                }
                if (si >= 0 && !c.isNull(si)) {
                    it.size = c.getLong(si);
                }
            }
        } catch (Exception ignored) {
            // fall back to the path segment
        } finally {
            if (c != null) {
                c.close();
            }
        }
        if (it.name == null || it.name.isEmpty()) {
            String last = u.getLastPathSegment();
            it.name = last == null ? "file" : last;
        }
        if (it.mime == null || it.mime.isEmpty()) {
            try {
                it.mime = cr.getType(u);
            } catch (Exception ignored) {
                it.mime = null;
            }
        }
        if (it.mime == null) {
            it.mime = MediaRepo.mimeOf(it.name);
        }
    }

    public static List<Item> byCat(List<Item> all, String cat) {
        List<Item> out = new ArrayList<>();
        for (Item it : all) {
            if (it.cat().equals(cat)) {
                out.add(it);
            }
        }
        return out;
    }

    /** Categories present among the picks, in a stable order. */
    public static String catsCsv(List<Item> all) {
        Set<String> have = new LinkedHashSet<>();
        for (String c : new String[]{"app", "music", "video", "image", "files"}) {
            for (Item it : all) {
                if (it.cat().equals(c)) {
                    have.add(c);
                    break;
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String c : have) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /** How many persisted grants we still hold, for a sanity line in the UI. */
    public static int grantCount(Context ctx) {
        int n = 0;
        try {
            for (UriPermission p : ctx.getContentResolver().getPersistedUriPermissions()) {
                if (p.isReadPermission()) {
                    n++;
                }
            }
        } catch (Exception ignored) {
            // ignore
        }
        return n;
    }
}
