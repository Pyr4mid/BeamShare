package com.beamshare.app;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Small helpers that do not touch the Android framework, so they can be tested
 * on a plain JVM: byte streaming, file-name cleaning, Range parsing, JSON
 * escaping and human readable sizes.
 */
public final class Http {

    private Http() {
    }

    public interface Progress {
        void onBytes(long total);
    }

    /** Copies exactly {@code length} bytes. Never buffers the whole body. */
    public static long copyExact(InputStream in, long length, OutputStream out, Progress cb)
            throws IOException {
        byte[] buf = new byte[64 * 1024];
        long remaining = length;
        long done = 0;
        while (remaining > 0) {
            int want = (int) Math.min(buf.length, remaining);
            int n = in.read(buf, 0, want);
            if (n < 0) {
                throw new EOFException("client closed after " + done + " of " + length + " bytes");
            }
            out.write(buf, 0, n);
            remaining -= n;
            done += n;
            if (cb != null) {
                cb.onBytes(done);
            }
        }
        return done;
    }

    /** Strips any path and control characters so a client cannot choose where we write. */
    public static String sanitizeFileName(String raw) {
        String name = raw == null ? "" : raw;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c >= 0x20 && c != 0x7f && c != '"' && c != '*' && c != ':' && c != '<' && c != '>'
                    && c != '?' && c != '|') {
                sb.append(c);
            }
        }
        name = sb.toString().trim();
        while (name.startsWith(".")) {
            name = name.substring(1);
        }
        if (name.isEmpty()) {
            name = "file";
        }
        if (name.length() > 180) {
            int dot = name.lastIndexOf('.');
            String ext = (dot > 0 && name.length() - dot <= 12) ? name.substring(dot) : "";
            name = name.substring(0, 160) + ext;
        }
        return name;
    }

    /** Appends " (1)", " (2)" ... before the extension until the name is free. */
    public static String uniqueName(String name, NameTaken taken) {
        if (!taken.exists(name)) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 10000; i++) {
            String candidate = base + " (" + i + ")" + ext;
            if (!taken.exists(candidate)) {
                return candidate;
            }
        }
        return base + "-" + System.currentTimeMillis() + ext;
    }

    public interface NameTaken {
        boolean exists(String name);
    }

    public static final class Range {
        public final long start;
        public final long end; // inclusive

        public Range(long start, long end) {
            this.start = start;
            this.end = end;
        }

        public long length() {
            return end - start + 1;
        }
    }

    /**
     * Parses a single "bytes=a-b" range. Returns null when the header is absent
     * or unusable, in which case the caller sends the whole file.
     */
    public static Range parseRange(String header, long fileSize) {
        if (header == null || fileSize <= 0) {
            return null;
        }
        String h = header.trim();
        if (!h.startsWith("bytes=")) {
            return null;
        }
        h = h.substring(6).trim();
        int comma = h.indexOf(',');
        if (comma > 0) {
            h = h.substring(0, comma).trim();
        }
        int dash = h.indexOf('-');
        if (dash < 0) {
            return null;
        }
        String a = h.substring(0, dash).trim();
        String b = h.substring(dash + 1).trim();
        try {
            long start;
            long end;
            if (a.isEmpty()) {
                long suffix = Long.parseLong(b);
                if (suffix <= 0) {
                    return null;
                }
                start = Math.max(0, fileSize - suffix);
                end = fileSize - 1;
            } else {
                start = Long.parseLong(a);
                end = b.isEmpty() ? fileSize - 1 : Long.parseLong(b);
                if (end >= fileSize) {
                    end = fileSize - 1;
                }
            }
            if (start > end || start >= fileSize) {
                return null;
            }
            return new Range(start, end);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    public static String humanSize(long bytes) {
        if (bytes < 0) {
            return "?";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.US, "%.0f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }
}
