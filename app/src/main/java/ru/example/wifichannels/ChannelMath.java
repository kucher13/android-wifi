package ru.example.wifichannels;

import android.net.wifi.ScanResult;
import android.os.Build;

import java.util.Locale;

/**
 * Pure frequency/channel/band conversions shared by scanning, the
 * recommendation engine and CSV export. Contains no Android context
 * dependency so it can be unit tested directly. Display text is chosen
 * from {@link Locale#getDefault()} rather than string resources so this
 * class doesn't need a Context.
 */
final class ChannelMath {
    static final int BAND_24_GHZ = 2400;
    static final int BAND_5_GHZ = 5000;
    static final int BAND_6_GHZ = 6000;
    static final int BAND_60_GHZ = 60000;

    private ChannelMath() {
    }

    static boolean isFrequencyInBand(int frequencyMhz, int band) {
        if (band == BAND_24_GHZ) {
            return frequencyMhz >= 2400 && frequencyMhz < 2500;
        }
        if (band == BAND_5_GHZ) {
            return frequencyMhz >= 4900 && frequencyMhz < 5925;
        }
        if (band == BAND_6_GHZ) {
            return frequencyMhz >= 5925 && frequencyMhz < 7125;
        }
        return frequencyMhz >= 57000 && frequencyMhz < 71000;
    }

    static int frequencyToChannel(int frequencyMhz) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ScanResult.convertFrequencyMhzToChannelIfSupported(frequencyMhz);
        }
        if (frequencyMhz == 2484) {
            return 14;
        }
        if (frequencyMhz >= 2412 && frequencyMhz <= 2472) {
            return (frequencyMhz - 2407) / 5;
        }
        if (frequencyMhz >= 4910 && frequencyMhz < 5000) {
            return (frequencyMhz - 4000) / 5;
        }
        if (frequencyMhz >= 5000 && frequencyMhz <= 5895) {
            return (frequencyMhz - 5000) / 5;
        }
        if (frequencyMhz == 5935) {
            return 2;
        }
        if (frequencyMhz >= 5955 && frequencyMhz <= 7115) {
            return (frequencyMhz - 5950) / 5;
        }
        if (frequencyMhz >= 58320 && frequencyMhz <= 69120) {
            return (frequencyMhz - 56160) / 2160;
        }
        return -1;
    }

    static int channelToFrequency(int channel, int band) {
        if (band == BAND_24_GHZ) {
            return channel == 14 ? 2484 : 2407 + channel * 5;
        }
        if (band == BAND_5_GHZ) {
            return 5000 + channel * 5;
        }
        if (band == BAND_6_GHZ) {
            return 5950 + channel * 5;
        }
        return 56160 + channel * 2160;
    }

    static String bandName(int frequencyMhz) {
        boolean english = isEnglish();
        if (frequencyMhz >= 2400 && frequencyMhz < 2500) {
            return english ? "2.4 GHz" : "2,4 ГГц";
        }
        if (frequencyMhz >= 4900 && frequencyMhz < 5925) {
            return english ? "5 GHz" : "5 ГГц";
        }
        if (frequencyMhz >= 5925 && frequencyMhz < 7125) {
            return english ? "6 GHz" : "6 ГГц";
        }
        if (frequencyMhz >= 57000 && frequencyMhz < 71000) {
            return english ? "60 GHz" : "60 ГГц";
        }
        return frequencyMhz + (english ? " MHz" : " МГц");
    }

    private static boolean isEnglish() {
        return "en".equals(Locale.getDefault().getLanguage());
    }

    static int channelWidthMhz(ScanResult result) {
        switch (result.channelWidth) {
            case ScanResult.CHANNEL_WIDTH_40MHZ:
                return 40;
            case ScanResult.CHANNEL_WIDTH_80MHZ:
                return 80;
            case ScanResult.CHANNEL_WIDTH_160MHZ:
            case ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ:
                return 160;
            case ScanResult.CHANNEL_WIDTH_320MHZ:
                return 320;
            default:
                return 20;
        }
    }

    static String channelWidthDisplay(ScanResult result) {
        if (result.channelWidth == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ) {
            return "80+80";
        }
        return String.valueOf(channelWidthMhz(result));
    }

    static int networkCenterFrequency(ScanResult result) {
        if (result.channelWidth == ScanResult.CHANNEL_WIDTH_20MHZ) {
            return result.frequency;
        }

        int primaryChannel = frequencyToChannel(result.frequency);
        int centerChannel = primaryChannel;
        int widthMhz = result.channelWidth == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ
                ? 80 : channelWidthMhz(result);

        if (isFrequencyInBand(result.frequency, BAND_5_GHZ)) {
            int[] validCenters = null;
            if (widthMhz == 40) {
                validCenters = new int[]{
                        38, 46, 54, 62, 102, 110, 118, 126, 134, 142,
                        151, 159, 167, 175
                };
            } else if (widthMhz == 80) {
                validCenters = new int[]{42, 58, 106, 122, 138, 155, 171};
            } else if (widthMhz == 160) {
                validCenters = new int[]{50, 114, 163};
            }

            if (validCenters != null) {
                int reportedCenter = result.centerFreq0 > 0
                        ? frequencyToChannel(result.centerFreq0) : -1;
                centerChannel = containsChannel(validCenters, reportedCenter)
                        ? reportedCenter : nearestChannel(primaryChannel, validCenters);
                return channelToFrequency(centerChannel, BAND_5_GHZ);
            }
            return result.centerFreq0 > 0 ? result.centerFreq0 : result.frequency;
        }

        if (isFrequencyInBand(result.frequency, BAND_6_GHZ)) {
            int channelStep = Math.max(4, widthMhz / 5);
            int firstCenter = channelStep / 2 - 1;
            int block = Math.round((primaryChannel - firstCenter) / (float) channelStep);
            centerChannel = firstCenter + Math.max(0, block) * channelStep;
            return channelToFrequency(centerChannel, BAND_6_GHZ);
        }
        return result.centerFreq0 > 0 ? result.centerFreq0 : result.frequency;
    }

    private static boolean containsChannel(int[] channels, int channel) {
        for (int candidate : channels) {
            if (candidate == channel) {
                return true;
            }
        }
        return false;
    }

    private static int nearestChannel(int channel, int[] centers) {
        int nearest = centers[0];
        int nearestDistance = Math.abs(channel - nearest);
        for (int center : centers) {
            int distance = Math.abs(channel - center);
            if (distance < nearestDistance) {
                nearest = center;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    static int bandForPosition(int position) {
        switch (position) {
            case 1:
                return BAND_5_GHZ;
            case 2:
                return BAND_6_GHZ;
            case 3:
                return BAND_60_GHZ;
            default:
                return BAND_24_GHZ;
        }
    }

    static int signalThresholdForPosition(int position) {
        switch (position) {
            case 1:
                return -80;
            case 2:
                return -70;
            case 3:
                return -60;
            default:
                return -100;
        }
    }
}
