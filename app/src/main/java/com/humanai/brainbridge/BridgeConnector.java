package com.humanai.brainbridge;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.*;

final class BridgeConnector {
    interface Listener {
        void onStatus(String status);
        void onTask(String id, String message);
    }
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running = false;
    private String baseUrl, token;
    private Listener listener;\n    private ScheduledFuture<?> pollTask;

    synchronized void start(String url, String bearer, Listener callback) {
        stop();
        if (url == null || !url.trim().startsWith("https://") || bearer == null || bearer.trim().isEmpty()) {
            callback.onStatus("Konektor vyžaduje HTTPS adresu a token zařízení.");
            return;
        }
        baseUrl = url.trim().replaceAll("/+$", "");
        token = bearer.trim();
        listener = callback;
        running = true;
        postStatus("Konektor: připojuji…");
        pollTask = executor.scheduleWithFixedDelay(this::poll, 0, 5, TimeUnit.SECONDS);
    }
    synchronized void stop() { running = false; if (pollTask != null) { pollTask.cancel(false); pollTask = null; } }
    void close() { stop(); executor.shutdownNow(); }

    private void poll() {
        if (!running) return;
        try {
            JSONObject result = request("GET", "/v1/device/poll", null);
            postStatus("Konektor: online");
            JSONObject task = result.optJSONObject("task");
            if (task != null) {
                String id = task.optString("id", "");
                String message = task.optString("message", "");
                if (!id.isEmpty() && !message.isEmpty()) main.post(() -> {
                    if (running && listener != null) listener.onTask(id, message);
                });
            }
        } catch (Exception e) {
            postStatus("Konektor: čekám na spojení (" + e.getClass().getSimpleName() + ")");
        }
    }
    void complete(String id, String message, String reply) {
        executor.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("request_id", id); body.put("message", message); body.put("reply", reply);
                request("POST", "/v1/device/complete", body);
                postStatus("Konektor: odpověď odeslána");
            } catch (Exception e) { postStatus("Konektor: odpověď se nepodařilo odeslat"); }
        });
    }
    private JSONObject request(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(baseUrl + path).openConnection();
        c.setRequestMethod(method); c.setConnectTimeout(8000); c.setReadTimeout(12000);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Accept", "application/json");
        if (body != null) {
            c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
        }
        int code = c.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        StringBuilder text = new StringBuilder();
        if (stream != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
            String line; while ((line = r.readLine()) != null) text.append(line);
        }
        c.disconnect();
        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
        return new JSONObject(text.toString());
    }
    private void postStatus(String value) { main.post(() -> { if (listener != null) listener.onStatus(value); }); }
}
