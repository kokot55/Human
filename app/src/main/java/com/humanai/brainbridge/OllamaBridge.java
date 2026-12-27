package com.humanai.brainbridge;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local Ollama HTTP client. It sends text only; microphone audio stays on device. */
final class OllamaBridge {
    interface Callback { void onResult(String answer, String error); }
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void generate(String baseUrl, String model, String prompt, Callback callback) {
        IO.execute(() -> {
            String answer = null, error = null;
            HttpURLConnection c = null;
            try {
                if (baseUrl == null || !(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")))
                    throw new IllegalArgumentException("Zadej adresu Ollama serveru, například http://127.0.0.1:11434.");
                if (model == null || model.trim().isEmpty())
                    throw new IllegalArgumentException("Zadej název modelu Ollama, například qwen2.5:0.5b.");
                c = (HttpURLConnection) new URL(baseUrl.trim().replaceAll("/+$", "") + "/api/chat").openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(5000);
                c.setReadTimeout(120000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "system").put("content",
                    "Jsi HUMAN, český offline AI asistent. Odpovídej česky, věcně a přirozeně."));
                messages.put(new JSONObject().put("role", "user").put("content", prompt));
                JSONObject body = new JSONObject().put("model", model.trim())
                    .put("messages", messages).put("stream", false);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int status = c.getResponseCode();
                InputStream stream = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
                StringBuilder raw = new StringBuilder();
                if (stream != null) try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null && raw.length() < 100000) raw.append(line);
                }
                if (status < 200 || status >= 300) {
                    if (status == 404) throw new IllegalStateException("Ollama nezná model. Nejdřív ho stáhni příkazem ollama pull " + model + ".");
                    throw new IllegalStateException("Ollama HTTP " + status + ".");
                }
                JSONObject json = new JSONObject(raw.toString());
                answer = json.optJSONObject("message") == null ? "" : json.optJSONObject("message").optString("content", "");
                if (answer.trim().isEmpty()) throw new IllegalStateException("Ollama vrátila prázdnou odpověď.");
            } catch (Exception ex) {
                error = ex.getMessage() == null ? "Ollama není dostupná." : ex.getMessage();
                if (error.contains("Failed to connect") || error.contains("Connection refused"))
                    error = "Ollama není dostupná na zadané adrese. Spusť server a ověř adresu.";
            } finally {
                if (c != null) c.disconnect();
            }
            final String result = answer, failure = error;
            MAIN.post(() -> callback.onResult(result, failure));
        });
    }

    private OllamaBridge() {}
}
