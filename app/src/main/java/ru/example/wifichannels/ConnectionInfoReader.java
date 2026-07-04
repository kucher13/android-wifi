package ru.example.wifichannels;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.DhcpInfo;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.net.InetAddress;
import java.net.Inet4Address;
import java.util.ArrayList;
import java.util.List;

public final class ConnectionInfoReader {
    private ConnectionInfoReader() {
    }

    public static ConnectionData read(Context context) {
        ConnectionData data = new ConnectionData();
        WifiManager wifiManager = (WifiManager) context.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        ConnectivityManager connectivityManager =
                (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);

        Network wifiNetwork = null;
        NetworkCapabilities capabilities = null;
        if (connectivityManager != null) {
            Network active = connectivityManager.getActiveNetwork();
            capabilities = active == null
                    ? null : connectivityManager.getNetworkCapabilities(active);
            if (capabilities != null
                    && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                wifiNetwork = active;
            }
        }

        WifiInfo wifiInfo = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && capabilities != null
                && capabilities.getTransportInfo() instanceof WifiInfo) {
            wifiInfo = (WifiInfo) capabilities.getTransportInfo();
        }
        try {
            if (wifiInfo == null && wifiManager != null) {
                wifiInfo = wifiManager.getConnectionInfo();
            }
        } catch (SecurityException ignored) {
            // Location-sensitive values can be redacted when permission is unavailable.
        }

        if (wifiInfo != null) {
            data.ssid = cleanSsid(wifiInfo.getSSID());
            data.bssid = cleanBssid(wifiInfo.getBSSID());
            data.connected = data.bssid != null;
            data.rssi = wifiInfo.getRssi();
            data.frequency = wifiInfo.getFrequency();
            data.linkSpeedMbps = wifiInfo.getLinkSpeed();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                data.rxSpeedMbps = wifiInfo.getRxLinkSpeedMbps();
                data.txSpeedMbps = wifiInfo.getTxLinkSpeedMbps();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                data.wifiStandard = wifiInfo.getWifiStandard();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                data.securityType = wifiInfo.getCurrentSecurityType();
            }
        }

        if (wifiNetwork != null && connectivityManager != null) {
            LinkProperties properties = connectivityManager.getLinkProperties(wifiNetwork);
            if (properties != null) {
                data.ipAddresses = readAddresses(properties);
                data.gateway = readGateway(properties);
                data.dnsServers = readDns(properties);
            }
        }

        if (wifiManager != null
                && (data.ipAddresses.isEmpty()
                || data.gateway == null
                || data.dnsServers.isEmpty())) {
            try {
                DhcpInfo dhcp = wifiManager.getDhcpInfo();
                if (dhcp != null) {
                    if (data.ipAddresses.isEmpty() && dhcp.ipAddress != 0) {
                        data.ipAddresses = ipv4FromLittleEndian(dhcp.ipAddress);
                    }
                    if (data.gateway == null && dhcp.gateway != 0) {
                        data.gateway = ipv4FromLittleEndian(dhcp.gateway);
                    }
                    if (data.dnsServers.isEmpty()) {
                        List<String> dns = new ArrayList<>();
                        if (dhcp.dns1 != 0) {
                            dns.add(ipv4FromLittleEndian(dhcp.dns1));
                        }
                        if (dhcp.dns2 != 0) {
                            dns.add(ipv4FromLittleEndian(dhcp.dns2));
                        }
                        data.dnsServers = join(dns);
                    }
                }
            } catch (SecurityException ignored) {
                // Leave unavailable fields empty.
            }
        }
        return data;
    }

    private static String readAddresses(LinkProperties properties) {
        List<String> addresses = new ArrayList<>();
        for (LinkAddress linkAddress : properties.getLinkAddresses()) {
            InetAddress address = linkAddress.getAddress();
            if (!address.isLoopbackAddress()) {
                addresses.add(address.getHostAddress());
            }
        }
        return join(addresses);
    }

    private static String readGateway(LinkProperties properties) {
        String fallback = null;
        for (RouteInfo route : properties.getRoutes()) {
            if (route.getGateway() != null
                    && route.getDestination() != null
                    && route.getDestination().getPrefixLength() == 0) {
                String address = route.getGateway().getHostAddress();
                if (route.getGateway() instanceof Inet4Address) {
                    return address;
                }
                fallback = address;
            }
        }
        return fallback;
    }

    private static String readDns(LinkProperties properties) {
        List<String> servers = new ArrayList<>();
        for (InetAddress address : properties.getDnsServers()) {
            servers.add(address.getHostAddress());
        }
        return join(servers);
    }

    private static String cleanSsid(String ssid) {
        if (ssid == null || WifiManager.UNKNOWN_SSID.equals(ssid)) {
            return null;
        }
        if (ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
            return ssid.substring(1, ssid.length() - 1);
        }
        return ssid;
    }

    private static String cleanBssid(String bssid) {
        if (bssid == null
                || bssid.equals("02:00:00:00:00:00")
                || bssid.equals("00:00:00:00:00:00")) {
            return null;
        }
        return bssid;
    }

    private static String ipv4FromLittleEndian(int address) {
        return (address & 0xff) + "."
                + ((address >> 8) & 0xff) + "."
                + ((address >> 16) & 0xff) + "."
                + ((address >> 24) & 0xff);
    }

    private static String join(List<String> values) {
        return values.isEmpty() ? "" : String.join(", ", values);
    }

    public static final class ConnectionData {
        public boolean connected;
        public String ssid;
        public String bssid;
        public String ipAddresses = "";
        public String gateway;
        public String dnsServers = "";
        public int rssi = Integer.MIN_VALUE;
        public int frequency;
        public int linkSpeedMbps = -1;
        public int rxSpeedMbps = -1;
        public int txSpeedMbps = -1;
        public int wifiStandard;
        public int securityType = -1;
    }
}
