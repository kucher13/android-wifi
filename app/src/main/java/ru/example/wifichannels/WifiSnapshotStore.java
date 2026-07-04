package ru.example.wifichannels;

import android.content.Context;
import android.net.wifi.ScanResult;
import android.util.Base64;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Persists up to {@link #MAX_SNAPSHOTS} Wi-Fi scan snapshots to a private
 * app file so they survive process death, and compares the two most
 * recent ones.
 */
final class WifiSnapshotStore {
    static final int MAX_SNAPSHOTS = 10;
    private static final String SNAPSHOTS_FILE = "wifi_snapshots.tsv";

    static final class WifiSnapshot {
        final long timeMillis;
        final List<SnapshotEntry> entries = new ArrayList<>();

        WifiSnapshot(long timeMillis) {
            this.timeMillis = timeMillis;
        }
    }

    static final class SnapshotEntry {
        final String ssid;
        final String bssid;
        final int frequency;
        final String width;
        final int level;
        final String security;

        SnapshotEntry(
                String ssid,
                String bssid,
                int frequency,
                String width,
                int level,
                String security) {
            this.ssid = ssid;
            this.bssid = bssid;
            this.frequency = frequency;
            this.width = width;
            this.level = level;
            this.security = security;
        }
    }

    private WifiSnapshotStore() {
    }

    static WifiSnapshot fromScanResults(long timeMillis, List<ScanResult> results) {
        WifiSnapshot snapshot = new WifiSnapshot(timeMillis);
        for (ScanResult result : results) {
            snapshot.entries.add(new SnapshotEntry(
                    result.SSID == null ? "" : result.SSID,
                    result.BSSID == null ? "" : result.BSSID,
                    result.frequency,
                    ChannelMath.channelWidthDisplay(result),
                    result.level,
                    SecurityUtils.securityName(result)));
        }
        return snapshot;
    }

    static Map<String, SnapshotEntry> entriesByBssid(WifiSnapshot snapshot) {
        Map<String, SnapshotEntry> result = new LinkedHashMap<>();
        for (SnapshotEntry entry : snapshot.entries) {
            result.put(entry.bssid.toLowerCase(Locale.US), entry);
        }
        return result;
    }

    /** Returns an empty list if the file is missing or corrupt. */
    static List<WifiSnapshot> load(Context context) {
        List<WifiSnapshot> snapshots = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.openFileInput(SNAPSHOTS_FILE), StandardCharsets.UTF_8))) {
            WifiSnapshot current = null;
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\\t", -1);
                if (parts.length == 2 && parts[0].equals("S")) {
                    current = new WifiSnapshot(Long.parseLong(parts[1]));
                    snapshots.add(current);
                } else if (parts.length == 7 && parts[0].equals("N") && current != null) {
                    current.entries.add(new SnapshotEntry(
                            decodeField(parts[1]),
                            decodeField(parts[2]),
                            Integer.parseInt(parts[3]),
                            decodeField(parts[4]),
                            Integer.parseInt(parts[5]),
                            decodeField(parts[6])));
                }
            }
            while (snapshots.size() > MAX_SNAPSHOTS) {
                snapshots.remove(0);
            }
        } catch (IOException | IllegalArgumentException error) {
            snapshots.clear();
        }
        return snapshots;
    }

    /** Returns false if the write failed (caller should surface a toast/error). */
    static boolean persist(Context context, List<WifiSnapshot> snapshots) {
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                context.openFileOutput(SNAPSHOTS_FILE, Context.MODE_PRIVATE),
                StandardCharsets.UTF_8))) {
            for (WifiSnapshot snapshot : snapshots) {
                writer.write("S\t" + snapshot.timeMillis);
                writer.newLine();
                for (SnapshotEntry entry : snapshot.entries) {
                    writer.write("N\t"
                            + encodeField(entry.ssid) + "\t"
                            + encodeField(entry.bssid) + "\t"
                            + entry.frequency + "\t"
                            + encodeField(entry.width) + "\t"
                            + entry.level + "\t"
                            + encodeField(entry.security));
                    writer.newLine();
                }
            }
            return true;
        } catch (IOException error) {
            return false;
        }
    }

    private static String encodeField(String value) {
        return Base64.encodeToString(
                value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String decodeField(String value) {
        return new String(
                Base64.decode(value, Base64.NO_WRAP), StandardCharsets.UTF_8);
    }
}
