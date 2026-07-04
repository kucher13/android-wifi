package ru.example.wifichannels;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class SignalHistoryView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final List<Integer> levels = new ArrayList<>();
    private final float density;
    private final int gridTextColor;
    private final int rssiLineColor;
    private final String earlierLabel;
    private final String nowLabel;

    public SignalHistoryView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        gridTextColor = context.getColor(R.color.graph_grid_text);
        rssiLineColor = context.getColor(R.color.graph_rssi_line);
        setBackgroundColor(context.getColor(R.color.panel_background));
        earlierLabel = context.getString(R.string.history_axis_earlier);
        nowLabel = context.getString(R.string.history_axis_now);
    }

    public void setLevels(List<Integer> newLevels) {
        levels.clear();
        levels.addAll(newLevels);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = 42 * density;
        float right = getWidth() - 12 * density;
        float top = 14 * density;
        float bottom = getHeight() - 26 * density;
        if (right <= left || bottom <= top) {
            return;
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(9 * density);
        int[] ticks = {-30, -50, -70, -90};
        for (int tick : ticks) {
            float y = levelToY(tick, top, bottom);
            paint.setColor(rssiLineColor);
            canvas.drawRect(left, y, right, y + density, paint);
            paint.setColor(gridTextColor);
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(tick + "", left - 5 * density, y + 3 * density, paint);
        }

        paint.setColor(gridTextColor);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(earlierLabel, left, bottom + 17 * density, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(nowLabel, right, bottom + 17 * density, paint);

        if (levels.isEmpty()) {
            return;
        }

        path.reset();
        for (int index = 0; index < levels.size(); index++) {
            float x = levels.size() == 1
                    ? (left + right) / 2
                    : left + index * (right - left) / (levels.size() - 1f);
            float y = levelToY(levels.get(index), top, bottom);
            if (index == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f * density);
        paint.setColor(0xFF315F9A);
        canvas.drawPath(path, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFD17A22);
        for (int index = 0; index < levels.size(); index++) {
            float x = levels.size() == 1
                    ? (left + right) / 2
                    : left + index * (right - left) / (levels.size() - 1f);
            float y = levelToY(levels.get(index), top, bottom);
            canvas.drawCircle(x, y, 2.5f * density, paint);
        }
    }

    private static float levelToY(int level, float top, float bottom) {
        int clamped = Math.max(-100, Math.min(-30, level));
        return bottom - (clamped + 100) / 70f * (bottom - top);
    }
}
