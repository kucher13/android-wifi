package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.net.wifi.ScanResult;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SignalHistoryTrackerTest {

    @Test
    public void statsFor_withNoHistory_returnsNull() {
        SignalHistoryTracker tracker = new SignalHistoryTracker();
        assertNull(tracker.statsFor("aa:bb:cc:dd:ee:ff"));
        assertNull(tracker.statsFor(null));
    }

    @Test
    public void record_thenStatsFor_computesMinMaxAverageAndDuration() {
        SignalHistoryTracker tracker = new SignalHistoryTracker();
        String bssid = "aa:bb:cc:dd:ee:ff";

        tracker.record(Collections.singletonList(scanResult(bssid, -60, 1000L)), 5_000L);
        tracker.record(Collections.singletonList(scanResult(bssid, -40, 2000L)), 10_000L);

        SignalHistoryTracker.Stats stats = tracker.statsFor(bssid.toUpperCase());
        assertEquals(2, stats.count);
        assertEquals(-60, stats.minimum);
        assertEquals(-40, stats.maximum);
        assertEquals(-50, stats.average);
        assertEquals(5, stats.durationSeconds);
        assertEquals(Arrays.asList(-60, -40), stats.levels);
    }

    @Test
    public void record_ignoresUnusableBssids() {
        SignalHistoryTracker tracker = new SignalHistoryTracker();
        List<ScanResult> results = Arrays.asList(
                scanResult(null, -50, 1000L),
                scanResult("02:00:00:00:00:00", -50, 1000L),
                scanResult("00:00:00:00:00:00", -50, 1000L));

        tracker.record(results, 1_000L);

        assertNull(tracker.statsFor("02:00:00:00:00:00"));
        assertNull(tracker.statsFor("00:00:00:00:00:00"));
    }

    @Test
    public void record_sameScanTimestampTwice_doesNotDuplicateSample() {
        SignalHistoryTracker tracker = new SignalHistoryTracker();
        String bssid = "aa:bb:cc:dd:ee:ff";
        ScanResult sameScan = scanResult(bssid, -55, 1000L);

        tracker.record(Collections.singletonList(sameScan), 1_000L);
        tracker.record(Collections.singletonList(sameScan), 2_000L);

        assertEquals(1, tracker.statsFor(bssid).count);
    }

    @Test
    public void record_capsHistoryAtOneHundredTwentySamplesKeepingTheNewest() {
        SignalHistoryTracker tracker = new SignalHistoryTracker();
        String bssid = "aa:bb:cc:dd:ee:ff";

        for (int i = 0; i < 130; i++) {
            tracker.record(Collections.singletonList(scanResult(bssid, -50, 1000L + i)), i);
        }

        SignalHistoryTracker.Stats stats = tracker.statsFor(bssid);
        assertEquals(120, stats.count);
    }

    private static ScanResult scanResult(String bssid, int level, long timestamp) {
        ScanResult result = new ScanResult();
        result.BSSID = bssid;
        result.level = level;
        result.timestamp = timestamp;
        return result;
    }
}
