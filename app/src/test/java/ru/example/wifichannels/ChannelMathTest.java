package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.wifi.ScanResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Locale;

public class ChannelMathTest {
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
    public void frequencyToChannel_mapsKnownFrequenciesAcrossAllBands() {
        assertEquals(1, ChannelMath.frequencyToChannel(2412));
        assertEquals(6, ChannelMath.frequencyToChannel(2437));
        assertEquals(14, ChannelMath.frequencyToChannel(2484));
        assertEquals(36, ChannelMath.frequencyToChannel(5180));
        assertEquals(2, ChannelMath.frequencyToChannel(5935));
        assertEquals(5, ChannelMath.frequencyToChannel(5975));
        assertEquals(1, ChannelMath.frequencyToChannel(58320));
        assertEquals(-1, ChannelMath.frequencyToChannel(3000));
    }

    @Test
    public void channelToFrequency_isTheInverseOfFrequencyToChannel() {
        assertEquals(2412, ChannelMath.channelToFrequency(1, ChannelMath.BAND_24_GHZ));
        assertEquals(2484, ChannelMath.channelToFrequency(14, ChannelMath.BAND_24_GHZ));
        assertEquals(5180, ChannelMath.channelToFrequency(36, ChannelMath.BAND_5_GHZ));
        assertEquals(5975, ChannelMath.channelToFrequency(5, ChannelMath.BAND_6_GHZ));
        assertEquals(58320, ChannelMath.channelToFrequency(1, ChannelMath.BAND_60_GHZ));
    }

    @Test
    public void isFrequencyInBand_respectsBandBoundaries() {
        assertTrue(ChannelMath.isFrequencyInBand(2400, ChannelMath.BAND_24_GHZ));
        assertFalse(ChannelMath.isFrequencyInBand(2500, ChannelMath.BAND_24_GHZ));
        assertTrue(ChannelMath.isFrequencyInBand(4900, ChannelMath.BAND_5_GHZ));
        assertFalse(ChannelMath.isFrequencyInBand(5925, ChannelMath.BAND_5_GHZ));
        assertTrue(ChannelMath.isFrequencyInBand(5925, ChannelMath.BAND_6_GHZ));
        assertFalse(ChannelMath.isFrequencyInBand(7125, ChannelMath.BAND_6_GHZ));
        assertTrue(ChannelMath.isFrequencyInBand(57000, ChannelMath.BAND_60_GHZ));
        assertFalse(ChannelMath.isFrequencyInBand(71000, ChannelMath.BAND_60_GHZ));
    }

    @Test
    public void bandName_returnsHumanReadableLabelOrFallback() {
        assertEquals("2,4 ГГц", ChannelMath.bandName(2437));
        assertEquals("5 ГГц", ChannelMath.bandName(5500));
        assertEquals("6 ГГц", ChannelMath.bandName(6100));
        assertEquals("60 ГГц", ChannelMath.bandName(60000));
        assertEquals("3000 МГц", ChannelMath.bandName(3000));
    }

    @Test
    public void bandName_englishLocale_usesPeriodDecimalAndGhzSuffix() {
        Locale.setDefault(Locale.ENGLISH);

        assertEquals("2.4 GHz", ChannelMath.bandName(2437));
        assertEquals("5 GHz", ChannelMath.bandName(5500));
        assertEquals("6 GHz", ChannelMath.bandName(6100));
        assertEquals("60 GHz", ChannelMath.bandName(60000));
        assertEquals("3000 MHz", ChannelMath.bandName(3000));
    }

    @Test
    public void channelWidthMhz_mapsEachConstantAndDefaultsTo20() {
        assertEquals(40, ChannelMath.channelWidthMhz(withWidth(ScanResult.CHANNEL_WIDTH_40MHZ)));
        assertEquals(80, ChannelMath.channelWidthMhz(withWidth(ScanResult.CHANNEL_WIDTH_80MHZ)));
        assertEquals(160, ChannelMath.channelWidthMhz(withWidth(ScanResult.CHANNEL_WIDTH_160MHZ)));
        assertEquals(160,
                ChannelMath.channelWidthMhz(withWidth(ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ)));
        assertEquals(320, ChannelMath.channelWidthMhz(withWidth(ScanResult.CHANNEL_WIDTH_320MHZ)));
        assertEquals(20, ChannelMath.channelWidthMhz(withWidth(ScanResult.CHANNEL_WIDTH_20MHZ)));
    }

    @Test
    public void channelWidthDisplay_showsEightyPlusEightyOrTheNumericWidth() {
        assertEquals("80+80",
                ChannelMath.channelWidthDisplay(withWidth(ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ)));
        assertEquals("40", ChannelMath.channelWidthDisplay(withWidth(ScanResult.CHANNEL_WIDTH_40MHZ)));
        assertEquals("20", ChannelMath.channelWidthDisplay(withWidth(ScanResult.CHANNEL_WIDTH_20MHZ)));
    }

    @Test
    public void networkCenterFrequency_20MhzWidth_returnsOwnFrequency() {
        ScanResult result = withWidth(ScanResult.CHANNEL_WIDTH_20MHZ);
        result.frequency = 2437;
        assertEquals(2437, ChannelMath.networkCenterFrequency(result));
    }

