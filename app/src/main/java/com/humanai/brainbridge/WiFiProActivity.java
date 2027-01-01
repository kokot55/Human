package com.humanai.brainbridge;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Defensive Wi-Fi reconnaissance screen. Uses Android's public Wi-Fi scan API;
 * it does not attempt authentication bypass, password recovery, or decryption.
 */
public final class WiFiProActivity extends Activity {
    private static final int REQUEST_WIFI_PERMISSIONS = 810;
    private static final int BG = 0xFF101318, PANEL = 0xFF1A2029;
    private static final int BLUE = 0xFF48B7FF, WHITE = 0xFFF4F7FB, MUTED = 0xFFABB5C2;
    private LinearLayout results;
    private WifiManager wifi;
    private boolean receiverRegistered;

    private final BroadcastReceiver scanReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(intent.getAction())) {
                renderResults(wifi.getScanResults());
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        buildUi();
        IntentFilter filter = new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(scanReceiver, filter);
        receiverRegistered = true;
        requestScan();
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(4, 7, 4, 7);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    private Button makeButton(String value) {
        Button b = new Button(this);
        b.setText(value);
        b.setAllCaps(false);
        b.setTextColor(WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PANEL));
        return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16, 12, 16, 12);
        root.setBackgroundColor(BG);
        setContentView(root);

        root.addView(label("HUMAN WiFi Scanner PRO", 22, WHITE, true));
        root.addView(label("RECON • Wi-Fi okolí • bezpečnostní inventura", 13, BLUE, true));

        Button scan = makeButton("Spustit Wi-Fi scan");
        root.addView(scan);
        scan.setOnClickListener(v -> requestScan());

        Button settings = makeButton("Otevřít nastavení Wi-Fi");
        root.addView(settings);
        settings.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)));

        ScrollView scroll = new ScrollView(this);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        addCard("Rozsah", "Zobrazeny jsou pouze informace, které poskytne Android Wi-Fi API. Aplikace neobchází přístupové údaje ani se nepřipojuje k cizím sítím.");
    }

    private void requestScan() {
        if (wifi == null) {
            addCard("Chyba", "Wi-Fi služba není na tomto zařízení dostupná.");
            return;
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_WIFI_PERMISSIONS);
            return;
        }
        if (!wifi.isWifiEnabled()) {
            addCard("Wi-Fi je vypnutá", "Zapni Wi-Fi v nastavení Androidu a spusť scan znovu.");
            return;
        }
        boolean started;
        try { started = wifi.startScan(); }
        catch (SecurityException e) { started = false; }
        if (!started) {
            addCard("Scan omezen systémem", "Android může požadavky na skenování omezovat. Zobrazuji poslední dostupné výsledky.");
            renderResults(wifi.getScanResults());
        } else {
            addCard("Skenování", "Čekám na výsledky systémového Wi-Fi skenu…");
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == REQUEST_WIFI_PERMISSIONS && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            requestScan();
        } else if (request == REQUEST_WIFI_PERMISSIONS) {
            addCard("Oprávnění chybí", "Pro zobrazení výsledků Wi-Fi skenu povol aplikaci přesnou polohu. Samotná poloha se nikam neposílá.");
        }
    }

    private String security(String caps) {
        String c = caps == null ? "" : caps.toUpperCase(Locale.ROOT);
        if (c.contains("WPA3")) return "WPA3";
        if (c.contains("WPA2")) return "WPA2";
        if (c.contains("WPA")) return "WPA/WPA2";
        if (c.contains("WEP")) return "WEP – zastaralé";
        return "Otevřená síť / bez rozpoznaného zabezpečení";
    }

    private void renderResults(List<ScanResult> scans) {
        results.removeAllViews();
        if (scans == null || scans.isEmpty()) {
            addCard("Žádné výsledky", "Android nevrátil žádné okolní sítě. Zkontroluj Wi-Fi a oprávnění polohy.");
            return;
        }
        Collections.sort(scans, (a, b) -> Integer.compare(b.level, a.level));
        addCard("Nalezené sítě", scans.size() + " • seřazeno podle síly signálu");
        for (ScanResult s : scans) {
            String band = s.frequency >= 5925 ? "6 GHz" : s.frequency >= 4900 ? "5 GHz" : "2,4 GHz";
            String body = "SSID: " + (s.SSID == null || s.SSID.isEmpty() ? "<skrytá>" : s.SSID)
                    + "\nBSSID: " + s.BSSID
                    + "\nSignál: " + s.level + " dBm"
                    + "\nFrekvence: " + s.frequency + " MHz • " + band
                    + "\nKanál: " + frequencyToChannel(s.frequency)
                    + "\nZabezpečení: " + security(s.capabilities);
            addCard(s.SSID == null || s.SSID.isEmpty() ? "Skrytá síť" : s.SSID, body);
        }
    }

    private String frequencyToChannel(int f) {
        if (f == 2484) return "14";
        if (f >= 2412 && f <= 2472) return String.valueOf((f - 2407) / 5);
        if (f >= 5000 && f < 5925) return String.valueOf((f - 5000) / 5);
        if (f >= 5955 && f <= 7115) return String.valueOf((f - 5950) / 5);
        return "neznámý";
    }

    private void addCard(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(12, 8, 12, 8);
        card.setBackgroundColor(PANEL);
        TextView h = label(title, 15, BLUE, true);
        TextView d = label(body, 13, WHITE, false);
        d.setGravity(Gravity.TOP);
        card.addView(h);
        card.addView(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = 10;
        results.addView(card, lp);
    }

    @Override protected void onDestroy() {
        if (receiverRegistered) {
            try { unregisterReceiver(scanReceiver); } catch (IllegalArgumentException ignored) {}
        }
        super.onDestroy();
    }
}
