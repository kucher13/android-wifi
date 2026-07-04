package ru.example.wifichannels;

import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Security-type classification for scan results. */
final class SecurityUtils {

    private SecurityUtils() {
    }

    static boolean isOpenNetwork(ScanResult result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            for (int type : result.getSecurityTypes()) {
                if (type == WifiInfo.SECURITY_TYPE_OPEN) {
                    return true;
                }
            }
            return false;
        }
        String capabilities = result.capabilities == null
                ? "" : result.capabilities.toUpperCase(Locale.US);
        return !capabilities.contains("WEP")
                && !capabilities.contains("WPA")
                && !capabilities.contains("SAE")
                && !capabilities.contains("EAP")
                && !capabilities.contains("OWE")
                && !capabilities.contains("PSK");
    }

    static String securityName(ScanResult result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            int[] types = result.getSecurityTypes();
            List<String> names = new ArrayList<>();
            for (int type : types) {
                String name = securityTypeName(type);
                if (!names.contains(name)) {
                    names.add(name);
                }
            }
            return names.isEmpty() ? "Открытая" : String.join("/", names);
        }

        String capabilities = result.capabilities == null
                ? "" : result.capabilities.toUpperCase(Locale.US);
        if (capabilities.contains("WPA3") || capabilities.contains("SAE")) {
            return "WPA3";
        }
        if (capabilities.contains("WPA2")) {
            return "WPA2";
        }
        if (capabilities.contains("WPA")) {
            return "WPA";
        }
        if (capabilities.contains("WEP")) {
            return "WEP";
        }
        return "Открытая";
    }

    static String securityTypeName(int type) {
        switch (type) {
            case WifiInfo.SECURITY_TYPE_OPEN:
                return "Открытая";
            case WifiInfo.SECURITY_TYPE_WEP:
                return "WEP";
            case WifiInfo.SECURITY_TYPE_PSK:
                return "WPA/WPA2";
            case WifiInfo.SECURITY_TYPE_EAP:
                return "Enterprise";
            case WifiInfo.SECURITY_TYPE_SAE:
                return "WPA3";
            case WifiInfo.SECURITY_TYPE_OWE:
                return "OWE";
            case WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE:
                return "WPA3 Enterprise";
            case WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT:
                return "WPA3 Enterprise 192";
            case WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2:
                return "Passpoint";
            case WifiInfo.SECURITY_TYPE_PASSPOINT_R3:
                return "Passpoint R3";
            default:
                return "Тип " + type;
        }
    }

    static boolean isUsableBssid(String bssid) {
        return bssid != null
                && !bssid.equals("02:00:00:00:00:00")
                && !bssid.equals("00:00:00:00:00:00");
    }
}
