package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.DhcpInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowWifiInfo;

/**
 * Runs at API 30: below the API 31 (S) threshold where {@code read()} would
 * try to pull {@link WifiInfo} off {@code NetworkCapabilities.getTransportInfo()}
 * first (that path, and the ConnectivityManager/LinkProperties-based IP
 * resolution, would need RouteInfo/LinkAddress instances that have no public
 * constructor and no Robolectric shadow — not practically testable here).
 * This exercises the {@link WifiManager#getConnectionInfo()} fallback and the
 * DhcpInfo-based address fallback instead, which cover the same SSID/BSSID
 * cleanup and little-endian IPv4 conversion logic.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class ConnectionInfoReaderTest {

    @Test
    public void read_disconnected_returnsDefaults() {
        Context context = RuntimeEnvironment.getApplication();

        ConnectionInfoReader.ConnectionData data = ConnectionInfoReader.read(context);

        assertFalse(data.connected);
        assertNull(data.ssid);
        assertNull(data.bssid);
        assertEquals(-127, data.rssi);
        assertEquals("", data.ipAddresses);
        assertNull(data.gateway);
        assertEquals("", data.dnsServers);
    }

    @Test
    public void read_connected_populatesFieldsAndStripsQuotedSsid() {
        Context context = RuntimeEnvironment.getApplication();
        setConnectionInfo(context, "MyNetwork", "aa:bb:cc:dd:ee:ff", -55, 130, 5180);
        setDhcp(context, "192.168.1.100", "192.168.1.1", "8.8.8.8", "1.1.1.1");

        ConnectionInfoReader.ConnectionData data = ConnectionInfoReader.read(context);

        assertTrue(data.connected);
        assertEquals("MyNetwork", data.ssid);
        assertEquals("aa:bb:cc:dd:ee:ff", data.bssid);
        assertEquals(-55, data.rssi);
        assertEquals(5180, data.frequency);
        assertEquals(130, data.linkSpeedMbps);
        assertEquals("192.168.1.100", data.ipAddresses);
        assertEquals("192.168.1.1", data.gateway);
        assertEquals("8.8.8.8, 1.1.1.1", data.dnsServers);
    }

    @Test
    public void read_placeholderBssid_isTreatedAsDisconnected() {
        Context context = RuntimeEnvironment.getApplication();
        setConnectionInfo(context, "MyNetwork", "02:00:00:00:00:00", -60, 0, 2437);

        ConnectionInfoReader.ConnectionData data = ConnectionInfoReader.read(context);

        assertFalse(data.connected);
        assertNull(data.bssid);
        assertEquals("MyNetwork", data.ssid);
    }

    @Test
    public void read_dhcpAddresses_convertLittleEndianIntsToDottedQuad() {
        Context context = RuntimeEnvironment.getApplication();
        setConnectionInfo(context, "MyNetwork", "aa:bb:cc:dd:ee:ff", -60, 0, 2437);
        setDhcp(context, "10.0.0.42", "10.0.0.1", "1.1.1.1", null);

        ConnectionInfoReader.ConnectionData data = ConnectionInfoReader.read(context);

        assertEquals("10.0.0.42", data.ipAddresses);
        assertEquals("10.0.0.1", data.gateway);
        assertEquals("1.1.1.1", data.dnsServers);
    }

    private static void setConnectionInfo(
            Context context, String ssid, String bssid, int rssi, int linkSpeed, int frequency) {
        WifiManager wifiManager = (WifiManager) context.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        WifiInfo wifiInfo = ShadowWifiInfo.newInstance();
        ShadowWifiInfo shadowWifiInfo = Shadows.shadowOf(wifiInfo);
        shadowWifiInfo.setSSID(ssid);
        shadowWifiInfo.setBSSID(bssid);
        shadowWifiInfo.setRssi(rssi);
        shadowWifiInfo.setLinkSpeed(linkSpeed);
        shadowWifiInfo.setFrequency(frequency);
        Shadows.shadowOf(wifiManager).setConnectionInfo(wifiInfo);
    }

    private static void setDhcp(
            Context context, String ip, String gateway, String dns1, String dns2) {
        WifiManager wifiManager = (WifiManager) context.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        DhcpInfo dhcpInfo = new DhcpInfo();
        dhcpInfo.ipAddress = ip == null ? 0 : toLittleEndian(ip);
        dhcpInfo.gateway = gateway == null ? 0 : toLittleEndian(gateway);
        dhcpInfo.dns1 = dns1 == null ? 0 : toLittleEndian(dns1);
        dhcpInfo.dns2 = dns2 == null ? 0 : toLittleEndian(dns2);
        Shadows.shadowOf(wifiManager).setDhcpInfo(dhcpInfo);
    }

    private static int toLittleEndian(String dottedQuad) {
        String[] parts = dottedQuad.split("\\.");
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result |= (Integer.parseInt(parts[i]) & 0xff) << (8 * i);
        }
        return result;
    }
}
