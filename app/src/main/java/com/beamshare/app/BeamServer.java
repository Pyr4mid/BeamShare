package com.beamshare.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.MediaStore;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import fi.iki.elonen.NanoHTTPD;

/**
 * The HTTP server the other device talks to. Every body is streamed: nothing is
 * ever read whole into memory, so a 2 GB file costs the same memory as a 2 KB one.
 */
public class BeamServer extends NanoHTTPD {

    public static final String VERSION = "1.0";

    private final Context ctx;
    private byte[] indexHtml;

    public BeamServer(Context ctx, int port) {
        super(port);
        this.ctx = ctx.getApplicationContext();
    }

    @Override
    public Response serve(IHTTPSession session) {
        String uri = session.getUri();
        Map<String, String> p = session.getParms();
        try {
            if ("/".equals(uri) || "/index.html".equals(uri)) {
                return html();
            }
            if ("/api/status".equals(uri)) {
                return status();
            }
            if ("/api/list".equals(uri)) {
                return list(p.get("cat"));
            }
            if ("/download".equals(uri)) {
                return download(session, p);
            }
            if ("/upload".equals(uri)) {
                return upload(session);
            }
            return json(Response.Status.NOT_FOUND, "{\"error\":\"not found\"}");
        } catch (Throwable t) {
            return json(Response.Status.INTERNAL_ERROR,
                    "{\"error\":\"" + Http.escapeJson(describe(t)) + "\"}");
        }
    }

    private static String describe(Throwable t) {
        String m = t.getMessage();
        return t.getClass().getSimpleName() + (m == null ? "" : ": " + m);
    }

    // ---------------------------------------------------------------- pages

    private Response html() throws IOException {
        if (indexHtml == null) {
            InputStream in = ctx.getAssets().open("www/index.html");
            ByteArrayOutputStream bos = new ByteArrayOutputStream(32 * 1024);
            byte[] buf = new byte[8 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            in.close();
            indexHtml = bos.toByteArray();
        }
        Response r = newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8",
                new ByteArrayInputStream(indexHtml), indexHtml.length);
        r.addHeader("Cache-Control", "no-store");
        return r;
    }

    private Response json(Response.IStatus status, String body) {
        Response r = newFixedLengthResponse(status, "application/json; charset=utf-8", body);
        r.addHeader("Cache-Control", "no-store");
        return r;
    }

    private Response status() {
        long free = -1;
        try {
            StatFs st = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            free = st.getAvailableBytes();
        } catch (Exception ignored) {
            // some devices refuse StatFs on the root of storage
        }
        String body = "{\"app\":\"BeamShare\",\"version\":\"" + VERSION + "\",\"port\":"
                + getListeningPort() + ",\"free\":" + free + ",\"freeText\":\""
                + Http.humanSize(free) + "\",\"cats\":" + catsJson() + "}";
        return json(Response.Status.OK, body);
    }

    /** The categories the user picked in the app, as a JSON array. */
    private static String catsJson() {
        String cats = ServerState.cats == null ? "" : ServerState.cats;
        StringBuilder sb = new StringBuilder("[");
        for (String c : cats.split(",")) {
            String t = c.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (sb.length() > 1) {
                sb.append(',');
            }
            sb.append('"').append(Http.escapeJson(t)).append('"');
        }
        sb.append(']');
        return sb.toString();
    }

