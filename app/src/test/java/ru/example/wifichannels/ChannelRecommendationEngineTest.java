package ru.example.wifichannels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.net.wifi.ScanResult;

import org.junit.Test;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import ru.example.wifichannels.ChannelRecommendationEngine.ChannelAvailability;
import ru.example.wifichannels.ChannelRecommendationEngine.Recommendation;

public class ChannelRecommendationEngineTest {

    @Test
    public void buildRecommendations_noNetworks24Ghz_ranksTheThreeNonOverlappingChannelsEqually() {
        List<Recommendation> recommendations = ChannelRecommendationEngine.buildRecommendations(
                Collections.emptyList(), ChannelMath.BAND_24_GHZ, Collections.emptySet());

        assertEquals(3, recommendations.size());
        assertEquals(1, recommendations.get(0).channel);
        assertEquals(6, recommendations.get(1).channel);
        assertEquals(11, recommendations.get(2).channel);
        for (Recommendation recommendation : recommendations) {
            assertEquals(100, recommendation.quality);
            assertFalse(recommendation.dfs);
        }
    }

    @Test
    public void buildRecommendations_strongNetworkOnChannel6_pushesItBelowChannels1And11() {
        // A -40 dBm network sitting exactly on channel 6 fully overlaps a
        // 20 MHz candidate there; channels 1 and 11 don't overlap at all.
        List<ScanResult> results = Collections.singletonList(
                scanResult(2437, -40, ScanResult.CHANNEL_WIDTH_20MHZ));

        List<Recommendation> recommendations = ChannelRecommendationEngine.buildRecommendations(
                results, ChannelMath.BAND_24_GHZ, Collections.emptySet());

        assertEquals(3, recommendations.size());
        assertEquals(1, recommendations.get(0).channel);
        assertEquals(11, recommendations.get(1).channel);
        assertEquals(6, recommendations.get(2).channel);

        Recommendation channel6 = recommendations.get(2);
        assertEquals(40, channel6.quality);
        assertEquals(40.0, channel6.rank, 0.01);
    }

    @Test
    public void buildRecommendations_regulatoryRestriction_dropsChannelsOutsideUsableSet() {
        Set<Integer> usableChannels = Collections.singleton(1);

        List<Recommendation> recommendations = ChannelRecommendationEngine.buildRecommendations(
                Collections.emptyList(), ChannelMath.BAND_24_GHZ, usableChannels);

        assertEquals(1, recommendations.size());
        assertEquals(1, recommendations.get(0).channel);
    }

    @Test
    public void buildRecommendations_5Ghz_dfsChannelRanksBelowEqualQualityNonDfsChannel() {
        List<Recommendation> recommendations = ChannelRecommendationEngine.buildRecommendations(
                Collections.emptyList(), ChannelMath.BAND_5_GHZ, Collections.emptySet());

        Recommendation nonDfsChannel36 = find(recommendations, 36, 20);
        Recommendation dfsChannel52 = find(recommendations, 52, 20);
        assertNotNull(nonDfsChannel36);
        assertNotNull(dfsChannel52);

        assertFalse(nonDfsChannel36.dfs);
        assertTrue(dfsChannel52.dfs);
        assertEquals(100, nonDfsChannel36.quality);
        assertEquals(100, dfsChannel52.quality);
        assertEquals(100.0, nonDfsChannel36.rank, 0.01);
        assertEquals(96.0, dfsChannel52.rank, 0.01);
        assertTrue(nonDfsChannel36.rank > dfsChannel52.rank);
    }

    @Test
    public void buildRecommendations_80PlusEightyNetwork_penalizesCandidatesUnderEitherSegment() {
        ScanResult network = scanResult(0, -50, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ);
        network.centerFreq0 = ChannelMath.channelToFrequency(42, ChannelMath.BAND_5_GHZ);
        network.centerFreq1 = ChannelMath.channelToFrequency(106, ChannelMath.BAND_5_GHZ);

        List<Recommendation> recommendations = ChannelRecommendationEngine.buildRecommendations(
                Collections.singletonList(network), ChannelMath.BAND_5_GHZ, Collections.emptySet());

        Recommendation underFirstSegment = find(recommendations, 40, 20);
        Recommendation underSecondSegment = find(recommendations, 108, 20);
        Recommendation farFromBoth = find(recommendations, 161, 20);

        assertNotNull(underFirstSegment);
        assertNotNull(underSecondSegment);
        assertNotNull(farFromBoth);
        assertTrue(underFirstSegment.quality < 100);
        assertTrue(underSecondSegment.quality < 100);
        assertEquals(100, farFromBoth.quality);
    }

    @Test
    public void buildRecommendations_6Ghz_hasNoDfsChannelsAndFullQualityWithNoNetworks() {
        List<Recommendation> recommendations = ChannelRecommendationEngine.buildRecommendations(
                Collections.emptyList(), ChannelMath.BAND_6_GHZ, Collections.emptySet());

        assertFalse(recommendations.isEmpty());
        for (Recommendation recommendation : recommendations) {
            assertFalse(recommendation.dfs);
            assertEquals(100, recommendation.quality);
        }
    }

    @Test
    public void buildRecommendations_60Ghz_offersExactlySixChannels() {
        List<Recommendation> recommendations = ChannelRecommendationEngine.buildRecommendations(
                Collections.emptyList(), ChannelMath.BAND_60_GHZ, Collections.emptySet());

        assertEquals(6, recommendations.size());
        for (int channel = 1; channel <= 6; channel++) {
            assertNotNull(find(recommendations, channel, 2160));
        }
    }

    @Test
    public void loadUsableChannels_belowRegulatoryApiLevel_returnsEmptyAndNotFromSystem() {
        // Build.VERSION.SDK_INT is 0 in plain JVM unit tests, so the
        // UPSIDE_DOWN_CAKE guard short-circuits before touching wifiManager.
        ChannelAvailability availability =
                ChannelRecommendationEngine.loadUsableChannels(null, ChannelMath.BAND_24_GHZ);

        assertTrue(availability.channels.isEmpty());
        assertFalse(availability.fromSystem);
    }

    private static Recommendation find(List<Recommendation> recommendations, int channel, int widthMhz) {
        for (Recommendation recommendation : recommendations) {
            if (recommendation.channel == channel && recommendation.widthMhz == widthMhz) {
                return recommendation;
            }
        }
        return null;
    }

    private static ScanResult scanResult(int frequency, int level, int channelWidth) {
        ScanResult result = new ScanResult();
        result.SSID = "test-network";
        result.BSSID = "00:11:22:33:44:55";
        result.capabilities = "";
        result.frequency = frequency;
        result.level = level;
        result.channelWidth = channelWidth;
        return result;
    }
}
