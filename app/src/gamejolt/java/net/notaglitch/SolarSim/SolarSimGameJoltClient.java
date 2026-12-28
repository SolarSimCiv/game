package net.notaglitch.SolarSim;

import org.gamejolt.GameJoltAPI;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Timeout-hardened wrapper around Game Jolt Java API v0.999 ({@link GameJoltAPI}).
 * Preserves the exact v0.999 URL format and MD5 signing while preventing hung sockets
 * and closing HTTP streams cleanly.
 */
final class SolarSimGameJoltClient extends GameJoltAPI {
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 15_000;

    SolarSimGameJoltClient(int gameId, String privateKey) {
        super(gameId, privateKey);
        setVerbose(false);
    }

    @Override
    public String openURLAndGetResponse(String urlString) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.connect();
            try (InputStream stream = connection.getInputStream();
                 BufferedInputStream buff = new BufferedInputStream(stream)) {
                return readAll(buff);
            }
        } catch (IOException e) {
            return "REQUEST_FAILED";
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    @Override
    public String openURLAndGetResponseUsingPost(String urlString, HashMap<String, String> postParams) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            try (OutputStream os = connection.getOutputStream();
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(os, StandardCharsets.UTF_8))) {
                writer.write(encodeParams(postParams));
                writer.flush();
            }
            connection.connect();
            try (InputStream stream = connection.getInputStream();
                 BufferedInputStream buff = new BufferedInputStream(stream)) {
                return readAll(buff);
            }
        } catch (IOException e) {
            return "REQUEST_FAILED";
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readAll(BufferedInputStream buff) throws IOException {
        StringBuilder response = new StringBuilder();
        byte[] buf = new byte[1024];
        int n;
        while ((n = buff.read(buf)) != -1) {
            response.append(new String(buf, 0, n, StandardCharsets.UTF_8));
        }
        return response.toString();
    }

    private static String encodeParams(HashMap<String, String> params) throws IOException {
        if (params == null || params.isEmpty()) return "";
        StringBuilder result = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> pair : params.entrySet()) {
            if (first) first = false;
            else result.append('&');
            result.append(URLEncoder.encode(String.valueOf(pair.getKey()), "UTF-8"));
            result.append('=');
            result.append(URLEncoder.encode(String.valueOf(pair.getValue()), "UTF-8"));
        }
        return result.toString();
    }
}
