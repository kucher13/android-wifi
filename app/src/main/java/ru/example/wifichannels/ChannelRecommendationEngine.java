package ru.example.wifichannels;

import android.net.wifi.ScanResult;
import android.net.wifi.WifiAvailableChannel;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Scores candidate channel/width combinations against the currently
 * observed networks and ranks them so the UI can surface the best
 * options. Pure math aside from {@link #loadUsableChannels}, which needs
 * the system's regulatory channel list.
 */
final class ChannelRecommendationEngine {
    // Public WifiScanner band values accepted by WifiManager#getUsableChannels.
    private static final int WIFI_BAND_24_GHZ = 1;
    private static final int WIFI_BAND_5_GHZ_WITH_DFS = 6;
    private static final int WIFI_BAND_6_GHZ = 8;
    private static final int WIFI_BAND_60_GHZ = 16;

    private ChannelRecommendationEngine() {
    }

    static final class Recommendation {
        final int channel;
        final int widthMhz;
        final int quality;
        final boolean dfs;
        final double rank;

        Recommendation(int channel, int widthMhz, int quality, boolean dfs, double rank) {
            this.channel = channel;
            this.widthMhz = widthMhz;
            this.quality = quality;
            this.dfs = dfs;
            this.rank = rank;
        }
    }

    static final class ChannelAvailability {
        final Set<Integer> channels;
        final boolean fromSystem;

        ChannelAvailability(Set<Integer> channels, boolean fromSystem) {
            this.channels = channels;
            this.fromSystem = fromSystem;
        }
    }

    static ChannelAvailability loadUsableChannels(WifiManager wifiManager, int band) {
        Set<Integer> channels = new HashSet<>();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return new ChannelAvailability(channels, false);
        }
        int scannerBand;
        if (band == ChannelMath.BAND_24_GHZ) {
            scannerBand = WIFI_BAND_24_GHZ;
        } else if (band == ChannelMath.BAND_5_GHZ) {
            scannerBand = WIFI_BAND_5_GHZ_WITH_DFS;
        } else if (band == ChannelMath.BAND_6_GHZ) {
            scannerBand = WIFI_BAND_6_GHZ;
        } else {
            scannerBand = WIFI_BAND_60_GHZ;
        }
        try {
            List<WifiAvailableChannel> available = wifiManager.getUsableChannels(
                    scannerBand, WifiAvailableChannel.OP_MODE_STA);
            for (WifiAvailableChannel channel : available) {
                int channelNumber = ChannelMath.frequencyToChannel(channel.getFrequencyMhz());
                if (channelNumber > 0) {
                    channels.add(channelNumber);
                }
            }
            return new ChannelAvailability(channels, !channels.isEmpty());
        } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException error) {
            return new ChannelAvailability(channels, false);
        }
    }

    static List<Recommendation> buildRecommendations(
            List<ScanResult> results, int band, Set<Integer> usableChannels) {
        List<Recommendation> options = new ArrayList<>();
        if (band == ChannelMath.BAND_24_GHZ) {
            for (int channel : new int[]{1, 6, 11}) {
                addRecommendation(
                        options, results, usableChannels, band,
                        channel, ChannelMath.channelToFrequency(channel, band), 20);
            }
        } else if (band == ChannelMath.BAND_5_GHZ) {
            add5GhzBlocks(options, results, usableChannels, 160, new int[]{50, 114});
            add5GhzBlocks(
                    options, results, usableChannels, 80,
                    new int[]{42, 58, 106, 122, 138, 155, 171});
            add5GhzBlocks(
                    options, results, usableChannels, 40,
                    new int[]{38, 46, 54, 62, 102, 110, 118, 126, 134, 142,
                            151, 159, 167, 175});
            for (int channel : new int[]{
                    36, 40, 44, 48, 52, 56, 60, 64,
                    100, 104, 108, 112, 116, 120, 124, 128,
                    132, 136, 140, 144, 149, 153, 157, 161,
                    165, 169, 173, 177}) {
                addRecommendation(
                        options, results, usableChannels, band,
                        channel, ChannelMath.channelToFrequency(channel, band), 20);
            }
        } else if (band == ChannelMath.BAND_6_GHZ) {
            for (int widthMhz : new int[]{160, 80, 40, 20}) {
                int channelStep = widthMhz / 5;
                int lastPrimary = 233 - (channelStep - 4);
                for (int primary = 1; primary <= lastPrimary; primary += channelStep) {
                    int centerChannel = primary + widthMhz / 10 - 2;
                    addRecommendation(
                            options, results, usableChannels, band,
                            primary, ChannelMath.channelToFrequency(centerChannel, band), widthMhz);
                }
            }
        } else {
            for (int channel = 1; channel <= 6; channel++) {
                addRecommendation(
                        options, results, usableChannels, band,
                        channel, ChannelMath.channelToFrequency(channel, band), 2160);
            }
        }

        options.sort(Comparator
                .comparingDouble((Recommendation option) -> -option.rank)
                .thenComparingInt(option -> -option.quality)
                .thenComparingInt(option -> option.channel));
        return options;
    }

    private static void add5GhzBlocks(
            List<Recommendation> options,
            List<ScanResult> results,
            Set<Integer> usableChannels,
            int widthMhz,
            int[] centerChannels) {
        for (int centerChannel : centerChannels) {
            int primaryChannel = centerChannel - widthMhz / 10 + 2;
            addRecommendation(
                    options, results, usableChannels, ChannelMath.BAND_5_GHZ,
                    primaryChannel,
                    ChannelMath.channelToFrequency(centerChannel, ChannelMath.BAND_5_GHZ),
                    widthMhz);
        }
    }

    private static void addRecommendation(
            List<Recommendation> options,
            List<ScanResult> results,
            Set<Integer> usableChannels,
            int band,
            int primaryChannel,
            int centerFrequency,
            int widthMhz) {
        if (!isOptionUsable(usableChannels, band, centerFrequency, widthMhz)) {
            return;
        }

        double penalty = 0;
        for (ScanResult result : results) {
            if (result.channelWidth == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ) {
                int firstCenter = result.centerFreq0 > 0
                        ? result.centerFreq0 : ChannelMath.networkCenterFrequency(result);
                penalty += overlapPenalty(
                        centerFrequency, widthMhz, firstCenter, 80, result.level);
                if (result.centerFreq1 > 0) {
                    penalty += overlapPenalty(
                            centerFrequency, widthMhz,
                            result.centerFreq1, 80, result.level);
                }
            } else {
                int networkWidth = band == ChannelMath.BAND_60_GHZ
                        ? 2160 : ChannelMath.channelWidthMhz(result);
                penalty += overlapPenalty(
                        centerFrequency,
                        widthMhz,
                        ChannelMath.networkCenterFrequency(result),
                        networkWidth,
                        result.level);
            }
        }

        int quality = (int) Math.round(Math.max(
                0, 100 - 20 * Math.log10(1 + penalty)));
        boolean dfs = band == ChannelMath.BAND_5_GHZ
                && optionUsesDfsChannels(centerFrequency, widthMhz);
        double bandwidthBonus = widthMhz <= 20
                ? 0 : Math.min(6, 2 * (Math.log(widthMhz / 20.0) / Math.log(2)));
        double rank = quality + bandwidthBonus - (dfs ? 4 : 0);
        options.add(new Recommendation(
                primaryChannel, widthMhz, quality, dfs, rank));
    }

    private static double overlapPenalty(
            int candidateCenter,
            int candidateWidth,
            int networkCenter,
            int networkWidth,
            int rssi) {
        double candidateLeft = candidateCenter - candidateWidth / 2.0;
        double candidateRight = candidateCenter + candidateWidth / 2.0;
        double networkLeft = networkCenter - networkWidth / 2.0;
        double networkRight = networkCenter + networkWidth / 2.0;
        double overlapMhz = Math.max(
                0, Math.min(candidateRight, networkRight)
                        - Math.max(candidateLeft, networkLeft));
        if (overlapMhz == 0) {
            return 0;
        }
        double signalWeight = Math.pow(10, (rssi + 100) / 20.0);
        return signalWeight * overlapMhz / candidateWidth;
    }

    private static boolean isOptionUsable(
            Set<Integer> usableChannels,
            int band,
            int centerFrequency,
            int widthMhz) {
        if (usableChannels.isEmpty()) {
            return true;
        }
        if (band == ChannelMath.BAND_60_GHZ) {
            return usableChannels.contains(ChannelMath.frequencyToChannel(centerFrequency));
        }
        int segments = Math.max(1, widthMhz / 20);
        int firstPrimaryFrequency = centerFrequency - widthMhz / 2 + 10;
        for (int segment = 0; segment < segments; segment++) {
            int frequency = firstPrimaryFrequency + segment * 20;
            if (!usableChannels.contains(ChannelMath.frequencyToChannel(frequency))) {
                return false;
            }
        }
        return true;
    }

    private static boolean optionUsesDfsChannels(int centerFrequency, int widthMhz) {
        int segments = Math.max(1, widthMhz / 20);
        int firstPrimaryFrequency = centerFrequency - widthMhz / 2 + 10;
        for (int segment = 0; segment < segments; segment++) {
            int channel = ChannelMath.frequencyToChannel(firstPrimaryFrequency + segment * 20);
            if (channel >= 52 && channel <= 144) {
                return true;
            }
        }
        return false;
    }
}
