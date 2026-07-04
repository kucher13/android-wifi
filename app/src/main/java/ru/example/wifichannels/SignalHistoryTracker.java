package ru.example.wifichannels;

import android.net.wifi.ScanResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Keeps a rolling in-memory history of signal levels per BSSID for the
 * current app session, deduplicated by the scan result's own timestamp.
 */
final class SignalHistoryTracker {
    private static final int MAX_HISTORY_SAMPLES = 120;

    static final class SignalSample {
        final long timeMillis;
        final int level;

        SignalSample(long timeMillis, int level) {
            this.timeMillis = timeMillis;
            this.level = level;
        }
    }

    static final class Stats {
        final int count;
        final int minimum;
        final int average;
        final int maximum;
        final long durationSeconds;
        final List<Integer> levels;

        Stats(int count, int minimum, int average, int maximum,
                long durationSeconds, List<Integer> levels) {
            this.count = count;
            this.minimum = minimum;
            this.average = average;
            this.maximum = maximum;
            this.durationSeconds = durationSeconds;
            this.levels = levels;
        }
    }

    private final Map<String, List<SignalSample>> history = new HashMap<>();
    private final Map<String, Long> lastTimestamps = new HashMap<>();

    void record(List<ScanResult> results, long recordedAt) {
        for (ScanResult result : results) {
            if (!SecurityUtils.isUsableBssid(result.BSSID)) {
                continue;
            }
            String key = result.BSSID.toLowerCase(Locale.US);
            Long previousTimestamp = lastTimestamps.get(key);
            if (previousTimestamp != null && previousTimestamp == result.timestamp) {
                continue;
            }
            lastTimestamps.put(key, result.timestamp);
            List<SignalSample> samples = history.computeIfAbsent(
                    key, ignored -> new ArrayList<>());
            samples.add(new SignalSample(recordedAt, result.level));
            if (samples.size() > MAX_HISTORY_SAMPLES) {
                samples.remove(0);
            }
        }
    }

    /** Returns null if there is no recorded history for this BSSID. */
    Stats statsFor(String bssid) {
        String key = bssid == null ? "" : bssid.toLowerCase(Locale.US);
        List<SignalSample> samples = history.get(key);
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        int minimum = Integer.MAX_VALUE;
        int maximum = Integer.MIN_VALUE;
        int total = 0;
        List<Integer> levels = new ArrayList<>();
        for (SignalSample sample : samples) {
            minimum = Math.min(minimum, sample.level);
            maximum = Math.max(maximum, sample.level);
            total += sample.level;
            levels.add(sample.level);
        }
        int average = Math.round(total / (float) samples.size());
        long durationSeconds = Math.max(
                0, (samples.get(samples.size() - 1).timeMillis
                        - samples.get(0).timeMillis) / 1000);
        return new Stats(samples.size(), minimum, average, maximum, durationSeconds, levels);
    }
}