    private Response list(String cat) {
        if (cat == null || cat.isEmpty()) {
            cat = "received";
        }
        MediaRepo.Result res = new MediaRepo.Result();
        if ("received".equals(cat)) {
            res = MediaRepo.list(ctx, cat);
        } else {
            for (Picks.Item it : Picks.byCat(Picks.load(ctx), cat)) {
                MediaRepo.Item row = new MediaRepo.Item();
                row.id = it.uri;
                row.name = it.name;
                row.size = it.size;
                row.mime = it.mime;
                res.items.add(row);
            }
            if (res.items.isEmpty()) {
                res.note = "مفيش عناصر في القسم ده. اختارها من التطبيق الأول.";
            }
        }
        StringBuilder sb = new StringBuilder(1024);
        sb.append("{\"cat\":\"").append(Http.escapeJson(cat)).append("\",\"note\":\"")
                .append(Http.escapeJson(res.note == null ? "" : res.note)).append("\",\"items\":[");
        for (int i = 0; i < res.items.size(); i++) {
            MediaRepo.Item it = res.items.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"id\":\"").append(Http.escapeJson(it.id))
                    .append("\",\"name\":\"").append(Http.escapeJson(it.name))
                    .append("\",\"size\":").append(it.size)
                    .append(",\"sizeText\":\"").append(Http.humanSize(it.size))
                    .append("\",\"mime\":\"").append(Http.escapeJson(it.mime == null ? "" : it.mime))
                    .append("\",\"extra\":\"").append(Http.escapeJson(it.extra == null ? "" : it.extra))
                    .append("\"}");
        }
        sb.append("]}");
        return json(Response.Status.OK, sb.toString());
    }

    // ------------------------------------------------------------ downloads

    private Response download(IHTTPSession session, Map<String, String> p) throws IOException {
        String id = p.get("id");
        if (id == null || id.isEmpty()) {
            return json(Response.Status.BAD_REQUEST, "{\"error\":\"missing id\"}");
        }
        boolean inline = "1".equals(p.get("inline"));
        String range = session.getHeaders().get("range");
        if (id.startsWith("content://")) {
            return downloadContent(Uri.parse(id), range, inline);
        }
        if (id.startsWith("app:")) {
            File apk = apkFor(id.substring(4));
            if (apk == null || !apk.isFile()) {
                return json(Response.Status.NOT_FOUND, "{\"error\":\"app not found\"}");
            }
            if (!apk.canRead()) {
                return json(Response.Status.FORBIDDEN,
                        "{\"error\":\"النظام مش بيسمح للتطبيق يقرأ ملف APK لتطبيق تاني\"}");
            }
            return downloadFile(apk, range, inline);
        }
        File f = allowedFile(id);
        if (f == null || !f.isFile()) {
            return json(Response.Status.NOT_FOUND, "{\"error\":\"file not found\"}");
        }
        return downloadFile(f, range, inline);
    }

    private Response downloadContent(Uri u, String rangeHeader, boolean inline) throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        ParcelFileDescriptor pfd = cr.openFileDescriptor(u, "r");
        if (pfd == null) {
            return json(Response.Status.NOT_FOUND, "{\"error\":\"cannot open\"}");
        }
        long size = pfd.getStatSize();
        String name = displayName(cr, u);
        String mime = cr.getType(u);
        if (mime == null) {
            mime = MediaRepo.mimeOf(name);
        }
        FileInputStream fis = new FileInputStream(pfd.getFileDescriptor());
        Http.Range rng = Http.parseRange(rangeHeader, size);
        long start = rng == null ? 0 : rng.start;
        long len = rng == null ? size : rng.length();
        if (size <= 0) {
            // Some providers do not report a size; send it without a length.
            Response unknown = newChunkedResponse(Response.Status.OK, mime,
                    new BoundedIn(fis, pfd, Long.MAX_VALUE));
            unknown.addHeader("Content-Disposition", disposition(name, inline));
            return unknown;
        }
        if (start > 0) {
            fis.getChannel().position(start);
        }
        return stream(rng, size, mime, name, new BoundedIn(fis, pfd, len), len, inline);
    }

    private Response downloadFile(File f, String rangeHeader, boolean inline) throws IOException {
        long size = f.length();
        Http.Range rng = Http.parseRange(rangeHeader, size);
        long start = rng == null ? 0 : rng.start;
        long len = rng == null ? size : rng.length();
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        raf.seek(start);
        FileInputStream fis = new FileInputStream(raf.getFD());
        return stream(rng, size, MediaRepo.mimeOf(f.getName()), f.getName(),
                new BoundedIn(fis, raf, len), len, inline);
    }

    private Response stream(Http.Range rng, long size, String mime, String name,
                            InputStream body, long len, boolean inline) {
        Response res = newFixedLengthResponse(
                rng == null ? Response.Status.OK : Response.Status.PARTIAL_CONTENT, mime, body, len);
        res.addHeader("Accept-Ranges", "bytes");
        res.addHeader("Content-Disposition", disposition(name, inline));
        res.addHeader("Cache-Control", "no-store");
        if (rng != null) {
            res.addHeader("Content-Range", "bytes " + rng.start + "-" + rng.end + "/" + size);
        }
        return res;
    }

    private static String disposition(String name, boolean inline) {
        String safe = name == null ? "file" : name;
        StringBuilder ascii = new StringBuilder();
        for (int i = 0; i < safe.length(); i++) {
            char c = safe.charAt(i);
            ascii.append(c >= 0x20 && c < 0x7f && c != '"' ? c : '_');
        }
        return (inline ? "inline" : "attachment")
                + "; filename=\"" + ascii + "\"; filename*=UTF-8''" + Uri.encode(safe);
    }

    private String displayName(ContentResolver cr, Uri u) {
        android.database.Cursor c = null;
        try {
            c = cr.query(u, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) {
                    return n;
                }
            }
        } catch (Exception ignored) {
            // fall back to the last path segment
        } finally {
            if (c != null) {
                c.close();
            }
        }
        String last = u.getLastPathSegment();
        return last == null ? "file" : last;
    }

    private File apkFor(String pkg) {
        try {
            ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
            return new File(ai.sourceDir);
        } catch (Exception e) {
            return null;
        }
    }

    /** Only files inside the folders this app owns or the public Download folder. */
    private File allowedFile(String path) {
        try {
            File f = new File(path);
            if (!f.isAbsolute()) {
                return null;
            }
            String canon = f.getCanonicalPath();
            for (File root : allowedRoots()) {
                String r = root.getCanonicalPath();
                if (canon.equals(r) || canon.startsWith(r + File.separator)) {
                    return f;
                }
            }
        } catch (Exception ignored) {
            // fall through to null
        }
        return null;
    }

    private List<File> allowedRoots() {
        List<File> roots = new ArrayList<>();
        try {
            roots.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
        } catch (Exception ignored) {
            // ignore
        }
        try {
            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) {
                roots.add(ext);
            }
        } catch (Exception ignored) {
            // ignore
        }
        return roots;
    }

    // -------------------------------------------------------------- uploads

    private Response upload(IHTTPSession session) throws IOException {
        Method m = session.getMethod();
        if (m != Method.PUT && m != Method.POST) {
            return json(Response.Status.METHOD_NOT_ALLOWED, "{\"error\":\"PUT or POST only\"}");
        }
        Map<String, String> h = session.getHeaders();
        long len = -1;
        String cl = h.get("content-length");
        if (cl != null) {
            try {
                len = Long.parseLong(cl.trim());
            } catch (NumberFormatException ignored) {
                len = -1;
            }
        }
        if (len < 0) {
            return json(Response.Status.BAD_REQUEST, "{\"error\":\"content-length required\"}");
        }

        String raw = h.get("x-file-name");
        String decoded = raw;
        if (raw != null) {
            try {
                decoded = URLDecoder.decode(raw, "UTF-8");
            } catch (Exception ignored) {
                decoded = raw;
            }
        }
        String name = Http.sanitizeFileName(decoded);
        String mime = h.get("x-file-type");
        if (mime == null || mime.trim().isEmpty()) {
            mime = MediaRepo.mimeOf(name);
        }

        final Set<String> taken = MediaRepo.existingReceivedNames(ctx);
        name = Http.uniqueName(name, new Http.NameTaken() {
            @Override
            public boolean exists(String candidate) {
                return taken.contains(candidate.toLowerCase(Locale.US));
            }
        });

        if (Build.VERSION.SDK_INT >= 29) {
            return uploadToMediaStore(session, name, mime, len);
        }
        return uploadToFolder(session, name, len);
    }

    private Response uploadToMediaStore(IHTTPSession session, String name, String mime, long len)
            throws IOException {
        ContentResolver cr = ctx.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/" + MediaRepo.RECEIVED_DIR);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri;
        try {
            uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        } catch (Exception e) {
            return json(Response.Status.INTERNAL_ERROR,
                    "{\"error\":\"" + Http.escapeJson("cannot create file: " + describe(e)) + "\"}");
        }
        if (uri == null) {
            return json(Response.Status.INTERNAL_ERROR, "{\"error\":\"cannot create file\"}");
        }
        OutputStream os = null;
        long copied;
        try {
            os = cr.openOutputStream(uri);
            if (os == null) {
                throw new IOException("cannot open output stream");
            }
            copied = Http.copyExact(session.getInputStream(), len, os, null);
            os.flush();
            os.close();
            os = null;
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, done, null, null);
        } catch (Exception e) {
            if (os != null) {
                try {
                    os.close();
                } catch (Exception ignored) {
                    // ignore
                }
            }
            try {
                cr.delete(uri, null, null);
            } catch (Exception ignored) {
                // ignore
            }
            return json(Response.Status.INTERNAL_ERROR,
                    "{\"error\":\"" + Http.escapeJson(describe(e)) + "\"}");
        }
        return json(Response.Status.OK, savedJson(name, copied));
    }

    private Response uploadToFolder(IHTTPSession session, String name, long len) throws IOException {
        File dir = MediaRepo.receivedDirLegacy();
        if (!dir.exists() && !dir.mkdirs()) {
            return json(Response.Status.INTERNAL_ERROR, "{\"error\":\"cannot create folder\"}");
        }
        File out = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(out);
        long copied;
        try {
            copied = Http.copyExact(session.getInputStream(), len, fos, null);
            fos.getFD().sync();
        } catch (Exception e) {
            try {
                fos.close();
            } catch (Exception ignored) {
                // ignore
            }
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            return json(Response.Status.INTERNAL_ERROR,
                    "{\"error\":\"" + Http.escapeJson(describe(e)) + "\"}");
        }
        fos.close();
        return json(Response.Status.OK, savedJson(name, copied));
    }

    private static String savedJson(String name, long bytes) {
        return "{\"ok\":true,\"name\":\"" + Http.escapeJson(name)
                + "\",\"saved\":\"" + Http.escapeJson("Download/" + MediaRepo.RECEIVED_DIR + "/" + name)
                + "\",\"size\":" + bytes + "}";
    }

    // ---------------------------------------------------------------- utils

    /** Reads at most {@code limit} bytes and closes everything when done. */
    private static final class BoundedIn extends InputStream {
        private final InputStream base;
        private final Closeable extra;
        private long remaining;

        BoundedIn(InputStream base, Closeable extra, long limit) {
            this.base = base;
            this.extra = extra;
            this.remaining = limit;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int b = base.read();
            if (b >= 0) {
                remaining--;
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int n = base.read(b, off, (int) Math.min(len, remaining));
            if (n > 0) {
                remaining -= n;
            }
            return n;
        }

        @Override
        public void close() throws IOException {
            try {
                base.close();
            } finally {
                if (extra != null) {
                    try {
                        extra.close();
                    } catch (Exception ignored) {
                        // ignore
                    }
                }
            }
        }
    }
}
