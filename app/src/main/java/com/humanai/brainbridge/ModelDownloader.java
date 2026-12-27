package com.humanai.brainbridge;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Downloads and verifies the default GGUF model into app-private storage. */
final class ModelDownloader {
    interface Callback { void onProgress(String status); void onComplete(Uri modelUri, String error); }

    private static final String MODEL_URL =
        "https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/d71b21e09fe053c278d73092a855b8a99684693a/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf";
    private static final String EXPECTED_SHA256 =
        "6eb923e7d26e9cea28811e1a8e852009b21242fb157b26149d3b188f3a8c8653";
    private static final long EXPECTED_BYTES = 398L * 1024L * 1024L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void download(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            File dir = new File(app.getFilesDir(), "models");
            File target = new File(dir, "Qwen2.5-0.5B-Instruct-Q4_K_M.gguf");
            File part = new File(dir, target.getName() + ".part");
            HttpURLConnection connection = null;
            String error = null;
            Uri result = null;
            try {
                if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Nelze vytvořit úložiště modelů.");
                long free = new StatFs(app.getFilesDir().getAbsolutePath()).getAvailableBytes();
                if (free < EXPECTED_BYTES + 256L * 1024L * 1024L)
                    throw new IllegalStateException("Nedostatek volného místa. Je potřeba přibližně 654 MB volného prostoru.");
                connection = (HttpURLConnection) new URL(MODEL_URL).openConnection();
                connection.setInstanceFollowRedirects(true);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(120000);
                connection.setRequestProperty("User-Agent", "HUMAN-AI-Android/1.0");
                int code = connection.getResponseCode();
                if (code < 200 || code >= 300) throw new IllegalStateException("Stažení modelu selhalo: HTTP " + code);
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long total = 0;
                byte[] buffer = new byte[128 * 1024];
                try (InputStream in = connection.getInputStream();
                     FileOutputStream out = new FileOutputStream(part)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        total += n;
                        if (total > 700L * 1024L * 1024L) throw new IllegalStateException("Stažený soubor překročil bezpečnostní limit.");
                        digest.update(buffer, 0, n);
                        out.write(buffer, 0, n);
                    }
                    out.getFD().sync();
                }
                if (total < 300L * 1024L * 1024L) throw new IllegalStateException("Stažený soubor je neúplný.");
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest()) hex.append(String.format(Locale.US, "%02x", b & 0xff));
                if (!EXPECTED_SHA256.equals(hex.toString()))
                    throw new IllegalStateException("Kontrola SHA-256 selhala. Soubor byl odmítnut.");
                if (!part.renameTo(target)) {
                    if (target.exists()) target.delete();
                    if (!part.renameTo(target)) throw new IllegalStateException("Nelze uložit ověřený model.");
                }
                result = Uri.fromFile(target);
            } catch (Exception e) {
                error = e.getMessage() == null ? "Stažení modelu se nezdařilo." : e.getMessage();
                part.delete();
            } finally {
                if (connection != null) connection.disconnect();
            }
            final Uri uri = result;
            final String failure = error;
            MAIN.post(() -> callback.onComplete(uri, failure));
        });
    }

    private ModelDownloader() {}
}
