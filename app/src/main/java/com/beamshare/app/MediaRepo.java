package com.beamshare.app;

import android.content.ContentUris;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Lists what the phone can offer for download. */
public final class MediaRepo {

    public static final String RECEIVED_DIR = "BeamShare";
    private static final int MAX_ITEMS = 400;

    private MediaRepo() {
    }

    public static final class Item {
        public String id;
        public String name;
        public String mime;
        public String extra;
        public long size;
    }

    public static final class Result {
        public final List<Item> items = new ArrayList<>();
        public String note;
    }

    public static Result list(Context ctx, String cat) {
        Result r = new Result();
        if (cat == null) {
            cat = "received";
        }
        try {
            if ("received".equals(cat)) {
                listReceived(ctx, r);
            } else if ("music".equals(cat)) {
                listMedia(ctx, r, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "artist");
            } else if ("video".equals(cat)) {
                listMedia(ctx, r, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "duration");
            } else if ("image".equals(cat)) {
                listMedia(ctx, r, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null);
            } else if ("document".equals(cat)) {
                listDocuments(ctx, r);
            } else if ("app".equals(cat)) {
                listApps(ctx, r);
            } else {
                r.note = "قسم غير معروف";
            }
        } catch (SecurityException e) {
            r.note = "التطبيق مش عنده صلاحية يقرأ الملفات دي. افتح التطبيق ووافق على الصلاحيات.";
        } catch (Exception e) {
            r.note = "حصل خطأ: " + e.getMessage();
        }
        return r;
    }

