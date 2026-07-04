package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.net.wifi.ScanResult;
import android.util.Base64;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.mockito.MockedStatic;

/**
 * android.util.Base64's stub implementation returns null under
 * testOptions.unitTests.returnDefaultValues, so persist/load round trips
 * need a static mock delegating to the real java.util.Base64.
 */
public class WifiSnapshotStoreTest {

    @Test
    public void fromScanResults_mapsFieldsAndTreatsNullSsidBssidAsEmpty() {
        ScanResult result = new ScanResult();
        result.SSID = null;
        result.BSSID = null;
        result.frequency = 2437;
        result.level = -55;
        result.channelWidth = ScanResult.CHANNEL_WIDTH_20MHZ;
        result.capabilities = "";

        WifiSnapshotStore.WifiSnapshot snapshot =
                WifiSnapshotStore.fromScanResults(1_000L, Collections.singletonList(result));

        assertEquals(1_000L, snapshot.timeMillis);
        assertEquals(1, snapshot.entries.size());
        WifiSnapshotStore.SnapshotEntry entry = snapshot.entries.get(0);
        assertEquals("", entry.ssid);
        assertEquals("", entry.bssid);
        assertEquals(2437, entry.frequency);
        assertEquals(-55, entry.level);
    }

    @Test
    public void entriesByBssid_keysEntriesByLowercaseBssid() {
        WifiSnapshotStore.WifiSnapshot snapshot = new WifiSnapshotStore.WifiSnapshot(1_000L);
        snapshot.entries.add(new WifiSnapshotStore.SnapshotEntry(
                "Home", "AA:BB:CC:DD:EE:FF", 2437, "20", -55, "WPA2"));

        Map<String, WifiSnapshotStore.SnapshotEntry> byBssid =
                WifiSnapshotStore.entriesByBssid(snapshot);

        assertTrue(byBssid.containsKey("aa:bb:cc:dd:ee:ff"));
    }

    @Test
    public void persistThenLoad_roundTripsSnapshotData() throws IOException {
        File file = File.createTempFile("wifi-snapshots", ".tsv");
        file.deleteOnExit();
        Context context = fileBackedContext(file);

        ScanResult result = new ScanResult();
        result.SSID = "Home";
        result.BSSID = "aa:bb:cc:dd:ee:ff";
        result.frequency = 2437;
        result.level = -55;
        result.channelWidth = ScanResult.CHANNEL_WIDTH_20MHZ;
        result.capabilities = "[WPA2-PSK-CCMP]";
        WifiSnapshotStore.WifiSnapshot snapshot =
                WifiSnapshotStore.fromScanResults(42_000L, Collections.singletonList(result));
        List<WifiSnapshotStore.WifiSnapshot> toPersist = Collections.singletonList(snapshot);

        try (MockedStatic<Base64> base64 = mockRealBase64()) {
            assertTrue(WifiSnapshotStore.persist(context, toPersist));

            List<WifiSnapshotStore.WifiSnapshot> loaded = WifiSnapshotStore.load(context);

            assertEquals(1, loaded.size());
            assertEquals(42_000L, loaded.get(0).timeMillis);
            WifiSnapshotStore.SnapshotEntry entry = loaded.get(0).entries.get(0);
            assertEquals("Home", entry.ssid);
            assertEquals("aa:bb:cc:dd:ee:ff", entry.bssid);
            assertEquals(2437, entry.frequency);
            assertEquals("20", entry.width);
            assertEquals(-55, entry.level);
            assertEquals("WPA2", entry.security);
        }
    }

    @Test
    public void load_missingFile_returnsEmptyList() throws IOException {
        Context context = mock(Context.class);
        when(context.openFileInput(anyString())).thenThrow(new FileNotFoundException("missing"));

        assertTrue(WifiSnapshotStore.load(context).isEmpty());
    }

    @Test
    public void load_corruptNumericField_returnsEmptyList() throws IOException {
        File file = File.createTempFile("wifi-snapshots-corrupt", ".tsv");
        file.deleteOnExit();
        String encodedSsid = realEncode("Home");
        String encodedBssid = realEncode("aa:bb:cc:dd:ee:ff");
        String encodedWidth = realEncode("20");
        String encodedSecurity = realEncode("WPA2");
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write("S\t1000\n");
            writer.write("N\t" + encodedSsid + "\t" + encodedBssid + "\tNOT_A_NUMBER\t"
                    + encodedWidth + "\t-55\t" + encodedSecurity + "\n");
        }
        Context context = fileBackedContext(file);

        try (MockedStatic<Base64> base64 = mockRealBase64()) {
            assertTrue(WifiSnapshotStore.load(context).isEmpty());
        }
    }

    @Test
    public void load_moreThanMaxSnapshots_keepsOnlyTheNewestOnes() throws IOException {
        File file = File.createTempFile("wifi-snapshots-trim", ".tsv");
        file.deleteOnExit();
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            for (int i = 1; i <= WifiSnapshotStore.MAX_SNAPSHOTS + 2; i++) {
                writer.write("S\t" + i + "\n");
            }
        }
        Context context = fileBackedContext(file);

        List<WifiSnapshotStore.WifiSnapshot> loaded = WifiSnapshotStore.load(context);

        assertEquals(WifiSnapshotStore.MAX_SNAPSHOTS, loaded.size());
        assertEquals(3, loaded.get(0).timeMillis);
        assertEquals(WifiSnapshotStore.MAX_SNAPSHOTS + 2, loaded.get(loaded.size() - 1).timeMillis);
    }

    private static String realEncode(String value) {
        return java.util.Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static MockedStatic<Base64> mockRealBase64() {
        MockedStatic<Base64> mocked = mockStatic(Base64.class);
        mocked.when(() -> Base64.encodeToString(any(byte[].class), anyInt()))
                .thenAnswer(invocation -> java.util.Base64.getEncoder()
                        .encodeToString(invocation.getArgument(0)));
        mocked.when(() -> Base64.decode(anyString(), anyInt()))
                .thenAnswer(invocation -> java.util.Base64.getDecoder()
                        .decode((String) invocation.getArgument(0)));
        return mocked;
    }

    private static Context fileBackedContext(File file) throws IOException {
        Context context = mock(Context.class);
        when(context.openFileOutput(anyString(), anyInt()))
                .thenAnswer(invocation -> new FileOutputStream(file));
        when(context.openFileInput(anyString()))
                .thenAnswer(invocation -> new FileInputStream(file));
        return context;
    }
}
