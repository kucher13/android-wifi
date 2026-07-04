package ru.example.wifichannels;

import android.net.wifi.ScanResult;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Formats scan results as a semicolon-separated CSV report. The header
 * row is chosen from {@link Locale#getDefault()} rather than string
 * resources so this class doesn't need a Context.
 */
final class CsvReportBuilder {

    private CsvReportBuilder() {
    }

    private static boolean isEnglish() {
        return "en".equals(Locale.getDefault().getLanguage());
    }

    /** Returns null if there is nothing to export. */
    static String build(List<ScanResult> results) {
        if (results.isEmpty()) {
            return null;
        }
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append(isEnglish()
                ? "Time;SSID;BSSID;Band;Channel;Frequency MHz;Width MHz;RSSI dBm;Security\n"
                : "Время;SSID;BSSID;Диапазон;Канал;Частота МГц;Ширина МГц;RSSI dBm;Защита\n");
        String time = new SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        for (ScanResult result : results) {
            csv.append(field(time)).append(';')
                    .append(field(result.SSID == null ? "" : result.SSID)).append(';')
                    .append(field(result.BSSID == null ? "" : result.BSSID)).append(';')
                    .append(field(ChannelMath.bandName(result.frequency))).append(';')
                    .append(ChannelMath.frequencyToChannel(result.frequency)).append(';')
                    .append(result.frequency).append(';')
                    .append(field(ChannelMath.channelWidthDisplay(result))).append(';')
                    .append(result.level).append(';')
                    .append(field(SecurityUtils.securityName(result))).append('\n');
        }
        return csv.toString();
    }

    static String fileName() {
        return "wifi-scan-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date())
                + ".csv";
    }

    private static String field(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
