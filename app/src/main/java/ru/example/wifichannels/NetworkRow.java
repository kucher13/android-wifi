package ru.example.wifichannels;

import android.net.wifi.ScanResult;

import java.util.List;

/** A single row in the network list: either one AP or a group sharing an SSID. */
final class NetworkRow {
    final ScanResult result;
    final String text;
    final boolean connected;
    final List<ScanResult> members;

    NetworkRow(ScanResult result, String text, boolean connected, List<ScanResult> members) {
        this.result = result;
        this.text = text;
        this.connected = connected;
        this.members = members;
    }
}