    private static void listReceived(Context ctx, Result r) {
        if (Build.VERSION.SDK_INT >= 29) {
            Uri coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            String[] proj = {
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.DATE_ADDED
            };
            String sel = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
            String[] args = {Environment.DIRECTORY_DOWNLOADS + "/" + RECEIVED_DIR + "/%"};
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(coll, proj, sel, args,
                        MediaStore.MediaColumns.DATE_ADDED + " DESC");
                if (c != null) {
                    while (c.moveToNext() && r.items.size() < MAX_ITEMS) {
                        Item it = new Item();
                        long id = c.getLong(0);
                        it.id = ContentUris.withAppendedId(coll, id).toString();
                        it.name = c.getString(1);
                        it.size = c.getLong(2);
                        it.mime = c.getString(3);
                        it.extra = "تم استلامه";
                        r.items.add(it);
                    }
                }
            } finally {
                if (c != null) {
                    c.close();
                }
            }
            if (r.items.isEmpty()) {
                r.note = "لسه مفيش ملفات مستلمة. ارفع ملف من تاب «استلام» وهيظهر هنا.";
            }
        } else {
            File dir = receivedDirLegacy();
            File[] files = dir != null ? dir.listFiles() : null;
            if (files != null) {
                List<File> sorted = new ArrayList<>();
                Collections.addAll(sorted, files);
                Collections.sort(sorted, new Comparator<File>() {
                    @Override
                    public int compare(File a, File b) {
                        return Long.compare(b.lastModified(), a.lastModified());
                    }
                });
                for (File f : sorted) {
                    if (f.isDirectory() || r.items.size() >= MAX_ITEMS) {
                        continue;
                    }
                    Item it = new Item();
                    it.id = f.getAbsolutePath();
                    it.name = f.getName();
                    it.size = f.length();
                    it.mime = mimeOf(f.getName());
                    it.extra = "تم استلامه";
                    r.items.add(it);
                }
            }
            if (r.items.isEmpty()) {
                r.note = "لسه مفيش ملفات مستلمة. ارفع ملف من تاب «استلام» وهيظهر هنا.";
            }
        }
    }

    private static void listMedia(Context ctx, Result r, Uri coll, String extraKind) {
        String[] proj = {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.DATE_ADDED
        };
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(coll, proj, null, null,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC");
            if (c != null) {
                while (c.moveToNext() && r.items.size() < MAX_ITEMS) {
                    Item it = new Item();
                    it.id = ContentUris.withAppendedId(coll, c.getLong(0)).toString();
                    it.name = c.getString(1);
                    it.size = c.getLong(2);
                    it.mime = c.getString(3);
                    if ("artist".equals(extraKind)) {
                        it.extra = "";
                    }
                    r.items.add(it);
                }
            }
        } finally {
            if (c != null) {
                c.close();
            }
        }
        if (r.items.isEmpty()) {
            r.note = "مفيش ملفات هنا، أو الصلاحية مش ممنوحة.";
        }
    }

    private static void listDocuments(Context ctx, Result r) {
        if (Build.VERSION.SDK_INT >= 29) {
            String[] proj = {
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.MIME_TYPE
            };
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj,
                        null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
                if (c != null) {
                    while (c.moveToNext() && r.items.size() < MAX_ITEMS) {
                        Item it = new Item();
                        it.id = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)).toString();
                        it.name = c.getString(1);
                        it.size = c.getLong(2);
                        it.mime = c.getString(3);
                        r.items.add(it);
                    }
                }
            } finally {
                if (c != null) {
                    c.close();
                }
            }
            if (r.items.isEmpty()) {
                r.note = "مفيش ملفات في مجلد التنزيلات.";
            }
        } else {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File[] files = dir != null ? dir.listFiles() : null;
            if (files != null) {
                for (File f : files) {
                    if (f.isDirectory() || r.items.size() >= MAX_ITEMS) {
                        continue;
                    }
                    Item it = new Item();
                    it.id = f.getAbsolutePath();
                    it.name = f.getName();
                    it.size = f.length();
                    it.mime = mimeOf(f.getName());
                    r.items.add(it);
                }
            }
            if (r.items.isEmpty()) {
                r.note = "مفيش ملفات في مجلد التنزيلات.";
            }
        }
    }

    private static void listApps(Context ctx, Result r) {
        PackageManager pm = ctx.getPackageManager();
        List<ApplicationInfo> apps;
        if (Build.VERSION.SDK_INT >= 33) {
            apps = pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0));
        } else {
            apps = pm.getInstalledApplications(0);
        }
        List<Item> tmp = new ArrayList<>();
        for (ApplicationInfo ai : apps) {
            if (tmp.size() >= MAX_ITEMS) {
                break;
            }
            if (pm.getLaunchIntentForPackage(ai.packageName) == null) {
                continue;
            }
            Item it = new Item();
            it.id = "app:" + ai.packageName;
            it.name = String.valueOf(ai.loadLabel(pm));
            it.mime = "application/vnd.android.package-archive";
            File apk = new File(ai.sourceDir);
            it.size = apk.length();
            it.extra = ai.packageName;
            tmp.add(it);
        }
        Collections.sort(tmp, new Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        r.items.addAll(tmp);
        if (r.items.isEmpty()) {
            r.note = "مفيش تطبيقات ظاهرة.";
        }
    }

    public static File receivedDirLegacy() {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                RECEIVED_DIR);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    /** Names already used inside the received folder, so uploads never overwrite. */
    public static Set<String> existingReceivedNames(Context ctx) {
        Set<String> names = new HashSet<>();
        if (Build.VERSION.SDK_INT >= 29) {
            String[] proj = {MediaStore.MediaColumns.DISPLAY_NAME};
            String sel = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
            String[] args = {Environment.DIRECTORY_DOWNLOADS + "/" + RECEIVED_DIR + "/%"};
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, args, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        String n = c.getString(0);
                        if (n != null) {
                            names.add(n.toLowerCase(Locale.US));
                        }
                    }
                }
            } catch (Exception ignored) {
                // fall through with an empty set
            } finally {
                if (c != null) {
                    c.close();
                }
            }
        } else {
            File[] files = receivedDirLegacy().listFiles();
            if (files != null) {
                for (File f : files) {
                    names.add(f.getName().toLowerCase(Locale.US));
                }
            }
        }
        return names;
    }

    public static String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        if (n.endsWith(".mp4") || n.endsWith(".m4v")) {
            return "video/mp4";
        }
        if (n.endsWith(".mkv")) {
            return "video/x-matroska";
        }
        if (n.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (n.endsWith(".m4a")) {
            return "audio/mp4";
        }
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (n.endsWith(".png")) {
            return "image/png";
        }
        if (n.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (n.endsWith(".apk")) {
            return "application/vnd.android.package-archive";
        }
        if (n.endsWith(".zip")) {
            return "application/zip";
        }
        return "application/octet-stream";
    }
}
