package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.net.wifi.ScanResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.Locale;

public class CsvReportBuilderTest {
    private Locale originalLocale;

    @Before
    public void pinRussianLocale() {
        originalLocale = Locale.getDefault();
        Locale.setDefault(new Locale("ru"));
    }

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    @Test
    public void build_emptyResults_returnsNull() {
        assertNull(CsvReportBuilder.build(Collections.emptyList()));
    }

    @Test
    public void build_startsWithBomAndHeaderRow() {
        String csv = CsvReportBuilder.build(Collections.singletonList(scanResult("Home", -50)));

        assertEquals('\uFEFF', csv.charAt(0));
        assertTrue(csv.contains("Время;SSID;BSSID;Диапазон;Канал;Частота МГц;Ширина МГц;RSSI dBm;Защита"));
    }

    @Test
    public void build_writesOneSemicolonSeparatedRowPerResultWithQuotedFields() {
        ScanResult result = scanResult("Home", -50);
        String csv = CsvReportBuilder.build(Collections.singletonList(result));

        String[] lines = csv.substring(1).split("\n");
        assertEquals(2, lines.length);
        String dataRow = lines[1];
        assertTrue(dataRow.contains("\"Home\""));
        assertTrue(dataRow.contains("\"aa:bb:cc:dd:ee:ff\""));
        assertTrue(dataRow.contains(";2437;"));
        assertTrue(dataRow.contains(";-50;"));
    }

    @Test
    public void build_escapesQuotesInsideFields() {
        ScanResult result = scanResult("Joe\"s Wifi", -60);
        String csv = CsvReportBuilder.build(Collections.singletonList(result));

        assertTrue(csv.contains("\"Joe\"\"s Wifi\""));
    }

    @Test
    public void build_treatsNullSsidAndBssidAsEmptyFields() {
        ScanResult result = scanResult(null, -60);
        result.BSSID = null;
        String csv = CsvReportBuilder.build(Collections.singletonList(result));

        String[] lines = csv.substring(1).split("\n");
        assertTrue(lines[1].contains(";\"\";\"\";"));
    }

    @Test
    public void build_englishLocale_usesEnglishHeaderRow() {
        Locale.setDefault(Locale.ENGLISH);

        String csv = CsvReportBuilder.build(Collections.singletonList(scanResult("Home", -50)));

        assertTrue(csv.contains("Time;SSID;BSSID;Band;Channel;Frequency MHz;Width MHz;RSSI dBm;Security"));
    }

    @Test
    public void fileName_matchesTimestampedCsvPattern() {
        assertTrue(CsvReportBuilder.fileName().matches("wifi-scan-\\d{8}-\\d{6}\\.csv"));
    }

    private static ScanResult scanResult(String ssid, int level) {
        ScanResult result = new ScanResult();
        result.SSID = ssid;
        result.BSSID = "aa:bb:cc:dd:ee:ff";
        result.frequency = 2437;
        result.level = level;
        result.channelWidth = ScanResult.CHANNEL_WIDTH_20MHZ;
        result.capabilities = "";
        return result;
    }
}
