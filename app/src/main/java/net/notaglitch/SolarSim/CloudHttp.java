package net.notaglitch.SolarSim;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** One request to solarsim.fun's cloud saves, off the game's thread. The consoles have their own version of this class. */
final class CloudHttp {
    /** tests put their own server here */
    static String address = "https://solarsim.fun/api/cloud-saves";
    private static final int MOST = 9 << 20;

    private volatile int status;
    private volatile byte[] body = new byte[0];

    private CloudHttp() {}

    static CloudHttp start(String method, String path, String token, String json) {
        CloudHttp r = new CloudHttp();
        String url = address + path;
        Thread t = new Thread(() -> {
            try { r.run(method, url, token, json); }
            catch (IOException | RuntimeException e) { r.status = -1; }
        }, "solarsim-cloud-saves");
        t.setDaemon(true);
        t.start();
        return r;
    }

    private void run(String method, String url, String token, String json) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(60000);
            c.setInstanceFollowRedirects(false); // the token is for this address only
            c.setRequestMethod(method);
            c.setRequestProperty("Authorization", "Bearer " + token);
            if (json != null) {
                byte[] out = json.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(out.length);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = c.getOutputStream()) { o.write(out); }
            }
            int code = c.getResponseCode();
            ByteArrayOutputStream in = new ByteArrayOutputStream();
            try (InputStream i = code < 400 ? c.getInputStream() : c.getErrorStream()) {
                byte[] buf = new byte[16384];
                for (int n; i != null && (n = i.read(buf)) > 0; ) {
                    if (in.size() + n > MOST) throw new IOException("Too large");
                    in.write(buf, 0, n);
                }
            }
            body = in.toByteArray();
            status = code; // last: the game looks at this first
        } finally { c.disconnect(); }
    }

    /** 0 while it is on its way, below 0 if there was no answer */
    int status() { return status; }
    byte[] body() { return body; }
    void close() {}
}
