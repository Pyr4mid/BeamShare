package com.beamshare.app;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/** Finds the phone's IPv4 addresses without touching the Android framework. */
public final class NetUtils {

    private NetUtils() {
    }

    public static final class Addr {
        public final String iface;
        public final String ip;

        public Addr(String iface, String ip) {
            this.iface = iface;
            this.ip = ip;
        }
    }

    public static List<Addr> ipv4() {
        List<Addr> out = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            if (nis == null) {
                return out;
            }
            while (nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) {
                        continue;
                    }
                    for (Enumeration<InetAddress> e = ni.getInetAddresses(); e.hasMoreElements(); ) {
                        InetAddress a = e.nextElement();
                        if (!(a instanceof Inet4Address) || a.isLoopbackAddress() || a.isLinkLocalAddress()) {
                            continue;
                        }
                        out.add(new Addr(ni.getName(), a.getHostAddress()));
                    }
                } catch (Exception ignored) {
                    // a single interface can fail; keep going
                }
            }
        } catch (Exception ignored) {
            // no network at all
        }
        return out;
    }

    public static boolean isHotspotIface(String name) {
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.US);
        return n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap")
                || n.startsWith("wlan1") || n.equals("wl1") || n.startsWith("bridge");
    }

    public static boolean isWifiIface(String name) {
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.US);
        return n.startsWith("wlan") || n.startsWith("eth") || n.startsWith("rndis") || n.startsWith("usb");
    }

    /** Returns the address for the requested mode, or null when that mode has no address. */
    public static String pick(List<Addr> addrs, boolean hotspot) {
        if (addrs == null || addrs.isEmpty()) {
            return null;
        }
        String first = null;
        for (Addr a : addrs) {
            boolean match = hotspot ? isHotspotIface(a.iface) : (isWifiIface(a.iface) && !isHotspotIface(a.iface));
            if (!match) {
                continue;
            }
            if (hotspot && a.ip.startsWith("192.168.43.")) {
                return a.ip;
            }
            if (first == null) {
                first = a.ip;
            }
        }
        return first;
    }

    public static String describe(List<Addr> addrs) {
        StringBuilder sb = new StringBuilder();
        for (Addr a : addrs) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(a.ip).append(" (").append(a.iface).append(")");
        }
        return sb.toString();
    }

    public static List<Addr> unmodifiable(List<Addr> in) {
        return Collections.unmodifiableList(in);
    }
}
