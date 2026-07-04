package ru.example.wifichannels;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.wifi.ScanResult;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class ChannelGraphView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final List<ScanResult> networks = new ArrayList<>();
    private final float[] labelX = new float[16];
    private final float[] labelY = new float[16];
    private int band = ChannelMath.BAND_24_GHZ;
    private float density;
    private int gridTextColor;
    private int rssiLineColor;
    private int channelTickColor;
    private int axisLineColor;

    public ChannelGraphView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        gridTextColor = context.getColor(R.color.graph_grid_text);
        rssiLineColor = context.getColor(R.color.graph_rssi_line);
        channelTickColor = context.getColor(R.color.graph_channel_tick);
        axisLineColor = context.getColor(R.color.graph_axis_line);
        paint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF,
                android.graphics.Typeface.NORMAL));
    }

    public void setNetworks(List<ScanResult> results, int selectedBand) {
        networks.clear();
        List<ScanResult> sorted = new ArrayList<>(results);
        sorted.sort(Comparator.comparingInt(result -> result.level));
        int firstVisible = Math.max(0, sorted.size() - 16);
        networks.addAll(sorted.subList(firstVisible, sorted.size()));
        band = selectedBand;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float left = 42 * density;
        float right = getWidth() - 10 * density;
        float top = 12 * density;
        float bottom = getHeight() - 27 * density;
        if (right <= left || bottom <= top) {
            return;
        }

        drawGrid(canvas, left, right, top, bottom);
        if (networks.isEmpty()) {
            paint.setColor(gridTextColor);
            paint.setTextSize(14 * density);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(
                    getContext().getString(R.string.graph_empty),
                    (left + right) / 2,
                    (top + bottom) / 2,
                    paint);
            return;
        }

        float minChannel = minChannel();
        float maxChannel = maxChannel();
        int labelCount = 0;
        for (ScanResult result : networks) {
            int centerFrequency = ChannelMath.networkCenterFrequency(result);
            int channel = ChannelMath.frequencyToChannel(centerFrequency);
            if (channel <= 0) {
                continue;
            }

            float centerX = channelToX(channel, minChannel, maxChannel, left, right);
            int graphWidthMhz =
                    result.channelWidth == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ
                            ? 80 : ChannelMath.channelWidthMhz(result);
            float halfWidthChannels = band == ChannelMath.BAND_60_GHZ
                    ? 0.45f : graphWidthMhz / 10f;
            float networkLeft = channelToX(
                    channel - halfWidthChannels, minChannel, maxChannel, left, right);
            float networkRight = channelToX(
                    channel + halfWidthChannels, minChannel, maxChannel, left, right);
            networkLeft = Math.max(left, networkLeft);
            networkRight = Math.min(right, networkRight);

            int clampedRssi = Math.max(-100, Math.min(-30, result.level));
            float peakY = bottom - ((clampedRssi + 100) / 70f) * (bottom - top);
            int color = networkColor(result.BSSID);

            path.reset();
            path.moveTo(networkLeft, bottom);
            path.cubicTo(centerX, peakY, centerX, peakY, networkRight, bottom);
            path.close();

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(withAlpha(color, 42));
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f * density);
            paint.setColor(color);
            canvas.drawPath(path, paint);

            String ssid = result.SSID == null || result.SSID.isEmpty()
                    ? "—" : result.SSID;
            if (ssid.length() > 13) {
                ssid = ssid.substring(0, 12) + "…";
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(10 * density);
            paint.setTextAlign(Paint.Align.CENTER);
            float textY = Math.max(top + 10 * density, peakY - 3 * density);
            boolean overlaps;
            do {
                overlaps = false;
                for (int index = 0; index < labelCount; index++) {
                    if (Math.abs(centerX - labelX[index]) < 65 * density
                            && Math.abs(textY - labelY[index]) < 11 * density) {
                        textY += 12 * density;
                        overlaps = true;
                        break;
                    }
                }
            } while (overlaps && textY < bottom - 5 * density);
            canvas.drawText(ssid, centerX, textY, paint);
            if (labelCount < labelX.length) {
                labelX[labelCount] = centerX;
                labelY[labelCount] = textY;
                labelCount++;
            }
        }
    }

    private void drawGrid(
            Canvas canvas, float left, float right, float top, float bottom) {
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(density);
        paint.setTextSize(9 * density);

        int[] rssiTicks = {-30, -50, -70, -90};
        for (int rssi : rssiTicks) {
            float y = bottom - ((rssi + 100) / 70f) * (bottom - top);
            paint.setColor(rssiLineColor);
            canvas.drawRect(left, y, right, y + 1, paint);
            paint.setColor(gridTextColor);
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(rssi + "", left - 5 * density, y + 3 * density, paint);
        }

        int[] ticks = channelTicks();
        float min = minChannel();
        float max = maxChannel();
        for (int channel : ticks) {
            float x = channelToX(channel, min, max, left, right);
            paint.setColor(channelTickColor);
            canvas.drawRect(x, top, x + 1, bottom, paint);
            paint.setColor(gridTextColor);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(String.valueOf(channel), x, bottom + 14 * density, paint);
        }

        paint.setColor(axisLineColor);
        canvas.drawRect(left, bottom, right, bottom + density, paint);
    }

    private float minChannel() {
        if (band == ChannelMath.BAND_5_GHZ) {
            return 32;
        }
        return 1;
    }

    private float maxChannel() {
        if (band == ChannelMath.BAND_24_GHZ) {
            return 14;
        }
        if (band == ChannelMath.BAND_5_GHZ) {
            return 177;
        }
        if (band == ChannelMath.BAND_6_GHZ) {
            return 233;
        }
        return 6;
    }

    private int[] channelTicks() {
        if (band == ChannelMath.BAND_24_GHZ) {
            return new int[]{1, 3, 5, 7, 9, 11, 13};
        }
        if (band == ChannelMath.BAND_5_GHZ) {
            return new int[]{36, 64, 100, 128, 149, 177};
        }
        if (band == ChannelMath.BAND_6_GHZ) {
            return new int[]{1, 45, 93, 141, 189, 233};
        }
        return new int[]{1, 2, 3, 4, 5, 6};
    }

    private static float channelToX(
            float channel, float min, float max, float left, float right) {
        return left + (channel - min) / (max - min) * (right - left);
    }

    private static int networkColor(String bssid) {
        int hash = bssid == null ? 0 : bssid.hashCode();
        float hue = Math.abs(hash % 360);
        return Color.HSVToColor(new float[]{hue, 0.72f, 0.72f});
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
