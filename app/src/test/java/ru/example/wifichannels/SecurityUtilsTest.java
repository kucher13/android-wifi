package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Locale;

/**
 * Build.VERSION.SDK_INT is 0 in plain JVM unit tests, so these exercise
 * the pre-Tiramisu {@code capabilities} string parsing path only; the
 * {@code getSecurityTypes()} path needs an instrumented or Robolectric
 * test to run under a real/emulated API level.
 */
public class SecurityUtilsTest {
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
    public void isOpenNetwork_trueForNullOrEmptyCapabilities() {
        assertTrue(SecurityUtils.isOpenNetwork(withCapabilities(null)));
        assertTrue(SecurityUtils.isOpenNetwork(withCapabilities("")));
    }

    @Test
    public void isOpenNetwork_falseWhenCapabilitiesNameASecurityProtocol() {
        assertFalse(SecurityUtils.isOpenNetwork(withCapabilities("[WPA2-PSK-CCMP]")));
        assertFalse(SecurityUtils.isOpenNetwork(withCapabilities("[WEP]")));
        assertFalse(SecurityUtils.isOpenNetwork(withCapabilities("[SAE]")));
        assertFalse(SecurityUtils.isOpenNetwork(withCapabilities("[OWE]")));
    }

    @Test
    public void securityName_picksHighestPriorityMatchingProtocol() {
        assertEquals("WPA3", SecurityUtils.securityName(withCapabilities("[SAE][WPA2-PSK]")));
        assertEquals("WPA2", SecurityUtils.securityName(withCapabilities("[WPA2-PSK-CCMP]")));
        assertEquals("WPA", SecurityUtils.securityName(withCapabilities("[WPA-PSK]")));
        assertEquals("WEP", SecurityUtils.securityName(withCapabilities("[WEP]")));
        assertEquals("Открытая", SecurityUtils.securityName(withCapabilities(null)));
    }

    @Test
    public void securityTypeName_mapsKnownTypesAndFormatsUnknownOnesByNumber() {
        assertEquals("Открытая", SecurityUtils.securityTypeName(WifiInfo.SECURITY_TYPE_OPEN));
        assertEquals("WPA3", SecurityUtils.securityTypeName(WifiInfo.SECURITY_TYPE_SAE));
        assertEquals("Passpoint R3",
                SecurityUtils.securityTypeName(WifiInfo.SECURITY_TYPE_PASSPOINT_R3));
        assertEquals("Тип 999", SecurityUtils.securityTypeName(999));
    }

    @Test
    public void securityName_englishLocale_translatesOpenLabel() {
        Locale.setDefault(Locale.ENGLISH);

        assertEquals("Open", SecurityUtils.securityName(withCapabilities(null)));
        assertEquals("WPA2", SecurityUtils.securityName(withCapabilities("[WPA2-PSK-CCMP]")));
    }

    @Test
    public void securityTypeName_englishLocale_translatesOpenAndUnknownType() {
        Locale.setDefault(Locale.ENGLISH);

        assertEquals("Open", SecurityUtils.securityTypeName(WifiInfo.SECURITY_TYPE_OPEN));
        assertEquals("Type 999", SecurityUtils.securityTypeName(999));
    }

    @Test
    public void isUsableBssid_rejectsNullAndBroadcastPlaceholders() {
        assertFalse(SecurityUtils.isUsableBssid(null));
        assertFalse(SecurityUtils.isUsableBssid("02:00:00:00:00:00"));
        assertFalse(SecurityUtils.isUsableBssid("00:00:00:00:00:00"));
        assertTrue(SecurityUtils.isUsableBssid("aa:bb:cc:dd:ee:ff"));
    }

    private static ScanResult withCapabilities(String capabilities) {
        ScanResult result = new ScanResult();
        result.capabilities = capabilities;
        return result;
    }
}
