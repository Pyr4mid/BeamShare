package com.beamshare.app;

/** Shared state between the activity and the service. */
public final class ServerState {

    public static volatile boolean running = false;
    public static volatile int port = 8080;
    public static volatile String error = null;
    /** Which kinds of content the user chose to share, comma separated. */
    public static volatile String cats = "app,music,video,files";

    private ServerState() {
    }

    public static String url(String ip) {
        if (ip == null || ip.isEmpty()) {
            return null;
        }
        return "http://" + ip + ":" + port;
    }
}