    @Test
    public void networkCenterFrequency_5Ghz40Mhz_prefersReportedCenterWhenValid() {
        ScanResult result = withWidth(ScanResult.CHANNEL_WIDTH_40MHZ);
        result.frequency = ChannelMath.channelToFrequency(36, ChannelMath.BAND_5_GHZ);
        result.centerFreq0 = ChannelMath.channelToFrequency(38, ChannelMath.BAND_5_GHZ);

        assertEquals(ChannelMath.channelToFrequency(38, ChannelMath.BAND_5_GHZ),
                ChannelMath.networkCenterFrequency(result));
    }

    @Test
    public void networkCenterFrequency_5Ghz40Mhz_fallsBackToNearestValidCenterWhenUnreported() {
        ScanResult result = withWidth(ScanResult.CHANNEL_WIDTH_40MHZ);
        result.frequency = ChannelMath.channelToFrequency(36, ChannelMath.BAND_5_GHZ);
        result.centerFreq0 = 0;

        assertEquals(ChannelMath.channelToFrequency(38, ChannelMath.BAND_5_GHZ),
                ChannelMath.networkCenterFrequency(result));
    }

    @Test
    public void networkCenterFrequency_5Ghz160Mhz_prefersReportedCenterWhenValid() {
        ScanResult result = withWidth(ScanResult.CHANNEL_WIDTH_160MHZ);
        result.frequency = ChannelMath.channelToFrequency(36, ChannelMath.BAND_5_GHZ);
        result.centerFreq0 = ChannelMath.channelToFrequency(50, ChannelMath.BAND_5_GHZ);

        assertEquals(ChannelMath.channelToFrequency(50, ChannelMath.BAND_5_GHZ),
                ChannelMath.networkCenterFrequency(result));
    }

    @Test
    public void networkCenterFrequency_5GhzUnrecognizedWidth_fallsBackToCenterFreqOrFrequency() {
        ScanResult withCenter = withWidth(ScanResult.CHANNEL_WIDTH_320MHZ);
        withCenter.frequency = ChannelMath.channelToFrequency(36, ChannelMath.BAND_5_GHZ);
        withCenter.centerFreq0 = 1234;
        assertEquals(1234, ChannelMath.networkCenterFrequency(withCenter));

        ScanResult withoutCenter = withWidth(ScanResult.CHANNEL_WIDTH_320MHZ);
        withoutCenter.frequency = ChannelMath.channelToFrequency(36, ChannelMath.BAND_5_GHZ);
        withoutCenter.centerFreq0 = 0;
        assertEquals(withoutCenter.frequency, ChannelMath.networkCenterFrequency(withoutCenter));
    }

    @Test
    public void networkCenterFrequency_6Ghz_computesBlockAlignedCenterFromPrimaryChannel() {
        ScanResult result = withWidth(ScanResult.CHANNEL_WIDTH_80MHZ);
        result.frequency = ChannelMath.channelToFrequency(5, ChannelMath.BAND_6_GHZ);

        assertEquals(ChannelMath.channelToFrequency(7, ChannelMath.BAND_6_GHZ),
                ChannelMath.networkCenterFrequency(result));
    }

    @Test
    public void networkCenterFrequency_otherBands_fallsBackToCenterFreqOrFrequency() {
        ScanResult withCenter = withWidth(ScanResult.CHANNEL_WIDTH_40MHZ);
        withCenter.frequency = 2437;
        withCenter.centerFreq0 = 9999;
        assertEquals(9999, ChannelMath.networkCenterFrequency(withCenter));

        ScanResult withoutCenter = withWidth(ScanResult.CHANNEL_WIDTH_40MHZ);
        withoutCenter.frequency = 2437;
        withoutCenter.centerFreq0 = 0;
        assertEquals(2437, ChannelMath.networkCenterFrequency(withoutCenter));
    }

    @Test
    public void bandForPosition_mapsSpinnerPositionsAndDefaultsTo24Ghz() {
        assertEquals(ChannelMath.BAND_24_GHZ, ChannelMath.bandForPosition(0));
        assertEquals(ChannelMath.BAND_5_GHZ, ChannelMath.bandForPosition(1));
        assertEquals(ChannelMath.BAND_6_GHZ, ChannelMath.bandForPosition(2));
        assertEquals(ChannelMath.BAND_60_GHZ, ChannelMath.bandForPosition(3));
        assertEquals(ChannelMath.BAND_24_GHZ, ChannelMath.bandForPosition(99));
    }

    @Test
    public void signalThresholdForPosition_mapsSpinnerPositionsAndDefaultsToNoFilter() {
        assertEquals(-100, ChannelMath.signalThresholdForPosition(0));
        assertEquals(-80, ChannelMath.signalThresholdForPosition(1));
        assertEquals(-70, ChannelMath.signalThresholdForPosition(2));
        assertEquals(-60, ChannelMath.signalThresholdForPosition(3));
        assertEquals(-100, ChannelMath.signalThresholdForPosition(99));
    }

    private static ScanResult withWidth(int channelWidth) {
        ScanResult result = new ScanResult();
        result.channelWidth = channelWidth;
        return result;
    }
}
