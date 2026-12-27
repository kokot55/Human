package com.humanai.brainbridge;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.UnknownHostException;
import java.net.SocketTimeoutException;
import javax.net.ssl.SSLException;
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
    private Listener listener;
    private ScheduledFuture<?> pollTask;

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
            postStatus(diagnostic(e));
        }
    }
    void complete(String id, String message, String reply) {
        executor.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("request_id", id); body.put("message", message); body.put("reply", reply);
                request("POST", "/v1/device/complete", body);
                postStatus("Konektor: odpověď odeslána");
            } catch (Exception e) { postStatus("Konektor: odeslání odpovědi selhalo — " + diagnostic(e)); }
        });
    }
    private JSONObject request(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(baseUrl + path).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setUseCaches(false);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
            }
            int code = c.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder response = new StringBuilder();
            if (stream != null) try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                String line; while ((line = reader.readLine()) != null && response.length() < 4096) response.append(line);
            }
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            if (response.length() == 0) throw new IOException("Prázdná odpověď serveru");
            return new JSONObject(response.toString());
        } finally { c.disconnect(); }
    }

    private String diagnostic(Exception e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
        if (cause instanceof UnknownHostException) return "DNS — server nelze najít; zkontroluj internet a adresu.";
        if (cause instanceof SocketTimeoutException) return "timeout — server nebo síť neodpovídá.";
        if (cause instanceof SSLException) return "TLS — chyba zabezpečeného spojení.";
        String message = e.getMessage() == null ? "" : e.getMessage();
        if (message.contains("HTTP 401")) return "HTTP 401 — token zařízení nesouhlasí s DEVICE_TOKEN na Workeru.";
        if (message.contains("HTTP 403")) return "HTTP 403 — přístup byl serverem zakázán.";
        if (message.contains("HTTP 404")) return "HTTP 404 — adresa nebo cesta konektoru není správná.";
        if (message.matches(".*HTTP 5[0-9][0-9].*")) return message + " — chyba serveru Cloudflare.";
        if (e instanceof org.json.JSONException) return "server vrátil neplatný JSON.";
        return "síťová chyba (" + e.getClass().getSimpleName() + ").";
    }
    private void postStatus(String value) { main.post(() -> { if (listener != null) listener.onStatus(value); }); }
}
